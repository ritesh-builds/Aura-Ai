package in.ritesh.aura.provider;

import in.ritesh.aura.dto.response.ModelCatalog;
import in.ritesh.aura.provider.AiProvider.ModelSupport;
import in.ritesh.aura.service.ModelService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class OllamaProviderTest {
    @Test
    void checksAvailabilityAndNativeToolsFromOneCatalogPerRequest() {
        var models = mock(ModelService.class);
        var provider = new OllamaProvider(models, mock(ChatClient.class));
        var model = new ModelCatalog.Model();
        model.setName("local");
        model.setCapabilities(List.of("completion", "tools"));
        when(models.listChatModels()).thenReturn(new ModelCatalog(List.of(model), "local", 0));

        assertThat(provider.modelSupport("local")).isEqualTo(ModelSupport.CHAT_WITH_TOOLS);
        verify(models).listChatModels();

        model.setCapabilities(List.of("completion"));
        assertThat(provider.modelSupport("local")).isEqualTo(ModelSupport.CHAT);
        assertThat(provider.modelSupport("missing")).isEqualTo(ModelSupport.UNAVAILABLE);
        verify(models, times(3)).listChatModels();
    }
}
