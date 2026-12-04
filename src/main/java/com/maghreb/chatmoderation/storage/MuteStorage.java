package com.maghreb.chatmoderation.storage;

import com.maghreb.chatmoderation.managers.MuteData;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface MuteStorage {

    /**
     * Load all mutes from storage
     */
    CompletableFuture<Collection<MuteData>> loadAll();

    /**
     * Save a mute to storage
     */
    CompletableFuture<Void> save(MuteData mute);

    /**
     * Remove a mute from storage
     */
    CompletableFuture<Void> remove(UUID playerId);

    /**
     * Check if storage has a mute for player
     */
    CompletableFuture<Boolean> hasMute(UUID playerId);

    /**
     * Get a mute for a player
     */
    CompletableFuture<Optional<MuteData>> getMute(UUID playerId);

    /**
     * Save all mutes (for batch operations)
     */
    CompletableFuture<Void> saveAll(Collection<MuteData> mutes);

    /**
     * Close storage and release resources, waiting for pending operations
     */
    CompletableFuture<Void> close();
}