package com.maghreb.chatmoderation.managers;

import com.maghreb.chatmoderation.ChatModeration;
import com.maghreb.chatmoderation.storage.MuteStorage;
import com.maghreb.chatmoderation.utils.ConfigManager;
import com.maghreb.chatmoderation.utils.MessageManager;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;

public class MuteManager {

    private final ChatModeration plugin;
    private final MuteStorage storage;
    private final ConfigManager config;
    private final MessageManager messages;

    // Console staff identity for automated mutes
    private static final UUID CONSOLE_STAFF_ID = UUID.fromString("00000000-0000-0000-0000-000000000000");
    private static final String CONSOLE_STAFF_NAME = "Console";

    // Per-player lock and version to prevent stale rollbacks
    private static class PlayerLock {
        final ReentrantLock lock = new ReentrantLock();
        long version = 0;
    }

    private final ConcurrentMap<UUID, PlayerLock> playerLocks = new ConcurrentHashMap<>();

    private final Map<UUID, MuteData> activeMutes = new ConcurrentHashMap<>();
    private final List<MuteData> mutedPlayers = new java.util.concurrent.CopyOnWriteArrayList<>();

    public MuteManager(ChatModeration plugin, MuteStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
        this.config = plugin.getConfigManager();
        this.messages = plugin.getMessageManager();
    }

    public void loadMutes() {
        storage.loadAll().thenAccept(mutes -> {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                activeMutes.clear();
                mutedPlayers.clear();
                playerLocks.clear();

                long now = System.currentTimeMillis();
                List<MuteData> expiredMutes = new ArrayList<>();

                for (MuteData mute : mutes) {
                    if (!mute.isExpired()) {
                        activeMutes.put(mute.getPlayerId(), mute);
                        mutedPlayers.add(mute);
                    } else {
                        expiredMutes.add(mute);
                    }
                }

                for (MuteData mute : expiredMutes) {
                    storage.remove(mute.getPlayerId())
                        .exceptionally(ex -> {
                            plugin.getLogger().log(Level.WARNING, "Failed to remove expired mute for " + mute.getPlayerName(), ex);
                            return null;
                        });
                }

                for (MuteData mute : expiredMutes) {
                    notifyMuteExpired(mute);
                }

                plugin.getLogger().info("Loaded " + activeMutes.size() + " active mutes");
            });
        }).exceptionally(ex -> {
            plugin.getLogger().log(Level.SEVERE, "Failed to load mutes", ex);
            return null;
        });
    }

    public void reload() {
        loadMutes();
    }

    public boolean isMuted(UUID playerId) {
        MuteData mute = activeMutes.get(playerId);
        if (mute == null) return false;

        if (mute.isExpired()) {
            removeMute(playerId);
            return false;
        }
        return true;
    }

    public boolean isMuted(Player player) {
        return isMuted(player.getUniqueId());
    }

    public Optional<MuteData> getMute(UUID playerId) {
        MuteData mute = activeMutes.get(playerId);
        if (mute != null && mute.isExpired()) {
            removeMute(playerId);
            return Optional.empty();
        }
        return Optional.ofNullable(mute);
    }

    public boolean hasBypassPermission(Player player) {
        return player.hasPermission("chatmoderation.bypass");
    }

    private PlayerLock getLock(UUID playerId) {
        return playerLocks.computeIfAbsent(playerId, k -> new PlayerLock());
    }

    public boolean mutePlayer(UUID targetId, String targetName, UUID staffId, String staffName,
                              String reason, long duration, boolean permanent) {

        if (isMuted(targetId)) {
            return false;
        }

        long muteTime = System.currentTimeMillis();
        long expirationTime = permanent ? -1 : muteTime + duration;

        MuteData mute = new MuteData(targetId, targetName, staffId, staffName,
                reason, muteTime, expirationTime, permanent);

        PlayerLock lock = getLock(targetId);
        lock.lock.lock();
        try {
            long version = ++lock.version;

            // Update in-memory state FIRST (optimistic)
            activeMutes.put(targetId, mute);
            mutedPlayers.add(mute);

            // Save asynchronously with error handling
            storage.save(mute)
                .thenAccept(v -> {
                    // Success - persistence confirmed
                })
                .exceptionally(ex -> {
                    // FAILURE: Rollback in-memory state while holding lock
                    lock.lock.lock();
                    try {
                        if (lock.version == version) {
                            activeMutes.remove(targetId);
                            mutedPlayers.remove(mute);
                            plugin.getLogger().log(Level.SEVERE, "Failed to persist mute for " + targetName + ", rolled back", ex);
                        } else {
                            plugin.getLogger().log(Level.WARNING, "Failed to persist mute for " + targetName + " but newer state exists, not rolling back", ex);
                        }
                    } finally {
                        lock.lock.unlock();
                    }
                    // Notify player if online about the failure
                    plugin.getServer().getScheduler().runTask(plugin, () -> {
                        Player target = Bukkit.getPlayer(targetId);
                        if (target != null && target.isOnline()) {
                            target.sendMessage(messages.getPrefix() + "§cFailed to apply mute due to storage error. Please contact staff.");
                        }
                    });
                    return null;
                });

            // Notify target if online (on main thread)
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Player target = Bukkit.getPlayer(targetId);
                if (target != null && target.isOnline()) {
                    String durationStr = permanent ? "permanent" : formatDuration(duration);
                    if (permanent) {
                        target.sendMessage(messages.getMuteNotifyTargetPermanent(staffName, reason));
                    } else {
                        target.sendMessage(messages.getMuteNotifyTarget(durationStr, staffName, reason));
                    }
                }
            });

            // Notify staff (on main thread)
            if (config.isNotifyStaffOnMute()) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    notifyStaff(messages.getMuteStaffNotify(staffName, targetName,
                            permanent ? "permanent" : formatDuration(duration), reason));
                });
            }

            return true;
        } finally {
            lock.lock.unlock();
        }
    }

    public boolean unmutePlayer(UUID targetId, UUID staffId, String staffName) {
        PlayerLock lock = getLock(targetId);
        lock.lock.lock();
        try {
            MuteData mute = activeMutes.remove(targetId);
            if (mute == null) {
                return false;
            }

            mutedPlayers.remove(mute);

            long version = ++lock.version;

            storage.remove(targetId)
                .exceptionally(ex -> {
                    lock.lock.lock();
                    try {
                        if (lock.version == version) {
                            activeMutes.put(targetId, mute);
                            mutedPlayers.add(mute);
                            plugin.getLogger().log(Level.SEVERE, "Failed to remove mute for " + mute.getPlayerName() + ", restored in-memory state", ex);
                        } else {
                            plugin.getLogger().log(Level.WARNING, "Failed to remove mute for " + mute.getPlayerName() + " but newer state exists, not restoring", ex);
                        }
                    } finally {
                        lock.lock.unlock();
                    }
                    if (config.isNotifyStaffOnUnmute()) {
                        plugin.getServer().getScheduler().runTask(plugin, () -> {
                            notifyStaff(messages.getPrefix() + "§cFailed to persist unmute for " + mute.getPlayerName() + ": " + ex.getMessage());
                        });
                    }
                    return null;
                });

            plugin.getServer().getScheduler().runTask(plugin, () -> {
                Player target = Bukkit.getPlayer(targetId);
                if (target != null && target.isOnline()) {
                    target.sendMessage(messages.getUnmuteNotifyTarget(staffName));
                }
            });

            if (config.isNotifyStaffOnUnmute()) {
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    notifyStaff(messages.getUnmuteStaffNotify(staffName, mute.getPlayerName()));
                });
            }

            return true;
        } finally {
            lock.lock.unlock();
        }
    }

    public void checkExpiredMutes() {
        List<UUID> expired = new ArrayList<>();

        for (Map.Entry<UUID, MuteData> entry : activeMutes.entrySet()) {
            if (entry.getValue().isExpired()) {
                expired.add(entry.getKey());
            }
        }

        if (expired.isEmpty()) {
            return;
        }

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            for (UUID uuid : expired) {
                PlayerLock lock = getLock(uuid);
                lock.lock.lock();
                try {
                    MuteData mute = activeMutes.remove(uuid);
                    if (mute != null) {
                        mutedPlayers.remove(mute);
                        storage.remove(uuid)
                            .exceptionally(ex -> {
                                plugin.getLogger().log(Level.WARNING, "Failed to remove expired mute for " + mute.getPlayerName(), ex);
                                return null;
                            });
                        notifyMuteExpired(mute);
                    }
                } finally {
                    lock.lock.unlock();
                }
            }
        });
    }

    private void removeMute(UUID playerId) {
        PlayerLock lock = getLock(playerId);
        lock.lock.lock();
        try {
            MuteData mute = activeMutes.remove(playerId);
            if (mute != null) {
                mutedPlayers.remove(mute);
                storage.remove(playerId)
                    .exceptionally(ex -> {
                        plugin.getLogger().log(Level.WARNING, "Failed to remove mute for " + mute.getPlayerName(), ex);
                        return null;
                    });
            }
        } finally {
            lock.lock.unlock();
        }
    }

    private void notifyMuteExpired(MuteData mute) {
        Player target = Bukkit.getPlayer(mute.getPlayerId());
        if (target != null && target.isOnline()) {
            target.sendMessage(messages.getMuteExpiredNotifyPlayer());
        }

        if (config.isNotifyStaffOnUnmute()) {
            notifyStaff(messages.getMuteExpiredNotifyStaff(mute.getPlayerName()));
        }
    }

    private void notifyStaff(String message) {
        String permission = config.getStaffNotificationPermission();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission(permission)) {
                player.sendMessage(message);
            }
        }
    }

    public void saveAllMutes() {
        storage.saveAll(new ArrayList<>(activeMutes.values()))
            .exceptionally(ex -> {
                plugin.getLogger().log(Level.SEVERE, "Failed to save all mutes", ex);
                return null;
            });
    }

    public Collection<MuteData> getActiveMutes() {
        return new ArrayList<>(activeMutes.values());
    }

    public int getActiveMuteCount() {
        return activeMutes.size();
    }

    public String formatDuration(long milliseconds) {
        if (milliseconds <= 0) return "0s";

        long seconds = milliseconds / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        long days = hours / 24;

        if (days > 0) return days + "d";
        if (hours > 0) return hours + "h";
        if (minutes > 0) return minutes + "m";
        return seconds + "s";
    }

    public static long parseDuration(String input) throws IllegalArgumentException {
        if (input == null || input.isEmpty()) {
            throw new IllegalArgumentException("Duration cannot be empty");
        }

        input = input.trim().toLowerCase();

        if (input.equals("permanent") || input.equals("perm") || input.equals("-1")) {
            return -1;
        }

        long total = 0;
        StringBuilder number = new StringBuilder();

        for (char c : input.toCharArray()) {
            if (Character.isDigit(c)) {
                number.append(c);
            } else if (c == 's' || c == 'm' || c == 'h' || c == 'd') {
                if (number.isEmpty()) {
                    throw new IllegalArgumentException("Invalid duration format: " + input);
                }
                long value = Long.parseLong(number.toString());
                switch (c) {
                    case 's' -> total += value * 1000;
                    case 'm' -> total += value * 60 * 1000;
                    case 'h' -> total += value * 60 * 60 * 1000;
                    case 'd' -> total += value * 24 * 60 * 60 * 1000;
                }
                number.setLength(0);
            } else {
                throw new IllegalArgumentException("Invalid duration format: " + input);
            }
        }

        if (!number.isEmpty()) {
            throw new IllegalArgumentException("Invalid duration format: " + input);
        }

        return total;
    }

    public boolean isPermanentDuration(long duration) {
        return duration == -1;
    }

    public UUID getConsoleStaffId() {
        return CONSOLE_STAFF_ID;
    }

    public String getConsoleStaffName() {
        return CONSOLE_STAFF_NAME;
    }
}