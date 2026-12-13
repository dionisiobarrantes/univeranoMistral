package com.example.chatbot.web;

import com.example.chatbot.json.Json;
import com.example.chatbot.mistral.ChatMessage;
import com.example.chatbot.mistral.MistralClient;
import com.example.chatbot.mistral.MistralException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * Servidor web mínimo (solo localhost) que sirve la interfaz de chat
 * y expone POST /api/chat, que reenvía la conversación a Mistral.
 */
public class ChatServer {

    private final HttpServer server;
    private final MistralClient mistral;

    public ChatServer(int port, MistralClient mistral) throws IOException {
        this.mistral = mistral;
        this.server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::handleRoot);
        server.createContext("/api/health", this::handleHealth);
        server.createContext("/api/chat", this::handleChat);
        server.setExecutor(Executors.newFixedThreadPool(4));
    }

    public void start() {
        server.start();
    }

    public void stop() {
        server.stop(0);
    }

    public int port() {
        return server.getAddress().getPort();
    }

    private void handleRoot(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, Map.of("error", "Método no permitido"));
            return;
        }
        String path = exchange.getRequestURI().getPath();
        if (path.startsWith("/static/")) {
            try (InputStream in = getClass().getResourceAsStream(path)) {
                if (in == null) {
                    sendJson(exchange, 404, Map.of("error", "No encontrado: " + path));
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type", contentType(path));
                sendBytes(exchange, 200, in.readAllBytes());
            }
            return;
        }
        byte[] html;
        try (InputStream in = getClass().getResourceAsStream("/static/index.html")) {
            if (in == null) {
                sendJson(exchange, 404, Map.of("error", "No se encontró static/index.html en el classpath"));
                return;
            }
            html = in.readAllBytes();
        }
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        sendBytes(exchange, 200, html);
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, Map.of("error", "Método no permitido"));
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", true);
        body.put("mode", mistral.isRagMode() ? "rag" : "direct");
        body.put("model", mistral.model());
        body.put("apiKeyConfigured", mistral.hasApiKey());
        sendJson(exchange, 200, body);
    }

    private void handleChat(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, Map.of("error", "Método no permitido"));
            return;
        }
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);

        Map<String, Object> request;
        try {
            request = Json.parseObject(body);
        } catch (Exception e) {
            sendJson(exchange, 400, Map.of("error", "JSON inválido: " + e.getMessage()));
            return;
        }

        String message = Json.asString(request.get("message"));
        if (message == null || message.isBlank()) {
            sendJson(exchange, 400, Map.of("error", "Falta el campo 'message'"));
            return;
        }

        List<ChatMessage> history = new ArrayList<>();
        List<Object> sentHistory = Json.asArray(request.get("history"));
        if (sentHistory != null) {
            for (Object item : sentHistory) {
                Map<String, Object> m = Json.asObject(item);
                if (m == null) {
                    continue;
                }
                String role = Json.asString(m.get("role"));
                String content = Json.asString(m.get("content"));
                if (role != null && content != null) {
                    history.add(new ChatMessage(role, content));
                }
            }
        }
        history.add(new ChatMessage("user", message));

        try {
            String reply = mistral.chat(history);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("reply", reply);
            sendJson(exchange, 200, response);
        } catch (MistralException e) {
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("error", e.getMessage());
            sendJson(exchange, 502, response);
        } catch (Exception e) {
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("error", "Error interno: " + e.getMessage());
            sendJson(exchange, 500, response);
        }
    }

    private static String contentType(String path) {
        if (path.endsWith(".png")) return "image/png";
        if (path.endsWith(".jpg") || path.endsWith(".jpeg")) return "image/jpeg";
        if (path.endsWith(".gif")) return "image/gif";
        if (path.endsWith(".svg")) return "image/svg+xml";
        if (path.endsWith(".css")) return "text/css; charset=utf-8";
        if (path.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        return "application/octet-stream";
    }

    private static void sendJson(HttpExchange exchange, int status, Map<String, Object> body) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        sendBytes(exchange, status, Json.write(body).getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange exchange, int status, byte[] body) throws IOException {
        exchange.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }
}
