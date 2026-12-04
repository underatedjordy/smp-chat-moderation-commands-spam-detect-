package com.maghreb.chatmoderation.commands;

import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.managers.MuteManager;
import com.maghreb.chatmoderation.utils.MessageManager;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.OfflinePlayer;

import java.util.*;

public class MuteCommand implements CommandExecutor, TabCompleter {

    private final ChatModeration plugin;
    private final MuteManager muteManager;
    private final MessageManager messages;

    public MuteCommand(ChatModeration plugin) {
        this.plugin = plugin;
        this.muteManager = plugin.getMuteManager();
        this.messages = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.getConsoleOnly());
            return true;
        }

        if (!player.hasPermission("chatmoderation.mute")) {
            player.sendMessage(messages.getNoPermission());
            return true;
        }

        if (args.length < 3) {
            player.sendMessage(messages.getInvalidArguments("/mute <player> <duration> <reason>"));
            return true;
        }

        // Find target player
        String targetName = args[0];
        OfflinePlayer target = Bukkit.getOfflinePlayer(targetName);

        if (!target.hasPlayedBefore() && !target.isOnline()) {
            player.sendMessage(messages.getPlayerNotFound(targetName));
            return true;
        }

        UUID targetId = target.getUniqueId();
        String actualName = target.getName() != null ? target.getName() : targetName;

        // Check if trying to mute self
        if (targetId.equals(player.getUniqueId())) {
            player.sendMessage(messages.getSelfMute());
            return true;
        }

        // Check if target has bypass permission
        if (target.isOnline() && target.getPlayer().hasPermission("chatmoderation.bypass")) {
            player.sendMessage(messages.getTargetHasBypass());
            return true;
        }

        // Parse duration
        String durationStr = args[1];
        long duration;
        boolean permanent;

        try {
            duration = MuteManager.parseDuration(durationStr);
            permanent = duration == -1;
        } catch (IllegalArgumentException e) {
            player.sendMessage(messages.getInvalidDuration());
            return true;
        }

        // Build reason
        StringBuilder reasonBuilder = new StringBuilder();
        for (int i = 2; i < args.length; i++) {
            if (i > 2) reasonBuilder.append(" ");
            reasonBuilder.append(args[i]);
        }
        String reason = reasonBuilder.toString();

        if (reason.isEmpty()) {
            reason = plugin.getConfigManager().getDefaultMuteReason();
        }

        // Check if already muted
        if (muteManager.isMuted(targetId)) {
            player.sendMessage(messages.getAlreadyMuted(actualName));
            return true;
        }

        // Apply mute
        boolean success = muteManager.mutePlayer(
            targetId, actualName,
            player.getUniqueId(), player.getName(),
            reason, duration, permanent
        );

        if (success) {
            String durationDisplay = permanent ? "permanent" : muteManager.formatDuration(duration);
            if (permanent) {
                player.sendMessage(messages.getMuteSuccessPermanent(actualName, reason));
            } else {
                player.sendMessage(messages.getMuteSuccess(actualName, durationDisplay, reason));
            }
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            // Player names
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(args[0].toLowerCase())) {
                    completions.add(p.getName());
                }
            }
        } else if (args.length == 2) {
            // Duration suggestions
            String[] durations = {"10s", "30s", "1m", "5m", "10m", "30m", "1h", "2h", "6h", "12h", "1d", "7d", "permanent"};
            for (String d : durations) {
                if (d.startsWith(args[1].toLowerCase())) {
                    completions.add(d);
                }
            }
        } else if (args.length == 3) {
            // Common reasons
            String[] reasons = {"Spam", "Inappropriate language", "Harassment", "Advertising", "Caps abuse", "Disrespect"};
            for (String r : reasons) {
                if (r.toLowerCase().startsWith(args[2].toLowerCase())) {
                    completions.add(r);
                }
            }
        }

        return completions;
    }
}