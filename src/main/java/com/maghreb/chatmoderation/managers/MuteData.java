package com.maghreb.chatmoderation.managers;

import com.google.gson.annotations.Expose;

import java.util.UUID;

public class MuteData {

    @Expose
    private final UUID playerId;

    @Expose
    private final String playerName;

    @Expose
    private final UUID staffId;

    @Expose
    private final String staffName;

    @Expose
    private final String reason;

    @Expose
    private final long muteTime;

    @Expose
    private final long expirationTime;

    @Expose
    private final boolean permanent;

    public MuteData(UUID playerId, String playerName, UUID staffId, String staffName,
                    String reason, long muteTime, long expirationTime, boolean permanent) {
        this.playerId = playerId;
        this.playerName = playerName;
        this.staffId = staffId;
        this.staffName = staffName;
        this.reason = reason;
        this.muteTime = muteTime;
        this.expirationTime = expirationTime;
        this.permanent = permanent;
    }

    // Getters
    public UUID getPlayerId() {
        return playerId;
    }

    public String getPlayerName() {
        return playerName;
    }

    public UUID getStaffId() {
        return staffId;
    }

    public String getStaffName() {
        return staffName;
    }

    public String getReason() {
        return reason;
    }

    public long getMuteTime() {
        return muteTime;
    }

    public long getExpirationTime() {
        return expirationTime;
    }

    public boolean isPermanent() {
        return permanent;
    }

    public boolean isExpired() {
        if (permanent) return false;
        return System.currentTimeMillis() >= expirationTime;
    }

    public long getRemainingTime() {
        if (permanent) return -1;
        return Math.max(0, expirationTime - System.currentTimeMillis());
    }

    public String getFormattedExpiration(com.maghreb.chatmoderation.utils.ConfigManager config) {
        if (permanent) return "Permanent";
        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat(config.getTimeFormat());
        return sdf.format(new java.util.Date(expirationTime));
    }

    public String getFormattedRemaining() {
        if (permanent) return "Permanent";
        long remaining = getRemainingTime();
        if (remaining <= 0) return "Expired";

        long days = remaining / (1000 * 60 * 60 * 24);
        long hours = (remaining % (1000 * 60 * 60 * 24)) / (1000 * 60 * 60);
        long minutes = (remaining % (1000 * 60 * 60)) / (1000 * 60);
        long seconds = (remaining % (1000 * 60)) / 1000;

        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (minutes > 0) sb.append(minutes).append("m ");
        if (seconds > 0 || sb.isEmpty()) sb.append(seconds).append("s");

        return sb.toString().trim();
    }
}