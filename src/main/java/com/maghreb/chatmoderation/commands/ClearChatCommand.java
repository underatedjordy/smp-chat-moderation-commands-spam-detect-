package com.maghreb.chatmoderation.commands;

import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.managers.ChatManager;
import com.maghreb.chatmoderation.utils.MessageManager;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;

public class ClearChatCommand implements CommandExecutor, TabCompleter {

    private final ChatModeration plugin;
    private final ChatManager chatManager;
    private final MessageManager messages;

    public ClearChatCommand(ChatModeration plugin) {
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

        if (!player.hasPermission("chatmoderation.clear")) {
            player.sendMessage(messages.getNoPermission());
            return true;
        }

        chatManager.clearChat(player);
        player.sendMessage(messages.getChatClearSuccess(player.getName()));

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return Collections.emptyList();
    }
}