package com.example.dataassistant.model;

import java.time.LocalDateTime;

/** What every cached record has in common. */
public interface BusinessRecord {
    String id();
    String name();
    String region();
    Status status();
    String createdBy();
    LocalDateTime createdAt();
    /** When an approver approved or rejected it; null while pending. */
    LocalDateTime decidedAt();
}
