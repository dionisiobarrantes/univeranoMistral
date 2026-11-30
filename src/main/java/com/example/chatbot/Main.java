package com.example.chatbot;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.mistral.MistralClient;
import com.example.chatbot.web.ChatServer;

public class Main {

    public static void main(String[] args) throws Exception {
        AppConfig config = AppConfig.fromEnv();
        MistralClient mistral = new MistralClient(config);
        ChatServer server = new ChatServer(config.port(), mistral);
        server.start();

        System.out.println("==================================================");
        System.out.println(" Chatbot con Mistral (RAG) arrancado");
        System.out.println(" Abre en tu navegador: http://localhost:" + server.port());
        String agentId = config.agentId();
        String modo = (agentId != null && !agentId.isBlank())
                ? "agent " + agentId + " (vía /v1/agents/completions)"
                : (!config.libraryIds().isEmpty()
                        ? "RAG document_library con librerías " + config.libraryIds()
                        : "chat directo con el modelo " + config.model());
        System.out.println(" Modo: " + modo);
        System.out.println(" API key configurada: " + (config.hasApiKey() ? "sí" : "NO (define MISTRAL_API_KEY)"));
        System.out.println("==================================================");

        Runtime.getRuntime().addShutdownHook(new Thread(server::stop));
    }
}
