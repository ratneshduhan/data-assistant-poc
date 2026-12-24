package com.example.dataassistant.query;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.regex.*;

/** Inclusive dates; null means open-ended. The previous range is the comparable one just before it, if there is one. */
record DateRange(LocalDate from, LocalDate to, LocalDate previousFrom, LocalDate previousTo) {
    private static final Pattern ROLLING = Pattern.compile("LAST_(\\d{1,3})_(DAY|WEEK|MONTH|YEAR)S?");

    static DateRange of(QueryRequest q, LocalDate today) {
        if (q.from() != null || q.to() != null) {
            LocalDate from = parse(q.from()), to = q.to() == null ? today : parse(q.to());
            if (from == null) return new DateRange(null, to, null, null);
            if (from.isAfter(to)) throw new InvalidQueryException("'from' must not be after 'to'");
            return withPrevious(from, to, from.minusDays(ChronoUnit.DAYS.between(from, to) + 1));
        }
        switch (q.period()) {
            case "ALL": return new DateRange(null, null, null, null);
            case "TODAY": return withPrevious(today, today, today.minusDays(1));
            case "YESTERDAY": return withPrevious(today.minusDays(1), today.minusDays(1), today.minusDays(2));
            case "THIS_MONTH": return new DateRange(today.withDayOfMonth(1), today, null, null);
            case "THIS_YEAR": return new DateRange(today.withDayOfYear(1), today, null, null);
            case "LAST_MONTH": {
                LocalDate first = today.withDayOfMonth(1).minusMonths(1);
                return withPrevious(first, first.plusMonths(1).minusDays(1), first.minusMonths(1));
            }
            default:
        }
        Matcher m = ROLLING.matcher(q.period());
        if (!m.matches() || Integer.parseInt(m.group(1)) == 0) throw new InvalidQueryException("Unknown period '" + q.period()
                + "'. Use ALL, TODAY, YESTERDAY, THIS_MONTH, LAST_MONTH, THIS_YEAR or LAST_n_DAYS/WEEKS/MONTHS/YEARS");
        int n = Integer.parseInt(m.group(1));
        ChronoUnit unit = ChronoUnit.valueOf(m.group(2) + "S");
        LocalDate from = today.minus(n, unit).plusDays(1);
        return withPrevious(from, today, today.minus(2L * n, unit).plusDays(1));
    }

    boolean contains(LocalDate d) { return within(d, from, to); }

    boolean previousContains(LocalDate d) { return previousFrom != null && within(d, previousFrom, previousTo); }

    boolean bounded() { return from != null || to != null; }

    private static boolean within(LocalDate d, LocalDate a, LocalDate b) {
        return (a == null || !d.isBefore(a)) && (b == null || !d.isAfter(b));
    }

    private static DateRange withPrevious(LocalDate from, LocalDate to, LocalDate previousFrom) {
        return new DateRange(from, to, previousFrom, from.minusDays(1));
    }

    private static LocalDate parse(String s) {
        try {
            return s == null ? null : LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            throw new InvalidQueryException("Dates must look like 2026-12-31, got '" + s + "'");
        }
    }
}
