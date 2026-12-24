package com.example.dataassistant.query;

import com.example.dataassistant.cache.*;
import com.example.dataassistant.model.BusinessRecord;
import com.example.dataassistant.query.DataCatalog.*;
import com.example.dataassistant.query.QueryResult.*;
import java.time.*;
import java.time.format.*;
import java.time.temporal.*;
import java.util.*;
import java.util.function.*;
import java.util.stream.*;

/** Checks a QueryRequest against the catalog, then runs it over one cache snapshot with streams. */
public class QueryEngine {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter SHORT_DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final Set<String> MEASURES = Set.of("count", "sum", "avg", "min", "max", "list");
    private static final Set<String> CHARTS = Set.of("auto", "bar", "line", "pie", "none");
    private static final List<String> BUCKETS = List.of("day", "week", "month", "dayOfWeek");
    private static final int MAX_ROWS = 100, MAX_SERIES = 6;

    private final DataCache cache;
    private final DataCatalog catalog;
    private final AccessPolicy access;
    private final Clock clock;

    public QueryEngine(DataCache cache, DataCatalog catalog, AccessPolicy access, Clock clock) {
        this.cache = cache;
        this.catalog = catalog;
        this.access = access;
        this.clock = clock;
    }

    /** One way to split records. Keys sort naturally; labels are what people see. */
    private record Dimension(String label, String bucket, Function<BusinessRecord, Comparable<?>> key) {
        boolean isTime() { return bucket != null && !bucket.equals("dayOfWeek"); }
        boolean isWeekday() { return "dayOfWeek".equals(bucket); }

        String show(Comparable<?> k) {
            if (k instanceof DayOfWeek d) return d.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
            if (k instanceof LocalDate d) return bucket.equals("month") ? d.format(MONTH)
                    : bucket.equals("week") ? "Week of " + d.format(SHORT_DAY) : d.format(DAY);
            return k.toString();
        }
    }

    public QueryResult run(QueryRequest q, String user) {
        CacheSnapshot snapshot = cache.snapshot();
        Entity entity = catalog.entity(q.entity());
        if (!MEASURES.contains(q.measure())) throw new InvalidQueryException("Unknown measure '" + q.measure() + "'. Use one of " + MEASURES);
        if (!CHARTS.contains(q.chart())) throw new InvalidQueryException("Unknown chart '" + q.chart() + "'. Use one of " + CHARTS);
        if (q.limit() != null && q.limit() < 1) throw new InvalidQueryException("limit must be 1 or more");
        Field dateField = field(entity, q.dateField(), Type.DATE);
        DateRange range = DateRange.of(q, LocalDate.now(clock));

        List<BusinessRecord> visible = filter(entity, q, snapshot, user);
        // A named date such as approvedAt means "records that have that date", even with no period.
        boolean needsDate = range.bounded() || !q.dateField().equals("createdAt");
        List<BusinessRecord> matched = !needsDate ? visible : visible.stream()
                .filter(r -> date(dateField, r) != null && range.contains(date(dateField, r))).toList();
        String scope = scope(entity, q, dateField, range);
        String title = q.title() == null || q.title().isBlank() ? scope : q.title();

        if (q.measure().equals("list")) return list(q, entity, dateField, matched, title, scope, snapshot);

        ToDoubleFunction<BusinessRecord> value = null;
        String valueLabel = entity.name().equals("all") ? "Records" : entity.label();
        if (!q.measure().equals("count")) {
            Field f = field(entity, q.measureField(), Type.NUMBER);
            matched = matched.stream().filter(r -> f.getter().apply(r) != null).toList();
            value = r -> ((Number) f.getter().apply(r)).doubleValue();
            valueLabel = Map.of("sum", "Total ", "avg", "Average ", "min", "Lowest ", "max", "Highest ").get(q.measure())
                    + f.label().toLowerCase(Locale.ROOT);
        }
        return aggregate(q, entity, dateField, range, visible, matched, value, valueLabel, title, scope, snapshot);
    }

    private QueryResult aggregate(QueryRequest q, Entity entity, Field dateField, DateRange range, List<BusinessRecord> visible,
                                  List<BusinessRecord> matched, ToDoubleFunction<BusinessRecord> value, String valueLabel,
                                  String title, String scope, CacheSnapshot snapshot) {
        if (q.groupBy().size() > 2) throw new InvalidQueryException("groupBy takes at most two fields");
        List<Dimension> dims = new ArrayList<>(q.groupBy().stream().map(g -> dimension(entity, g)).toList());
        if (dims.size() == 2 && !dims.get(0).isTime() && dims.get(1).isTime()) Collections.reverse(dims);

        boolean count = value == null;
        Double total = measure(q.measure(), matched, value);
        Double previous = count && range.previousFrom() != null && covers(visible, dateField, range.previousFrom())
                ? (double) visible.stream().filter(r -> date(dateField, r) != null && range.previousContains(date(dateField, r))).count() : null;

        List<Column> columns = new ArrayList<>();
        List<List<Object>> rows = new ArrayList<>();
        List<String> facts = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        List<Series> series = new ArrayList<>();
        boolean truncated = false;

        facts.add(count ? "Total: " + matched.size() : valueLabel + ": " + show(total) + " across " + matched.size() + " records");
        if (previous != null) facts.add(comparison(matched.size(), previous, range));

        if (dims.isEmpty()) {
            columns.add(new Column(valueLabel, true));
            rows.add(Collections.singletonList(total));
        } else {
            Dimension x = dims.get(0);
            Map<Comparable<?>, List<BusinessRecord>> groups = group(matched, x);
            if (count) fillGaps(groups, x, range);
            List<Comparable<?>> keys = new ArrayList<>(groups.keySet());
            Map<Comparable<?>, Double> values = new HashMap<>();
            keys.forEach(k -> values.put(k, measure(q.measure(), groups.get(k), value)));
            if (x.bucket() == null) keys.sort(Comparator.comparing(values::get, Comparator.nullsLast(Comparator.reverseOrder())));
            facts.addAll(highlights(x, keys, values, total, count, matched, dateField, range));

            int max = Math.min(q.limit() == null ? MAX_ROWS : q.limit(), MAX_ROWS);
            if (keys.size() > max) {
                truncated = true;
                facts.add("Showing " + max + " of " + keys.size() + " groups");
                keys = x.isTime() ? keys.subList(keys.size() - max, keys.size()) : keys.subList(0, max);
            }
            keys.forEach(k -> labels.add(x.show(k)));
            columns.add(new Column(x.label(), false));

            if (dims.size() == 1) {
                columns.add(new Column(valueLabel, true));
                if (count) columns.add(new Column("Share %", true));
                for (Comparable<?> k : keys) {
                    List<Object> row = new ArrayList<>(Arrays.asList(x.show(k), values.get(k)));
                    if (count) row.add(total == 0 ? 0.0 : round(values.get(k) * 100 / total));
                    rows.add(row);
                }
                series.add(new Series(valueLabel, keys.stream().map(values::get).toList()));
            } else {
                Dimension y = dims.get(1);
                List<Comparable<?>> seriesKeys = new ArrayList<>(group(matched, y).keySet());
                if (seriesKeys.size() > MAX_SERIES) throw new InvalidQueryException("Second groupBy '" + q.groupBy().get(1)
                        + "' has " + seriesKeys.size() + " values; choose one with " + MAX_SERIES + " or fewer, or filter it");
                seriesKeys.forEach(s -> columns.add(new Column(y.show(s), true)));
                if (count) columns.add(new Column("Total", true));
                Map<Comparable<?>, List<Double>> perSeries = new LinkedHashMap<>();
                for (Comparable<?> k : keys) {
                    Map<Comparable<?>, List<BusinessRecord>> split = group(groups.get(k), y);
                    List<Object> row = new ArrayList<>(List.of(x.show(k)));
                    for (Comparable<?> s : seriesKeys) {
                        Double v = measure(q.measure(), split.getOrDefault(s, List.of()), value);
                        row.add(v);
                        perSeries.computeIfAbsent(s, z -> new ArrayList<>()).add(v);
                    }
                    if (count) row.add(values.get(k));
                    rows.add(row);
                }
                perSeries.forEach((s, v) -> series.add(new Series(y.show(s), v)));
                if (count) group(matched, y).forEach((s, list) -> facts.add(y.show(s) + ": " + list.size() + " of " + matched.size()));
            }
        }
        Chart chart = chart(q, dims, labels, series, valueLabel);
        return new QueryResult(title, scope, columns, rows, total, previous, matched.size(), truncated, chart, facts,
                snapshot.loadedAt().format(STAMP), q);
    }

    private QueryResult list(QueryRequest q, Entity entity, Field dateField, List<BusinessRecord> matched, String title,
                             String scope, CacheSnapshot snapshot) {
        int max = Math.min(q.limit() == null ? 20 : q.limit(), MAX_ROWS);
        List<Field> shown = entity.fields().values().stream().filter(f -> !Set.of("rejectedAt", "decisionDays").contains(f.name())).toList();
        List<List<Object>> rows = matched.stream()
                .sorted(Comparator.comparing((BusinessRecord r) -> (LocalDateTime) dateField.getter().apply(r), Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(max)
                .map(r -> shown.stream().map(f -> cell(f.getter().apply(r))).toList()).toList();
        List<String> facts = List.of(matched.size() + " records match; showing the latest " + rows.size());
        return new QueryResult(title, scope, shown.stream().map(f -> new Column(f.label(), f.type() == Type.NUMBER)).toList(),
                rows, (double) matched.size(), null, matched.size(), matched.size() > rows.size(), null, facts,
                snapshot.loadedAt().format(STAMP), q);
    }

    private List<BusinessRecord> filter(Entity entity, QueryRequest q, CacheSnapshot snapshot, String user) {
        Stream<BusinessRecord> s = entity.source().apply(snapshot).stream().map(r -> (BusinessRecord) r).filter(r -> access.canSee(user, r));
        for (var e : q.filters().entrySet()) {
            Field f = field(entity, e.getKey(), Type.CATEGORY);
            List<String> known = catalog.values(entity, f, snapshot);
            for (String v : e.getValue())
                if (known.stream().noneMatch(v::equalsIgnoreCase))
                    throw new InvalidQueryException("No " + f.name() + " called '" + v + "'. Known values: " + known);
            s = s.filter(r -> f.getter().apply(r) != null && e.getValue().stream().anyMatch(f.getter().apply(r).toString()::equalsIgnoreCase));
        }
        return s.toList();
    }

    private Field field(Entity entity, String name, Type type) {
        Field f = name == null ? null : entity.fields().get(name);
        if (f == null || f.type() != type) throw new InvalidQueryException("'" + name + "' is not a " + type.name().toLowerCase(Locale.ROOT)
                + " field of " + entity.name() + ". Use one of "
                + entity.fields().values().stream().filter(x -> x.type() == type).map(Field::name).toList());
        return f;
    }

    private Dimension dimension(Entity entity, String spec) {
        int dot = spec.indexOf('.');
        if (dot < 0) {
            Field f = field(entity, spec, Type.CATEGORY);
            return new Dimension(f.label(), null, r -> f.getter().apply(r) == null ? null : f.getter().apply(r).toString());
        }
        Field f = field(entity, spec.substring(0, dot), Type.DATE);
        String bucket = spec.substring(dot + 1);
        if (!BUCKETS.contains(bucket)) throw new InvalidQueryException("Unknown date bucket '" + bucket + "'. Use one of " + BUCKETS);
        String label = Map.of("day", "Day", "week", "Week", "month", "Month", "dayOfWeek", "Weekday").get(bucket);
        return new Dimension(label, bucket, r -> date(f, r) == null ? null : bucket(date(f, r), bucket));
    }

    private static Comparable<?> bucket(LocalDate d, String bucket) {
        return switch (bucket) {
            case "day" -> d;
            case "week" -> d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case "month" -> d.withDayOfMonth(1);
            default -> d.getDayOfWeek();
        };
    }

    private static Map<Comparable<?>, List<BusinessRecord>> group(List<BusinessRecord> records, Dimension d) {
        Map<Comparable<?>, List<BusinessRecord>> m = new TreeMap<>();
        for (BusinessRecord r : records) {
            Comparable<?> k = d.key().apply(r);
            if (k != null) m.computeIfAbsent(k, x -> new ArrayList<>()).add(r);
        }
        return m;
    }

    /** Days, weeks or months with nothing in them must show as zero, or a trend is misleading. */
    private static void fillGaps(Map<Comparable<?>, List<BusinessRecord>> groups, Dimension x, DateRange range) {
        if (x.isWeekday()) for (DayOfWeek d : DayOfWeek.values()) groups.putIfAbsent(d, List.of());
        if (!x.isTime() || groups.isEmpty()) return;
        LocalDate first = (LocalDate) ((TreeMap<Comparable<?>, ?>) groups).firstKey(), last = (LocalDate) ((TreeMap<Comparable<?>, ?>) groups).lastKey();
        if (range.from() != null && range.from().isBefore(first)) first = (LocalDate) bucket(range.from(), x.bucket());
        if (range.to() != null && range.to().isAfter(last)) last = (LocalDate) bucket(range.to(), x.bucket());
        ChronoUnit unit = x.bucket().equals("day") ? ChronoUnit.DAYS : x.bucket().equals("week") ? ChronoUnit.WEEKS : ChronoUnit.MONTHS;
        for (LocalDate d = first; !d.isAfter(last); d = d.plus(1, unit)) groups.putIfAbsent(d, List.of());
    }

    private static Double measure(String measure, List<BusinessRecord> records, ToDoubleFunction<BusinessRecord> value) {
        if (measure.equals("count")) return (double) records.size();
        if (records.isEmpty()) return null;
        DoubleSummaryStatistics s = records.stream().mapToDouble(value).summaryStatistics();
        return round(switch (measure) {
            case "sum" -> s.getSum();
            case "avg" -> s.getAverage();
            case "min" -> s.getMin();
            default -> s.getMax();
        });
    }

    private List<String> highlights(Dimension x, List<Comparable<?>> keys, Map<Comparable<?>, Double> values, Double total, boolean count,
                                    List<BusinessRecord> matched, Field dateField, DateRange range) {
        List<String> out = new ArrayList<>();
        Comparable<?> top = keys.stream().filter(k -> values.get(k) != null).max(Comparator.comparing(values::get)).orElse(null);
        if (top == null || values.get(top) == 0) return out;
        long ties = keys.stream().filter(k -> values.get(top).equals(values.get(k))).count();
        String share = count && total > 0 ? " (" + show(round(values.get(top) * 100 / total)) + "%)" : "";
        out.add(ties > 1 ? ties + " groups tie for highest at " + show(values.get(top))
                : "Highest: " + x.show(top) + " with " + show(values.get(top)) + share);
        if (x.isWeekday() && count && ties == 1) {
            // Does the winning weekday lead in most months, or did one busy month decide it?
            Map<YearMonth, Map<Comparable<?>, Long>> months = matched.stream().collect(Collectors.groupingBy(
                    r -> YearMonth.from(date(dateField, r) == null ? r.createdAt().toLocalDate() : date(dateField, r)),
                    Collectors.groupingBy(r -> (Comparable<?>) x.key().apply(r), Collectors.counting())));
            if (months.size() >= 3) {
                long led = months.values().stream().filter(m -> m.getOrDefault(top, 0L) > 0
                        && m.entrySet().stream().allMatch(e -> e.getKey().equals(top) || e.getValue() < m.get(top))).count();
                out.add(x.show(top) + " was the busiest weekday in " + led + " of " + months.size() + " calendar months");
            } else out.add("Short period: each weekday occurs only a few times, so treat this pattern as a hint");
        }
        return out;
    }

    private static String comparison(int now, double before, DateRange range) {
        String when = "previous period (" + range.previousFrom().format(DAY) + " to " + range.previousTo().format(DAY) + ")";
        if (before == 0) return "None in the " + when;
        double change = round((now - before) * 100 / before);
        return (change == 0 ? "Same as" : (change > 0 ? "Up " : "Down ") + show(Math.abs(change)) + "% from " + show(before) + " in") + " the " + when;
    }

    /** Without data that far back, a comparison would wrongly look like growth. */
    private static boolean covers(List<BusinessRecord> records, Field f, LocalDate from) {
        return records.stream().map(BusinessRecord::createdAt).min(Comparator.naturalOrder())
                .map(first -> !first.toLocalDate().isAfter(from.plusDays(7))).orElse(false);
    }

    private static Chart chart(QueryRequest q, List<Dimension> dims, List<String> labels, List<Series> series, String valueLabel) {
        if (dims.isEmpty() || q.chart().equals("none") || labels.size() < 2) return null;
        String type = q.chart();
        if (type.equals("auto")) type = dims.get(0).isTime() && dims.size() == 1 ? "line" : "bar";
        // A pie cannot show two splits, averages or many slices.
        if (type.equals("pie") && (dims.size() > 1 || !q.measure().equals("count") || labels.size() > MAX_SERIES)) type = "bar";
        if (type.equals("bar") && dims.size() > 1 && q.measure().equals("count")) type = "stacked";
        return new Chart(type, labels, series, valueLabel);
    }

    private static String scope(Entity entity, QueryRequest q, Field dateField, DateRange range) {
        StringBuilder s = new StringBuilder(entity.label());
        new TreeMap<>(q.filters()).forEach((k, v) -> s.append(", ").append(k).append(" ").append(String.join(" or ", v)));
        String verb = dateField.label().toLowerCase(Locale.ROOT);
        if (range.from() == null && range.to() == null) return s.append(", ").append(q.dateField().equals("createdAt") ? "all dates" : verb + " on any date").toString();
        if (range.from() == null) return s.append(", ").append(verb).append(" up to ").append(range.to().format(DAY)).toString();
        return s.append(", ").append(verb).append(" ").append(range.from().format(DAY))
                .append(range.from().equals(range.to()) ? "" : " to " + range.to().format(DAY)).toString();
    }

    private static LocalDate date(Field f, BusinessRecord r) {
        LocalDateTime t = (LocalDateTime) f.getter().apply(r);
        return t == null ? null : t.toLocalDate();
    }

    private static Object cell(Object v) {
        return v == null ? "" : v instanceof LocalDateTime t ? t.format(STAMP) : v;
    }

    private static double round(double v) { return Math.round(v * 10) / 10.0; }

    private static String show(Double v) {
        return v == null ? "none" : v == Math.rint(v) ? String.format(Locale.ENGLISH, "%,.0f", v) : String.format(Locale.ENGLISH, "%,.1f", v);
    }
}
