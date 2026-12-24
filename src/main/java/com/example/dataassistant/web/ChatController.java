package com.example.dataassistant.web;

import com.example.dataassistant.agent.*;
import com.example.dataassistant.agent.Assistant.*;
import com.example.dataassistant.cache.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ChatController {
    /** Replace with the signed-in user from Spring Security. */
    private static final String DEMO_USER = "demo-user";
    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final Assistant assistant;
    private final Conversations conversations;
    private final DataCache cache;

    public ChatController(Assistant assistant, Conversations conversations, DataCache cache) {
        this.assistant = assistant;
        this.conversations = conversations;
        this.cache = cache;
    }

    public record ChatRequest(String conversationId, String question) {}

    public record Info(String mode, String loadedAt, Map<String, Integer> counts) {}

    @PostMapping("/chat")
    public ResponseEntity<Object> chat(@RequestBody ChatRequest request) {
        String question = request.question() == null ? "" : request.question().strip();
        if (question.isEmpty() || question.length() > 1000)
            return ResponseEntity.badRequest().body(Map.of("error", "Ask a question of up to 1,000 characters."));
        String id = request.conversationId() == null ? "default" : request.conversationId();
        try {
            Answer answer = assistant.ask(question, conversations.history(DEMO_USER, id), DEMO_USER);
            conversations.add(DEMO_USER, id, new Turn(question, answer.text()));
            return ResponseEntity.ok(answer);
        } catch (AssistantException e) {
            log.warn("Assistant failed: {}", e.getMessage(), e);
            return ResponseEntity.status(502).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/info")
    public Info info() { return info(cache.snapshot()); }

    @PostMapping("/cache/refresh")
    public Info refresh() { return info(cache.refresh()); }

    private Info info(CacheSnapshot s) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        counts.put("affiliates", s.affiliates().size());
        counts.put("products", s.products().size());
        counts.put("sales centers", s.salesCenters().size());
        return new Info(assistant.mode(), s.loadedAt().format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH)), counts);
    }
}
