package com.example.dataassistant.cache;

/** In-memory cache. Refresh builds a new snapshot and swaps it in, so readers never see half-loaded data. */
public class DataCache {
    private final DownstreamClient downstream;
    private volatile CacheSnapshot snapshot;

    public DataCache(DownstreamClient downstream) {
        this.downstream = downstream;
        refresh();
    }

    public CacheSnapshot snapshot() { return snapshot; }

    public synchronized CacheSnapshot refresh() {
        snapshot = downstream.loadAll();
        return snapshot;
    }
}
