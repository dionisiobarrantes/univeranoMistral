package com.example.chatbot.mistral;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.json.Json;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cliente de la API REST de sesiones de Mistral (agente con despliegue gestionado).
 * Cada conversación de la app es una sesión durable en Mistral: el primer mensaje
 * abre la sesión y los siguientes abren turnos en ella, así el agente recuerda el hilo.
 * Rutas (bajo {baseUrl}/v2/agents): POST /sessions, POST /sessions/{id}/turn/start
 * y GET /sessions/{id}/events/history.
 */
public class MistralClient {

    public record ChatResult(String conversationId, String reply) {}

    private record Conversation(String sessionId, String cursor) {}

    private final AppConfig config;
    private final HttpClient http;
    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();
    private final Duration timeout = Duration.ofMinutes(5);

    public MistralClient(AppConfig config) {
        this.config = config;
        this.http = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
    }

    public String agentName() {
        return config.agentName();
    }

    public boolean hasApiKey() {
        return config.hasApiKey();
    }

    public ChatResult chat(String conversationId, String message) {
        if (!config.hasApiKey()) {
            throw new MistralException("Falta la variable de entorno MISTRAL_API_KEY");
        }
        List<Map<String, String>> content = List.of(Map.of("type", "text", "text", message));
        Conversation conversation = conversations.get(conversationId);
        String turnId;
        if (conversation == null) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("idempotency_key", UUID.randomUUID().toString());
            body.put("agent_name", config.agentName());
            body.put("session_protocol", "session_v1");
            body.put("initial_turn", Map.of("message", content));
            Map<String, Object> started = post("/sessions", body);
            String sessionId = str(obj(started, "agent_session"), "agent_session_id");
            turnId = str(obj(started, "initial_turn"), "id");
            if (sessionId == null || turnId == null) {
                throw new MistralException("La API no devolvió la sesión ni el turno: " + Json.write(started));
            }
            conversation = new Conversation(sessionId, null);
        } else {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("idempotency_key", UUID.randomUUID().toString());
            body.put("source", "agents_sdk");
            body.put("message", content);
            Map<String, Object> turn = post("/sessions/" + conversation.sessionId() + "/turn/start", body);
            turnId = str(obj(turn, "turn"), "id");
            if (turnId == null) {
                throw new MistralException("La API no devolvió el turno: " + Json.write(turn));
            }
        }
        String reply = awaitAnswer(conversationId, conversation, turnId);
        return new ChatResult(conversationId, reply);
    }

    private String awaitAnswer(String conversationId, Conversation conversation, String turnId) {
        String cursor = conversation.cursor();
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            Map<String, Object> page = history(conversation.sessionId(), cursor);
            List<Object> events = Json.asArray(page.get("events"));
            if (events == null || events.isEmpty()) {
                pause();
                continue;
            }
            for (Object item : events) {
                Map<String, Object> event = Json.asObject(item);
                if (event == null) {
                    continue;
                }
                cursor = str(event, "sequence");
                Map<String, Object> payload = obj(obj(event, "event"), "payload");
                Map<String, Object> turn = obj(payload, "turn");
                if ("turn_terminated".equals(str(payload, "type"))
                        && turnId.equals(str(turn, "id"))) {
                    conversations.put(conversationId, new Conversation(conversation.sessionId(), cursor));
                    Map<String, Object> termination = obj(turn, "termination");
                    if (!"completed".equals(str(termination, "outcome"))) {
                        throw new MistralException("El turno terminó sin respuesta: " + Json.write(termination));
                    }
                    StringBuilder answer = new StringBuilder();
                    List<Object> output = termination == null ? null : Json.asArray(termination.get("output"));
                    if (output != null) {
                        for (Object block : output) {
                            String text = str(Json.asObject(block), "text");
                            if (text != null) {
                                answer.append(text);
                            }
                        }
                    }
                    return answer.toString();
                }
            }
        }
        throw new MistralException("Sin respuesta en " + timeout + " en la sesión " + conversation.sessionId());
    }

    private Map<String, Object> history(String sessionId, String cursor) {
        String path = "/sessions/" + sessionId + "/events/history?limit=200";
        if (cursor != null) {
            path += "&cursor=" + URLEncoder.encode(cursor, StandardCharsets.UTF_8);
        }
        return get(path);
    }

    private static void pause() {
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MistralException("Interrumpido esperando la respuesta", e);
        }
    }

    private Map<String, Object> post(String path, Map<String, Object> body) {
        HttpRequest request = baseRequest(path)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(Json.write(body)))
                .build();
        return execute(request);
    }

    private Map<String, Object> get(String path) {
        return execute(baseRequest(path).GET().build());
    }

    private HttpRequest.Builder baseRequest(String path) {
        return HttpRequest.newBuilder()
                .uri(URI.create(config.baseUrl() + "/v2/agents" + path))
                .timeout(Duration.ofSeconds(120))
                .header("Authorization", "Bearer " + config.apiKey())
                .header("Accept", "application/json");
    }

    private Map<String, Object> execute(HttpRequest request) {
        try {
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

    private static Map<String, Object> obj(Map<String, Object> map, String key) {
        return map == null ? null : Json.asObject(map.get(key));
    }

    private static String str(Map<String, Object> map, String key) {
        return map == null ? null : Json.asString(map.get(key));
    }
}
