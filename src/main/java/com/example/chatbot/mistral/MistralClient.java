package com.example.chatbot.mistral;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.json.Json;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cliente mínimo de la API de Mistral (La Plateforme).
 * Si hay librerías configuradas (RAG), crea/reutiliza un agent con la
 * herramienta "document_library" y conversa vía /v1/agents/completions.
 * Si no, usa /v1/chat/completions directamente.
 */
public class MistralClient {

    private final AppConfig config;
    private final HttpClient http;
    private volatile String resolvedAgentId;

    public MistralClient(AppConfig config) {
        this.config = config;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        this.resolvedAgentId = config.agentId();
    }

    public boolean isRagMode() {
        return config.useRag();
    }

    public boolean hasApiKey() {
        return config.hasApiKey();
    }

    public String model() {
        return config.model();
    }

    public String chat(List<ChatMessage> messages) {
        if (!config.hasApiKey()) {
            throw new MistralException("Falta la variable de entorno MISTRAL_API_KEY");
        }
        if (config.useRag()) {
            return chatViaAgent(messages);
        }
        return chatDirect(messages);
    }

    private String chatDirect(List<ChatMessage> messages) {
        List<ChatMessage> withSystem = new ArrayList<>();
        withSystem.add(new ChatMessage("system", config.systemPrompt()));
        withSystem.addAll(messages);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.model());
        body.put("messages", messagesToJson(withSystem));
        Map<String, Object> response = post("/v1/chat/completions", body);
        return extractContent(response);
    }

    private String chatViaAgent(List<ChatMessage> messages) {
        String agentId = ensureAgent();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("agent_id", agentId);
        body.put("messages", messagesToJson(messages));
        Map<String, Object> response = post("/v1/agents/completions", body);
        return extractContent(response);
    }

    private String ensureAgent() {
        if (resolvedAgentId != null && !resolvedAgentId.isBlank()) {
            return resolvedAgentId;
        }
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("type", "document_library");
        tool.put("library_ids", new ArrayList<>(config.libraryIds()));

        List<Object> tools = new ArrayList<>();
        tools.add(tool);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", config.agentName());
        body.put("model", config.model());
        body.put("instructions", config.agentInstructions());
        body.put("tools", tools);

        Map<String, Object> response = post("/v1/agents", body);
        Object id = response.get("id");
        if (id == null) {
            throw new MistralException("La API de Mistral no devolvió el id del agent: " + Json.write(response));
        }
        resolvedAgentId = id.toString();
        return resolvedAgentId;
    }

    private static List<Object> messagesToJson(List<ChatMessage> messages) {
        List<Object> out = new ArrayList<>();
        for (ChatMessage message : messages) {
            out.add(message.toJson());
        }
        return out;
    }

    private static String extractContent(Map<String, Object> response) {
        List<Object> choices = Json.asArray(response.get("choices"));
        if (choices == null || choices.isEmpty()) {
            throw new MistralException("La API de Mistral devolvió una respuesta sin choices: " + Json.write(response));
        }
        Map<String, Object> choice = Json.asObject(choices.get(0));
        Map<String, Object> message = choice == null ? null : Json.asObject(choice.get("message"));
        Object content = message == null ? null : message.get("content");
        if (content instanceof String s && !s.isBlank()) {
            return s;
        }
        if (content instanceof List<?> parts) {
            StringBuilder sb = new StringBuilder();
            for (Object part : parts) {
                Map<String, Object> p = Json.asObject(part);
                if (p != null && "text".equals(Json.asString(p.get("type")))) {
                    String text = Json.asString(p.get("text"));
                    if (text != null) {
                        sb.append(text);
                    }
                }
            }
            if (!sb.isEmpty()) {
                return sb.toString();
            }
        }
        throw new MistralException("La API de Mistral devolvió un mensaje sin content: " + Json.write(response));
    }

    private Map<String, Object> post(String path, Map<String, Object> body) {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(config.baseUrl() + path))
                    .timeout(Duration.ofSeconds(120))
                    .header("Authorization", "Bearer " + config.apiKey())
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(Json.write(body)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new MistralException("Error " + response.statusCode()
                        + " de la API de Mistral: " + response.body());
            }
            return Json.parseObject(response.body());
        } catch (MistralException e) {
            throw e;
        } catch (Exception e) {
            throw new MistralException("No se pudo llamar a la API de Mistral: " + e.getMessage(), e);
        }
    }
}
