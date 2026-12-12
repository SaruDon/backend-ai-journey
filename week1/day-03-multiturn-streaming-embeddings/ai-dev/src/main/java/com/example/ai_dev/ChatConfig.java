package com.example.ai_dev;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("!session")
public class ChatConfig {

	// TODO: ChatMemory is deprecated since Spring AI 2.1.0 (removal in 3.0.0).
	// Migrate to spring-ai-session (SessionService) in the next step.
	@SuppressWarnings({ "deprecation", "removal" })
	@Bean
	public ChatClient chatClient(ChatClient.Builder builder, ChatMemory chatMemory) {
		return builder
				.defaultSystem("You are a concise assistant that explains backend concepts simply.")
				.defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build())
				.build();
	}
}
