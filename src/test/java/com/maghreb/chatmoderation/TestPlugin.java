package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.utils.ConfigManager;
import org.bukkit.Server;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class TestPlugin extends ChatModeration {

    private final Path dataFolder;
    private final TestConfigManager configManager;
    private final TestServer testServer;
    private final TestScheduler testScheduler;

    public TestPlugin(Path dataFolder) {
        this.dataFolder = dataFolder;
        this.testScheduler = new TestScheduler();
        this.testServer = new TestServer(testScheduler);
        this.configManager = new TestConfigManager();
    }

    @Override
    public File getDataFolder() {
        return dataFolder.toFile();
    }

    @Override
    public ConfigManager getConfigManager() {
        return configManager;
    }

    @Override
    public Server getServer() {
        return testServer;
    }

    @Override
    public Logger getLogger() {
        return Logger.getLogger("Test");
    }

    // Test scheduler that runs tasks immediately on current thread
    public static class TestScheduler implements BukkitScheduler {
        @Override
        public int scheduleSyncDelayedTask(org.bukkit.plugin.Plugin plugin, Runnable task, long delay) {
            task.run();
            return 1;
        }

        @Override
        public int scheduleSyncRepeatingTask(org.bukkit.plugin.Plugin plugin, Runnable task, long delay, long period) {
            task.run();
            return 1;
        }

        @Override
        public BukkitTask runTask(org.bukkit.plugin.Plugin plugin, Runnable task) {
            task.run();
            return new BukkitTask() {
                @Override
                public boolean isSync() { return true; }
                @Override
                public org.bukkit.plugin.Plugin getOwner() { return plugin; }
                @Override
                public int getTaskId() { return 1; }
                @Override
                public void cancel() {}
            };
        }

        @Override
        public BukkitTask runTaskAsynchronously(org.bukkit.plugin.Plugin plugin, Runnable task) {
            task.run();
            return new BukkitTask() {
                @Override
                public boolean isSync() { return false; }
                @Override
                public org.bukkit.plugin.Plugin getOwner() { return plugin; }
                @Override
                public int getTaskId() { return 1; }
                @Override
                public void cancel() {}
            };
        }

        @Override
        public BukkitTask runTaskLater(org.bukkit.plugin.Plugin plugin, Runnable task, long delay) {
            task.run();
            return new BukkitTask() {
                @Override
                public boolean isSync() { return true; }
                @Override
                public org.bukkit.plugin.Plugin getOwner() { return plugin; }
                @Override
                public int getTaskId() { return 1; }
                @Override
                public void cancel() {}
            };
        }

        @Override
        public BukkitTask runTaskLaterAsynchronously(org.bukkit.plugin.Plugin plugin, Runnable task, long delay) {
            task.run();
            return new BukkitTask() {
                @Override
                public boolean isSync() { return false; }
                @Override
                public org.bukkit.plugin.Plugin getOwner() { return plugin; }
                @Override
                public int getTaskId() { return 1; }
                @Override
                public void cancel() {}
            };
        }

        @Override
        public BukkitTask runTaskTimer(org.bukkit.plugin.Plugin plugin, Runnable task, long delay, long period) {
            task.run();
            return new BukkitTask() {
                @Override
                public boolean isSync() { return true; }
                @Override
                public org.bukkit.plugin.Plugin getOwner() { return plugin; }
                @Override
                public int getTaskId() { return 1; }
                @Override
                public void cancel() {}
            };
        }

        @Override
        public BukkitTask runTaskTimerAsynchronously(org.bukkit.plugin.Plugin plugin, Runnable task, long delay, long period) {
            task.run();
            return new BukkitTask() {
                @Override
                public boolean isSync() { return false; }
                @Override
                public org.bukkit.plugin.Plugin getOwner() { return plugin; }
                @Override
                public int getTaskId() { return 1; }
                @Override
                public void cancel() {}
            };
        }

        @Override
        public void cancelTask(int taskId) {}
        @Override
        public void cancelTasks(org.bukkit.plugin.Plugin plugin) {}
        @Override
        public boolean isCurrentlyRunning(int taskId) { return false; }
        @Override
        public boolean isQueued(int taskId) { return false; }
        @Override
        public java.util.List<org.bukkit.scheduler.BukkitWorker> getActiveWorkers() { return java.util.Collections.emptyList(); }
        @Override
        public java.util.List<BukkitTask> getPendingTasks() { return java.util.Collections.emptyList(); }
    }

    // Test server that returns our test scheduler
    public static class TestServer implements Server {
        private final TestScheduler scheduler;

        public TestServer(TestScheduler scheduler) {
            this.scheduler = scheduler;
        }

        @Override
        public TestScheduler getScheduler() {
            return scheduler;
        }

        @Override
        public PluginManager getPluginManager() {
            return new PluginManager() {
                @Override
                public void registerEvents(org.bukkit.event.Listener listener, org.bukkit.plugin.Plugin plugin) {}
                @Override
                public void registerEvent(org.bukkit.event.Event.Type type, org.bukkit.event.Listener listener, org.bukkit.event.EventPriority priority, org.bukkit.event.EventExecutor executor, org.bukkit.plugin.Plugin plugin) {}
                @Override
                public void registerEvent(org.bukkit.event.Event.Type type, org.bukkit.event.Listener listener, org.bukkit.event.EventPriority priority, org.bukkit.event.EventExecutor executor, org.bukkit.plugin.Plugin plugin, boolean ignoreCancelled) {}
                @Override
                public void unregisterEvents(org.bukkit.event.Listener listener) {}
                @Override
                public void unregisterEvents(org.bukkit.plugin.Plugin plugin) {}
                @Override
                public <T extends org.bukkit.event.Listener> T registerEvent(org.bukkit.event.Event.Type type, T listener, org.bukkit.event.EventPriority priority, org.bukkit.event.EventExecutor executor, org.bukkit.plugin.Plugin plugin) { return null; }
                @Override
                public <T extends org.bukkit.event.Listener> T registerEvent(org.bukkit.event.Event.Type type, T listener, org.bukkit.event.EventPriority priority, org.bukkit.event.EventExecutor executor, org.bukkit.plugin.Plugin plugin, boolean ignoreCancelled) { return null; }
            };
        }

        @Override
        public org.bukkit.command.ConsoleCommandSender getConsoleSender() {
            return null;
        }

        @Override
        public java.util.List<org.bukkit.entity.Player> getOnlinePlayers() {
            return java.util.Collections.emptyList();
        }

        @Override
        public int getMaxPlayers() { return 20; }
        @Override
        public int getPort() { return 25565; }
        @Override
        public String getIp() { return "0.0.0.0"; }
        @Override
        public String getServerName() { return "TestServer"; }
        @Override
        public String getVersion() { return "1.21.11"; }
        @Override
        public String getBukkitVersion() { return "1.21.11-R0.1-SNAPSHOT"; }
        @Override
        public org.bukkit.command.CommandMap getCommandMap() { return null; }
        @Override
        public java.util.Set<String> getIPBans() { return java.util.Collections.emptySet(); }
        @Override
        public void banIP(String ip) {}
        @Override
        public void unbanIP(String ip) {}
        @Override
        public java.util.Set<org.bukkit.OfflinePlayer> getBannedPlayers() { return java.util.Collections.emptySet(); }
        @Override
        public void banPlayer(org.bukkit.OfflinePlayer player) {}
        @Override
        public void unbanPlayer(org.bukkit.OfflinePlayer player) {}
        @Override
        public java.util.Set<String> getWhitelistedPlayers() { return java.util.Collections.emptySet(); }
        @Override
        public void whitelistPlayer(org.bukkit.OfflinePlayer player) {}
        @Override
        public void unwhitelistPlayer(org.bukkit.OfflinePlayer player) {}
        @Override
        public void reload() {}
        @Override
        public void shutdown() {}
        @Override
        public org.bukkit.World getWorld(String name) { return null; }
        @Override
        public java.util.List<org.bukkit.World> getWorlds() { return java.util.Collections.emptyList(); }
        @Override
        public org.bukkit.World createWorld(org.bukkit.WorldCreator creator) { return null; }
        @Override
        public boolean unloadWorld(org.bukkit.World world, boolean save) { return false; }
        @Override
        public boolean unloadWorld(String name, boolean save) { return false; }
        @Override
        public org.bukkit.OfflinePlayer getOfflinePlayer(String name) { return null; }
        @Override
        public org.bukkit.OfflinePlayer getOfflinePlayer(java.util.UUID id) { return null; }
        @Override
        public org.bukkit.entity.Player getPlayer(String name) { return null; }
        @Override
        public org.bukkit.entity.Player getPlayer(java.util.UUID id) { return null; }
        @Override
        public org.bukkit.entity.Player getPlayerExact(String name) { return null; }
        @Override
        public java.util.List<org.bukkit.entity.Player> matchPlayer(String partialName) { return java.util.Collections.emptyList(); }
        @Override
        public org.bukkit.dispatcher.BukkitDispatcher getDispatcher() { return null; }
        @Override
        public org.bukkit.help.HelpMap getHelpMap() { return null; }
        @Override
        public org.bukkit.command.CommandSender getConsoleSender() { return null; }
        @Override
        public org.bukkit.Server getServer() { return this; }
    }

    // Test config manager using protected test constructor
    public static class TestConfigManager extends ConfigManager {
        private boolean spamEnabled = true;
        private int spamTimeWindow = 10;
        private int spamMaxMessages = 5;
        private boolean repeatedEnabled = true;
        private int maxRepeats = 3;
        private boolean cooldownEnabled = true;
        private int cooldownSeconds = 3;
        private boolean blockedWordsEnabled = false;
        private String blockedWordsAction = "REPLACE";
        private java.util.List<String> blockedWords = java.util.Collections.emptyList();
        private boolean globalChatEnabled = true;
        private String globalChatDisabledMessage = "&cGlobal chat is currently disabled.";
        private String globalChatEnabledMessage = "&aGlobal chat has been enabled.";
        private String globalChatBypassPermission = "chatmoderation.bypass";
        private String cooldownBypassPermission = "chatmoderation.bypass";
        private String spamBypassPermission = "chatmoderation.bypass";
        private String repeatedBypassPermission = "chatmoderation.bypass";
        private String blockedWordsBypassPermission = "chatmoderation.bypass";
        private int chatClearLines = 100;
        private String chatClearMessage = "&eChat cleared by &6%staff%&e.";
        private String seeClearMessagePermission = "chatmoderation.clear";
        private String storageFileName = "mutes.json";
        private String staffNotificationPermission = "chatmoderation.admin";

        public TestConfigManager() {
            // Use protected test constructor - no super(null) needed
        }

        public void setSpamDetectionEnabled(boolean v) { spamEnabled = v; }
        public void setSpamTimeWindow(int v) { spamTimeWindow = v; }
        public void setSpamMaxMessages(int v) { spamMaxMessages = v; }
        public void setRepeatedMessageEnabled(boolean v) { repeatedEnabled = v; }
        public void setMaxRepeats(int v) { maxRepeats = v; }
        public void setCooldownEnabled(boolean v) { cooldownEnabled = v; }
        public void setCooldownSeconds(int v) { cooldownSeconds = v; }
        public void setBlockedWordsEnabled(boolean v) { blockedWordsEnabled = v; }
        public void setBlockedWordsAction(String v) { blockedWordsAction = v; }
        public void setBlockedWords(java.util.List<String> v) { blockedWords = v; }
        public void setGlobalChatEnabled(boolean v) { globalChatEnabled = v; }
        public void setStaffNotificationPermission(String v) { staffNotificationPermission = v; }

        @Override
        public boolean isSpamDetectionEnabled() { return spamEnabled; }
        @Override
        public int getSpamTimeWindow() { return spamTimeWindow; }
        @Override
        public int getSpamMaxMessages() { return spamMaxMessages; }
        @Override
        public boolean isRepeatedMessageEnabled() { return repeatedEnabled; }
        @Override
        public int getMaxRepeats() { return maxRepeats; }
        @Override
        public boolean isCooldownEnabled() { return cooldownEnabled; }
        @Override
        public int getCooldownSeconds() { return cooldownSeconds; }
        @Override
        public boolean isBlockedWordsEnabled() { return blockedWordsEnabled; }
        @Override
        public String getBlockedWordsAction() { return blockedWordsAction; }
        @Override
        public java.util.List<String> getBlockedWords() { return blockedWords; }
        @Override
        public char getReplacementCharacter() { return '*'; }
        @Override
        public String getBlockedWordsMuteDuration() { return "10m"; }
        @Override
        public String getSpamBypassPermission() { return spamBypassPermission; }
        @Override
        public String getRepeatedBypassPermission() { return repeatedBypassPermission; }
        @Override
        public String getCooldownBypassPermission() { return cooldownBypassPermission; }
        @Override
        public String getBlockedWordsBypassPermission() { return blockedWordsBypassPermission; }
        @Override
        public boolean isGlobalChatEnabled() { return globalChatEnabled; }
        @Override
        public String getGlobalChatDisabledMessage() { return globalChatDisabledMessage; }
        @Override
        public String getGlobalChatEnabledMessage() { return globalChatEnabledMessage; }
        @Override
        public String getGlobalChatBypassPermission() { return globalChatBypassPermission; }
        @Override
        public int getChatClearLines() { return chatClearLines; }
        @Override
        public String getChatClearMessage() { return chatClearMessage; }
        @Override
        public String getSeeClearMessagePermission() { return seeClearMessagePermission; }
        @Override
        public String getStorageFileName() { return storageFileName; }
        @Override
        public String getStaffNotificationPermission() { return staffNotificationPermission; }
        @Override
        public String getSpamMuteDuration() { return "5m"; }
        @Override
        public String getDefaultMuteReason() { return "No reason provided"; }
        @Override
        public String getTimeFormat() { return "dd/MM/yyyy HH:mm"; }
        @Override
        public boolean isNotifyStaffOnMute() { return true; }
        @Override
        public boolean isNotifyStaffOnUnmute() { return true; }
    }
}