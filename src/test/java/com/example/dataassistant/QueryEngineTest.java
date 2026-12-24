package com.example.dataassistant;

import static org.junit.jupiter.api.Assertions.*;

import com.example.dataassistant.cache.*;
import com.example.dataassistant.model.*;
import com.example.dataassistant.query.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class QueryEngineTest {
    // Thursday 24 December 2026, 6 pm
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-24T18:00:00Z"), ZoneOffset.UTC);
    final DataCache cache = new DataCache(new SampleDownstreamClient(CLOCK));
    final DataCatalog catalog = new DataCatalog();
    final QueryEngine engine = new QueryEngine(cache, catalog, (u, r) -> true, CLOCK);

    static QueryRequest q(String entity, String measure, String field, String dateField, String period, List<String> groupBy, Map<String, List<String>> filters) {
        return new QueryRequest(null, entity, measure, field, dateField, period, null, null, groupBy, filters, null, null);
    }

    @Test void countsMatchAPlainLoopOverTheCache() {
        int expected = 0;
        for (Affiliate a : cache.snapshot().affiliates())
            if (a.status() == Status.APPROVED && !a.decidedAt().toLocalDate().isBefore(LocalDate.of(2026, 11, 1))
                    && !a.decidedAt().toLocalDate().isAfter(LocalDate.of(2026, 11, 30))) expected++;
        assertTrue(expected > 0);
        assertEquals(expected, engine.run(q("affiliate", "count", null, "approvedAt", "LAST_MONTH", null, null), "u").matched());
    }

    @Test void groupsAddUpToTheTotal() {
        QueryResult r = engine.run(q("all", "count", null, null, "LAST_1_MONTHS", List.of("recordType", "status"), null), "u");
        double sum = r.rows().stream().mapToDouble(row -> (Double) row.get(row.size() - 1)).sum();
        assertEquals(r.total(), sum);
        assertTrue(r.scope().contains("25 Nov 2026 to 24 Dec 2026"), r.scope());
    }

    @Test void findsTheThursdayPattern() {
        QueryResult r = engine.run(q("sales_center", "count", null, null, "LAST_12_MONTHS", List.of("createdAt.dayOfWeek"), null), "u");
        assertEquals(7, r.rows().size());
        assertTrue(r.facts().stream().anyMatch(f -> f.startsWith("Highest: Thursday")), r.facts().toString());
        assertTrue(r.facts().stream().anyMatch(f -> f.startsWith("Thursday was the busiest weekday in")), r.facts().toString());
    }

    @Test void emptyDaysShowAsZeroAndThePeriodIsComplete() {
        QueryResult r = engine.run(q("affiliate", "count", null, null, "LAST_30_DAYS", List.of("createdAt.day"), null), "u");
        assertEquals(30, r.rows().size());
        assertTrue(r.rows().stream().anyMatch(row -> row.get(1).equals(0.0)));
    }

    @Test void averageMatchesAPlainLoop() {
        double avg = cache.snapshot().products().stream().mapToDouble(Product::price).average().orElseThrow();
        assertEquals(avg, engine.run(q("product", "avg", "price", null, "ALL", null, null), "u").total(), 0.051);
    }

    @Test void noComparisonWithoutEnoughHistory() {
        assertNull(engine.run(q("product", "count", null, null, "LAST_12_MONTHS", null, null), "u").previousTotal());
        assertNotNull(engine.run(q("product", "count", null, null, "LAST_1_MONTHS", null, null), "u").previousTotal());
    }

    @Test void accessPolicyRunsBeforeCounting() {
        QueryEngine northOnly = new QueryEngine(cache, catalog, (u, r) -> r.region().equals("North"), CLOCK);
        QueryResult r = northOnly.run(q("product", "count", null, null, "ALL", List.of("region"), null), "u");
        assertEquals(1, r.rows().size());
        assertEquals("North", r.rows().get(0).get(0));
    }

    @Test void rejectsAnythingOutsideTheCatalog() {
        assertThrows(InvalidQueryException.class, () -> engine.run(q("user", "count", null, null, "ALL", null, null), "u"));
        assertThrows(InvalidQueryException.class, () -> engine.run(q("affiliate", "count", null, null, "ALL", List.of("contactEmail"), null), "u"));
        assertThrows(InvalidQueryException.class, () -> engine.run(q("affiliate", "count", null, null, "LAST_WHILE", null, null), "u"));
        assertThrows(InvalidQueryException.class, () -> engine.run(q("affiliate", "count", null, null, "ALL", null, Map.of("region", List.of("Mars"))), "u"));
    }

    @Test void listsNeverContainTheEmail() {
        QueryResult r = engine.run(q("affiliate", "list", null, null, "ALL", null, null), "u");
        assertEquals(20, r.rows().size());
        assertFalse(r.rows().toString().contains("@"));
    }
}
