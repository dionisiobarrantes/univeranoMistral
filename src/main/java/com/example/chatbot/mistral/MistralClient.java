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
 *
 * Modos de uso:
 *  - MISTRAL_AGENT_ID definido: usa un agent existente (creado en la consola
 *    de Mistral / Le Chat) vía POST /v1/agents/completions.
 *  - MISTRAL_LIBRARY_IDS definido: usa la herramienta document_library con tus
 *    librerías directamente en POST /v1/chat/completions (RAG sin crear agent).
 *    Si la API no lo acepta en chat completions, crea un agent por API como fallback.
 *  - Sin ninguno: chat directo POST /v1/chat/completions.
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
        String agentId = config.agentId();
        if (agentId != null && !agentId.isBlank()) {
            return chatViaAgent(agentId, messages);
        }
        if (!config.libraryIds().isEmpty()) {
            return chatWithLibrary(messages);
        }
        return chatDirect(messages);
    }

    private String chatDirect(List<ChatMessage> messages) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.model());
        body.put("messages", messagesToJson(messages));
        return extractContent(post("/v1/chat/completions", body));
    }

    private String chatWithLibrary(List<ChatMessage> messages) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.model());
        body.put("messages", messagesToJson(messages));
        body.put("tools", libraryTools());
        try {
            return extractContent(post("/v1/chat/completions", body));
        } catch (MistralException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage();
            if (msg.startsWith("Error 4")) {
                return chatViaAgent(ensureAgent(), messages);
            }
            throw e;
        }
    }

    private String chatViaAgent(String agentId, List<ChatMessage> messages) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("agent_id", agentId);
        body.put("messages", messagesToJson(messages));
        return extractContent(post("/v1/agents/completions", body));
    }

    private List<Object> libraryTools() {
        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("type", "document_library");
        tool.put("library_ids", new ArrayList<>(config.libraryIds()));
        List<Object> tools = new ArrayList<>();
        tools.add(tool);
        return tools;
    }

    private String ensureAgent() {
        if (resolvedAgentId != null && !resolvedAgentId.isBlank()) {
            return resolvedAgentId;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", config.agentName());
        body.put("model", config.model());
        body.put("instructions", config.agentInstructions());
        body.put("tools", libraryTools());
        try {
            Map<String, Object> response = post("/v1/agents", body);
            Object id = response.get("id");
            if (id == null) {
                throw new MistralException("La API de Mistral no devolvió el id del agent: " + Json.write(response));
            }
            resolvedAgentId = id.toString();
            return resolvedAgentId;
        } catch (MistralException e) {
            throw new MistralException("No se pudo crear el agent por API: " + e.getMessage()
                    + ". Crea el agent en la consola de Mistral (Le Chat / Studio → Agents) con la herramienta "
                    + "'Document library' y tus librerías, copia su agent_id (ag_...) y define MISTRAL_AGENT_ID "
                    + "en la Run Configuration de IntelliJ.", e);
        }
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
        String content = message == null ? null : Json.asString(message.get("content"));
        if (content == null) {
            throw new MistralException("La API de Mistral devolvió un mensaje sin content: " + Json.write(response));
        }
        return content;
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
