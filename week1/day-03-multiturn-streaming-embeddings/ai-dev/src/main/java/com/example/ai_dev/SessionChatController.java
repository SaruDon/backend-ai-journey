package com.example.ai_dev;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("session")
public class SessionChatController {

    private final ChatClient chatClient;

    public SessionChatController(ChatClient chatClient) {
        this.chatClient = chatClient;
    }

    @GetMapping("/chat")
    public String chat(@RequestParam String message, @RequestParam String sessionId) {
        return chatClient
                .prompt()
                .user(message)
                .advisors(SessionAdvisors.session(sessionId))
                .call()
                .content();
    }
}