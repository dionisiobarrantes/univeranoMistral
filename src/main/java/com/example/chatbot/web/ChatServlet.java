package com.example.chatbot.web;

import com.example.chatbot.json.Json;
import com.example.chatbot.mistral.MistralClient;
import com.example.chatbot.mistral.MistralException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@WebServlet("/api/chat")
public class ChatServlet extends HttpServlet {

    private MistralClient mistral() {
        return (MistralClient) getServletContext().getAttribute(MistralContextListener.ATTRIBUTE);
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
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

        String conversationId = Json.asString(request.get("conversationId"));
        if (conversationId == null || conversationId.isBlank()) {
            conversationId = UUID.randomUUID().toString();
        }

        try {
            MistralClient.ChatResult result = mistral().chat(conversationId, message);
            Map<String, Object> response = new LinkedHashMap<>();
            response.put("reply", result.reply());
            response.put("conversationId", result.conversationId());
            sendJson(resp, 200, response);
        } catch (MistralException e) {
            sendJson(resp, 502, Map.of("error", e.getMessage()));
        } catch (Exception e) {
            sendJson(resp, 500, Map.of("error", "Error interno: " + e.getMessage()));
        }
    }

    private static void sendJson(HttpServletResponse resp, int status, Map<String, Object> body) throws IOException {
        resp.setStatus(status);
        resp.setContentType("application/json; charset=utf-8");
        resp.getWriter().write(Json.write(body));
    }
}
