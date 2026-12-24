package com.example.dataassistant;

import static org.junit.jupiter.api.Assertions.*;

import com.example.dataassistant.agent.*;
import com.example.dataassistant.agent.Assistant.*;
import com.example.dataassistant.cache.*;
import com.example.dataassistant.query.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;

class AssistantTest {
    final DataCache cache = new DataCache(new SampleDownstreamClient(QueryEngineTest.CLOCK));
    final DataCatalog catalog = new DataCatalog();
    final QueryEngine engine = new QueryEngine(cache, catalog, (u, r) -> true, QueryEngineTest.CLOCK);
    final DemoAssistant demo = new DemoAssistant(engine, catalog, cache);

    QueryRequest first(String question) { return demo.ask(question, List.of(), "u").results().get(0).query(); }

    @Test void demoUnderstandsTheExampleQuestions() {
        assertEquals(3, demo.ask("Tell me the trend for the past 1 month", List.of(), "u").results().size());
        assertEquals(List.of("createdAt.dayOfWeek"), first("Which day are most sales centers created?").groupBy());
        assertEquals("approvedAt", first("How many affiliates were approved last month?").dateField());
        assertEquals("LAST_MONTH", first("How many affiliates were approved last month?").period());
        assertEquals(List.of("category"), first("Pending products by category").groupBy());
        assertEquals("pie", first("Sales centers by region as a pie chart").chart());
        assertEquals("decisionDays", first("What is the average approval time by region?").measureField());
        assertEquals("list", first("Show me the latest affiliates").measure());
    }

    @Test void demoRefusesWritesAndUnknownQuestions() {
        assertTrue(demo.ask("Delete affiliate AFF-1001", List.of(), "u").results().isEmpty());
        assertTrue(demo.ask("What is the weather?", List.of(), "u").results().isEmpty());
    }

    /** Runs the real agent loop against a stand-in for the Claude API: a bad query, a corrected one, a list, then the answer. */
    @Test void agentCorrectsItselfAndNeverSendsRecordsToTheModel() throws Exception {
        List<String> received = Collections.synchronizedList(new ArrayList<>());
        List<String> replies = List.of(
                toolUse("t1", "{\"title\":\"x\",\"entity\":\"affiliate\",\"measure\":\"count\",\"groupBy\":[\"category\"]}"),
                toolUse("t2", "{\"title\":\"By tier\",\"entity\":\"affiliate\",\"measure\":\"count\",\"groupBy\":[\"tier\"]}"),
                toolUse("t3", "{\"title\":\"Latest\",\"entity\":\"affiliate\",\"measure\":\"list\"}"),
                "{\"stop_reason\":\"end_turn\",\"content\":[{\"type\":\"text\",\"text\":\"Done.\"}]}");
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/messages", x -> {
            received.add(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] b = replies.get(received.size() - 1).getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        server.start();
        try {
            Answer a = new ClaudeAssistant(engine, catalog, cache, QueryEngineTest.CLOCK, "test", "test-model",
                    "http://127.0.0.1:" + server.getAddress().getPort()).ask("Affiliates by tier?", List.of(new Turn("Hi", "Hello")), "u");
            assertEquals("Done.", a.text());
            assertEquals(2, a.results().size());
            assertTrue(received.get(1).contains("\"is_error\":true"));
            assertTrue(received.get(2).contains("Gold"));
            assertFalse(received.get(3).contains("AFF-"), "individual records must not reach the model");
            assertFalse(received.get(0).contains("@example.com"));
        } finally {
            server.stop(0);
        }
    }

    private static String toolUse(String id, String input) {
        return "{\"stop_reason\":\"tool_use\",\"content\":[{\"type\":\"tool_use\",\"id\":\"" + id + "\",\"name\":\"query_cache\",\"input\":" + input + "}]}";
    }
}
