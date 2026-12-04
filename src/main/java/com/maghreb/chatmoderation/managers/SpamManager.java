package com.maghreb.chatmoderation.managers;

import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.utils.ConfigManager;
import com.maghreb.chatmoderation.utils.MessageManager;

import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;

public class SpamManager {

    private final ChatModeration plugin;
    private final ConfigManager config;
    private final MessageManager messages;

    // Track messages per player for spam detection
    private final Map<UUID, PlayerChatData> playerData = new ConcurrentHashMap<>();

    // Bypass permission string (cached)
    private final String bypassPermission = "chatmoderation.bypass";

    public SpamManager(ChatModeration plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfigManager();
        this.messages = plugin.getMessageManager();

        // Cleanup task for old message history - run on main thread
        startCleanupTask();
    }

    public void reload() {
        // Config values are read dynamically
    }

    /**
     * Check if player has bypass permission (called from main thread)
     */
    public boolean hasBypassPermission(Player player) {
        return player.hasPermission(bypassPermission);
    }

    /**
     * Check if player is spamming - thread-safe, no Bukkit API calls
     * Bypass permission is checked BEFORE calling this from ChatListener
     * @return true if spam detected, false otherwise
     */
    public boolean checkSpam(UUID uuid, String message) {
        if (!config.isSpamDetectionEnabled()) return false;

        PlayerChatData data = getOrCreatePlayerData(uuid);
        return data.checkSpam(message, config.getSpamTimeWindow(), config.getSpamMaxMessages());
    }

    /**
     * Check for repeated messages - thread-safe, no Bukkit API calls
     * Bypass permission is checked BEFORE calling this from ChatListener
     * @return true if repeated message detected, false otherwise
     */
    public boolean checkRepeatedMessage(UUID uuid, String message) {
        if (!config.isRepeatedMessageEnabled()) return false;

        PlayerChatData data = getOrCreatePlayerData(uuid);
        return data.checkRepeatedMessage(message, config.getMaxRepeats());
    }

    /**
     * Check chat cooldown - thread-safe, no Bukkit API calls
     * Bypass permission is checked BEFORE calling this from ChatListener
     * @return remaining cooldown in seconds, 0 if no cooldown
     */
    public int checkCooldown(UUID uuid) {
        if (!config.isCooldownEnabled()) return 0;

        PlayerChatData data = getOrCreatePlayerData(uuid);
        return data.checkCooldown(config.getCooldownSeconds());
    }

    /**
     * Check for blocked words in message - no Bukkit API calls
     * Bypass permission is checked BEFORE calling this from ChatListener
     * @return filtered message if words found and action is REPLACE, or special result types
     */
    public String checkBlockedWords(String message) {
        if (!config.isBlockedWordsEnabled()) return null;

        List<String> blockedWords = config.getBlockedWords();
        if (blockedWords.isEmpty()) return null;

        String lowerMessage = message.toLowerCase();
        char replacement = config.getReplacementCharacter();
        boolean found = false;
        String filtered = message;

        for (String word : blockedWords) {
            if (lowerMessage.contains(word.toLowerCase())) {
                found = true;
                String regex = "(?i)" + java.util.regex.Pattern.quote(word);
                filtered = filtered.replaceAll(regex, String.valueOf(replacement).repeat(word.length()));
            }
        }

        if (found) {
            String action = config.getBlockedWordsAction();
            if (action.equals("REPLACE")) {
                return filtered;
            } else if (action.equals("BLOCK")) {
                return "BLOCKED";
            } else if (action.equals("MUTE")) {
                return "MUTE";
            }
        }

        return null;
    }

    public void recordMessage(UUID uuid) {
        PlayerChatData data = getOrCreatePlayerData(uuid);
        data.recordMessage();
    }

    public void clearPlayerData(UUID uuid) {
        playerData.remove(uuid);
    }

    /**
     * Handle spam detection - MUST be called from main thread
     */
    public void handleSpamDetectionOnMainThread(Player player) {
        String action = config.getSpamAction();

        switch (action) {
            case "WARN" -> player.sendMessage(messages.getSpamDetected());
            case "MUTE" -> {
                String duration = config.getSpamMuteDuration();
                try {
                    long durationMs = MuteManager.parseDuration(duration);
                    plugin.getMuteManager().mutePlayer(
                        player.getUniqueId(), player.getName(),
                        plugin.getMuteManager().getConsoleStaffId(), plugin.getMuteManager().getConsoleStaffName(),
                        "Spam detection", durationMs, durationMs == -1
                    );
                    player.sendMessage(messages.getSpamMuted(duration));
                } catch (IllegalArgumentException e) {
                    player.sendMessage(messages.getSpamDetected());
                }
            }
            case "KICK" -> player.kickPlayer(messages.getSpamDetected());
        }

        // Notify staff
        notifyStaffOnMainThread(messages.getSpamStaffNotify(player.getName()));
    }

    /**
     * Handle repeated message - MUST be called from main thread
     */
    public void handleRepeatedMessageOnMainThread(Player player) {
        player.sendMessage(messages.getRepeatedMessage());
        notifyStaffOnMainThread(messages.getRepeatedStaffNotify(player.getName()));
    }

    /**
     * Notify staff about blocked words - MUST be called from main thread
     */
    public void notifyBlockedWordsOnMainThread(String playerName, String message) {
        notifyStaffOnMainThread(messages.getBlockedWordsStaffNotify(playerName, message));
    }

    private PlayerChatData getOrCreatePlayerData(UUID uuid) {
        return playerData.computeIfAbsent(uuid, k -> new PlayerChatData());
    }

    private void startCleanupTask() {
        plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            long maxAge = 60000L; // 1 minute

            playerData.entrySet().removeIf(entry -> {
                PlayerChatData data = entry.getValue();
                data.cleanup(now, maxAge);
                return data.isEmpty();
            });
        }, 20L * 30, 20L * 30); // Every 30 seconds on main thread
    }

    private void notifyStaffOnMainThread(String message) {
        String permission = config.getStaffNotificationPermission();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.hasPermission(permission)) {
                player.sendMessage(message);
            }
        }
    }

    /**
     * Thread-safe per-player chat data with proper locking for compound operations
     */
    private static class PlayerChatData {
        private final ReentrantLock lock = new ReentrantLock();
        private final List<MessageRecord> messageHistory = new CopyOnWriteArrayList<>();
        private String lastMessage = "";
        private int repeatCount = 0;
        private Long lastMessageTime = null;

        boolean checkSpam(String message, int timeWindowSeconds, int maxMessages) {
            lock.lock();
            try {
                long now = System.currentTimeMillis();
                long windowStart = now - (timeWindowSeconds * 1000L);

                // Clean old messages
                messageHistory.removeIf(record -> record.timestamp < windowStart);

                // Add current message
                messageHistory.add(new MessageRecord(message, now));

                // Check if over threshold
                return messageHistory.size() > maxMessages;
            } finally {
                lock.unlock();
            }
        }

        boolean checkRepeatedMessage(String message, int maxRepeats) {
            lock.lock();
            try {
                String normalized = normalizeMessage(message);

                if (normalized.equals(lastMessage)) {
                    repeatCount++;
                    return repeatCount >= maxRepeats;
                } else {
                    lastMessage = normalized;
                    repeatCount = 1;
                    return false;
                }
            } finally {
                lock.unlock();
            }
        }

        int checkCooldown(int cooldownSeconds) {
            lock.lock();
            try {
                long now = System.currentTimeMillis();
                long cooldownMs = cooldownSeconds * 1000L;

                if (lastMessageTime == null) {
                    lastMessageTime = now;
                    return 0;
                }

                long elapsed = now - lastMessageTime;
                if (elapsed < cooldownMs) {
                    return (int) ((cooldownMs - elapsed) / 1000) + 1;
                }

                lastMessageTime = now;
                return 0;
            } finally {
                lock.unlock();
            }
        }

        void recordMessage() {
            lock.lock();
            try {
                lastMessageTime = System.currentTimeMillis();
            } finally {
                lock.unlock();
            }
        }

        void cleanup(long now, long maxAge) {
            lock.lock();
            try {
                messageHistory.removeIf(record -> now - record.timestamp > maxAge);
                if (lastMessageTime != null && now - lastMessageTime > maxAge) {
                    lastMessageTime = null;
                    lastMessage = "";
                    repeatCount = 0;
                }
            } finally {
                lock.unlock();
            }
        }

        boolean isEmpty() {
            lock.lock();
            try {
                return messageHistory.isEmpty() && lastMessageTime == null;
            } finally {
                lock.unlock();
            }
        }

        private String normalizeMessage(String message) {
            return message.toLowerCase()
                .replaceAll("\\s+", " ")
                .trim();
        }

        private static class MessageRecord {
            final String message;
            final long timestamp;

            MessageRecord(String message, long timestamp) {
                this.message = message;
                this.timestamp = timestamp;
            }
        }
    }
}