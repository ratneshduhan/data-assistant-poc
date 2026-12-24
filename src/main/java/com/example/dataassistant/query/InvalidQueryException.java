package com.example.dataassistant.query;

/** The message is sent back to the agent, so it should say what to use instead. */
public class InvalidQueryException extends RuntimeException {
    public InvalidQueryException(String message) { super(message); }
}
