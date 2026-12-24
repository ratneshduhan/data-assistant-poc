package com.example.dataassistant.query;

import com.example.dataassistant.model.BusinessRecord;

/** Connect this to your existing roles. It runs before anything is counted. */
public interface AccessPolicy {
    boolean canSee(String user, BusinessRecord record);
}
