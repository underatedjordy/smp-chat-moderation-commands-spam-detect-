package com.maghreb.chatmoderation.utils;

import com.maghreb.chatmoderation.ChatModeration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

public class ConfigManager {

    private final ChatModeration plugin;
    private FileConfiguration config;
    private File configFile;

    public ConfigManager(ChatModeration plugin) {
        this.plugin = plugin;
        this.configFile = new File(plugin.getDataFolder(), "config.yml");
        reload();
    }

    /**
     * Protected test constructor - allows test implementations to override without
     * needing a ChatModeration instance. Subclasses must call reload() or initialize
     * config manually.
     */
    protected ConfigManager() {
        this.plugin = null;
        this.configFile = null;
    }

    public void reload() {
        if (plugin == null) {
            // Test implementation - subclasses must override
            return;
        }
        config = YamlConfiguration.loadConfiguration(configFile);

        // Load defaults from jar
        InputStream defaultStream = plugin.getResource("config.yml");
        if (defaultStream != null) {
            YamlConfiguration defaultConfig = YamlConfiguration.loadConfiguration(
                new InputStreamReader(defaultStream, StandardCharsets.UTF_8)
            );
            config.setDefaults(defaultConfig);
        }
    }

    public FileConfiguration getConfig() {
        return config;
    }

    public void save() {
        if (plugin == null) return;
        try {
            config.save(configFile);
        } catch (IOException e) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Could not save config.yml", e);
        }
    }

    // Chat Cooldown
    public boolean isCooldownEnabled() {
        return config.getBoolean("chat-cooldown.enabled", true);
    }

    public int getCooldownSeconds() {
        return config.getInt("chat-cooldown.cooldown-seconds", 3);
    }

    public String getCooldownBypassPermission() {
        return config.getString("chat-cooldown.bypass-permission", "chatmoderation.bypass");
    }

    // Spam Detection
    public boolean isSpamDetectionEnabled() {
        return config.getBoolean("spam-detection.enabled", true);
    }

    public int getSpamMaxMessages() {
        return config.getInt("spam-detection.max-messages", 5);
    }

    public int getSpamTimeWindow() {
        return config.getInt("spam-detection.time-window-seconds", 10);
    }

    public String getSpamAction() {
        return config.getString("spam-detection.action", "MUTE").toUpperCase();
    }

    public String getSpamMuteDuration() {
        return config.getString("spam-detection.mute-duration", "5m");
    }

    public String getSpamBypassPermission() {
        return config.getString("spam-detection.bypass-permission", "chatmoderation.bypass");
    }

    // Repeated Message
    public boolean isRepeatedMessageEnabled() {
        return config.getBoolean("repeated-message.enabled", true);
    }

    public int getMaxRepeats() {
        return config.getInt("repeated-message.max-repeats", 3);
    }

    public String getRepeatedBypassPermission() {
        return config.getString("repeated-message.bypass-permission", "chatmoderation.bypass");
    }

    // Blocked Words
    public boolean isBlockedWordsEnabled() {
        return config.getBoolean("blocked-words.enabled", true);
    }

    public List<String> getBlockedWords() {
        return config.getStringList("blocked-words.words");
    }

    public char getReplacementCharacter() {
        String replacement = config.getString("blocked-words.replacement-character", "*");
        return replacement.isEmpty() ? '*' : replacement.charAt(0);
    }

    public String getBlockedWordsAction() {
        return config.getString("blocked-words.action", "REPLACE").toUpperCase();
    }

    public String getBlockedWordsMuteDuration() {
        return config.getString("blocked-words.mute-duration", "10m");
    }

    public String getBlockedWordsBypassPermission() {
        return config.getString("blocked-words.bypass-permission", "chatmoderation.bypass");
    }

    // Mute System
    public String getDefaultMuteReason() {
        return config.getString("mute-system.default-reason", "No reason provided");
    }

    public String getTimeFormat() {
        return config.getString("mute-system.time-format", "dd/MM/yyyy HH:mm");
    }

    public boolean isNotifyStaffOnMute() {
        return config.getBoolean("mute-system.notify-staff-on-mute", true);
    }

    public boolean isNotifyStaffOnUnmute() {
        return config.getBoolean("mute-system.notify-staff-on-unmute", true);
    }

    public String getStaffNotificationPermission() {
        return config.getString("mute-system.staff-notification-permission", "chatmoderation.admin");
    }

    // Global Chat
    public boolean isGlobalChatEnabled() {
        return config.getBoolean("global-chat.enabled", true);
    }

    public String getGlobalChatDisabledMessage() {
        return config.getString("global-chat.disabled-message", "&cGlobal chat is currently disabled.");
    }

    public String getGlobalChatEnabledMessage() {
        return config.getString("global-chat.enabled-message", "&aGlobal chat has been enabled.");
    }

    public String getGlobalChatBypassPermission() {
        return config.getString("global-chat.bypass-permission", "chatmoderation.bypass");
    }

    // Chat Clear
    public int getChatClearLines() {
        return config.getInt("chat-clear.lines", 100);
    }

    public String getChatClearMessage() {
        return config.getString("chat-clear.clear-message", "&eChat has been cleared by &6%staff%&e.");
    }

    public String getSeeClearMessagePermission() {
        return config.getString("chat-clear.see-clear-message-permission", "chatmoderation.clear");
    }

    // Storage
    public String getStorageType() {
        return config.getString("storage.type", "FILE").toUpperCase();
    }

    public String getStorageFileName() {
        return config.getString("storage.file.filename", "mutes.json");
    }

    // Update Checker
    public boolean isUpdateCheckerEnabled() {
        return config.getBoolean("update-checker.enabled", true);
    }

    public boolean isUpdateNotifyOnJoin() {
        return config.getBoolean("update-checker.notify-on-join", true);
    }

    public Set<String> getKeys(boolean deep) {
        return config.getKeys(deep);
    }

    public boolean contains(String path) {
        return config.contains(path);
    }

    public String getString(String path) {
        return config.getString(path);
    }

    public int getInt(String path) {
        return config.getInt(path);
    }

    public boolean getBoolean(String path) {
        return config.getBoolean(path);
    }

    public List<String> getStringList(String path) {
        return config.getStringList(path);
    }
}