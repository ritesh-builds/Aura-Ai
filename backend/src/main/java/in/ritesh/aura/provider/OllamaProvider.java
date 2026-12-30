package in.ritesh.aura.provider;

import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.service.SystemPromptService;
import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.service.ModelService;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.tool.ToolContext;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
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
    public ModelSupport modelSupport(String model) {
        return models.listChatModels().getModels().stream()
                .filter(candidate -> candidate.getName().equals(model))
                .findFirst()
                .map(candidate -> candidate.getCapabilities() != null && candidate.getCapabilities().contains("tools")
                        ? ModelSupport.CHAT_WITH_TOOLS : ModelSupport.CHAT)
                .orElse(ModelSupport.UNAVAILABLE);
    }

    @Override
    public Flux<String> generate(ChatRequest input, MemoryContext context, List<ToolContext> tools,
                                 ResponseLanguage language) {
        String instructions = tools.stream().map(ToolContext::getInstructions)
                .filter(text -> !text.isBlank()).collect(Collectors.joining("\n"));
        var prompt = client.prompt()
                .system(SystemPromptService.build(input.getModel(), language, !context.getFacts().isEmpty(), instructions))
                .options(ChatOptions.builder().model(input.getModel()));
        if (!context.getFacts().isEmpty()) {
            prompt.messages(new UserMessage(context.getPayload()));
        }
        for (var tool : tools) {
            if (!tool.getPayload().isBlank()) prompt.messages(new UserMessage(tool.getPayload()));
        }
        for (var turn : input.getHistory()) {
            prompt.messages(new UserMessage(turn.getQuestion()), new AssistantMessage(turn.getAnswer()));
        }
        prompt.messages(new UserMessage(input.getMessage()));
        Object[] handlers = tools.stream().flatMap(tool -> tool.getHandler().stream()).toArray();
        if (handlers.length > 0) prompt.tools(handlers);
        return prompt.stream().content();
    }
}
