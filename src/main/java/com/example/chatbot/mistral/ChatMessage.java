package com.example.chatbot.mistral;

import java.util.LinkedHashMap;
import java.util.Map;

public record ChatMessage(String role, String content) {

    public Map<String, Object> toJson() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("role", role);
        map.put("content", content);
        return map;
    }
}
