package com.example.dataassistant;

import com.example.dataassistant.agent.*;
import com.example.dataassistant.cache.*;
import com.example.dataassistant.query.*;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {
    @Bean public Clock clock() { return Clock.systemDefaultZone(); }

    /** Swap this for a client that calls your downstream APIs. */
    @Bean public DownstreamClient downstreamClient(Clock clock) { return new SampleDownstreamClient(clock); }

    @Bean public DataCache dataCache(DownstreamClient downstream) { return new DataCache(downstream); }

    @Bean public DataCatalog dataCatalog() { return new DataCatalog(); }

    /** POC only: everyone sees everything. Apply your real roles here before using real data. */
    @Bean public AccessPolicy accessPolicy() { return (user, record) -> true; }

    @Bean public QueryEngine queryEngine(DataCache cache, DataCatalog catalog, AccessPolicy access, Clock clock) {
        return new QueryEngine(cache, catalog, access, clock);
    }

    @Bean public Conversations conversations() { return new Conversations(); }

    @Bean public Assistant assistant(QueryEngine engine, DataCatalog catalog, DataCache cache, Clock clock,
                                     @Value("${assistant.api-key:}") String apiKey,
                                     @Value("${assistant.model}") String model,
                                     @Value("${assistant.base-url}") String baseUrl) {
        return apiKey.isBlank() ? new DemoAssistant(engine, catalog, cache)
                : new ClaudeAssistant(engine, catalog, cache, clock, apiKey, model, baseUrl);
    }
}
