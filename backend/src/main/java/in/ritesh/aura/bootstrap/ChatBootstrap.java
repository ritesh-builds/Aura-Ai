package in.ritesh.aura.bootstrap;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ChatBootstrap {
    @Bean
    ChatClient chatClient(ChatClient.Builder builder) {
        // The provider supplies the model-specific identity and language on every chat request.
        return builder.build();
    }
}
