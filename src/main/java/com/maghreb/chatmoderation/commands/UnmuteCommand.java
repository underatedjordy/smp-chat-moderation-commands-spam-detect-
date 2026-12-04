package com.maghreb.chatmoderation.commands;

import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.managers.MuteManager;
import com.maghreb.chatmoderation.managers.MuteData;
import com.maghreb.chatmoderation.utils.MessageManager;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.OfflinePlayer;

import java.util.*;

public class UnmuteCommand implements CommandExecutor, TabCompleter {

    private final ChatModeration plugin;
    private final MuteManager muteManager;
    private final MessageManager messages;

    public UnmuteCommand(ChatModeration plugin) {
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

        if (!player.hasPermission("chatmoderation.unmute")) {
            player.sendMessage(messages.getNoPermission());
            return true;
        }

        if (args.length < 1) {
            player.sendMessage(messages.getInvalidArguments("/unmute <player>"));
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

        // Attempt unmute
        boolean success = muteManager.unmutePlayer(targetId, player.getUniqueId(), player.getName());

        if (success) {
            player.sendMessage(messages.getUnmuteSuccess(actualName));
        } else {
            player.sendMessage(messages.getNotMuted(actualName));
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            // Show only currently muted players
            for (MuteData mute : muteManager.getActiveMutes()) {
                String name = mute.getPlayerName();
                if (name != null && name.toLowerCase().startsWith(args[0].toLowerCase())) {
                    completions.add(name);
                }
            }

            // Also add online players
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase().startsWith(args[0].toLowerCase())) {
                    if (!completions.contains(p.getName())) {
                        completions.add(p.getName());
                    }
                }
            }
        }

        return completions;
    }
}