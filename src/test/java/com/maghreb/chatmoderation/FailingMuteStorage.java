package com.maghreb.chatmoderation;

import com.maghreb.chatmoderation.managers.MuteData;
import com.maghreb.chatmoderation.storage.MuteStorage;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.UUID;

/**
 * Controllable failing MuteStorage implementation for testing persistence failures
 */
public class FailingMuteStorage implements MuteStorage {

    private final Map<UUID, MuteData> cache = new ConcurrentHashMap<>();
    private final AtomicBoolean shouldFail = new AtomicBoolean(false);
    private final AtomicInteger failCount = new AtomicInteger(0);
    private final AtomicInteger maxFailures = new AtomicInteger(-1); // -1 = fail forever
    private final AtomicBoolean closed = new AtomicBoolean(false);

    @Override
    public CompletableFuture<Collection<MuteData>> loadAll() {
        return CompletableFuture.supplyAsync(() -> new ArrayList<>(cache.values()));
    }

    @Override
    public CompletableFuture<Void> save(MuteData mute) {
        if (shouldFail.get() && failCount.incrementAndGet() <= maxFailures.get()) {
            return CompletableFuture.failedFuture(new RuntimeException("Simulated storage failure"));
        }
        cache.put(mute.getPlayerId(), mute);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> remove(UUID playerId) {
        if (shouldFail.get() && failCount.incrementAndGet() <= maxFailures.get()) {
            return CompletableFuture.failedFuture(new RuntimeException("Simulated storage failure"));
        }
        cache.remove(playerId);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Boolean> hasMute(UUID playerId) {
        return CompletableFuture.supplyAsync(() -> cache.containsKey(playerId));
    }

    @Override
    public CompletableFuture<Optional<MuteData>> getMute(UUID playerId) {
        return CompletableFuture.supplyAsync(() -> Optional.ofNullable(cache.get(playerId)));
    }

    @Override
    public CompletableFuture<Void> saveAll(Collection<MuteData> mutes) {
        if (shouldFail.get() && failCount.incrementAndGet() <= maxFailures.get()) {
            return CompletableFuture.failedFuture(new RuntimeException("Simulated storage failure"));
        }
        cache.clear();
        for (MuteData mute : mutes) {
            cache.put(mute.getPlayerId(), mute);
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> close() {
        closed.set(true);
        return CompletableFuture.completedFuture(null);
    }

    // Control methods for testing
    public void setShouldFail(boolean fail) {
        shouldFail.set(fail);
        failCount.set(0);
    }

    public void setMaxFailures(int max) {
        maxFailures.set(max);
        failCount.set(0);
    }

    public void setFailOnce() {
        shouldFail.set(true);
        maxFailures.set(1);
        failCount.set(0);
    }

    public void setFailNTimes(int n) {
        shouldFail.set(true);
        maxFailures.set(n);
        failCount.set(0);
    }

    public void reset() {
        shouldFail.set(false);
        maxFailures.set(-1);
        failCount.set(0);
    }

    public Map<UUID, MuteData> getCache() {
        return cache;
    }

    public boolean isClosed() {
        return closed.get();
    }

    public int getFailCount() {
        return failCount.get();
    }
}