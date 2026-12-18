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
 * Si hay librerías configuradas (RAG), usa la Conversations API
 * (/v1/conversations) con la herramienta "document_library" directamente,
 * sin crear agents (POST /v1/agents devuelve 403 en organizaciones que
 * solo admiten Managed Agents). Si se define MISTRAL_AGENT_ID, usa ese
 * agent existente. Si no hay RAG, usa /v1/chat/completions directamente.
 */
public class MistralClient {

    private final AppConfig config;
    private final HttpClient http;

    public MistralClient(AppConfig config) {
        this.config = config;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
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
            return chatViaConversation(messages);
        }
        return chatDirect(messages);
    }

    private String chatDirect(List<ChatMessage> messages) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.model());
        body.put("messages", messagesToJson(messages));
        Map<String, Object> response = post("/v1/chat/completions", body);
        return extractContent(response);
    }

    private String chatViaConversation(List<ChatMessage> messages) {
        Map<String, Object> body = new LinkedHashMap<>();
        String agentId = config.agentId();
        if (agentId != null && !agentId.isBlank()) {
            body.put("agent_id", agentId);
        } else {
            body.put("model", config.model());
            body.put("instructions", config.agentInstructions());
            Map<String, Object> tool = new LinkedHashMap<>();
            tool.put("type", "document_library");
            tool.put("library_ids", new ArrayList<>(config.libraryIds()));
            List<Object> tools = new ArrayList<>();
            tools.add(tool);
            body.put("tools", tools);
        }
        body.put("inputs", messagesToJson(messages));
        body.put("stream", false);
        body.put("store", false);
        Map<String, Object> response = post("/v1/conversations", body);
        return extractConversationContent(response);
    }

    private static List<Object> messagesToJson(List<ChatMessage> messages) {
        List<Object> out = new ArrayList<>();
        for (ChatMessage message : messages) {
            out.add(message.toJson());
        }
        return out;
    }

    private static String extractConversationContent(Map<String, Object> response) {
        List<Object> outputs = Json.asArray(response.get("outputs"));
        if (outputs == null) {
            throw new MistralException("La API de Mistral devolvió una conversación sin outputs: " + Json.write(response));
        }
        for (int i = outputs.size() - 1; i >= 0; i--) {
            Map<String, Object> entry = Json.asObject(outputs.get(i));
            if (entry == null || !"message.output".equals(Json.asString(entry.get("type")))) {
                continue;
            }
            List<Object> content = Json.asArray(entry.get("content"));
            if (content == null) {
                continue;
            }
            StringBuilder text = new StringBuilder();
            for (Object chunk : content) {
                Map<String, Object> c = Json.asObject(chunk);
                if (c != null && "text".equals(Json.asString(c.get("type")))) {
                    String part = Json.asString(c.get("text"));
                    if (part != null) {
                        text.append(part);
                    }
                }
            }
            if (text.length() > 0) {
                return text.toString();
            }
        }
        throw new MistralException("La API de Mistral no devolvió ningún mensaje de salida: " + Json.write(response));
    }

    private static String extractContent(Map<String, Object> response) {
        List<Object> choices = Json.asArray(response.get("choices"));
        if (choices == null || choices.isEmpty()) {
            throw new MistralException("La API de Mistral devolvió una respuesta sin choices: " + Json.write(response));
        }
        Map<String, Object> choice = Json.asObject(choices.get(0));
        Map<String, Object> message = choice == null ? null : Json.asObject(choice.get("message"));
        if (message == null) {
            throw new MistralException("La API de Mistral devolvió un mensaje sin content: " + Json.write(response));
        }
        Object raw = message.get("content");
        String content = Json.asString(raw);
        if (content != null && !content.isBlank()) {
            return content;
        }
        List<Object> parts = Json.asArray(raw);
        if (parts != null) {
            StringBuilder text = new StringBuilder();
            for (Object part : parts) {
                Map<String, Object> p = Json.asObject(part);
                if (p != null && "text".equals(Json.asString(p.get("type")))) {
                    String t = Json.asString(p.get("text"));
                    if (t != null) {
                        text.append(t);
                    }
                }
            }
            if (text.length() > 0) {
                return text.toString();
            }
        }
        throw new MistralException("La API de Mistral devolvió un mensaje sin content: " + Json.write(response));
    }

    private Map<String, Object> post(String path, Map<String, Object> body) {
        try {
            HttpResponse<String> response = send(path, body);
            if (response.statusCode() >= 500) {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
                response = send(path, body);
            }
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

    private HttpResponse<String> send(String path, Map<String, Object> body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(config.baseUrl() + path))
                .timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer " + config.apiKey())
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body)))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
