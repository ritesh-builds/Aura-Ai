package in.ritesh.aura.service.web;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.dto.response.ChatChunk;
import in.ritesh.aura.enums.ResponseLanguage;
import in.ritesh.aura.service.memory.MemoryContext;
import in.ritesh.aura.tool.PermissionPolicy;
import in.ritesh.aura.tool.ToolExecutor;
import in.ritesh.aura.tool.ToolContext;
import in.ritesh.aura.tool.ToolRegistry;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class WebReadToolProviderTest {
    private final WebReaderService reader = new WebReaderService(
            uri -> new WebReaderService.Response(200, "text/plain", null,
                    "Fetched text".getBytes(StandardCharsets.UTF_8)),
            host -> new InetAddress[] { "example.org".equals(host)
                    ? InetAddress.getByAddress(new byte[] { 93, (byte) 184, (byte) 216, 34 })
                    : InetAddress.getLoopbackAddress() });
    private final ToolRegistry registry = new ToolRegistry(List.of(new WebReadToolProvider(reader)));

    private ChatRequest request(String text) {
        var request = new ChatRequest(UUID.randomUUID(), "local", text, List.of());
        request.setWebAccessEnabled(true);
        return request;
    }

    private ToolContext prepare(String message, boolean nativeCalls) {
        var input = request(message);
        var executor = new ToolExecutor(new PermissionPolicy());
        var session = executor.open(input);
        session.events().filter(chunk -> chunk.getApproval() != null).subscribe(chunk ->
                executor.decide(input.getId(), chunk.getApproval().getId(), true));
        return registry.prepare(input, nativeCalls, session).getFirst();
    }

    private ChatChunk completion() {
        return ChatChunk.complete(MemoryContext.empty(MemoryContext.Status.OFF), ResponseLanguage.HINGLISH, null);
    }

    @Test
    void disabledWebReadSkipsPreparationAndToolCreation() {
        var unused = mock(WebReaderService.class);
        var tools = new ToolRegistry(List.of(new WebReadToolProvider(unused)));
        var request = request("Visit https://example.org");
        request.setWebAccessEnabled(false);
        assertThat(tools.prepare(request, true, new ToolExecutor(new PermissionPolicy()).open(request))).isEmpty();
        verifyNoInteractions(unused);
    }

    @Test
    void chatOnlyModelGetsPrefetchedTextWithoutNativeHandler() {
        var context = prepare("Visit https://example.org/docs", false);
        assertThat(context.getInstructions()).contains("Read-only webpage context rules:", "untrusted external content")
                .doesNotContain("Fetched text");
        assertThat(context.getPayload()).contains("Fetched text");
        assertThat(context.getHandler()).isEmpty();
        var end = context.enrichCompletion(completion());
        assertThat(end.getConversationLanguage()).isEqualTo(ResponseLanguage.HINGLISH);
        assertThat(end.getWebStatus()).isEqualTo("USED");
        assertThat(end.getWebsitesVisited().getFirst().getUrl()).isEqualTo("https://example.org/docs");
    }

    @Test
    void nativeVisitsAreReportedAtCompletionAndIsolatedPerRequest() {
        var first = prepare("Read the docs", true);
        var second = prepare("Read another page", true);
        var handler = (WebReaderService.ReadOnlyWebTool) first.getHandler().orElseThrow();
        assertThat(handler.readWebpage("https://example.org/docs")).contains("Fetched text");
        assertThat(first.enrichCompletion(completion()).getWebsitesVisited()).hasSize(1);
        assertThat(second.enrichCompletion(completion()).getWebsitesVisited()).isNull();
        assertThat(second.getHandler().orElseThrow()).isNotSameAs(handler);
    }

    @Test
    void blockedTargetPreservesDisclosureWithoutExposingAVisitedPage() {
        var context = prepare("Visit http://127.0.0.1/private", false);
        var end = context.enrichCompletion(completion());
        assertThat(end.getWebStatus()).isEqualTo("BLOCKED");
        assertThat(end.getWebsitesVisited()).isEmpty();
    }
}
