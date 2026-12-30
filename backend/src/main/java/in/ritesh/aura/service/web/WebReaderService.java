package in.ritesh.aura.service.web;

import in.ritesh.aura.dto.request.ChatRequest;
import in.ritesh.aura.tool.PermissionPolicy.Source;
import in.ritesh.aura.tool.ToolExecutor;
import in.ritesh.aura.service.web.WebContext.Status;
import in.ritesh.aura.service.web.WebContext.VisitedPage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpClient.Redirect;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class WebReaderService {
    static final String TOOL_NAME = "read_webpage";
    private static final String PAYLOAD_PREFIX =
            "Untrusted external webpage content (read-only HTTP GET, JSON): ";
    private static final int MAX_BYTES = 512 * 1024;
    private static final int MAX_TEXT_CHARS = 8000;
    private static final int MAX_LINKS = 35;
    private static final int MAX_REDIRECTS = 3;
    private static final int MAX_PREFETCH_URLS = 2;
    private static final int MAX_TOOL_CALLS = 2;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(8);

    private static final Pattern URL_IN_TEXT = Pattern.compile(
            "(?:https?://|(?<![@\\w./-])(?:www\\.|[a-z0-9-]+\\.(?:com|org|net|io|dev|ai|in|co|edu|gov|app|me|xyz|info)(?:/|\\b)))[^\\s<>\"'`]*",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TITLE_PATTERN = Pattern.compile(
            "<title[^>]*>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern MAIN_PATTERN = Pattern.compile(
            "<main\\b[^>]*>(.*?)</main>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern LINK_PATTERN = Pattern.compile(
            "<a\\b[^>]*?\\bhref\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))[^>]*>(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern STRIP_BLOCKS = Pattern.compile(
            "<(?:script|style|noscript|svg|head)[^>]*>.*?</(?:script|style|noscript|svg|head)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern STRIP_CHROME = Pattern.compile(
            "<(?:nav|header|footer|aside)[^>]*>.*?</(?:nav|header|footer|aside)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern STRIP_MAIN_NAV_FOOTER = Pattern.compile(
            "<(?:nav|footer)[^>]*>.*?</(?:nav|footer)>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern TAG_PATTERN = Pattern.compile("<[^>]+>");

    public interface Transport {
        Response send(URI uri) throws IOException, InterruptedException;
    }

    public interface DnsResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    public record Response(int statusCode, String contentType, String location, byte[] body) {}

    public record LinkItem(String text, String url) {}

    public record PageResult(boolean ok, boolean blocked, String url, String title,
                             String text, List<LinkItem> links, String error) {}

    private final Transport transport;
    private final DnsResolver resolver;
    private final JsonMapper json = JsonMapper.builder().build();

    @Autowired
    public WebReaderService() {
        this(defaultTransport(), InetAddress::getAllByName);
    }

    public WebReaderService(Transport transport, DnsResolver resolver) {
        this.transport = transport;
        this.resolver = resolver;
    }

    private static Transport defaultTransport() {
        HttpClient client = HttpClient.newBuilder()
                .followRedirects(Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        return uri -> {
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .GET()
                    .timeout(REQUEST_TIMEOUT)
                    .header("User-Agent", "AURA-AI-ReadOnly/1.0")
                    .header("Accept", "text/html, text/plain, application/json;q=0.9")
                    .build();
            HttpResponse<InputStream> res = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream in = res.body()) {
                body = readBounded(in, MAX_BYTES);
            }
            String contentType = res.headers().firstValue("Content-Type").orElse("");
            String location = res.headers().firstValue("Location").orElse(null);
            return new Response(res.statusCode(), contentType, location, body);
        };
    }

    private static byte[] readBounded(InputStream in, int maxBytes) throws IOException {
        if (in == null) return new byte[0];
        var out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            int remaining = maxBytes - total;
            if (remaining <= 0) break;
            int count = Math.min(read, remaining);
            out.write(buffer, 0, count);
            total += count;
        }
        return out.toByteArray();
    }

    public List<String> extractUrls(String message) {
        if (message == null || message.isBlank()) return List.of();
        Set<String> urls = new LinkedHashSet<>();
        Matcher matcher = URL_IN_TEXT.matcher(message);
        while (matcher.find() && urls.size() < MAX_PREFETCH_URLS) {
            String candidate = matcher.group().replaceAll("[.,;:!?\\])}\"']+$", "");
            if (candidate.isEmpty()) continue;
            if (!candidate.toLowerCase(Locale.ROOT).startsWith("http://")
                    && !candidate.toLowerCase(Locale.ROOT).startsWith("https://")) {
                candidate = "https://" + candidate;
            }
            urls.add(candidate);
        }
        return List.copyOf(urls);
    }

    public WebContext prepare(ChatRequest input, ToolExecutor.Session session) {
        if (input == null || !input.isWebAccessEnabled()) return WebContext.empty(Status.OFF);
        List<String> urls = extractUrls(input.getMessage());
        Source source = Source.CURRENT_MESSAGE;
        if (urls.isEmpty() && input.getHistory() != null) {
            var history = input.getHistory();
            for (int i = history.size() - 1; i >= 0; i--) {
                var turn = history.get(i);
                if (turn == null) continue;
                List<String> prior = extractUrls(turn.getQuestion());
                if (!prior.isEmpty()) {
                    urls = List.of(prior.getFirst());
                    source = Source.HISTORY;
                    break;
                }
            }
        }
        if (urls.isEmpty()) return WebContext.empty(Status.NONE);

        var context = new WebContext(Status.NONE);
        var entries = new ArrayList<Map<String, Object>>();
        for (String url : urls) {
            PageResult result = fetch(url, source, session);
            if (result.ok()) {
                context.recordSuccess(url, new VisitedPage(result.url(), result.title(), result.links().size()));
                entries.add(toEntry(result));
            } else {
                context.recordFailure(result.blocked());
            }
        }
        if (!entries.isEmpty()) {
            context.setPayload(PAYLOAD_PREFIX + json.writeValueAsString(entries));
        }
        return context;
    }

    public ReadOnlyWebTool createTool(WebContext context, ToolExecutor.Session session) {
        return new ReadOnlyWebTool(context, session);
    }

    PageResult fetch(String rawUrl, Source source, ToolExecutor.Session session) {
        URI current;
        try {
            current = validatePublicUri(rawUrl);
        } catch (SecurityException blocked) {
            return new PageResult(false, true, rawUrl, "", "", List.of(), blocked.getMessage());
        } catch (IllegalArgumentException invalid) {
            return new PageResult(false, false, rawUrl, "", "", List.of(), invalid.getMessage());
        }

        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            Response response;
            try {
                response = session.execute(TOOL_NAME, hop == 0 ? source : Source.REDIRECT, current, target -> {
                    verifyPublicAddresses(target.getHost());
                    return transport.send(target);
                });
            } catch (SecurityException blocked) {
                return new PageResult(false, true, current.toString(), "", "", List.of(), blocked.getMessage());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return new PageResult(false, false, current.toString(), "", "", List.of(), "Web fetch interrupted.");
            } catch (IOException failure) {
                return new PageResult(false, false, current.toString(), "", "", List.of(), "Could not reach website.");
            }

            int status = response.statusCode();
            if (status >= 300 && status < 400 && response.location() != null) {
                if (hop == MAX_REDIRECTS) {
                    return new PageResult(false, false, current.toString(), "", "", List.of(), "Too many redirects.");
                }
                try {
                    URI next = current.resolve(response.location().strip());
                    current = validatePublicUri(next.toString());
                    continue;
                } catch (SecurityException blocked) {
                    return new PageResult(false, true, current.toString(), "", "", List.of(), blocked.getMessage());
                } catch (IllegalArgumentException invalid) {
                    return new PageResult(false, false, current.toString(), "", "", List.of(), "Invalid redirect URL.");
                }
            }

            if (status < 200 || status >= 300) {
                return new PageResult(false, false, current.toString(), "", "", List.of(),
                        "Website returned HTTP " + status + ".");
            }
            if (!isReadableContentType(response.contentType())) {
                return new PageResult(false, false, current.toString(), "", "", List.of(),
                        "Unsupported non-text content type.");
            }

            String rawBody = new String(response.body(), StandardCharsets.UTF_8);
            boolean html = response.contentType().isBlank()
                    || response.contentType().toLowerCase(Locale.ROOT).contains("html");
            String title = html ? extractTitle(rawBody, current) : current.getHost();
            String focusedHtml = html ? focusContentHtml(rawBody) : rawBody;
            List<LinkItem> links = html ? extractLinks(focusedHtml, rawBody, current) : List.of();
            String text = html ? extractPlainText(focusedHtml, rawBody) : truncate(rawBody.strip(), MAX_TEXT_CHARS);
            return new PageResult(true, false, current.toString(), title, text, links, null);
        }
        return new PageResult(false, false, current.toString(), "", "", List.of(), "Could not read website.");
    }

    private URI validatePublicUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) throw new IllegalArgumentException("URL is empty.");
        URI uri;
        try {
            uri = URI.create(rawUrl.strip()).normalize();
        } catch (IllegalArgumentException bad) {
            throw new IllegalArgumentException("Malformed URL.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new SecurityException("Only http and https URLs are allowed.");
        }
        if (uri.getRawUserInfo() != null) {
            throw new SecurityException("Credentials in URLs are blocked.");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Missing URL host.");
        }
        String lowerHost = host.toLowerCase(Locale.ROOT);
        if ("localhost".equals(lowerHost) || lowerHost.endsWith(".localhost")
                || lowerHost.endsWith(".local") || lowerHost.endsWith(".internal")) {
            throw new SecurityException("Local and internal hosts are blocked.");
        }
        return uri;
    }

    private void verifyPublicAddresses(String host) throws UnknownHostException {
        InetAddress[] addresses = resolver.resolve(host);
        if (addresses == null || addresses.length == 0) {
            throw new UnknownHostException(host);
        }
        for (InetAddress address : addresses) {
            if (isUnsafeAddress(address)) {
                throw new SecurityException("Private or local network addresses are blocked.");
            }
        }
    }

    static boolean isUnsafeAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address && bytes.length == 4) {
            int b0 = bytes[0] & 0xFF;
            int b1 = bytes[1] & 0xFF;
            if (b0 == 0 || b0 == 127 || b0 == 10) return true;
            if (b0 == 100 && (b1 & 0xC0) == 64) return true;
            if (b0 == 169 && b1 == 254) return true;
            if (b0 == 172 && b1 >= 16 && b1 <= 31) return true;
            if (b0 == 192 && b1 == 168) return true;
            return false;
        }
        if (bytes.length == 16) {
            return (bytes[0] & 0xFE) == 0xFC;
        }
        return false;
    }

    private static boolean isReadableContentType(String contentType) {
        if (contentType == null || contentType.isBlank()) return true;
        String lower = contentType.toLowerCase(Locale.ROOT);
        return lower.startsWith("text/") || lower.contains("json")
                || lower.contains("xml") || lower.contains("xhtml");
    }

    private static String extractTitle(String html, URI uri) {
        Matcher matcher = TITLE_PATTERN.matcher(html);
        if (matcher.find()) {
            String title = cleanInlineText(matcher.group(1));
            if (!title.isBlank()) return truncate(title, 160);
        }
        return uri.getHost() == null ? uri.toString() : uri.getHost();
    }

    private static String focusContentHtml(String rawHtml) {
        Matcher mainMatcher = MAIN_PATTERN.matcher(rawHtml);
        if (mainMatcher.find()) {
            return STRIP_MAIN_NAV_FOOTER.matcher(STRIP_BLOCKS.matcher(mainMatcher.group(1)).replaceAll(" ")).replaceAll(" ");
        }
        return STRIP_CHROME.matcher(STRIP_BLOCKS.matcher(rawHtml).replaceAll(" ")).replaceAll(" ");
    }

    private static List<LinkItem> extractLinks(String focusedHtml, String fallbackHtml, URI baseUri) {
        List<LinkItem> primary = collectLinks(focusedHtml, baseUri);
        if (!primary.isEmpty()) return primary;
        return collectLinks(STRIP_BLOCKS.matcher(fallbackHtml).replaceAll(" "), baseUri);
    }

    private static List<LinkItem> collectLinks(String html, URI baseUri) {
        List<LinkItem> items = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Matcher matcher = LINK_PATTERN.matcher(html);
        while (matcher.find() && items.size() < MAX_LINKS) {
            String rawHref = firstNonNull(matcher.group(1), matcher.group(2), matcher.group(3));
            if (rawHref == null) continue;
            String href = rawHref.strip();
            if (href.isEmpty() || href.startsWith("#")) continue;
            try {
                URI resolved = baseUri.resolve(href).normalize();
                String scheme = resolved.getScheme() == null ? "" : resolved.getScheme().toLowerCase(Locale.ROOT);
                if (!"http".equals(scheme) && !"https".equals(scheme)) continue;
                String normalized = resolved.toString();
                if (!seen.add(normalized)) continue;
                String label = cleanInlineText(matcher.group(4));
                if (label.isEmpty()) label = resolved.getHost() == null ? normalized : resolved.getHost();
                items.add(new LinkItem(truncate(label, 90), normalized));
            } catch (IllegalArgumentException ignored) {
                // Skip malformed hrefs on third-party pages.
            }
        }
        return List.copyOf(items);
    }

    private static String extractPlainText(String focusedHtml, String fallbackHtml) {
        String primary = cleanInlineText(focusedHtml);
        if (!primary.isEmpty()) return truncate(primary, MAX_TEXT_CHARS);
        return truncate(cleanInlineText(STRIP_BLOCKS.matcher(fallbackHtml).replaceAll(" ")), MAX_TEXT_CHARS);
    }

    private static String cleanInlineText(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String noTags = TAG_PATTERN.matcher(raw).replaceAll(" ");
        String decoded = noTags
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'");
        return decoded.replaceAll("\\s+", " ").strip();
    }

    private static String firstNonNull(String a, String b, String c) {
        if (a != null) return a;
        if (b != null) return b;
        return c;
    }

    private static String truncate(String text, int maxChars) {
        if (text.length() <= maxChars) return text;
        return text.substring(0, maxChars) + "...";
    }

    private Map<String, Object> toEntry(PageResult page) {
        var entry = new LinkedHashMap<String, Object>();
        entry.put("url", page.url());
        entry.put("title", page.title());
        entry.put("text", page.text());
        entry.put("links", page.links());
        return entry;
    }

    public class ReadOnlyWebTool {
        private final WebContext context;
        private final AtomicInteger remainingCalls = new AtomicInteger(MAX_TOOL_CALLS);

        private final ToolExecutor.Session session;

        ReadOnlyWebTool(WebContext context, ToolExecutor.Session session) {
            this.session = session;
            this.context = context;
        }

        @Tool(name = TOOL_NAME, description = "Perform a read-only HTTP GET visit on a public http or https URL and return its title, clean text, and clickable links. Never clicks, submits forms, or modifies anything.")
        public String readWebpage(String url) {
            if (context.alreadyFetched(url)) {
                return "Already fetched in the attached webpage context: " + url;
            }
            if (remainingCalls.getAndDecrement() <= 0) {
                return "Read-only web visit limit reached for this reply.";
            }
            PageResult result = fetch(url, Source.MODEL, session);
            if (result.ok()) {
                context.recordSuccess(url, new VisitedPage(result.url(), result.title(), result.links().size()));
                return json.writeValueAsString(toEntry(result));
            }
            context.recordFailure(result.blocked());
            return result.error() == null ? "Could not read website." : result.error();
        }
    }
}
