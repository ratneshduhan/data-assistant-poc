package com.example.dataassistant.agent;

import com.example.dataassistant.cache.DataCache;
import com.example.dataassistant.query.*;
import com.example.dataassistant.query.DataCatalog.*;
import java.util.*;
import java.util.regex.*;

/**
 * Runs without an API key. Keyword rules, not AI: it handles common phrasings so the rest of the flow can be demonstrated.
 * It ignores earlier questions.
 */
public class DemoAssistant implements Assistant {
    private static final Pattern WRITE = Pattern.compile("^(please |can you |could you )?(create|add|delete|remove|update|edit|change|approve|reject)\\b");
    private static final Pattern ROLLING = Pattern.compile("\\b(?:last|past|previous)\\s+(\\d{1,3}|a|one|two|three|six|twelve)\\s+(day|week|month|year)s?\\b");
    private static final Map<String, Integer> NUMBERS = Map.of("a", 1, "one", 1, "two", 2, "three", 3, "six", 6, "twelve", 12);

    private final QueryEngine engine;
    private final DataCatalog catalog;
    private final DataCache cache;

    public DemoAssistant(QueryEngine engine, DataCatalog catalog, DataCache cache) {
        this.engine = engine;
        this.catalog = catalog;
        this.cache = cache;
    }

    @Override public String mode() { return "Demo mode: keyword rules, no AI"; }

    @Override
    public Answer ask(String question, List<Turn> history, String user) {
        String q = question.toLowerCase(Locale.ROOT).strip();
        if (WRITE.matcher(q).find()) return new Answer("I can only read data. Please use the application's own screens to create, change or approve records.", List.of());
        List<QueryRequest> plan = plan(q);
        if (plan.isEmpty()) return new Answer("Demo mode didn't recognise that question. Try one of the examples, or add an API key to use AI.", List.of());

        List<QueryResult> results = plan.stream().map(p -> engine.run(p, user)).toList();
        StringBuilder text = new StringBuilder();
        for (QueryResult r : results) {
            if (results.size() == 1) text.append(r.scope()).append(".\n");
            else text.append(text.isEmpty() ? "" : "\n").append(r.title()).append(":\n");
            r.facts().forEach(f -> text.append("- ").append(f).append("\n"));
        }
        return new Answer(text.toString().strip(), results);
    }

    private List<QueryRequest> plan(String q) {
        String entity = has(q, "affiliate") ? "affiliate" : has(q, "product") ? "product" : has(q, "sale|cent(er|re)|branch") ? "sales_center" : "all";
        boolean trend = has(q, "trend|over time|pattern"), summary = has(q, "summary|summari[sz]e|overview|breakdown");
        String period = period(q);
        List<String> statuses = new ArrayList<>();
        if (has(q, "approved")) statuses.add("Approved");
        if (has(q, "pending|waiting|awaiting")) statuses.add("Pending");
        if (has(q, "rejected|declined")) statuses.add("Rejected");

        Map<String, List<String>> filters = new HashMap<>();
        Entity e = catalog.entity(entity);
        for (Field f : e.fields().values())
            if (f.type() == Type.CATEGORY && !Set.of("status", "recordType").contains(f.name())) {
                List<String> hit = catalog.values(e, f, cache.snapshot()).stream().filter(v -> has(q, Pattern.quote(v.toLowerCase(Locale.ROOT)))).toList();
                if (!hit.isEmpty()) filters.put(f.name(), hit);
            }
        String chart = has(q, "pie") ? "pie" : has(q, "line (chart|graph)") ? "line" : has(q, "bar (chart|graph)") ? "bar" : "auto";

        if (trend || summary) {
            String p = period == null ? "LAST_1_MONTHS" : period;
            String second = entity.equals("all") ? "recordType" : "status";
            List<QueryRequest> plan = new ArrayList<>();
            plan.add(query("Status of records created", entity, "count", null, "createdAt", p, entity.equals("all") ? List.of("recordType", "status") : List.of("status"), filters, null, chart));
            if (trend) {
                plan.add(query("Created over time", entity, "count", null, "createdAt", p, List.of("createdAt." + bucket(q, p), second), filters, null, "auto"));
                plan.add(query("Creation by weekday, last 12 months", entity, "count", null, "createdAt", "LAST_12_MONTHS", List.of("createdAt.dayOfWeek"), filters, null, "auto"));
            }
            return plan;
        }

        String p = period == null ? "ALL" : period;
        List<String> groupBy = new ArrayList<>();
        String dateField = statuses.size() == 1 && period != null && !has(q, "created") ? switch (statuses.get(0)) {
            case "Approved" -> "approvedAt";
            case "Rejected" -> "rejectedAt";
            default -> "createdAt";
        } : "createdAt";
        if (has(q, "weekday|day of the week|(which|what) day|(mon|tues|wednes|thurs|fri|satur|sun)day")) groupBy.add(dateField + ".dayOfWeek");
        else if (has(q, "daily|weekly|monthly|(per|by|each|every) (day|week|month)")) groupBy.add(dateField + "." + bucket(q, p));
        for (Field f : e.fields().values())
            if (f.type() == Type.CATEGORY && groupBy.size() < 2 && has(q, "(by|per|each|which|every) " + f.label().toLowerCase(Locale.ROOT))) groupBy.add(f.name());
        if (has(q, "who created|by (user|creator)") && groupBy.size() < 2 && !groupBy.contains("createdBy")) groupBy.add("createdBy");
        if (statuses.size() > 1 && groupBy.size() < 2 && !groupBy.contains("status")) groupBy.add("status");
        if (!statuses.isEmpty()) filters.put("status", statuses);

        String measure = "count", measureField = null;
        if (has(q, "how long|(approval|decision) time|days to")) { measure = "avg"; measureField = "decisionDays"; if (has(q, "approv") && statuses.isEmpty()) filters.put("status", List.of("Approved")); }
        else if (entity.equals("product") && has(q, "price")) {
            measure = has(q, "highest|max") ? "max" : has(q, "lowest|min") ? "min" : "avg";
            measureField = "price";
        } else if (groupBy.isEmpty() && has(q, "list|latest|newest|recent|show me")) measure = "list";

        boolean understood = !entity.equals("all") || !statuses.isEmpty() || !groupBy.isEmpty() || measureField != null || has(q, "record");
        return understood ? List.of(query(null, entity, measure, measureField, dateField, p, groupBy, filters, null, chart)) : List.of();
    }

    private static String period(String q) {
        Matcher m = ROLLING.matcher(q);
        if (m.find()) return "LAST_" + (NUMBERS.containsKey(m.group(1)) ? NUMBERS.get(m.group(1)) : Integer.valueOf(m.group(1))) + "_" + m.group(2).toUpperCase(Locale.ROOT) + "S";
        if (has(q, "yesterday")) return "YESTERDAY";
        if (has(q, "today")) return "TODAY";
        if (has(q, "this month")) return "THIS_MONTH";
        if (has(q, "last month|previous month")) return "LAST_MONTH";
        if (has(q, "this year")) return "THIS_YEAR";
        m = Pattern.compile("\\b(?:last|past) (week|month|year)\\b").matcher(q);
        return m.find() ? "LAST_1_" + m.group(1).toUpperCase(Locale.ROOT) + "S" : null;
    }

    private static String bucket(String q, String period) {
        if (has(q, "daily|(per|by|each|every) day")) return "day";
        if (has(q, "weekly|(per|by|each|every) week")) return "week";
        if (has(q, "monthly|(per|by|each|every) month")) return "month";
        if (period.matches("LAST_\\d_DAYS|LAST_1[0-4]_DAYS|LAST_[12]_WEEKS")) return "day";
        return period.matches("LAST_[123]_MONTHS|LAST_\\d+_WEEKS|LAST_\\d\\d_DAYS|LAST_MONTH|THIS_MONTH") ? "week" : "month";
    }

    private static boolean has(String q, String regex) { return Pattern.compile("\\b(" + regex + ")").matcher(q).find(); }

    private static QueryRequest query(String title, String entity, String measure, String measureField, String dateField, String period,
                                      List<String> groupBy, Map<String, List<String>> filters, Integer limit, String chart) {
        return new QueryRequest(title, entity, measure, measureField, dateField, period, null, null, groupBy, filters, limit, chart);
    }
}
