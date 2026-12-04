package com.maghreb.chatmoderation.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import com.google.gson.reflect.TypeToken;
import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.managers.MuteData;

import java.io.*;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;

public class FileMuteStorage implements MuteStorage {

    private final ChatModeration plugin;
    private final Gson gson;
    private final Path storageFile;
    private final Map<UUID, MuteData> cache = new ConcurrentHashMap<>();
    private final ExecutorService storageExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ChatModeration-Storage");
        t.setDaemon(false);
        return t;
    });
    private final AtomicInteger pendingOperations = new AtomicInteger(0);
    // State: 0 = OPEN, 1 = SHUTTING_DOWN, 2 = CLOSED
    private final AtomicReference<Integer> state = new AtomicReference<>(0);
    private volatile boolean loaded = false;

    // Synchronization for lifecycle gate
    private final ReentrantLock lifecycleLock = new ReentrantLock();
    private final Condition shutdownComplete = lifecycleLock.newCondition();
    private volatile boolean shutdownCompleted = false;

    public FileMuteStorage(ChatModeration plugin) {
        this.plugin = plugin;
        this.gson = new GsonBuilder()
            .setPrettyPrinting()
            .serializeNulls()
            .create();
        this.storageFile = plugin.getDataFolder().toPath().resolve(
            plugin.getConfigManager().getStorageFileName()
        );
    }

    @Override
    public CompletableFuture<Collection<MuteData>> loadAll() {
        return submitReadOperation(() -> {
            if (loaded && !cache.isEmpty()) {
                return new ArrayList<>(cache.values());
            }

            if (!Files.exists(storageFile)) {
                loaded = true;
                return Collections.emptyList();
            }

            try (Reader reader = Files.newBufferedReader(storageFile)) {
                Type listType = new TypeToken<List<MuteData>>() {}.getType();
                List<MuteData> mutes = gson.fromJson(reader, listType);

                if (mutes != null) {
                    cache.clear();
                    for (MuteData mute : mutes) {
                        cache.put(mute.getPlayerId(), mute);
                    }
                }

                loaded = true;
                plugin.getLogger().info("Loaded " + cache.size() + " mutes from storage");
                return new ArrayList<>(cache.values());

            } catch (IOException | JsonSyntaxException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to load mutes from storage", e);
                return recoverFromBackup();
            }
        });
    }

    private Collection<MuteData> recoverFromBackup() {
        Path backupFile = storageFile.resolveSibling(storageFile.getFileName() + ".bak");
        if (Files.exists(backupFile)) {
            try (Reader reader = Files.newBufferedReader(backupFile)) {
                Type listType = new TypeToken<List<MuteData>>() {}.getType();
                List<MuteData> mutes = gson.fromJson(reader, listType);

                if (mutes != null) {
                    cache.clear();
                    for (MuteData mute : mutes) {
                        cache.put(mute.getPlayerId(), mute);
                    }
                    plugin.getLogger().warning("Recovered " + cache.size() + " mutes from backup");
                    loaded = true;
                    return new ArrayList<>(cache.values());
                }
            } catch (IOException | JsonSyntaxException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to recover from backup", e);
            }
        }
        loaded = true;
        return Collections.emptyList();
    }

    @Override
    public CompletableFuture<Void> save(MuteData mute) {
        return submitWriteOperation(() -> {
            cache.put(mute.getPlayerId(), mute);
            saveToFile();
        });
    }

    @Override
    public CompletableFuture<Void> remove(UUID playerId) {
        return submitWriteOperation(() -> {
            cache.remove(playerId);
            saveToFile();
        });
    }

    @Override
    public CompletableFuture<Boolean> hasMute(UUID playerId) {
        return submitReadOperation(() -> cache.containsKey(playerId));
    }

    @Override
    public CompletableFuture<Optional<MuteData>> getMute(UUID playerId) {
        return submitReadOperation(() -> Optional.ofNullable(cache.get(playerId)));
    }

    @Override
    public CompletableFuture<Void> saveAll(Collection<MuteData> mutes) {
        return submitWriteOperation(() -> {
            cache.clear();
            for (MuteData mute : mutes) {
                cache.put(mute.getPlayerId(), mute);
            }
            saveToFile();
        });
    }

    /**
     * Submit a read operation that can proceed during SHUTTING_DOWN but not CLOSED
     */
    private <T> CompletableFuture<T> submitReadOperation(java.util.concurrent.Callable<T> operation) {
        return submitOperation(operation, false);
    }

    /**
     * Submit a write operation that cannot proceed once SHUTTING_DOWN
     */
    private CompletableFuture<Void> submitWriteOperation(Runnable operation) {
        return submitOperation(() -> {
            operation.run();
            return null;
        }, true);
    }

    /**
     * Core operation submission with atomic lifecycle gate.
     * Uses a lock to ensure atomic check-and-increment of pending operations.
     */
    private <T> CompletableFuture<T> submitOperation(java.util.concurrent.Callable<T> operation, boolean isWrite) {
        // Acquire lifecycle lock to check state and increment counter atomically
        lifecycleLock.lock();
        try {
            int currentState = state.get();
            if (currentState == 2) {
                return CompletableFuture.failedFuture(new IllegalStateException("Storage is closed"));
            }
            if (isWrite && currentState == 1) {
                return CompletableFuture.failedFuture(new IllegalStateException("Storage is shutting down, write operations not accepted"));
            }
            // State allows operation - increment pending counter
            pendingOperations.incrementAndGet();
        } finally {
            lifecycleLock.unlock();
        }

        return CompletableFuture.supplyAsync(() -> {
            try {
                // Double-check state inside the task (read operations allowed during shutdown)
                int taskState = state.get();
                if (taskState == 2) {
                    throw new IllegalStateException("Storage is closed");
                }
                if (isWrite && state.get() == 1) {
                    throw new IllegalStateException("Storage is shutting down, write operations not accepted");
                }
                return operation.call();
            } catch (Exception e) {
                throw new RuntimeException(e);
            } finally {
                // Decrement pending counter and signal if shutdown is waiting
                if (pendingOperations.decrementAndGet() == 0) {
                    lifecycleLock.lock();
                    try {
                        shutdownComplete.signalAll();
                    } finally {
                        lifecycleLock.unlock();
                    }
                }
            }
        }, storageExecutor);
    }

    private void saveToFile() throws IOException {
        // Create backup first
        if (Files.exists(storageFile)) {
            Path backupFile = storageFile.resolveSibling(storageFile.getFileName() + ".bak");
            Files.copy(storageFile, backupFile, StandardCopyOption.REPLACE_EXISTING);
        }

        // Write to temp file then move atomically (with fallback)
        Path tempFile = storageFile.resolveSibling(storageFile.getFileName() + ".tmp");
        try (Writer writer = Files.newBufferedWriter(tempFile)) {
            gson.toJson(new ArrayList<>(cache.values()), writer);
        }

        // Try atomic move first, fallback to regular move if not supported
        try {
            Files.move(tempFile, storageFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (UnsupportedOperationException | IOException e) {
            // Fallback for filesystems that don't support ATOMIC_MOVE
            Files.move(tempFile, storageFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    @Override
    public CompletableFuture<Void> close() {
        // Atomically transition from OPEN (0) to SHUTTING_DOWN (1)
        boolean transitioned = state.compareAndSet(0, 1);
        if (!transitioned) {
            int currentState = state.get();
            if (currentState == 2) {
                // Already closed
                return CompletableFuture.completedFuture(null);
            }
            // Already shutting down
            return CompletableFuture.failedFuture(new IllegalStateException("Storage already shutting down"));
        }

        return CompletableFuture.runAsync(() -> {
            // Wait for pending operations to complete (with timeout)
            lifecycleLock.lock();
            try {
                long startWait = System.currentTimeMillis();
                long maxWaitMs = 10000; // 10 seconds max wait
                while (pendingOperations.get() > 0) {
                    if (System.currentTimeMillis() - startWait > 10000) {
                        plugin.getLogger().warning("Timeout waiting for pending storage operations to complete (" + pendingOperations.get() + " remaining)");
                        break;
                    }
                    try {
                        shutdownComplete.await(100, java.util.concurrent.TimeUnit.MILLISECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }

                // Now mark as fully closed
                state.set(2);

                // Save final state
                if (!cache.isEmpty()) {
                    try {
                        saveToFileSync();
                    } catch (IOException e) {
                        plugin.getLogger().log(Level.SEVERE, "Failed to save mutes during shutdown", e);
                    }
                }
                cache.clear();
                loaded = false;
                shutdownCompleted = true;
                shutdownComplete.signalAll();
                storageExecutor.shutdown();
            } finally {
                lifecycleLock.unlock();
            }
        }); // Uses common pool, not storageExecutor
    }

    /**
     * Synchronous save for shutdown - doesn't use the executor
     */
    private void saveToFileSync() throws IOException {
        // Create backup first
        if (Files.exists(storageFile)) {
            Path backupFile = storageFile.resolveSibling(storageFile.getFileName() + ".bak");
            Files.copy(storageFile, backupFile, StandardCopyOption.REPLACE_EXISTING);
        }

        // Write to temp file then move atomically (with fallback)
        Path tempFile = storageFile.resolveSibling(storageFile.getFileName() + ".tmp");
        try (Writer writer = Files.newBufferedWriter(tempFile)) {
            gson.toJson(new ArrayList<>(cache.values()), writer);
        }

        // Try atomic move first, fallback to regular move if not supported
        try {
            Files.move(tempFile, storageFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (UnsupportedOperationException | IOException e) {
            // Fallback for filesystems that don't support ATOMIC_MOVE
            Files.move(tempFile, storageFile, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public Map<UUID, MuteData> getCache() {
        return cache;
    }

    public boolean isShuttingDown() {
        return state.get() == 1;
    }

    public boolean isClosed() {
        return state.get() == 2;
    }

    public boolean isOpen() {
        return state.get() == 0;
    }
}