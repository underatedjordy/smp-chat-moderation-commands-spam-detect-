package com.maghreb.chatmoderation.utils;

import com.maghreb.chatmoderation.ChatModeration;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class MessageManager {

    private final ChatModeration plugin;
    private FileConfiguration messages;
    private File messagesFile;

    public MessageManager(ChatModeration plugin) {
        this.plugin = plugin;
        this.messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        reload();
    }

    public void reload() {
        messages = YamlConfiguration.loadConfiguration(messagesFile);

        // Load defaults from jar
        InputStream defaultStream = plugin.getResource("messages.yml");
        if (defaultStream != null) {
            FileConfiguration defaultMessages = YamlConfiguration.loadConfiguration(
                new InputStreamReader(defaultStream, StandardCharsets.UTF_8)
            );
            messages.setDefaults(defaultMessages);
        }
    }

    public void save() {
        try {
            messages.save(messagesFile);
        } catch (IOException e) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Could not save messages.yml", e);
        }
    }

    public String getPrefix() {
        return colorize(messages.getString("prefix", "&8[&6ChatMod&8] &r"));
    }

    public String getMessage(String path) {
        return colorize(messages.getString(path, ""));
    }

    public String getMessage(String path, String... placeholders) {
        String message = messages.getString(path, "");
        return colorize(replacePlaceholders(message, placeholders));
    }

    public String getRawMessage(String path) {
        return messages.getString(path, "");
    }

    private String colorize(String message) {
        if (message == null) return "";
        return net.md_5.bungee.api.ChatColor.translateAlternateColorCodes('&', message);
    }

    public String replacePlaceholders(String message, String... placeholders) {
        if (message == null) return "";
        if (placeholders == null || placeholders.length == 0) return message;

        for (int i = 0; i < placeholders.length; i += 2) {
            if (i + 1 < placeholders.length) {
                String placeholder = "%" + placeholders[i] + "%";
                String value = placeholders[i + 1];
                message = message.replace(placeholder, value);
            }
        }
        return message;
    }

    // Convenience methods for common messages
    public String getNoPermission() {
        return getPrefix() + getMessage("no-permission");
    }

    public String getPlayerNotFound(String player) {
        return getPrefix() + getMessage("player-not-found", "player", player);
    }

    public String getPlayerOffline(String player) {
        return getPrefix() + getMessage("player-offline", "player", player);
    }

    public String getInvalidArguments(String usage) {
        return getPrefix() + getMessage("invalid-arguments", "usage", usage);
    }

    public String getInvalidDuration() {
        return getPrefix() + getMessage("invalid-duration");
    }

    public String getConsoleOnly() {
        return getPrefix() + getMessage("console-only");
    }

    // Mute messages
    public String getMuteSuccess(String player, String duration, String reason) {
        return getPrefix() + getMessage("mute.success", "player", player, "duration", duration, "reason", reason);
    }

    public String getMuteSuccessPermanent(String player, String reason) {
        return getPrefix() + getMessage("mute.success-permanent", "player", player, "reason", reason);
    }

    public String getAlreadyMuted(String player) {
        return getPrefix() + getMessage("mute.already-muted", "player", player);
    }

    public String getSelfMute() {
        return getPrefix() + getMessage("mute.self-mute");
    }

    public String getTargetHasBypass() {
        return getPrefix() + getMessage("mute.target-has-bypass");
    }

    public String getMuteNotifyTarget(String duration, String staff, String reason) {
        return getPrefix() + getMessage("mute.notify-target", "duration", duration, "staff", staff, "reason", reason);
    }

    public String getMuteNotifyTargetPermanent(String staff, String reason) {
        return getPrefix() + getMessage("mute.notify-target-permanent", "staff", staff, "reason", reason);
    }

    public String getMuteStaffNotify(String staff, String player, String duration, String reason) {
        return getPrefix() + getMessage("mute.staff-notify", "staff", staff, "player", player, "duration", duration, "reason", reason);
    }

    // Unmute messages
    public String getUnmuteSuccess(String player) {
        return getPrefix() + getMessage("unmute.success", "player", player);
    }

    public String getNotMuted(String player) {
        return getPrefix() + getMessage("unmute.not-muted", "player", player);
    }

    public String getUnmuteNotifyTarget(String staff) {
        return getPrefix() + getMessage("unmute.notify-target", "staff", staff);
    }

    public String getUnmuteStaffNotify(String staff, String player) {
        return getPrefix() + getMessage("unmute.staff-notify", "staff", staff, "player", player);
    }

    // Mute check messages
    public String getMuteCheckHeader(String player) {
        return getMessage("mutecheck.header", "player", player);
    }

    public String getMuteCheckNotMuted(String player) {
        return getPrefix() + getMessage("mutecheck.not-muted", "player", player);
    }

    public String getMuteCheckMuted(String player) {
        return getPrefix() + getMessage("mutecheck.muted", "player", player);
    }

    public String getMuteCheckReason(String reason) {
        return getMessage("mutecheck.reason", "reason", reason);
    }

    public String getMuteCheckMutedBy(String staff) {
        return getMessage("mutecheck.muted-by", "staff", staff);
    }

    public String getMuteCheckExpires(String expiration) {
        return getMessage("mutecheck.expires", "expiration", expiration);
    }

    public String getMuteCheckPermanent() {
        return getMessage("mutecheck.permanent");
    }

    public String getMuteCheckRemaining(String remaining) {
        return getMessage("mutecheck.remaining", "remaining", remaining);
    }

    public String getMuteCheckFooter() {
        return getMessage("mutecheck.footer");
    }

    // Cooldown
    public String getCooldownMessage(int seconds) {
        return getPrefix() + getMessage("cooldown.message", "seconds", String.valueOf(seconds));
    }

    // Spam
    public String getSpamDetected() {
        return getPrefix() + getMessage("spam.detected");
    }

    public String getSpamMuted(String duration) {
        return getPrefix() + getMessage("spam.muted", "duration", duration);
    }

    public String getSpamStaffNotify(String player) {
        return getPrefix() + getMessage("spam.staff-notify", "player", player);
    }

    // Repeated
    public String getRepeatedMessage() {
        return getPrefix() + getMessage("repeated.message");
    }

    public String getRepeatedStaffNotify(String player) {
        return getPrefix() + getMessage("repeated.staff-notify", "player", player);
    }

    // Blocked words
    public String getBlockedWordsMessage() {
        return getPrefix() + getMessage("blocked-words.message");
    }

    public String getBlockedWordsReplaced() {
        return getPrefix() + getMessage("blocked-words.replaced");
    }

    public String getBlockedWordsStaffNotify(String player, String message) {
        return getPrefix() + getMessage("blocked-words.staff-notify", "player", player, "message", message);
    }

    // Chat clear
    public String getChatClearSuccess(String staff) {
        return getPrefix() + getMessage("clearchat.success", "staff", staff);
    }

    public String getChatClearNotifyAll(String staff) {
        return getPrefix() + getMessage("clearchat.notify-all", "staff", staff);
    }

    // Global chat
    public String getGlobalChatEnabled(String staff) {
        return getPrefix() + getMessage("global-chat.enabled", "staff", staff);
    }

    public String getGlobalChatDisabled(String staff) {
        return getPrefix() + getMessage("global-chat.disabled", "staff", staff);
    }

    public String getGlobalChatCurrentlyDisabled() {
        return getPrefix() + getMessage("global-chat.currently-disabled");
    }

    public String getGlobalChatCurrentlyEnabled() {
        return getPrefix() + getMessage("global-chat.currently-enabled");
    }

    // Reload
    public String getReloadSuccess() {
        return getPrefix() + getMessage("reload.success");
    }

    public String getReloadError(String error) {
        return getPrefix() + getMessage("reload.error", "error", error);
    }

    // Update
    public String getUpdateAvailable(String version) {
        return getPrefix() + getMessage("update.available", "version", version);
    }

    public String getUpdateCurrent() {
        return getPrefix() + getMessage("update.current");
    }

    // Mute expired
    public String getMuteExpiredNotifyPlayer() {
        return getPrefix() + getMessage("mute-expired.notify-player");
    }

    public String getMuteExpiredNotifyStaff(String player) {
        return getPrefix() + getMessage("mute-expired.notify-staff", "player", player);
    }
}