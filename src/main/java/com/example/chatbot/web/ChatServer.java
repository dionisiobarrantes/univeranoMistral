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
        server.createContext("/api/config", this::handleConfig);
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

    private void handleConfig(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, Map.of("error", "Método no permitido"));
            return;
        }
        byte[] json;
        try (InputStream in = getClass().getResourceAsStream("/app.json")) {
            if (in == null) {
                sendJson(exchange, 404, Map.of("error", "No se encontró app.json en el classpath"));
                return;
            }
            json = in.readAllBytes();
        }
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        sendBytes(exchange, 200, json);
    }

    private void handleChat(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String message;
        List<ChatMessage> history = new ArrayList<>();
        if ("POST".equalsIgnoreCase(method)) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, Object> request;
            try {
                request = Json.parseObject(body);
            } catch (Exception e) {
                sendJson(exchange, 400, Map.of("error", "JSON inválido: " + e.getMessage()));
                return;
            }
            message = Json.asString(request.get("message"));
            List<Object> sentHistory = Json.asArray(request.get("history"));
            if (sentHistory != null) {
                for (Object item : sentHistory) {
                    Map<String, Object> m = Json.asObject(item);
                    if (m == null) continue;
                    String role = Json.asString(m.get("role"));
                    String content = Json.asString(m.get("content"));
                    if (role != null && content != null) history.add(new ChatMessage(role, content));
                }
            }
        } else if ("GET".equalsIgnoreCase(method)) {
            message = queryParam(exchange.getRequestURI().getRawQuery(), "message");
        } else {
            sendJson(exchange, 405, Map.of("error", "Método no permitido"));
            return;
        }
        if (message == null || message.isBlank()) {
            sendJson(exchange, 400, Map.of("error", "Falta el campo 'message'"));
            return;
        }
        history.add(new ChatMessage("user", message));
        try {
            String reply = mistral.chat(history);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("reply", reply);
            sendJson(exchange, 200, response);
        } catch (MistralException e) {
            sendJson(exchange, 502, Map.of("error", e.getMessage()));
        } catch (Exception e) {
            sendJson(exchange, 500, Map.of("error", "Error interno: " + e.getMessage()));
        }
    }

    private static String queryParam(String rawQuery, String name) {
        if (rawQuery == null) return "";
        for (String pair : rawQuery.split("&")) {
            int i = pair.indexOf('=');
            if (i > 0 && pair.substring(0, i).equals(name)) {
                return java.net.URLDecoder.decode(pair.substring(i + 1), StandardCharsets.UTF_8);
            }
        }
        return "";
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
