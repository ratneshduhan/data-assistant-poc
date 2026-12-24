package com.example.dataassistant.agent;

import com.example.dataassistant.query.QueryResult;
import java.util.List;

public interface Assistant {
    Answer ask(String question, List<Turn> history, String user);

    /** Shown on the page so nobody mistakes the demo rules for AI. */
    String mode();

    /** @param results the tables and charts behind the text */
    record Answer(String text, List<QueryResult> results) {}

    record Turn(String question, String answer) {}
}
