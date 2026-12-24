package com.example.dataassistant.cache;

import com.example.dataassistant.model.*;
import java.time.*;
import java.util.*;

/** Made-up data for the last 12 months. Sales centers are deliberately created mostly on Thursdays. */
public class SampleDownstreamClient implements DownstreamClient {
    private static final Map<String, String[]> CITIES = new TreeMap<>(Map.of(
            "North", new String[]{"Delhi", "Chandigarh", "Jaipur", "Lucknow"},
            "South", new String[]{"Bengaluru", "Chennai", "Hyderabad", "Kochi"},
            "East", new String[]{"Kolkata", "Bhubaneswar", "Guwahati"},
            "West", new String[]{"Mumbai", "Pune", "Ahmedabad", "Surat"}));
    private static final String[] USERS = {"asha", "ravi", "meera", "john"};
    private static final String[] TIERS = {"Gold", "Silver", "Bronze"};
    private static final String[] CATEGORIES = {"Insurance", "Loans", "Cards", "Savings"};
    private static final String[] FIRST = {"Sunrise", "Bluepeak", "Northline", "Greenfield", "Silveroak", "Citywide", "Lotus", "Harbour"};
    private static final String[] LAST = {"Partners", "Traders", "Associates", "Services", "Agency"};

    private final Clock clock;

    public SampleDownstreamClient(Clock clock) { this.clock = clock; }

    @Override
    public CacheSnapshot loadAll() {
        LocalDateTime now = LocalDateTime.now(clock);
        Random r = new Random(42);
        List<Affiliate> affiliates = new ArrayList<>();
        List<Product> products = new ArrayList<>();
        List<SalesCenter> centers = new ArrayList<>();

        for (LocalDate d = now.toLocalDate().minusYears(1).plusDays(1); !d.isAfter(now.toLocalDate()); d = d.plusDays(1)) {
            boolean weekend = d.getDayOfWeek().getValue() > 5;
            for (int i = count(r, weekend ? 0.05 : 0.45); i > 0; i--) {
                Stamp s = stamp(r, d, now);
                String name = pick(r, FIRST) + " " + pick(r, LAST), id = "AFF-" + (1001 + affiliates.size());
                if (s != null) affiliates.add(new Affiliate(id, name, pick(r, TIERS), region(r),
                        id.toLowerCase() + "@example.com", s.status, pick(r, USERS), s.created, s.decided));
            }
            for (int i = count(r, weekend ? 0.05 : 0.7); i > 0; i--) {
                Stamp s = stamp(r, d, now);
                String category = pick(r, CATEGORIES);
                if (s != null) products.add(new Product("PRD-" + (2001 + products.size()),
                        pick(r, FIRST) + " " + category, category, 500 + r.nextInt(96) * 100, region(r),
                        s.status, pick(r, USERS), s.created, s.decided));
            }
            double rate = weekend ? 0.05 : d.getDayOfWeek() == DayOfWeek.THURSDAY ? 2.6 : 0.6;
            for (int i = count(r, rate); i > 0; i--) {
                Stamp s = stamp(r, d, now);
                String region = region(r), city = pick(r, CITIES.get(region));
                if (s != null) centers.add(new SalesCenter("SC-" + (3001 + centers.size()),
                        city + " Center " + (1 + r.nextInt(90)), city, region, s.status, pick(r, USERS), s.created, s.decided));
            }
        }
        return new CacheSnapshot(affiliates, products, centers, now);
    }

    private record Stamp(LocalDateTime created, Status status, LocalDateTime decided) {}

    private static Stamp stamp(Random r, LocalDate day, LocalDateTime now) {
        LocalDateTime created = day.atTime(9 + r.nextInt(9), r.nextInt(60));
        LocalDateTime decided = created.plusHours(6 + r.nextInt(260));
        Status status = r.nextDouble() < 0.84 ? Status.APPROVED : Status.REJECTED;
        if (created.isAfter(now)) return null;
        return decided.isAfter(now) ? new Stamp(created, Status.PENDING, null) : new Stamp(created, status, decided);
    }

    private static int count(Random r, double mean) {
        return (int) mean + (r.nextDouble() < mean - (int) mean ? 1 : 0);
    }

    private static String region(Random r) { return pick(r, CITIES.keySet().toArray(new String[0])); }

    private static String pick(Random r, String[] values) { return values[r.nextInt(values.length)]; }
}
