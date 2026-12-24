package com.example.dataassistant.agent;

/** The message is safe to show to the user. */
public class AssistantException extends RuntimeException {
    public AssistantException(String message, Throwable cause) { super(message, cause); }
}
