package in.ritesh.jarvis.provider;

import in.ritesh.jarvis.dto.request.ChatRequest;
import in.ritesh.jarvis.service.ModelService;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
public class OllamaProvider implements AiProvider {
    private final ModelService models;
    private final ChatClient client;

    public OllamaProvider(ModelService models, ChatClient client) {
        this.models = models;
        this.client = client;
    }

    @Override
    public boolean supports(String model) {
        return models.listChatModels().getModels().stream().anyMatch(m -> m.getName().equals(model));
    }

    @Override
    public Flux<String> generate(ChatRequest input) {
        var prompt = client.prompt()
                .options(ChatOptions.builder().model(input.getModel()));
        for (var turn : input.getHistory()) {
            prompt.messages(new org.springframework.ai.chat.messages.UserMessage(turn.getQuestion()),
                    new org.springframework.ai.chat.messages.AssistantMessage(turn.getAnswer()));
        }
        return prompt.user(input.getMessage()).stream().content();
    }
}
