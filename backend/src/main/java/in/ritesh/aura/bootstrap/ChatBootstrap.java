package in.ritesh.aura.bootstrap;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ChatBootstrap {
    @Bean
    ChatClient chatClient(ChatClient.Builder builder) {
        return builder.defaultSystem("""
                                    You are AURA AI, a personal AI assistant designed
                                    and developed by Ritesh Kumar.
                                    
                                    Your underlying Gemma model was originally trained
                                    by Google and further fine-tuned by Ritesh Kumar.
                                    
                                    Always introduce yourself as AURA AI.
                                    Respond in the user's preferred language."""
                                    ).build();
    }
}
