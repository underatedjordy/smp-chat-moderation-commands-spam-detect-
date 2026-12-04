package com.maghreb.chatmoderation.managers;

import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.utils.ConfigManager;
import com.maghreb.chatmoderation.utils.MessageManager;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.logging.Level;

public class ChatManager {

    private final ChatModeration plugin;
    private final ConfigManager config;
    private final MessageManager messages;

    private boolean globalChatEnabled;

    public ChatManager(ChatModeration plugin) {
        this.plugin = plugin;
        this.config = plugin.getConfigManager();
        this.messages = plugin.getMessageManager();
        this.globalChatEnabled = config.isGlobalChatEnabled();
    }

    public void reload() {
        this.globalChatEnabled = config.isGlobalChatEnabled();
    }

    public boolean isGlobalChatEnabled() {
        return globalChatEnabled;
    }

    public void setGlobalChatEnabled(boolean enabled, Player staff) {
        this.globalChatEnabled = enabled;

        String staffName = staff != null ? staff.getName() : "Console";

        if (enabled) {
            broadcast(messages.getGlobalChatEnabled(staffName));
        } else {
            broadcast(messages.getGlobalChatDisabled(staffName));
        }

        // Save to config
        config.getConfig().set("global-chat.enabled", enabled);
        config.save();
    }

    public void toggleGlobalChat(Player staff) {
        setGlobalChatEnabled(!globalChatEnabled, staff);
    }

    public String getGlobalChatStatus() {
        return globalChatEnabled ? messages.getGlobalChatCurrentlyEnabled() : messages.getGlobalChatCurrentlyDisabled();
    }

    public void clearChat(Player staff) {
        String staffName = staff != null ? staff.getName() : "Console";
        String message = messages.getChatClearNotifyAll(staffName);
        int lines = config.getChatClearLines();

        // Send empty lines to clear chat visually
        for (int i = 0; i < lines; i++) {
            broadcast("");
        }

        // Send clear message
        broadcast(message);

        // Log
        plugin.getLogger().info("Chat cleared by " + staffName);
    }

    /**
     * Thread-safe check for whether a player can chat (no Bukkit API calls)
     * Checks: global chat enabled (with bypass), player not muted, cooldown not active (with bypass)
     * Mutes are NEVER bypassed - they are absolute
     */
    public ChatCheckResult canPlayerChatThreadSafe(UUID uuid, boolean hasBypass) {
        // Check global chat
        if (!globalChatEnabled && !hasBypass) {
            return ChatCheckResult.denied(messages.getGlobalChatCurrentlyDisabled());
        }

        // Check mute - this is thread-safe (only reads from ConcurrentHashMap)
        // MUTES ARE NEVER BYPASSED
        if (plugin.getMuteManager().isMuted(uuid)) {
            return ChatCheckResult.muted();
        }

        // Check cooldown - this is thread-safe (SpamManager.checkCooldown uses locks)
        // Cooldown IS bypassed if player has bypass permission
        if (!hasBypass) {
            int cooldown = plugin.getSpamManager().checkCooldown(uuid);
            if (cooldown > 0) {
                return ChatCheckResult.cooldown(cooldown);
            }
        }

        return ChatCheckResult.allowed();
    }

    /**
     * Full check with bypass permission - MUST be called from main thread
     */
    public boolean canPlayerChat(Player player) {
        // Check global chat
        if (!globalChatEnabled && !player.hasPermission(config.getGlobalChatBypassPermission())) {
            player.sendMessage(messages.getGlobalChatCurrentlyDisabled());
            return false;
        }

        // Check mute - NEVER bypassed
        if (plugin.getMuteManager().isMuted(player)) {
            return false;
        }

        // Check cooldown - bypassed if player has permission
        if (!player.hasPermission(config.getCooldownBypassPermission())) {
            int cooldown = plugin.getSpamManager().checkCooldown(player);
            if (cooldown > 0) {
                player.sendMessage(messages.getCooldownMessage(cooldown));
                return false;
            }
        }

        return true;
    }

    /**
     * Thread-safe message processing (no Bukkit API calls)
     * Returns a ChatProcessResult with the outcome
     */
    public ChatProcessResult processMessageThreadSafe(UUID uuid, String message) {
        // Check blocked words
        String filtered = plugin.getSpamManager().checkBlockedWords(message);
        if (filtered != null) {
            String action = config.getBlockedWordsAction();
            if (action.equals("REPLACE")) {
                return ChatProcessResult.replaced(filtered);
            } else if (action.equals("BLOCK")) {
                return ChatProcessResult.blocked(messages.getBlockedWordsMessage());
            } else if (action.equals("MUTE")) {
                return ChatProcessResult.muteRequired(config.getBlockedWordsMuteDuration(), "Blocked word usage");
            }
        }

        return ChatProcessResult.allowed(message);
    }

    /**
     * Full message processing with Bukkit API - MUST be called from main thread
     */
    public String processMessage(Player player, String message) {
        // Check blocked words
        String filtered = plugin.getSpamManager().checkBlockedWords(player, message);
        if (filtered != null) {
            String action = config.getBlockedWordsAction();
            if (action.equals("REPLACE")) {
                plugin.getSpamManager().notifyStaff(messages.getBlockedWordsStaffNotify(player.getName(), message));
                player.sendMessage(messages.getBlockedWordsReplaced());
                return filtered;
            } else if (action.equals("BLOCK")) {
                player.sendMessage(messages.getBlockedWordsMessage());
                return null;
            } else if (action.equals("MUTE")) {
                String duration = config.getBlockedWordsMuteDuration();
                try {
                    long durationMs = MuteManager.parseDuration(duration);
                    plugin.getMuteManager().mutePlayer(
                        player.getUniqueId(), player.getName(),
                        plugin.getMuteManager().getConsoleStaffId(), plugin.getMuteManager().getConsoleStaffName(),
                        "Blocked word usage", durationMs, durationMs == -1
                    );
                    player.sendMessage(messages.getSpamMuted(duration));
                } catch (IllegalArgumentException e) {
                    player.sendMessage(messages.getBlockedWordsMessage());
                }
                return null;
            }
        }

        return message;
    }

    private void broadcast(String message) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(message);
        }
    }

    /**
     * Result of a thread-safe chat permission check
     */
    public static class ChatCheckResult {
        private final boolean allowed;
        private final String denialMessage;
        private final boolean isMuted;
        private final int cooldownSeconds;

        private ChatCheckResult(boolean allowed, String denialMessage, boolean isMuted, int cooldownSeconds) {
            this.allowed = allowed;
            this.denialMessage = denialMessage;
            this.isMuted = isMuted;
            this.cooldownSeconds = cooldownSeconds;
        }

        public static ChatCheckResult allowed() {
            return new ChatCheckResult(true, null, false, 0);
        }

        public static ChatCheckResult denied(String message) {
            return new ChatCheckResult(false, message, false, 0);
        }

        public static ChatCheckResult muted() {
            return new ChatCheckResult(false, null, true, 0);
        }

        public static ChatCheckResult cooldown(int seconds) {
            return new ChatCheckResult(false, null, false, seconds);
        }

        public boolean isAllowed() { return allowed; }
        public String getDenialMessage() { return denialMessage; }
        public boolean isMuted() { return isMuted; }
        public int getCooldownSeconds() { return cooldownSeconds; }
    }

    /**
     * Result of a thread-safe message processing
     */
    public static class ChatProcessResult {
        private final Type type;
        private final String message;
        private final String muteDuration;
        private final String muteReason;

        private ChatProcessResult(Type type, String message, String muteDuration, String muteReason) {
            this.type = type;
            this.message = message;
            this.muteDuration = muteDuration;
            this.muteReason = muteReason;
        }

        public static ChatProcessResult allowed(String message) {
            return new ChatProcessResult(Type.ALLOWED, message, null, null);
        }

        public static ChatProcessResult replaced(String message) {
            return new ChatProcessResult(Type.REPLACED, message, null, null);
        }

        public static ChatProcessResult blocked(String message) {
            return new ChatProcessResult(Type.BLOCKED, message, null, null);
        }

        public static ChatProcessResult muteRequired(String duration, String reason) {
            return new ChatProcessResult(Type.MUTE_REQUIRED, null, duration, reason);
        }

        public Type getType() { return type; }
        public String getMessage() { return message; }
        public String getMuteDuration() { return muteDuration; }
        public String getMuteReason() { return muteReason; }

        public enum Type {
            ALLOWED, REPLACED, BLOCKED, MUTE_REQUIRED
        }
    }
}