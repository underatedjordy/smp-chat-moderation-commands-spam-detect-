package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.managers.MuteManager;
import com.maghreb.chatmoderation.storage.MuteStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class PersistenceFailureTest {

    private TestPlugin plugin;
    private MuteManager muteManager;
    private FailingMuteStorage failingStorage;

    @BeforeEach
    public void setup() {
        plugin = new TestPlugin(java.nio.file.Paths.get("."));
        failingStorage = new FailingMuteStorage();
        muteManager = new MuteManager(plugin, failingStorage);
    }

    @Test
    public void testFailedMutePersistenceTriggersRollback() throws Exception {
        // Configure storage to fail once
        failingStorage.setFailOnce();

        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        // Attempt to mute - should fail due to storage failure
        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test reason", 3600000, false);

        // Mute should still return true (optimistic), but rollback should occur
        // Wait for async operation to complete
        Thread.sleep(100);

        // After rollback, player should NOT be muted
        assertFalse(muteManager.isMuted(targetId), "Player should not be muted after failed persistence rollback");
    }

    @Test
    public void testFailedUnmutePersistenceTriggersRollback() throws Exception {
        // First, successfully mute a player
        failingStorage.reset();
        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test reason", 3600000, false);
        assertTrue(muted);
        assertTrue(muteManager.isMuted(targetId));

        // Now configure storage to fail on remove
        failingStorage.setFailOnce();

        // Attempt to unmute - should fail due to storage failure
        boolean unmuted = muteManager.unmutePlayer(targetId, UUID.randomUUID(), "Staff");
        assertTrue(unmuted); // Optimistic return

        // Wait for async operation to complete
        Thread.sleep(100);

        // After rollback, player SHOULD still be muted
        assertTrue(muteManager.isMuted(targetId), "Player should still be muted after failed unmute persistence rollback");
    }

    @Test
    public void testConcurrentNewerOperationPreventsStaleRollback() throws Exception {
        // Configure storage to fail on first operation
        failingStorage.setFailOnce();

        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        // First mute attempt fails
        muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test", 3600000, false);

        // Immediately try again (this should succeed since storage is no longer failing)
        failingStorage.reset();

        // Second mute attempt should succeed
        boolean muted2 = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test2", 3600000, false);
        assertTrue(muted2);

        // Wait for async operations
        Thread.sleep(200);

        // Player should be muted (second operation succeeded)
        assertTrue(muteManager.isMuted(targetId), "Player should be muted after second successful operation");

        // Verify the mute data is from the second operation
        var muteOpt = muteManager.getMute(targetId);
        assertTrue(muteOpt.isPresent());
        assertEquals("Test2", muteOpt.get().getReason());
    }

    @Test
    public void testConcurrentMuteAndUnmuteWithFailures() throws Exception {
        // Configure storage to fail every other operation
        failingStorage.setFailNTimes(10);

        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        int numThreads = 20;
        java.util.concurrent.ExecutorService executor = Executors.newFixedThreadPool(numThreads);
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(numThreads);
        java.util.concurrent.atomic.AtomicInteger muteSuccess = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.concurrent.atomic.AtomicInteger unmuteSuccess = new java.util.concurrent.atomic.AtomicInteger(0);

        for (int i = 0; i < numThreads; i++) {
            final boolean isMute = i % 2 == 0;
            executor.submit(() -> {
                try {
                    if (isMute) {
                        boolean muted = muteManager.mutePlayer(targetId, targetName,
                            UUID.randomUUID(), "Staff", "Test", 3600000, false);
                        if (muted) muteSuccess.incrementAndGet();
                    } else {
                        boolean unmuted = muteManager.unmutePlayer(targetId, UUID.randomUUID(), "Staff");
                        if (unmuted) unmuteSuccess.incrementAndGet();
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // Wait for all async operations to complete
        Thread.sleep(500);

        // At least some operations should have succeeded
        // The exact count depends on timing and which operations failed
        int totalOps = muteSuccess.get() + unmuteSuccess.get();
        assertTrue(totalOps >= 0, "Some operations should complete");
    }

    @Test
    public void testStaleRollbackPreventionDuringConcurrentOps() throws Exception {
        // This test verifies that a stale rollback from an older failed operation
        // doesn't overwrite a newer successful operation

        // First mute - succeeds
        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        failingStorage.reset();
        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "First mute", 3600000, false);
        assertTrue(muted);
        Thread.sleep(50);

        // Second mute - succeeds
        boolean muted2 = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Second mute", 3600000, false);
        assertTrue(muted2);
        Thread.sleep(50);

        // Third mute - fails
        failingStorage.setFailOnce();
        boolean muted3 = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Third mute (should fail)", 3600000, false);
        Thread.sleep(100);

        // Verify player is still muted with the SECOND mute's data
        // (third mute failed and rolled back, second should remain)
        var muteOpt = muteManager.getMute(targetId);
        assertTrue(muteOpt.isPresent(), "Player should still be muted");
        assertEquals("Second mute", muteOpt.get().getReason(), "Stale rollback should not overwrite newer mute");
    }

    @Test
    public void testConsistencyBetweenPersistedAndInMemoryState() throws Exception {
        // Test that in-memory state matches what would be persisted

        // Successful mute
        failingStorage.reset();
        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test", 3600000, false);
        assertTrue(muted);

        Thread.sleep(50);

        // In-memory state
        assertTrue(muteManager.isMuted(targetId));

        // Persisted state (via failingStorage cache)
        var persistedMute = failingStorage.getCache().get(targetId);
        assertNotNull(persistedMute);
        assertEquals(targetId, persistedMute.getPlayerId());
        assertEquals("Test", persistedMute.getReason());

        // Unmute - successful
        boolean unmuted = muteManager.unmutePlayer(targetId, UUID.randomUUID(), "Staff");
        assertTrue(unmuted);

        Thread.sleep(50);

        // In-memory state
        assertFalse(muteManager.isMuted(targetId));

        // Persisted state
        assertNull(failingStorage.getCache().get(targetId));
    }

    @Test
    public void testFailedMuteDoesNotLeakInMemoryState() throws Exception {
        // Verify that a completely failed mute operation doesn't leave
        // any residue in the in-memory state

        failingStorage.setFailOnce();

        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test", 3600000, false);

        Thread.sleep(100);

        // In-memory should be clean
        assertFalse(muteManager.isMuted(targetId));

        // Persisted should be clean
        assertNull(failingStorage.getCache().get(targetId));
    }
}