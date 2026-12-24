package com.example.dataassistant.cache;

import com.example.dataassistant.model.*;
import java.time.LocalDateTime;
import java.util.List;

/** One consistent copy of the data. A question is answered from a single snapshot, even if a refresh happens midway. */
public record CacheSnapshot(List<Affiliate> affiliates, List<Product> products, List<SalesCenter> salesCenters,
                            LocalDateTime loadedAt) {
    public CacheSnapshot {
        affiliates = List.copyOf(affiliates);
        products = List.copyOf(products);
        salesCenters = List.copyOf(salesCenters);
    }
}
