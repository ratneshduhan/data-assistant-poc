package com.example.dataassistant.query;

import com.example.dataassistant.cache.CacheSnapshot;
import com.example.dataassistant.model.*;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.*;

/**
 * Everything the assistant is allowed to ask about, in business terms.
 * A field that is not listed here cannot be queried. To add an entity or a field, add it here only.
 */
public class DataCatalog {
    public enum Type { CATEGORY, DATE, NUMBER, TEXT }

    public record Field(String name, String label, String description, Type type, Function<BusinessRecord, Object> getter) {}

    public record Entity(String name, String label, String description, Map<String, Field> fields,
                         Function<CacheSnapshot, List<? extends BusinessRecord>> source) {}

    private final Map<String, Entity> entities = new LinkedHashMap<>();

    public DataCatalog() {
        add("affiliate", "Affiliates", "Partner companies", CacheSnapshot::affiliates,
                field("tier", "Tier", "Partner tier", Type.CATEGORY, r -> ((Affiliate) r).tier()));
        add("product", "Products", "Products offered", CacheSnapshot::products,
                field("category", "Category", "Product category", Type.CATEGORY, r -> ((Product) r).category()),
                field("price", "Price", "Price in rupees", Type.NUMBER, r -> ((Product) r).price()));
        add("sales_center", "Sales centers", "Sales centers, also called centres, branches or just 'sales'", CacheSnapshot::salesCenters,
                field("city", "City", "City", Type.CATEGORY, r -> ((SalesCenter) r).city()));
        add("all", "All records", "Affiliates, products and sales centers together; group by recordType to compare them",
                s -> Stream.of(s.affiliates(), s.products(), s.salesCenters()).flatMap(List::stream).toList(),
                field("recordType", "Record type", "Affiliate, Product or Sales center", Type.CATEGORY, DataCatalog::recordType));
    }

    public Collection<Entity> entities() { return entities.values(); }

    public Entity entity(String name) {
        Entity e = name == null ? null : entities.get(name);
        if (e == null) throw new InvalidQueryException("Unknown entity '" + name + "'. Use one of " + entities.keySet());
        return e;
    }

    /** Distinct values of a category field, so the agent knows what it can filter on. */
    public List<String> values(Entity e, Field f, CacheSnapshot s) {
        return e.source().apply(s).stream().map(f.getter()).filter(Objects::nonNull).map(Object::toString).distinct().sorted().toList();
    }

    private void add(String name, String label, String description,
                     Function<CacheSnapshot, List<? extends BusinessRecord>> source, Field... extra) {
        Map<String, Field> fields = new LinkedHashMap<>();
        for (Field f : List.of(
                field("id", "ID", "Record ID", Type.TEXT, BusinessRecord::id),
                field("name", "Name", "Record name", Type.TEXT, BusinessRecord::name)))
            fields.put(f.name(), f);
        for (Field f : extra) fields.put(f.name(), f);
        for (Field f : List.of(
                field("region", "Region", "Region", Type.CATEGORY, BusinessRecord::region),
                field("status", "Status", "Approval status now", Type.CATEGORY, r -> title(r.status())),
                field("createdBy", "Created by", "User who created it", Type.CATEGORY, BusinessRecord::createdBy),
                field("createdAt", "Created", "When it was created", Type.DATE, BusinessRecord::createdAt),
                field("approvedAt", "Approved", "When it was approved; empty unless approved", Type.DATE,
                        r -> r.status() == Status.APPROVED ? r.decidedAt() : null),
                field("rejectedAt", "Rejected", "When it was rejected; empty unless rejected", Type.DATE,
                        r -> r.status() == Status.REJECTED ? r.decidedAt() : null),
                field("decisionDays", "Days to decision", "Days from creation to approval or rejection; filter status to Approved for approval time", Type.NUMBER,
                        r -> r.decidedAt() == null ? null : Duration.between(r.createdAt(), r.decidedAt()).toMinutes() / 1440.0)))
            fields.put(f.name(), f);
        entities.put(name, new Entity(name, label, description, fields, source));
    }

    private static Field field(String name, String label, String description, Type type, Function<BusinessRecord, Object> getter) {
        return new Field(name, label, description, type, getter);
    }

    private static String recordType(BusinessRecord r) {
        return r instanceof Affiliate ? "Affiliate" : r instanceof Product ? "Product" : "Sales center";
    }

    private static String title(Status s) { return s.name().charAt(0) + s.name().substring(1).toLowerCase(Locale.ROOT); }
}
