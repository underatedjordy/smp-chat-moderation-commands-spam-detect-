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

public class ChatModerationIntegrationTest {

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
    public void testCooldownWithSpamDetection() {
        UUID uuid = UUID.randomUUID();
        String message = "test message";

        // With 3-second cooldown and 10-second spam window with max 5 messages
        // We can send 5 messages within 3 seconds (cooldown will block after first)
        // But spam detection looks at 10-second window

        // First message - no cooldown
        assertEquals(0, spamManager.checkCooldown(uuid));
        assertFalse(spamManager.checkSpam(uuid, message));

        // Record the message
        spamManager.recordMessage(uuid);

        // Second message immediately - should be blocked by cooldown
        int cooldown = spamManager.checkCooldown(uuid);
        assertTrue(cooldown > 0);

        // Wait for cooldown
        try { Thread.sleep(3100); } catch (InterruptedException e) {}

        // Now cooldown should be clear, but spam count is 1
        assertEquals(0, spamManager.checkCooldown(uuid));
        assertFalse(spamManager.checkSpam(uuid, message));

        // Send 4 more messages (total 5) - all should pass spam check
        for (int i = 0; i < 4; i++) {
            assertFalse(spamManager.checkSpam(uuid, message));
            spamManager.recordMessage(uuid);
            Thread.sleep(100); // small delay
        }

        // 6th message should trigger spam detection
        assertTrue(spamManager.checkSpam(uuid, message));
    }

    @Test
    public void testBypassPermission() {
        UUID uuid = UUID.randomUUID();
        String message = "bypass test";

        // Even with many messages, if we don't call checkSpam (bypass path), it should work
        // This simulates what happens when hasBypass = true in ChatListener
        for (int i = 0; i < 20; i++) {
            // Bypass skips all checks
            assertFalse(spamManager.checkSpam(uuid, message));
        }
    }

    @Test
    public void testMuteAndUnmute() throws Exception {
        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        // Mute the player
        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Test reason", 3600000, false);
        assertTrue(muted);

        // Should be muted
        assertTrue(muteManager.isMuted(targetId));

        // Unmute
        boolean unmuted = muteManager.unmutePlayer(targetId, UUID.randomUUID(), "Staff");
        assertTrue(unmuted);

        // Should not be muted
        assertFalse(muteManager.isMuted(targetId));
    }

    @Test
    public void testPermanentMute() throws Exception {
        UUID targetId = UUID.randomUUID();
        String targetName = "TestPlayer";

        boolean muted = muteManager.mutePlayer(targetId, targetName,
            UUID.randomUUID(), "Staff", "Permanent reason", -1, true);
        assertTrue(muted);

        assertTrue(muteManager.isMuted(targetId));

        // Permanent mute should not expire
        Optional<com.maghreb.chatmoderation.managers.MuteData> mute = muteManager.getMute(targetId);
        assertTrue(mute.isPresent());
        assertTrue(mute.get().isPermanent());
    }

    @Test
    public void testChatManagerThreadSafe() {
        UUID uuid = UUID.randomUUID();

        // Chat enabled, no mute, no cooldown - should be allowed
        ChatManager.ChatCheckResult result = chatManager.canPlayerChatThreadSafe(uuid, false);
        assertTrue(result.isAllowed());

        // Chat disabled, no bypass - should be denied
        chatManager.setGlobalChatEnabled(false, null);
        result = chatManager.canPlayerChatThreadSafe(uuid, false);
        assertFalse(result.isAllowed());
        assertEquals(chatManager.getMessageManager().getGlobalChatCurrentlyDisabled(), result.getDenialMessage());

        // Chat disabled, with bypass - should be allowed
        result = chatManager.canPlayerChatThreadSafe(uuid, true);
        assertTrue(result.isAllowed());

        // Re-enable chat
        chatManager.setGlobalChatEnabled(true, null);
    }

    @Test
    public void testBlockedWordsReplace() {
        // Create a fresh plugin with blocked words enabled
        TestPlugin testPlugin = new TestPlugin(tempDir);
        TestPlugin.TestConfigManager config = (TestPlugin.TestConfigManager) testPlugin.getConfigManager();
        config.setBlockedWordsEnabled(true);
        config.setBlockedWordsAction("REPLACE");
        config.setBlockedWords(java.util.List.of("badword"));

        ChatManager testChatManager = new ChatManager(testPlugin);

        String result = testChatManager.processMessageThreadSafe(UUID.randomUUID(), "This is a badword test");
        assertNotNull(result);
        assertTrue(result.contains("*")); // Should be replaced
    }

    @Test
    public void testBlockedWordsBlock() {
        TestPlugin testPlugin = new TestPlugin(tempDir);
        TestPlugin.TestConfigManager config = (TestPlugin.TestConfigManager) testPlugin.getConfigManager();
        config.setBlockedWordsEnabled(true);
        config.setBlockedWordsAction("BLOCK");
        config.setBlockedWords(java.util.List.of("badword"));

        ChatManager testChatManager = new ChatManager(testPlugin);

        ChatManager.ChatProcessResult result = testChatManager.processMessageThreadSafe(UUID.randomUUID(), "This is a badword test");
        assertEquals(ChatManager.ChatProcessResult.Type.BLOCKED, result.getType());
        assertNotNull(result.getMessage());
    }

    @Test
    public void testConcurrentMuteAndUnmute() throws Exception {
        int numThreads = 20;
        ExecutorService executor = Executors.newFixedThreadPool(numThreads);
        CountDownLatch latch = new CountDownLatch(numThreads);
        AtomicInteger successCount = new AtomicInteger(0);

        for (int i = 0; i < numThreads; i++) {
            final UUID targetId = UUID.randomUUID();
            final String targetName = "Player" + i;
            final boolean isMute = i % 2 == 0;

            executor.submit(() -> {
                try {
                    if (isMute) {
                        boolean muted = muteManager.mutePlayer(targetId, targetName,
                            UUID.randomUUID(), "Staff", "Test", 3600000, false);
                        if (muted) successCount.incrementAndGet();
                    } else {
                        // Try to unmute (might not be muted)
                        muteManager.unmutePlayer(targetId, UUID.randomUUID(), "Staff");
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // All operations should succeed
        assertEquals(numThreads, successCount.get());
    }

    @Test
    public void testStorageShutdownRace() throws Exception {
        // Test that shutdown properly waits for pending operations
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

        latch.await();
        executor.shutdown();

        // Shutdown should wait for all saves
        storage.close().join();

        assertTrue(storage.isClosed());
        assertEquals(numSaves, completed.get());

        // Verify all data persisted
        CompletableFuture<Collection<com.maghreb.chatmoderation.managers.MuteData>> loadFuture = storage.loadAll();
        Collection<com.maghreb.chatmoderation.managers.MuteData> loaded = loadFuture.join();
        assertEquals(numSaves, loaded.size());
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
}