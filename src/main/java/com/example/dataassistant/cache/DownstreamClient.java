package com.example.dataassistant.cache;

/** Replace the sample implementation with one that calls your downstream APIs (or reads your existing cache). */
public interface DownstreamClient {
    CacheSnapshot loadAll();
}
