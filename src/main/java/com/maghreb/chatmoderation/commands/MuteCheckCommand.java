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

public class MuteCheckCommand implements CommandExecutor, TabCompleter {

    private final ChatModeration plugin;
    private final MuteManager muteManager;
    private final MessageManager messages;

    public MuteCheckCommand(ChatModeration plugin) {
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

        if (!player.hasPermission("chatmoderation.check")) {
            player.sendMessage(messages.getNoPermission());
            return true;
        }

        if (args.length < 1) {
            player.sendMessage(messages.getInvalidArguments("/mutecheck <player>"));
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

        // Get mute info
        Optional<MuteData> muteOpt = muteManager.getMute(targetId);

        player.sendMessage(messages.getMuteCheckHeader(actualName));

        if (muteOpt.isEmpty()) {
            player.sendMessage(messages.getMuteCheckNotMuted(actualName));
        } else {
            MuteData mute = muteOpt.get();
            player.sendMessage(messages.getMuteCheckMuted(actualName));
            player.sendMessage(messages.getMuteCheckReason(mute.getReason()));
            player.sendMessage(messages.getMuteCheckMutedBy(mute.getStaffName()));

            if (mute.isPermanent()) {
                player.sendMessage(messages.getMuteCheckPermanent());
            } else {
                player.sendMessage(messages.getMuteCheckExpires(mute.getFormattedExpiration(plugin.getConfigManager())));
                player.sendMessage(messages.getMuteCheckRemaining(mute.getFormattedRemaining()));
            }
        }

        player.sendMessage(messages.getMuteCheckFooter());

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            // Show all online players and muted players
            Set<String> names = new HashSet<>();

            for (Player p : Bukkit.getOnlinePlayers()) {
                names.add(p.getName());
            }

            for (MuteData mute : muteManager.getActiveMutes()) {
                names.add(mute.getPlayerName());
            }

            for (String name : names) {
                if (name.toLowerCase().startsWith(args[0].toLowerCase())) {
                    completions.add(name);
                }
            }
        }

        return completions;
    }
}