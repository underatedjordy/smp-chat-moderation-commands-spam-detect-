package com.maghreb.chatmoderation.commands;

import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.managers.ChatManager;
import com.maghreb.chatmoderation.utils.MessageManager;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.stream.Collectors;

public class ChatCommand implements CommandExecutor, TabCompleter {

    private final ChatModeration plugin;
    private final ChatManager chatManager;
    private final MessageManager messages;

    public ChatCommand(ChatModeration plugin) {
        this.plugin = plugin;
        this.chatManager = plugin.getChatManager();
        this.messages = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.getConsoleOnly());
            return true;
        }

        if (args.length < 1) {
            player.sendMessage(messages.getInvalidArguments("/chat <toggle|reload>"));
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "toggle" -> {
                if (!player.hasPermission("chatmoderation.toggle")) {
                    player.sendMessage(messages.getNoPermission());
                    return true;
                }

                chatManager.toggleGlobalChat(player);
            }
            case "reload" -> {
                if (!player.hasPermission("chatmoderation.admin")) {
                    player.sendMessage(messages.getNoPermission());
                    return true;
                }

                try {
                    plugin.reload();
                    player.sendMessage(messages.getReloadSuccess());
                } catch (Exception e) {
                    player.sendMessage(messages.getReloadError(e.getMessage()));
                    plugin.getLogger().log(java.util.logging.Level.SEVERE, "Error reloading configuration", e);
                }
            }
            default -> player.sendMessage(messages.getInvalidArguments("/chat <toggle|reload>"));
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();

        if (args.length == 1) {
            String[] subCommands = {"toggle", "reload"};
            for (String cmd : subCommands) {
                if (cmd.startsWith(args[0].toLowerCase())) {
                    // Check permissions
                    if (cmd.equals("toggle") && sender.hasPermission("chatmoderation.toggle")) {
                        completions.add(cmd);
                    } else if (cmd.equals("reload") && sender.hasPermission("chatmoderation.admin")) {
                        completions.add(cmd);
                    }
                }
            }
        }

        return completions;
    }
}