package com.example.chatbot;


import com.example.chatbot.config.AppConfig;
import com.example.chatbot.mistral.ChatMessage;
import com.example.chatbot.mistral.MistralClient;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

import java.io.IOException;
import java.util.List;

@Path("/chat")
@ApplicationScoped
public class ChatResource {

    private MistralClient mistral;

    @PostConstruct
    void init() {
        mistral = new MistralClient(AppConfig.fromEnv());
    }

    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public String chat(String mensaje) throws IOException {
        List<ChatMessage> historial = List.of(new ChatMessage("user", mensaje));
        return mistral.chat(historial);
    }

    @GET
    @Produces(MediaType.TEXT_PLAIN)
    public String chatGet(@QueryParam("message") String mensaje) throws IOException {
        return chat(mensaje);
    }
}