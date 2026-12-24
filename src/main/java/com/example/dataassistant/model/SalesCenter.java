package com.example.dataassistant.model;

import java.time.LocalDateTime;

public record SalesCenter(String id, String name, String city, String region, Status status,
                          String createdBy, LocalDateTime createdAt, LocalDateTime decidedAt) implements BusinessRecord {}
