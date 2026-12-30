package in.ritesh.aura.tool;

import in.ritesh.aura.dto.request.ChatRequest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ToolRegistryTest {
    private final ChatRequest input = new ChatRequest(UUID.randomUUID(), "local", "test", List.of());

    private final ToolExecutor.Session session = new ToolExecutor(new PermissionPolicy()).open(input);

    @Test
    void rejectsMissingAndDuplicateNamesAtStartup() {
        var first = mock(ToolProvider.class);
        var second = mock(ToolProvider.class);
        when(first.getName()).thenReturn("lookup");
        when(second.getName()).thenReturn("lookup");
        assertThatThrownBy(() -> new ToolRegistry(List.of(first, second)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("lookup");
        when(second.getName()).thenReturn(" ");
        assertThatThrownBy(() -> new ToolRegistry(List.of(second))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void preparesEnabledProvidersInOrderWithoutNeedingAWebReader() {
        var first = mock(ToolProvider.class);
        var second = mock(ToolProvider.class);
        var disabled = mock(ToolProvider.class);
        when(first.getName()).thenReturn("first");
        when(second.getName()).thenReturn("second");
        when(disabled.getName()).thenReturn("disabled");
        when(first.isEnabled(input)).thenReturn(true);
        when(second.isEnabled(input)).thenReturn(true);
        var one = new ToolContext("", "first result", null, chunk -> chunk);
        var two = new ToolContext("", "second result", null, chunk -> chunk);
        when(first.prepare(input, false, session)).thenReturn(one);
        when(second.prepare(input, false, session)).thenReturn(two);

        var registry = new ToolRegistry(List.of(first, disabled, second));
        assertThat(registry.prepare(input, false, session)).containsExactly(one, two);
        verify(disabled, never()).prepare(any(), anyBoolean(), any());
        assertThat(new ToolRegistry(List.of()).prepare(input, true, session)).isEmpty();
    }
}
