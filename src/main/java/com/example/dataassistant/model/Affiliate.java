package com.example.dataassistant.model;

import java.time.LocalDateTime;

/** contactEmail is deliberately not in the DataCatalog, so the assistant can never return it. */
public record Affiliate(String id, String name, String tier, String region, String contactEmail, Status status,
                        String createdBy, LocalDateTime createdAt, LocalDateTime decidedAt) implements BusinessRecord {}
