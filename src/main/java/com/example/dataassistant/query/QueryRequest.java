package com.example.dataassistant.query;

import java.util.List;
import java.util.Map;

/**
 * The only thing the agent can produce: a description of a read-only query. Null means "not set".
 *
 * @param measure      count, sum, avg, min, max or list
 * @param measureField number field for sum, avg, min and max
 * @param dateField    date the period applies to; createdAt by default
 * @param period       ALL, TODAY, YESTERDAY, THIS_MONTH, LAST_MONTH, THIS_YEAR or LAST_n_DAYS/WEEKS/MONTHS/YEARS
 * @param from         custom range start (yyyy-MM-dd), instead of period
 * @param to           custom range end, inclusive
 * @param groupBy      up to two: a category field, or a date as createdAt.day/week/month/dayOfWeek
 * @param chart        auto, bar, line, pie or none
 */
public record QueryRequest(String title, String entity, String measure, String measureField, String dateField,
                           String period, String from, String to, List<String> groupBy,
                           Map<String, List<String>> filters, Integer limit, String chart) {
    public QueryRequest {
        measure = measure == null ? "count" : measure;
        dateField = dateField == null ? "createdAt" : dateField;
        period = period == null ? "ALL" : period;
        groupBy = groupBy == null ? List.of() : List.copyOf(groupBy);
        filters = filters == null ? Map.of() : Map.copyOf(filters);
        chart = chart == null ? "auto" : chart;
    }
}
