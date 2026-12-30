package in.ritesh.aura.provider;

import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.service.SystemPromptService;
import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.service.ModelService;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.service.web.WebContext;
import in.ritesh.aura.service.web.WebReaderService;
import java.util.Optional;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

@Component
public class OllamaProvider implements AiProvider {
    private final ModelService models;
    private final ChatClient client;
    private final Optional<WebReaderService> webReader;

    public OllamaProvider(ModelService models, ChatClient client) {
        this(models, client, Optional.empty());
    }

    @Autowired
    public OllamaProvider(ModelService models, ChatClient client, Optional<WebReaderService> webReader) {
        this.models = models;
        this.client = client;
        this.webReader = webReader == null ? Optional.empty() : webReader;
    }

    @Override
    public boolean supports(String model) {
        return models.listChatModels().getModels().stream().anyMatch(m -> m.getName().equals(model));
    }

    @Override
    public Flux<String> generate(ChatRequest input, MemoryContext context, ResponseLanguage language) {
        return generate(input, context, null, language);
    }

    @Override
    public Flux<String> generate(ChatRequest input, MemoryContext context, WebContext webContext, ResponseLanguage language) {
        boolean hasWeb = input.isWebAccessEnabled() || (webContext != null && webContext.hasPages());
        var prompt = client.prompt()
                .system(SystemPromptService.build(input.getModel(), language, !context.getFacts().isEmpty(), hasWeb))
                .options(ChatOptions.builder().model(input.getModel()));
        if (!context.getFacts().isEmpty()) {
            prompt.messages(new UserMessage(context.getPayload()));
        }
        if (webContext != null && !webContext.getPayload().isBlank()) {
            prompt.messages(new UserMessage(webContext.getPayload()));
        }
        for (var turn : input.getHistory()) {
            prompt.messages(new UserMessage(turn.getQuestion()), new AssistantMessage(turn.getAnswer()));
        }
        prompt.messages(new UserMessage(input.getMessage()));
        if (input.isWebAccessEnabled() && webContext != null && webReader.isPresent()
                && models.supportsTools(input.getModel())) {
            prompt.tools(webReader.get().createTool(webContext));
        }
        return prompt.stream().content();
    }
}
