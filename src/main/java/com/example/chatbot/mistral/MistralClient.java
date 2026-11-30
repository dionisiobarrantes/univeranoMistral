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
 *  - MISTRAL_AGENT_ID definido: usa un agent existente (Managed Agent creado en
 *    Le Chat / Studio) vía POST /v1/agents/completions.
 *  - MISTRAL_LIBRARY_IDS definido: usa la Conversations API (POST /v1/conversations)
 *    con model + tools=[{type: document_library, library_ids: [...]}], store=false.
 *    El servidor ejecuta la búsqueda RAG en tus librerías y devuelve el texto
 *    sintetizado en outputs[]. Las built-in tools (document_library, web_search...)
 *    no funcionan en /v1/chat/completions: ahí solo devolvería tool_calls sin ejecutar.
 *  - Sin ninguno: chat directo POST /v1/chat/completions.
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
        String agentId = config.agentId();
        if (agentId != null && !agentId.isBlank()) {
            return chatViaAgent(agentId, withSystemPrompt(messages));
        }
        if (!config.libraryIds().isEmpty()) {
            return chatWithLibrary(messages);
        }
        return chatDirect(withSystemPrompt(messages));
    }

    private List<ChatMessage> withSystemPrompt(List<ChatMessage> messages) {
        List<ChatMessage> effective = new ArrayList<>();
        if (messages.isEmpty() || !"system".equals(messages.get(0).role())) {
            effective.add(new ChatMessage("system", config.systemPrompt()));
        }
        effective.addAll(messages);
        return effective;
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
        body.put("inputs", conversationInputs(messages));
        body.put("instructions", config.systemPrompt());
        body.put("tools", libraryTools());
        body.put("store", false);
        try {
            return extractConversationOutput(post("/v1/conversations", body));
        } catch (MistralException e) {
            throw new MistralException("Falló la Conversations API de Mistral: " + e.getMessage()
                    + " — Si tu organización exige Managed Agents, crea el agent en Le Chat / Studio → Agents"
                    + " con la herramienta 'Document library' y tus librerías, copia su agent_id (ag_...) y"
                    + " define MISTRAL_AGENT_ID en la Run Configuration de IntelliJ.", e);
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

    private static List<Object> messagesToJson(List<ChatMessage> messages) {
        List<Object> out = new ArrayList<>();
        for (ChatMessage message : messages) {
            out.add(message.toJson());
        }
        return out;
    }

    private static List<Object> conversationInputs(List<ChatMessage> messages) {
        List<Object> out = new ArrayList<>();
        for (ChatMessage message : messages) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("object", "entry");
            entry.put("type", "message.input");
            entry.put("role", message.role());
            entry.put("content", message.content());
            out.add(entry);
        }
        return out;
    }

    private static String extractContent(Map<String, Object> response) {
        List<Object> choices = Json.asArray(response.get("choices"));
        if (choices == null || choices.isEmpty()) {
            throw new MistralException("La API de Mistral devolvió una respuesta sin choices: " + Json.write(response));
        }
        Map<String, Object> choice = Json.asObject(choices.get(0));
        if (choice == null) {
            throw new MistralException("La API de Mistral devolvió un choice inválido: " + Json.write(response));
        }
        Object content = null;
        Map<String, Object> message = Json.asObject(choice.get("message"));
        if (message != null) {
            content = message.get("content");
        } else {
            List<Object> messages = Json.asArray(choice.get("messages"));
            if (messages != null) {
                for (int i = messages.size() - 1; i >= 0; i--) {
                    Map<String, Object> m = Json.asObject(messages.get(i));
                    if (m != null && m.get("content") != null) {
                        content = m.get("content");
                        break;
                    }
                }
            }
        }
        if (content == null) {
            throw new MistralException("La API de Mistral devolvió un mensaje sin content: " + Json.write(response));
        }
        return contentToText(content);
    }

    private static String extractConversationOutput(Map<String, Object> response) {
        List<Object> outputs = Json.asArray(response.get("outputs"));
        if (outputs != null) {
            for (int i = outputs.size() - 1; i >= 0; i--) {
                Map<String, Object> entry = Json.asObject(outputs.get(i));
                if (entry != null && "message.output".equals(Json.asString(entry.get("type")))
                        && entry.get("content") != null) {
                    return contentToText(entry.get("content"));
                }
            }
        }
        throw new MistralException("La conversación de Mistral no devolvió ningún message.output: " + Json.write(response));
    }

    private static String contentToText(Object content) {
        if (content instanceof String s) {
            return s;
        }
        List<Object> chunks = Json.asArray(content);
        if (chunks != null) {
            StringBuilder sb = new StringBuilder();
            for (Object chunk : chunks) {
                Map<String, Object> m = Json.asObject(chunk);
                if (m == null) {
                    continue;
                }
                String type = Json.asString(m.get("type"));
                if ("text".equals(type) || "output_text".equals(type)) {
                    String text = Json.asString(m.get("text"));
                    if (text != null) {
                        sb.append(text);
                    }
                }
            }
            if (sb.length() > 0) {
                return sb.toString();
            }
        }
        throw new MistralException("No se pudo extraer el texto del content: " + Json.write(content));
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
