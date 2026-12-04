package com.maghreb.chatmoderation.listeners;

import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.managers.ChatManager;
import com.maghreb.chatmoderation.managers.MuteManager;
import com.maghreb.chatmoderation.managers.SpamManager;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public class ChatListener implements Listener {

    private final ChatModeration plugin;
    private final ChatManager chatManager;
    private final SpamManager spamManager;
    private final MuteManager muteManager;

    public ChatListener(ChatModeration plugin) {
        this.plugin = plugin;
        this.chatManager = plugin.getChatManager();
        this.spamManager = plugin.getSpamManager();
        this.muteManager = plugin.getMuteManager();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String message = event.getMessage();

        // Check if player has bypass permission (needed for thread-safe check)
        // Bypass affects: global chat, cooldown, spam detection, blocked words
        // Bypass does NOT affect: mutes
        boolean hasBypass = player.hasPermission(plugin.getConfigManager().getGlobalChatBypassPermission());

        // All moderation checks are thread-safe and don't use Bukkit API
        ChatManager.ChatCheckResult checkResult = chatManager.canPlayerChatThreadSafe(uuid, hasBypass);
        if (!checkResult.isAllowed()) {
            event.setCancelled(true);
            // Handle feedback on main thread - capture result for lambda
            ChatManager.ChatCheckResult finalResult = checkResult;
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                handleCheckResult(player, finalResult);
            });
            return;
        }

        // Check for spam (bypass checked here since it's in async context)
        if (!hasBypass && spamManager.checkSpam(uuid, message)) {
            event.setCancelled(true);
            // Handle spam action on main thread
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                spamManager.handleSpamDetectionOnMainThread(player);
            });
            return;
        }

        // Check for repeated messages (bypass checked here)
        if (!hasBypass && spamManager.checkRepeatedMessage(uuid, message)) {
            event.setCancelled(true);
            // Handle repeated message on main thread
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                spamManager.handleRepeatedMessageOnMainThread(player);
            });
            return;
        }

        // Check blocked words and process message (bypass checked here)
        ChatManager.ChatProcessResult processResult = null;
        if (!hasBypass) {
            processResult = chatManager.processMessageThreadSafe(uuid, message);
        } else {
            processResult = ChatManager.ChatProcessResult.allowed(message);
        }

        // Capture for lambda
        final ChatManager.ChatProcessResult finalProcessResult = processResult;
        final String finalMessage = message;

        switch (finalProcessResult.getType()) {
            case BLOCKED -> {
                event.setCancelled(true);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    player.sendMessage(finalProcessResult.getMessage());
                });
                return;
            }
            case MUTE_REQUIRED -> {
                event.setCancelled(true);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    handleMuteRequired(player, finalProcessResult.getMuteDuration(), finalProcessResult.getMuteReason());
                });
                return;
            }
            case REPLACED -> {
                event.setMessage(finalProcessResult.getMessage());
                // Notify staff about blocked words on main thread
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    spamManager.notifyBlockedWordsOnMainThread(player.getName(), finalMessage);
                });
                break;
            }
            case ALLOWED -> {
                // Message allowed as-is
                break;
            }
        }

        // Record message for cooldown tracking
        spamManager.recordMessage(uuid);
    }

    private void handleCheckResult(Player player, ChatManager.ChatCheckResult result) {
        if (!player.isOnline()) return;

        if (result.getDenialMessage() != null) {
            player.sendMessage(result.getDenialMessage());
        } else if (result.isMuted()) {
            // Muted players get no message here - they just can't chat
            // The mute notification is sent when mute is applied
        } else if (result.getCooldownSeconds() > 0) {
            player.sendMessage(plugin.getMessageManager().getCooldownMessage(result.getCooldownSeconds()));
        }
    }

    private void handleMuteRequired(Player player, String duration, String reason) {
        if (!player.isOnline()) return;

        try {
            long durationMs = MuteManager.parseDuration(duration);
            plugin.getMuteManager().mutePlayer(
                player.getUniqueId(), player.getName(),
                plugin.getMuteManager().getConsoleStaffId(), plugin.getMuteManager().getConsoleStaffName(),
                reason, durationMs, durationMs == -1
            );
            player.sendMessage(plugin.getMessageManager().getSpamMuted(duration));
        } catch (IllegalArgumentException e) {
            player.sendMessage(plugin.getMessageManager().getBlockedWordsMessage());
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        // Check for expired mutes on join - run on main thread
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            plugin.getMuteManager().checkExpiredMutes();
        });

        // Clean up spam data for player
        spamManager.clearPlayerData(player.getUniqueId());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        // Clean up spam data when player leaves
        spamManager.clearPlayerData(event.getPlayer().getUniqueId());
    }
}