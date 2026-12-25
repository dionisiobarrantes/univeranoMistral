package com.example.chatbot.config;

public record AppConfig(
        String apiKey,
        String baseUrl,
        String agentName,
        int port) {

    public static AppConfig fromEnv() {
        String apiKey = System.getenv("MISTRAL_API_KEY");
        String baseUrl = envOr("MISTRAL_BASE_URL", "https://api.mistral.ai");
        if (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        String agentName = envOr("MISTRAL_AGENT_NAME", "univerano-agent");
        int port = Integer.parseInt(envOr("PORT", "8080"));

        return new AppConfig(apiKey, baseUrl, agentName, port);
    }

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }

    private static String envOr(String name, String defaultValue) {
        String value = System.getenv(name);
        return (value == null || value.isBlank()) ? defaultValue : value;
    }
}
