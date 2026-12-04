package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.commands.*;
import com.maghreb.chatmoderation.listeners.ChatListener;
import com.maghreb.chatmoderation.managers.*;
import com.maghreb.chatmoderation.storage.MuteStorage;
import com.maghreb.chatmoderation.storage.FileMuteStorage;
import com.maghreb.chatmoderation.utils.ConfigManager;
import com.maghreb.chatmoderation.utils.MessageManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

public class ChatModeration extends JavaPlugin {

    private static ChatModeration instance;

    private ConfigManager configManager;
    private MessageManager messageManager;
    private MuteManager muteManager;
    private SpamManager spamManager;
    private ChatManager chatManager;
    private MuteStorage muteStorage;

    @Override
    public void onEnable() {
        instance = this;

        // Save default config files
        saveDefaultConfig();
        saveResource("messages.yml", false);
        saveResource("config.yml", false);

        // Initialize managers
        initializeManagers();

        // Register commands
        registerCommands();

        // Register listeners
        getServer().getPluginManager().registerEvents(new ChatListener(this), this);

        // Start cleanup task - runs on main thread
        startCleanupTask();

        getLogger().info("ChatModeration has been enabled!");
    }

    @Override
    public void onDisable() {
        // Save all mutes before disabling and wait for completion
        CompletableFuture<Void> shutdownFuture = CompletableFuture.completedFuture(null);

        if (muteManager != null) {
            muteManager.saveAllMutes();
        }

        // Shutdown storage and wait for pending operations
        if (muteStorage instanceof FileMuteStorage fileStorage) {
            shutdownFuture = fileStorage.close();
        }

        // Wait for storage to close (with timeout)
        try {
            shutdownFuture.join(); // This will wait for the CompletableFuture to complete
        } catch (Exception e) {
            getLogger().log(Level.WARNING, "Error during storage shutdown", e);
        }

        getLogger().info("ChatModeration has been disabled!");
    }

    private void initializeManagers() {
        configManager = new ConfigManager(this);
        messageManager = new MessageManager(this);
        muteStorage = new FileMuteStorage(this);
        muteManager = new MuteManager(this, muteStorage);
        spamManager = new SpamManager(this);
        chatManager = new ChatManager(this);

        // Load existing mutes
        muteManager.loadMutes();
    }

    private void registerCommands() {
        MuteCommand muteCommand = new MuteCommand(this);
        UnmuteCommand unmuteCommand = new UnmuteCommand(this);
        MuteCheckCommand muteCheckCommand = new MuteCheckCommand(this);
        ClearChatCommand clearChatCommand = new ClearChatCommand(this);
        ChatCommand chatCommand = new ChatCommand(this);

        getCommand("mute").setExecutor(muteCommand);
        getCommand("mute").setTabCompleter(muteCommand);

        getCommand("unmute").setExecutor(unmuteCommand);
        getCommand("unmute").setTabCompleter(unmuteCommand);

        getCommand("mutecheck").setExecutor(muteCheckCommand);
        getCommand("mutecheck").setTabCompleter(muteCheckCommand);

        getCommand("clearchat").setExecutor(clearChatCommand);
        getCommand("clearchat").setTabCompleter(clearChatCommand);

        getCommand("chat").setExecutor(chatCommand);
        getCommand("chat").setTabCompleter(chatCommand);
    }

    private void startCleanupTask() {
        // Run cleanup every minute to check for expired mutes - on main thread
        getServer().getScheduler().runTaskTimer(this, () -> {
            if (muteManager != null) {
                muteManager.checkExpiredMutes();
            }
        }, 20L * 60, 20L * 60); // Every minute
    }

    public static ChatModeration getInstance() {
        return instance;
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public MessageManager getMessageManager() {
        return messageManager;
    }

    public MuteManager getMuteManager() {
        return muteManager;
    }

    public SpamManager getSpamManager() {
        return spamManager;
    }

    public ChatManager getChatManager() {
        return chatManager;
    }

    public void reload() {
        reloadConfig();
        configManager.reload();
        messageManager.reload();
        muteManager.reload();
        spamManager.reload();
        chatManager.reload();
    }
}