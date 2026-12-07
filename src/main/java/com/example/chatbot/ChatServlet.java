package com.example.chatbot;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.mistral.MistralClient;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@WebServlet(urlPatterns = "/api/chat", loadOnStartup = 1)
public class ChatServlet extends HttpServlet {

    private AppConfig config;
    private MistralClient mistral;

    @Override
    public void init() throws ServletException {
        try {
            config = AppConfig.fromEnv();
            mistral = new MistralClient(config);
        } catch (Exception e) {
            throw new ServletException("No se pudo inicializar el chatbot", e);
        }

        String agentId = config.agentId();
        String modo = (agentId != null && !agentId.isBlank())
                ? "agent " + agentId
                : (!config.libraryIds().isEmpty()
                ? "RAG document_library con librerías " + config.libraryIds()
                : "chat directo con el modelo " + config.model());
        log("Chatbot con Mistral arrancado. Modo: " + modo
                + ". API key configurada: " + config.hasApiKey());
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        req.setCharacterEncoding("UTF-8");
        String body = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);

        // TODO: aquí va lo que hacía el handler de /api/chat en ChatServer
        String respuesta = "pendiente de conectar con mistral: " + body;

        resp.setContentType("application/json;charset=UTF-8");
        resp.getWriter().write(respuesta);
    }
}