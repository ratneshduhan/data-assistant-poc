package com.example.dataassistant.query;

import java.util.List;

/**
 * @param facts plain-language findings computed in Java, so the agent never has to do arithmetic
 * @param total records matched (or the overall sum/average), before any row limit
 */
public record QueryResult(String title, String scope, List<Column> columns, List<List<Object>> rows, Double total,
                          Double previousTotal, int matched, boolean truncated, Chart chart, List<String> facts,
                          String asOf, QueryRequest query) {
    public record Column(String label, boolean numeric) {}
    public record Chart(String type, List<String> labels, List<Series> series, String valueLabel) {}
    public record Series(String name, List<Double> values) {}
}
