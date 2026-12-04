package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.managers.SpamManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public class SpamDetectionTest {

    private SpamManager spamManager;
    private TestPlugin plugin;
    private TestPlugin.TestConfigManager configManager;

    @BeforeEach
    public void setup() {
        plugin = new TestPlugin(java.nio.file.Paths.get("."));
        configManager = (TestPlugin.TestConfigManager) plugin.getConfigManager();
        configManager.setSpamDetectionEnabled(true);
        configManager.setSpamTimeWindow(10);
        configManager.setSpamMaxMessages(5);
        configManager.setRepeatedMessageEnabled(true);
        configManager.setMaxRepeats(3);
        configManager.setCooldownEnabled(true);
        configManager.setCooldownSeconds(3);
        configManager.setBlockedWordsEnabled(false);

        spamManager = new SpamManager(plugin);
    }

    @Test
    public void testSpamThreshold() {
        UUID uuid = UUID.randomUUID();
        String message = "test message";

        // Send 5 messages (max allowed) - should NOT trigger spam
        for (int i = 0; i < 5; i++) {
            assertFalse(spamManager.checkSpam(uuid, message), "Message " + (i+1) + " should not trigger spam");
        }

        // 6th message should trigger spam
        assertTrue(spamManager.checkSpam(uuid, message), "6th message should trigger spam");
    }

    @Test
    public void testSpamTimeWindow() throws InterruptedException {
        UUID uuid = UUID.randomUUID();
        String message = "test message";

        // Send 5 messages
        for (int i = 0; i < 5; i++) {
            assertFalse(spamManager.checkSpam(uuid, message));
        }

        // Wait for time window to pass (11 seconds)
        Thread.sleep(11000);

        // Should be allowed again
        assertFalse(spamManager.checkSpam(uuid, message), "After time window, should not trigger spam");
    }

    @Test
    public void testRepeatedMessageThreshold() {
        UUID uuid = UUID.randomUUID();
        String message = "same message";

        // Send 3 times (max allowed) - should NOT trigger
        for (int i = 0; i < 3; i++) {
            assertFalse(spamManager.checkRepeatedMessage(uuid, message), "Message " + (i+1) + " should not trigger repeat");
        }

        // 4th time should trigger
        assertTrue(spamManager.checkRepeatedMessage(uuid, message), "4th identical message should trigger repeat");
    }

    @Test
    public void testRepeatedMessageDifferentMessages() {
        UUID uuid = UUID.randomUUID();

        assertFalse(spamManager.checkRepeatedMessage(uuid, "message 1"));
        assertFalse(spamManager.checkRepeatedMessage(uuid, "message 2"));
        assertFalse(spamManager.checkRepeatedMessage(uuid, "message 3"));
        // All different, none should trigger repeat
    }

    @Test
    public void testCooldown() {
        UUID uuid = UUID.randomUUID();

        // First message - no cooldown
        assertEquals(0, spamManager.checkCooldown(uuid));

        // Immediate second message - should have cooldown
        int cooldown = spamManager.checkCooldown(uuid);
        assertTrue(cooldown > 0, "Should have cooldown: " + cooldown);

        // Wait for cooldown to pass
        try {
            Thread.sleep(3100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // Should be no cooldown now
        assertEquals(0, spamManager.checkCooldown(uuid));
    }

    @Test
    public void testConcurrentSpamDetection() throws InterruptedException {
        UUID uuid = UUID.randomUUID();
        String message = "concurrent test";
        int numThreads = 10;
        ExecutorService executor = Executors.newFixedThreadPool(numThreads);
        CountDownLatch latch = new CountDownLatch(numThreads);
        AtomicInteger spamCount = new AtomicInteger(0);

        for (int i = 0; i < numThreads; i++) {
            executor.submit(() -> {
                try {
                    if (spamManager.checkSpam(uuid, message)) {
                        spamCount.incrementAndGet();
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        executor.shutdown();

        // With 10 concurrent messages and max 5, some should be spam
        // The exact count depends on timing, but at least some should be detected
        assertTrue(spamCount.get() > 0, "At least some concurrent messages should trigger spam");
    }

    @Test
    public void testBypassPermission() {
        // SpamManager doesn't check bypass - it's done by caller
        // This test verifies the methods work without bypass checks
        UUID uuid = UUID.randomUUID();

        for (int i = 0; i < 10; i++) {
            assertFalse(spamManager.checkSpam(uuid, "bypass test"));
        }
    }
}