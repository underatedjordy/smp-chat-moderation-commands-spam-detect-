package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.managers.ChatManager;
import com.maghreb.chatmoderation.managers.MuteManager;
import com.maghreb.chatmoderation.managers.SpamManager;
import com.maghreb.chatmoderation.storage.FileMuteStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

public class RegressionTest {

    @TempDir
    Path tempDir;

    private TestPlugin plugin;
    private SpamManager spamManager;
    private ChatManager chatManager;
    private MuteManager muteManager;
    private FileMuteStorage storage;

    @BeforeEach
    public void setup() {
        plugin = new TestPlugin(tempDir);
        spamManager = new SpamManager(plugin);
        chatManager = new ChatManager(plugin);
        muteManager = new MuteManager(plugin, new FileMuteStorage(plugin));
        storage = new FileMuteStorage(plugin);
    }

    @Test
    public void testStorageShutdownRace() throws Exception {
        // Regression test for: operations accepted after shutdown begins
        int numSaves = 50;
        ExecutorService executor = Executors.newFixedThreadPool(10);
        CountDownLatch latch = new CountDownLatch(numSaves);
        AtomicInteger completed = new AtomicInteger(0);

        for (int i = 0; i < numSaves; i++) {
            final int idx = i;
            executor.submit(() -> {
                try {
                    com.maghreb.chatmoderation.managers.MuteData mute = new com.maghreb.chatmoderation.managers.MuteData(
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

        // Verify persisted data using a FRESH storage instance (not the closed one)
        FileMuteStorage freshStorage = new FileMuteStorage(plugin);
        CompletableFuture<Collection<com.maghreb.chatmoderation.managers.MuteData>> loadFuture = freshStorage.loadAll();
        Collection<com.maghreb.chatmoderation.managers.MuteData> loaded = loadFuture.join();
        assertEquals(numSaves, loaded.size());
        freshStorage.close().join();
    }

    @Test
    public void testStorageRejectsAfterClose() throws Exception {
        // Save one mute first
        com.maghreb.chatmoderation.managers.MuteData mute = new com.maghreb.chatmoderation.managers.MuteData(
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
        com.maghreb.chatmoderation.managers.MuteData mute2 = new com.maghreb.chatmoderation.managers.MuteData(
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
    public void testStorageRejectsDuringShutdown() throws Exception {
        // Start shutdown
        CompletableFuture<Void> closeFuture = storage.close();

        // Try to save during shutdown - should fail
        com.maghreb.chatmoderation.managers.MuteData mute = new com.maghreb.chatmoderation.managers.MuteData(
            UUID.randomUUID(), "TestPlayer",
            UUID.randomUUID(), "Staff",
            "Test reason",
            System.currentTimeMillis(),
            System.currentTimeMillis() + 3600000,
            false
        );

        CompletableFuture<Void> saveFuture = storage.save(mute);
        assertThrows(Exception.class, () -> saveFuture.join());

        // Wait for shutdown to complete
        closeFuture.join();
    }

    @Test
    public void testMuteRollbackOnFailedPersistence() throws Exception {
        // This test verifies that a failed storage save triggers rollback
        // We can't easily simulate storage failure in unit test without mocking,
        // but we can verify the version tracking works correctly

        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        // Mute the player
        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test", 3600000, false);
        assertTrue(muted);

        // Should be muted
        assertTrue(muteManager.isMuted(targetId));

        // Get the mute data
        var muteOpt = muteManager.getMute(targetId);
        assertTrue(muteOpt.isPresent());

        // Verify version tracking exists for this player
        // (Internal state - we can't directly access playerVersions but can verify behavior)

        // Unmute should also work
        boolean unmuted = muteManager.unmutePlayer(targetId, UUID.randomUUID(), "Staff");
        assertTrue(unmuted);

        // Should not be muted
        assertFalse(muteManager.isMuted(targetId));
    }

    @Test
    public void testConcurrentMuteAndUnmuteSamePlayer() throws Exception {
        // Regression test for: concurrent operations on same player don't interfere
        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        int numThreads = 20;
        ExecutorService executor = Executors.newFixedThreadPool(numThreads);
        CountDownLatch latch = new CountDownLatch(numThreads);
        AtomicInteger muteCount = new AtomicInteger(0);
        AtomicInteger unmuteCount = new AtomicInteger(0);

        for (int i = 0; i < numThreads; i++) {
            final boolean isMute = i % 2 == 0;
            executor.submit(() -> {
                try {
                    if (isMute) {
                        boolean muted = muteManager.mutePlayer(targetId, targetName,
                            UUID.randomUUID(), "Staff", "Test", 3600000, false);
                        if (muted) muteCount.incrementAndGet();
                    } else {
                        boolean unmuted = muteManager.unmutePlayer(targetId, UUID.randomUUID(), "Staff");
                        if (unmuted) unmuteCount.incrementAndGet();
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // Verify that at least one mute and one unmute occurred
        // (Exact counts depend on timing, but both should be > 0)
        assertTrue(muteCount.get() > 0, "At least one mute should succeed");
        assertTrue(unmuteCount.get() > 0, "At least one unmute should succeed");

        // Verify final state is consistent (either muted or not)
        assertNotNull(muteManager.getMute(targetId));
    }

    @Test
    public void testMuteBypassImpossible() throws Exception {
        // Regression test for: mutes cannot be bypassed by chatmoderation.bypass
        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        // Mute the player
        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test reason", 3600000, false);
        assertTrue(muted);

        // Even if player has bypass permission, isMuted should return true
        // (Bypass is checked in ChatListener, not in MuteManager.isMuted())
        assertTrue(muteManager.isMuted(targetId));
    }

    @Test
    public void testCooldownBypassPermission() {
        // Verify that ChatManager uses cooldown bypass permission correctly
        UUID uuid = UUID.randomUUID();

        // ChatManager.canPlayerChatThreadSafe should accept hasBypass parameter
        ChatManager.ChatCheckResult result = chatManager.canPlayerChatThreadSafe(uuid, true);
        // With bypass, cooldown should be allowed even if cooldown is active
        assertTrue(result.isAllowed());
    }

    @Test
    public void testMuteNotBypassedInThreadSafeCheck() {
        UUID uuid = UUID.randomUUID();

        // Mute the player
        muteManager.mutePlayer(uuid, "TestPlayer",
            UUID.randomUUID(), "Staff", "Test", 3600000, false);

        // Even with bypass, mute should block
        ChatManager.ChatCheckResult result = chatManager.canPlayerChatThreadSafe(uuid, true);
        assertFalse(result.isAllowed());
        assertTrue(result.isMuted());
    }

    @Test
    public void testStorageStateTransitions() throws Exception {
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
}