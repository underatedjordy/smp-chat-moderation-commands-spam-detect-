package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.managers.MuteManager;
import com.maghreb.chatmoderation.managers.MuteData;
import com.maghreb.chatmoderation.storage.FileMuteStorage;
import com.maghreb.chatmoderation.storage.MuteStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class ConcurrencyRegressionTest {

    @TempDir
    Path tempDir;

    private TestPlugin plugin;
    private MuteManager muteManager;
    private FileMuteStorage storage;

    @BeforeEach
    public void setup() {
        plugin = new TestPlugin(tempDir);
        storage = new FileMuteStorage(plugin);
        muteManager = new MuteManager(plugin, storage);
    }

    @Test
    public void testRollbackRaceBetweenValidationAndExecution() throws Exception {
        // Regression test for: newer operation between rollback validation and execution
        // We use a controllable failing storage to trigger the rollback path
        FailingMuteStorage failingStorage = new FailingMuteStorage();
        muteManager = new MuteManager(plugin, failingStorage);

        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        // Configure storage to fail on first operation only
        failingStorage.setFailOnce();

        // First mute attempt - will fail and trigger rollback
        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "First mute", 3600000, false);
        assertTrue(muted);

        // Wait for the async failure and rollback to complete
        Thread.sleep(200);

        // At this point, the first mute should have been rolled back
        // Player should NOT be muted
        assertFalse(muteManager.isMuted(targetId), "Player should not be muted after failed persistence rollback");

        // Now do a successful mute
        failingStorage.reset();
        boolean muted2 = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Second mute", 3600000, false);
        assertTrue(muted2);

        // Wait for persistence
        Thread.sleep(100);

        // Player should now be muted with the second mute's data
        assertTrue(muteManager.isMuted(targetId));
        var muteOpt = muteManager.getMute(targetId);
        assertTrue(muteOpt.isPresent());
        assertEquals("Second mute", muteOpt.get().getReason());
    }

    @Test
    public void testShutdownRacingWithOperationSubmission() throws Exception {
        // Test that shutdown properly rejects new operations while waiting for pending
        int numSaves = 50;
        ExecutorService executor = Executors.newFixedThreadPool(10);
        CountDownLatch latch = new CountDownLatch(numSaves);
        AtomicInteger completed = new AtomicInteger(0);
        AtomicInteger rejected = new AtomicInteger(0);

        // Start shutdown immediately
        CompletableFuture<Void> closeFuture = storage.close();

        // Submit operations while shutdown is in progress
        for (int i = 0; i < numSaves; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    MuteData mute = new MuteData(
                        UUID.randomUUID(), "Player" + idx,
                        UUID.randomUUID(), "Staff",
                        "Reason " + idx,
                        System.currentTimeMillis(),
                        System.currentTimeMillis() + 3600000,
                        false
                    );
                    CompletableFuture<Void> future = storage.save(mute);
                    future.join();
                    completed.incrementAndGet();
                } catch (Exception e) {
                    // Expected: some operations should be rejected during shutdown
                    rejected.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // Wait for shutdown to complete
        closeFuture.join();

        // Verify shutdown completed
        assertTrue(storage.isClosed());

        // Some operations should have been rejected
        assertTrue(rejected.get() > 0, "Some operations should be rejected during shutdown");

        // But completed operations should have persisted
        // Use fresh storage to verify
        FileMuteStorage freshStorage = new FileMuteStorage(plugin);
        CompletableFuture<Collection<MuteData>> loadFuture = freshStorage.loadAll();
        Collection<MuteData> loaded = loadFuture.join();
        assertEquals(completed.get(), loaded.size());
        freshStorage.close().join();
    }

    @Test
    public void testExecutorRejectionHandlesPendingCount() throws Exception {
        // Test that if executor rejects a task, pending count is still decremented
        // This is hard to test directly, but we can verify shutdown doesn't hang
        // by submitting many operations and closing immediately

        // Use a fresh storage with a small thread pool
        FileMuteStorage testStorage = new FileMuteStorage(plugin);

        int numOps = 100;
        ExecutorService executor = Executors.newFixedThreadPool(5);
        CountDownLatch latch = new CountDownLatch(numOps);

        for (int i = 0; i < numOps; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    MuteData mute = new MuteData(
                        UUID.randomUUID(), "Player" + idx,
                        UUID.randomUUID(), "Staff",
                        "Reason " + idx,
                        System.currentTimeMillis(),
                        System.currentTimeMillis() + 3600000,
                        false
                    );
                    testStorage.save(mute).join();
                } finally {
                    latch.countDown();
                }
            });
        }

        // Close immediately while operations are being submitted
        CompletableFuture<Void> closeFuture = testStorage.close();

        latch.await();
        executor.shutdown();

        // Should complete without hanging
        closeFuture.join();
        assertTrue(testStorage.isClosed());

        // Verify all completed operations persisted
        FileMuteStorage freshStorage = new FileMuteStorage(plugin);
        int loaded = freshStorage.loadAll().join().size();
        freshStorage.close().join();

        // All operations that completed before shutdown should be persisted
        assertTrue(loaded > 0);
    }

    @Test
    public void testShutdownTimeoutDoesNotClearCacheWhileOpsActive() throws Exception {
        // Test that a timeout during shutdown doesn't clear the cache
        // while operations are still pending

        // Use a storage that takes a long time to save
        SlowFailingStorage slowStorage = new SlowFailingStorage();
        MuteManager slowMuteManager = new MuteManager(plugin, slowStorage);

        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        // Mute the player - this will be slow to save
        boolean muted = slowMuteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test", 3600000, false);
        assertTrue(muted);

        // Immediately close the storage
        CompletableFuture<Void> closeFuture = slowStorage.close();

        // Wait for shutdown with timeout (should timeout due to slow saves)
        // Note: our timeout is 10 seconds, slow storage takes 500ms per save
        closeFuture.join();

        // Storage should be closed
        assertTrue(slowStorage.isClosed());

        // But the mute that completed before timeout should be persisted
        // Verify with fresh storage
        FileMuteStorage freshStorage = new FileMuteStorage(plugin);
        int loaded = freshStorage.loadAll().join().size();
        freshStorage.close().join();

        // At least the first mute should have persisted
        assertTrue(loaded > 0);
    }

    // Controllable failing storage for testing
    static class FailingMuteStorage implements MuteStorage {
        private final ConcurrentHashMap<UUID, MuteData> cache = new ConcurrentHashMap<>();
        private final AtomicBoolean shouldFail = new AtomicBoolean(false);
        private final AtomicInteger failCount = new AtomicInteger(0);
        private final AtomicInteger maxFailures = new AtomicInteger(-1);

        @Override
        public CompletableFuture<Collection<MuteData>> loadAll() {
            return CompletableFuture.supplyAsync(() -> new ArrayList<>(cache.values()));
        }

        @Override
        public CompletableFuture<Void> save(MuteData mute) {
            if (shouldFail.get() && failCount.incrementAndGet() <= maxFailures.get()) {
                return CompletableFuture.failedFuture(new RuntimeException("Simulated storage failure"));
            }
            cache.put(mute.getPlayerId(), mute);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> remove(UUID playerId) {
            if (shouldFail.get() && failCount.incrementAndGet() <= maxFailures.get()) {
                return CompletableFuture.failedFuture(new RuntimeException("Simulated storage failure"));
            }
            cache.remove(playerId);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Boolean> hasMute(UUID playerId) {
            return CompletableFuture.supplyAsync(() -> cache.containsKey(playerId));
        }

        @Override
        public CompletableFuture<Optional<MuteData>> getMute(UUID playerId) {
            return CompletableFuture.supplyAsync(() -> Optional.ofNullable(cache.get(playerId)));
        }

        @Override
        public CompletableFuture<Void> saveAll(Collection<MuteData> mutes) {
            if (shouldFail.get() && failCount.incrementAndGet() <= maxFailures.get()) {
                return CompletableFuture.failedFuture(new RuntimeException("Simulated storage failure"));
            }
            cache.clear();
            for (MuteData mute : mutes) {
                cache.put(mute.getPlayerId(), mute);
            }
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> close() {
            return CompletableFuture.completedFuture(null);
        }

        public void setShouldFail(boolean fail) {
            shouldFail.set(fail);
            failCount.set(0);
        }

        public void setMaxFailures(int max) {
            maxFailures.set(max);
            failCount.set(0);
        }

        public void setFailOnce() {
            shouldFail.set(true);
            maxFailures.set(1);
            failCount.set(0);
        }

        public void reset() {
            shouldFail.set(false);
            maxFailures.set(-1);
            failCount.set(0);
        }

        public Map<UUID, MuteData> getCache() {
            return cache;
        }
    }

    // Slow storage that delays saves
    static class SlowFailingStorage implements MuteStorage {
        private final ConcurrentHashMap<UUID, MuteData> cache = new ConcurrentHashMap<>();
        private final ExecutorService executor = Executors.newSingleThreadExecutor();

        @Override
        public CompletableFuture<Collection<MuteData>> loadAll() {
            return CompletableFuture.supplyAsync(() -> new ArrayList<>(cache.values()), executor);
        }

        @Override
        public CompletableFuture<Void> save(MuteData mute) {
            return CompletableFuture.runAsync(() -> {
                try {
                    Thread.sleep(500); // Slow save
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                cache.put(mute.getPlayerId(), mute);
            }, executor);
        }

        @Override
        public CompletableFuture<Void> remove(UUID playerId) {
            return CompletableFuture.runAsync(() -> {
                cache.remove(playerId);
            }, executor);
        }

        @Override
        public CompletableFuture<Boolean> hasMute(UUID playerId) {
            return CompletableFuture.supplyAsync(() -> cache.containsKey(playerId), executor);
        }

        @Override
        public CompletableFuture<Optional<MuteData>> getMute(UUID playerId) {
            return CompletableFuture.supplyAsync(() -> Optional.ofNullable(cache.get(playerId)), executor);
        }

        @Override
        public CompletableFuture<Void> saveAll(Collection<MuteData> mutes) {
            return CompletableFuture.runAsync(() -> {
                cache.clear();
                for (MuteData mute : mutes) {
                    cache.put(mute.getPlayerId(), mute);
                }
            }, executor);
        }

        @Override
        public CompletableFuture<Void> close() {
            executor.shutdown();
            return CompletableFuture.completedFuture(null);
        }
    }
}