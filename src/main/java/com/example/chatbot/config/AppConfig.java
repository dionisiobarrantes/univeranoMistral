package com.example.chatbot.config;

import java.util.ArrayList;
import java.util.List;

public record AppConfig(
        String apiKey,
        String baseUrl,
        String model,
        List<String> libraryIds,
        String agentId,
        String agentName,
        String agentInstructions,
        String systemPrompt,
        int port) {

    public static AppConfig fromEnv() {
        String apiKey = System.getenv("MISTRAL_API_KEY");
        String baseUrl = envOr("MISTRAL_BASE_URL", "https://api.mistral.ai");
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String model = envOr("MISTRAL_MODEL", "mistral-large-latest");

        List<String> libraryIds = new ArrayList<>();
        String libs = System.getenv("MISTRAL_LIBRARY_IDS");
        if (libs != null && !libs.isBlank()) {
            for (String id : libs.split(",")) {
                String trimmed = id.trim();
                if (!trimmed.isEmpty()) {
                    libraryIds.add(trimmed);
                }
            }
        }

        String agentId = System.getenv("MISTRAL_AGENT_ID");
        String agentName = envOr("MISTRAL_AGENT_NAME", "Chatbot RAG");
        String instructions = envOr("MISTRAL_AGENT_INSTRUCTIONS",
                "Eres un asistente servicial que responde en español. "
                        + "Usa la información de los documentos de la librería para responder. "
                        + "Si la respuesta no está en los documentos, dilo con claridad.");
        String systemPrompt = envOr("MISTRAL_SYSTEM_PROMPT",
                "Eres un asistente servicial que responde en español, de forma clara y concisa. "
                        + "Usa formato Markdown (títulos, listas, negritas) cuando ayude a estructurar la respuesta. "
                        + "Si dispones de documentos proporcionados, responde a partir de ellos; "
                        + "si la información no está en los documentos, dilo claramente.");
        int port = Integer.parseInt(envOr("PORT", "8080"));

        return new AppConfig(apiKey, baseUrl, model, libraryIds, agentId, agentName, instructions,
                systemPrompt, port);
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    public boolean useRag() {
        return (agentId != null && !agentId.isBlank()) || !libraryIds.isEmpty();
    }

    private static String envOr(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value == null || value.isBlank()) ? defaultValue : value;
    }
}
