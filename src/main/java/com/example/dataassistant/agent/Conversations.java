package com.example.dataassistant.agent;

import com.example.dataassistant.agent.Assistant.Turn;
import java.util.*;

/** Keeps the last few turns of recent chats in memory, so follow-up questions work. Lost on restart. */
public class Conversations {
    private static final int MAX_TURNS = 6, MAX_CHATS = 500;

    private final Map<String, List<Turn>> chats = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, List<Turn>> e) { return size() > MAX_CHATS; }
    };

    public synchronized List<Turn> history(String user, String id) { return List.copyOf(chats.getOrDefault(user + "/" + id, List.of())); }

    public synchronized void add(String user, String id, Turn turn) {
        List<Turn> turns = chats.computeIfAbsent(user + "/" + id, k -> new ArrayList<>());
        turns.add(turn);
        if (turns.size() > MAX_TURNS) turns.remove(0);
    }
}
