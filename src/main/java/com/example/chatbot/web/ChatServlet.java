package com.example.chatbot.web;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.json.Json;
import com.example.chatbot.mistral.ChatMessage;
import com.example.chatbot.mistral.MistralClient;
import com.example.chatbot.mistral.MistralException;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Punto de entrada del WAR: expone la misma interfaz y API que ChatServer
 * (GET /, GET /api/health, POST /api/chat) para desplegar en un contenedor
 * de servlets (p. ej. Tomcat 10.1+).
 */
@WebServlet(urlPatterns = {"/", "/api/*"})
public class ChatServlet extends HttpServlet {

    private transient MistralClient mistral;

    @Override
    public void init() throws ServletException {
        AppConfig config = AppConfig.fromEnv();
        this.mistral = new MistralClient(config);
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = path(req);
        if ("/api/health".equals(path)) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("ok", true);
            body.put("mode", mistral.isRagMode() ? "rag" : "direct");
            body.put("model", mistral.model());
            body.put("apiKeyConfigured", mistral.hasApiKey());
            sendJson(resp, 200, body);
            return;
        }
        if (path.startsWith("/static/")) {
            try (InputStream in = getClass().getResourceAsStream(path)) {
                if (in == null) {
                    sendJson(resp, 404, Map.of("error", "No encontrado: " + path));
                    return;
                }
                resp.setContentType(contentType(path));
                resp.setStatus(200);
                resp.getOutputStream().write(in.readAllBytes());
            }
            return;
        }
        byte[] html;
        try (InputStream in = getClass().getResourceAsStream("/static/index.html")) {
            if (in == null) {
                sendJson(resp, 404, Map.of("error", "No se encontró static/index.html en el classpath"));
                return;
            }
            html = in.readAllBytes();
        }
        resp.setContentType("text/html; charset=utf-8");
        resp.setStatus(200);
        resp.getOutputStream().write(html);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        if (!"/api/chat".equals(path(req))) {
            sendJson(resp, 405, Map.of("error", "Método no permitido"));
            return;
        }
        String body = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        Map<String, Object> request;
        try {
            request = Json.parseObject(body);
        } catch (Exception e) {
            sendJson(resp, 400, Map.of("error", "JSON inválido: " + e.getMessage()));
            return;
        }

        String message = Json.asString(request.get("message"));
        if (message == null || message.isBlank()) {
            sendJson(resp, 400, Map.of("error", "Falta el campo 'message'"));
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
            sendJson(resp, 200, response);
        } catch (MistralException e) {
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("error", e.getMessage());
            sendJson(resp, 502, response);
        } catch (Exception e) {
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("error", "Error interno: " + e.getMessage());
            sendJson(resp, 500, response);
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

    private static String path(HttpServletRequest req) {
        String uri = req.getRequestURI();
        String context = req.getContextPath();
        return (context != null && !context.isEmpty() && uri.startsWith(context))
                ? uri.substring(context.length())
                : uri;
    }

    private static void sendJson(HttpServletResponse resp, int status, Map<String, Object> body) throws IOException {
        resp.setContentType("application/json; charset=utf-8");
        resp.setStatus(status);
        resp.getOutputStream().write(Json.write(body).getBytes(StandardCharsets.UTF_8));
    }
}
