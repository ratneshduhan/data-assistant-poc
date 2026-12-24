package com.example.dataassistant.model;

import java.time.LocalDateTime;

public record Product(String id, String name, String category, double price, String region, Status status,
                      String createdBy, LocalDateTime createdAt, LocalDateTime decidedAt) implements BusinessRecord {}
