package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.managers.MuteData;
import com.maghreb.chatmoderation.storage.FileMuteStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.UUID;

public class StorageTest {

    @TempDir
    Path tempDir;

    private FileMuteStorage storage;
    private TestPlugin plugin;

    @BeforeEach
    public void setup() {
        plugin = new TestPlugin(tempDir);
        storage = new FileMuteStorage(plugin);
    }

    @Test
    public void testSaveAndLoad() throws Exception {
        UUID playerId = UUID.randomUUID();
        MuteData mute = new MuteData(
            playerId, "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );

        // Save
        CompletableFuture<Void> saveFuture = storage.save(mute);
        saveFuture.join();

        // Load
        CompletableFuture<Collection<MuteData>> loadFuture = storage.loadAll();
        Collection<MuteData> loaded = loadFuture.join();

        assertEquals(1, loaded.size());
        MuteData loadedMute = loaded.iterator().next();
        assertEquals(playerId, loadedMute.getPlayerId());
        assertEquals("TestPlayer", loadedMute.getPlayerName());
        assertEquals("Test reason", loadedMute.getReason());
        assertFalse(loadedMute.isPermanent());
    }

    @Test
    public void testSaveMultiple() throws Exception {
        List<MuteData> mutes = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            UUID playerId = UUID.randomUUID();
            mutes.add(new MuteData(
                playerId, "Player" + i,
                UUID.randomUUID(), "Staff",
                "Reason " + i,
                System.currentTimeMillis(),
                System.currentTimeMillis() + 3600000,
                false
            ));
        }

        CompletableFuture<Void> saveFuture = storage.saveAll(mutes);
        saveFuture.join();

        CompletableFuture<Collection<MuteData>> loadFuture = storage.loadAll();
        Collection<MuteData> loaded = loadFuture.join();

        assertEquals(5, loaded.size());
    }

    @Test
    public void testRemove() throws Exception {
        UUID playerId = UUID.randomUUID();
        MuteData mute = new MuteData(
            playerId, "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );

        storage.save(mute).join();

        CompletableFuture<Void> removeFuture = storage.remove(playerId);
        removeFuture.join();

        CompletableFuture<Collection<MuteData>> loadFuture = storage.loadAll();
        Collection<MuteData> loaded = loadFuture.join();

        assertEquals(0, loaded.size());
    }

    @Test
    public void testConcurrentSaves() throws Exception {
        int numThreads = 20;
        ExecutorService executor = Executors.newFixedThreadPool(numThreads);
        CountDownLatch latch = new CountDownLatch(numThreads);
        AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < numThreads; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    UUID playerId = UUID.randomUUID();
                    MuteData mute = new MuteData(
                        playerId, "Player" + idx,
                        UUID.randomUUID(), "Staff",
                        "Reason " + idx,
                        System.currentTimeMillis(),
                        System.currentTimeMillis() + 3600000,
                        false
                    );
                    storage.save(mute).join();
                    successCount.incrementAndGet();
                } catch (Exception e) {
                    e.printStackTrace();
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // All saves should succeed
        assertEquals(numThreads, successCount.get());

        // Verify all loaded
        CompletableFuture<Collection<MuteData>> loadFuture = storage.loadAll();
        Collection<MuteData> loaded = loadFuture.join();
        assertEquals(numThreads, loaded.size());
    }

    @Test
    public void testConcurrentSaveAndRemove() throws Exception {
        UUID playerId = UUID.randomUUID();
        MuteData mute = new MuteData(
            playerId, "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );

        storage.save(mute).join();

        int numThreads = 10;
        ExecutorService executor = Executors.newFixedThreadPool(numThreads);
        CountDownLatch latch = new CountDownLatch(numThreads);

        for (int i = 0; i < numThreads; i++) {
            final boolean isSave = i % 2 == 0;
            executor.submit(() -> {
                try {
                    if (isSave) {
                        MuteData m = new MuteData(
                            UUID.randomUUID(), "Player",
                            UUID.randomUUID(), "Staff",
                            "Reason",
                            System.currentTimeMillis(),
                            System.currentTimeMillis() + 3600000,
                            false
                        );
                        storage.save(m).join();
                    } else {
                        storage.remove(playerId).join();
                    }
                } catch (Exception e) {
                    e.printStackTrace();
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // Verify final state is consistent
        CompletableFuture<Collection<MuteData>> loadFuture = storage.loadAll();
        Collection<MuteData> loaded = loadFuture.join();
        // The original player might be removed or not depending on timing
        // But no corruption should occur
        assertNotNull(loaded);
    }

    @Test
    public void testCloseWaitsForPending() throws Exception {
        UUID playerId = UUID.randomUUID();
        MuteData mute = new MuteData(
            playerId, "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );

        // Start a save operation
        CompletableFuture<Void> saveFuture = storage.save(mute);

        // Close should wait for the save to complete
        CompletableFuture<Void> closeFuture = storage.close();

        // Wait for both
        saveFuture.join();
        closeFuture.join();

        // Storage should be closed
        assertTrue(storage.isClosed());
    }

    @Test
    public void testPersistedAfterRestart() throws Exception {
        UUID playerId = UUID.randomUUID();
        MuteData mute = new MuteData(
            playerId, "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );

        storage.save(mute).join();
        storage.close().join();

        // Create new storage instance with same file
        FileMuteStorage storage2 = new FileMuteStorage(plugin);
        CompletableFuture<Collection<MuteData>> loadFuture = storage2.loadAll();
        Collection<MuteData> loaded = loadFuture.join();

        assertEquals(1, loaded.size());
        MuteData loadedMute = loaded.iterator().next();
        assertEquals(playerId, loadedMute.getPlayerId());
        assertEquals("TestPlayer", loadedMute.getPlayerName());
    }

    @Test
    public void testPermanentMute() throws Exception {
        UUID playerId = UUID.randomUUID();
        MuteData mute = new MuteData(
            playerId, "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Permanent reason",
            System.currentTimeMillis(),
            -1,
            true
        );

        storage.save(mute).join();

        CompletableFuture<Collection<MuteData>> loadFuture = storage.loadAll();
        Collection<MuteData> loaded = loadFuture.join();

        assertEquals(1, loaded.size());
        MuteData loadedMute = loaded.iterator().next();
        assertTrue(loadedMute.isPermanent());
        assertEquals(-1, loadedMute.getExpirationTime());
    }

    @Test
    public void testShutdownDuringSave() throws Exception {
        // Test that shutdown properly waits for pending saves
        int numSaves = 20;
        ExecutorService executor = Executors.newFixedThreadPool(10);
        CountDownLatch latch = new CountDownLatch(numSaves);
        AtomicInteger completed = new AtomicInteger(0);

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
                    storage.save(mute).join();
                    completed.incrementAndGet();
                } finally {
                    latch.countDown();
                }
            });
        }

        // Immediately try to close while saves are in progress
        CompletableFuture<Void> closeFuture = storage.close();

        latch.await();
        executor.shutdown();

        // Wait for close to complete
        closeFuture.join();

        assertTrue(storage.isClosed());
        assertEquals(numSaves, completed.get());

        // Verify all data persisted
        CompletableFuture<Collection<MuteData>> loadFuture = storage.loadAll();
        Collection<MuteData> loaded = loadFuture.join();
        assertEquals(numSaves, loaded.size());
    }

    @Test
    public void testRejectsWriteDuringShutdown() throws Exception {
        // Start shutdown
        CompletableFuture<Void> closeFuture = storage.close();

        // Try to save during shutdown - should fail
        MuteData mute = new MuteData(
            UUID.randomUUID(), "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );

        CompletableFuture<Void> saveFuture = storage.save(mute);

        // Should fail with IllegalStateException
        assertThrows(Exception.class, () -> saveFuture.join());

        // Wait for shutdown to complete
        closeFuture.join();
    }

    @Test
    public void testRejectsWriteAfterClose() throws Exception {
        // Save one mute first
        MuteData mute = new MuteData(
            UUID.randomUUID(), "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );
        storage.save(mute).join();

        // Close storage
        storage.close().join();
        assertTrue(storage.isClosed());

        // Try to save after close - should fail
        MuteData mute2 = new MuteData(
            UUID.randomUUID(), "TestPlayer2",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );

        CompletableFuture<Void> saveFuture = storage.save(mute2);
        assertThrows(Exception.class, () -> saveFuture.join());
    }

    @Test
    public void testStateTransitions() throws Exception {
        // Verify state transitions: OPEN -> SHUTTING_DOWN -> CLOSED
        assertTrue(storage.isOpen());
        assertFalse(storage.isShuttingDown());
        assertFalse(storage.isClosed());

        CompletableFuture<Void> closeFuture = storage.close();

        assertTrue(storage.isShuttingDown());
        assertFalse(storage.isOpen());

        closeFuture.join();

        assertTrue(storage.isClosed());
        assertFalse(storage.isShuttingDown());
        assertFalse(storage.isOpen());
    }

    @Test
    public void testReadOperationsAllowedDuringShutdown() throws Exception {
        // Save some data first
        MuteData mute = new MuteData(
            UUID.randomUUID(), "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );
        storage.save(mute).join();

        // Start shutdown
        CompletableFuture<Void> closeFuture = storage.close();

        // Read operations should still work during shutdown
        assertTrue(storage.hasMute(mute.getPlayerId()).join());
        assertTrue(storage.getMute(mute.getPlayerId()).join().isPresent());
        assertEquals(1, storage.loadAll().join().size());

        closeFuture.join();
    }
}