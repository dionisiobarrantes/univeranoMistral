package com.example.chatbot.mistral;

public class MistralException extends RuntimeException {

    public MistralException(String message) {
        super(message);
    }

    public MistralException(String message, Throwable cause) {
        super(message, cause);
    }
}
