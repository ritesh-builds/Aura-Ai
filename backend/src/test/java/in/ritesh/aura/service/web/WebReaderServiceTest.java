package in.ritesh.aura.service.web;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.tool.PermissionPolicy;
import in.ritesh.aura.tool.ToolExecutor;
import in.ritesh.aura.tool.PermissionPolicy.Source;
import in.ritesh.aura.service.web.WebContext.Status;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebReaderServiceTest {
    private final ToolExecutor executor = new ToolExecutor(new PermissionPolicy());

    private ToolExecutor.Session approved(ChatRequest request, Source expected) {
        var session = executor.open(request);
        session.events().filter(chunk -> chunk.getApproval() != null).subscribe(chunk -> {
            var approval = chunk.getApproval();
            executor.decide(request.getId(), approval.getId(), expected.name().equals(approval.getSource()));
        });
        return session;
    }

    @Test
    void blocksPrivateLocalhostFileAndUnsafeRedirectTargets() {
        var request = new ChatRequest(UUID.randomUUID(), "local", "visit", List.of());
        request.setWebAccessEnabled(true);
        var session = approved(request, Source.REDIRECT);
        var service = new WebReaderService(
                uri -> {
                    if (uri.toString().equals("https://public.example.com/start")) {
                        return new WebReaderService.Response(302, "", "http://127.0.0.1:8082/secret", new byte[0]);
                    }
                    throw new AssertionError("Should never contact blocked targets: " + uri);
                },
                host -> switch (host) {
                    case "public.example.com" -> new InetAddress[] { InetAddress.getByAddress(host, new byte[] { 93, (byte) 184, (byte) 216, 34 }) };
                    case "internal-alias.com" -> new InetAddress[] { InetAddress.getByAddress(host, new byte[] { (byte) 192, (byte) 168, 1, 10 }) };
                    default -> new InetAddress[] { InetAddress.getLoopbackAddress() };
                });

        assertThat(service.fetch("file:///etc/passwd", Source.CURRENT_MESSAGE, session).blocked()).isTrue();
        assertThat(service.fetch("http://localhost:11434/api/tags", Source.CURRENT_MESSAGE, session).blocked()).isTrue();
        assertThat(service.fetch("http://127.0.0.1:8082/", Source.CURRENT_MESSAGE, session).blocked()).isTrue();
        assertThat(service.fetch("https://internal-alias.com/admin", Source.CURRENT_MESSAGE, session).blocked()).isTrue();
        assertThat(service.fetch("https://public.example.com/start", Source.CURRENT_MESSAGE, session).blocked()).isTrue();
    }

    @Test
    void extractsCleanTitlePlainTextAndResolvedLinksFromHtml() {
        String html = """
                <html>
                  <head><title>Spring AI Guide</title><style>.x{color:red}</style></head>
                  <body>
                    <script>alert('ignore me')</script>
                    <h1>Welcome to Docs</h1>
                    <p>Read <a href="/guides/start">Getting Started</a> or <a href="javascript:void(0)">Bad Link</a>.</p>
                    <a href="https://spring.io/projects/spring-ai">Spring AI Home</a>
                  </body>
                </html>
                """;
        var service = new WebReaderService(
                uri -> new WebReaderService.Response(200, "text/html; charset=utf-8", null, html.getBytes(StandardCharsets.UTF_8)),
                host -> new InetAddress[] { InetAddress.getByAddress(host, new byte[] { 93, (byte) 184, (byte) 216, 34 }) });

        var request = new ChatRequest(UUID.randomUUID(), "gemma3:4b", "Visit https://docs.example.com/ai and summarize.", List.of());
        request.setWebAccessEnabled(true);
        WebContext context = service.prepare(request, executor.open(request));

        assertThat(context.getStatus()).isEqualTo(Status.USED);
        assertThat(context.getPages()).hasSize(1);
        assertThat(context.getPages().getFirst().getTitle()).isEqualTo("Spring AI Guide");
        assertThat(context.getPages().getFirst().getLinkCount()).isEqualTo(2);
        assertThat(context.getPayload())
                .contains("Untrusted external webpage content", "Welcome to Docs")
                .contains("https://docs.example.com/guides/start", "https://spring.io/projects/spring-ai")
                .doesNotContain("alert('ignore me')", "javascript:void(0)");
    }

    @Test
    void skipsFetchingWhenWebAccessIsDisabled() {
        var service = new WebReaderService(
                uri -> { throw new AssertionError("Should not fetch when disabled"); },
                host -> new InetAddress[0]);

        var request = new ChatRequest(UUID.randomUUID(), "gemma3:4b", "Check https://example.com", List.of());
        request.setWebAccessEnabled(false);

        WebContext context = service.prepare(request, executor.open(request));
        assertThat(context.getStatus()).isEqualTo(Status.OFF);
        assertThat(context.getPages()).isEmpty();
    }

    @Test
    void extractsBareDomainUrlsIgnoresFilenamesAndPrefersMainContent() {
        String githubLikeHtml = """
                <html>
                  <head><title>ritesh-builds · GitHub</title></head>
                  <body>
                    <header><nav><a href="/login">Sign in</a><a href="/pricing">Pricing</a></nav></header>
                    <main>
                      <h1>ritesh-builds</h1>
                      <ol>
                        <li><a href="/ritesh-builds/aura-ai">aura-ai</a> Personal AI workspace</li>
                      </ol>
                    </main>
                    <footer><a href="/about">About</a></footer>
                  </body>
                </html>
                """;
        var service = new WebReaderService(
                uri -> new WebReaderService.Response(200, "text/html", null, githubLikeHtml.getBytes(StandardCharsets.UTF_8)),
                host -> new InetAddress[] { InetAddress.getByAddress(host, new byte[] { 93, (byte) 184, (byte) 216, 34 }) });

        assertThat(service.extractUrls("Check github.com/ritesh-builds and Chat.tsx or mail me@gmail.com"))
                .containsExactly("https://github.com/ritesh-builds");

        var request = new ChatRequest(UUID.randomUUID(), "gemma3:4b", "github.com/ritesh-builds", List.of());
        request.setWebAccessEnabled(true);
        WebContext context = service.prepare(request, executor.open(request));

        assertThat(context.getStatus()).isEqualTo(Status.USED);
        assertThat(context.getPages().getFirst().getLinkCount()).isEqualTo(1);
        assertThat(context.getPayload())
                .contains("https://github.com/ritesh-builds/aura-ai", "Personal AI workspace")
                .doesNotContain("/login", "/pricing", "/about");

        var priorTurn = new ChatRequest.Turn();
        priorTurn.setQuestion("github.com/ritesh-builds");
        priorTurn.setAnswer("Here are the repos.");
        var followUp = new ChatRequest(UUID.randomUUID(), "gemma3:4b", "give me the project link", List.of(priorTurn));
        followUp.setWebAccessEnabled(true);
        WebContext followContext = service.prepare(followUp, approved(followUp, Source.HISTORY));
        assertThat(followContext.getStatus()).isEqualTo(Status.USED);
        assertThat(followContext.getPages()).hasSize(1);
    }
}
