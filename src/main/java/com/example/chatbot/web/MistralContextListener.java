package com.example.chatbot.web;

import com.example.chatbot.config.AppConfig;
import com.example.chatbot.mistral.MistralClient;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

@WebListener
public class MistralContextListener implements ServletContextListener {

    public static final String ATTRIBUTE = "mistralClient";

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext context = event.getServletContext();
        AppConfig config = AppConfig.fromEnv();
        context.setAttribute(ATTRIBUTE, new MistralClient(config));
        context.log("univerano: MistralClient listo para el agente " + config.agentName());
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        event.getServletContext().removeAttribute(ATTRIBUTE);
    }
}
