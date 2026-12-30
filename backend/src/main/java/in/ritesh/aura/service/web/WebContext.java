package in.ritesh.aura.service.web;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;

public class WebContext {
    public enum Status {
        OFF, USED, NONE, BLOCKED, UNAVAILABLE
    }

    public static class VisitedPage {
        private final String url;
        private final String title;
        private final int linkCount;

        public VisitedPage(String url, String title, int linkCount) {
            this.url = url;
            this.title = title;
            this.linkCount = linkCount;
        }

        public String getUrl() { return url; }
        public String getTitle() { return title; }
        public int getLinkCount() { return linkCount; }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof VisitedPage that)) return false;
            return linkCount == that.linkCount
                    && Objects.equals(url, that.url)
                    && Objects.equals(title, that.title);
        }

        @Override
        public int hashCode() {
            return Objects.hash(url, title, linkCount);
        }
    }

    private final Status initialStatus;
    private final List<VisitedPage> pages = new CopyOnWriteArrayList<>();
    private final Set<String> fetchedUrls = ConcurrentHashMap.newKeySet();
    private volatile boolean blocked;
    private volatile boolean unavailable;
    private volatile String payload = "";

    public WebContext(Status initialStatus) {
        this.initialStatus = initialStatus;
    }

    public static WebContext empty(Status status) {
        return new WebContext(status);
    }

    public void recordSuccess(String requestedUrl, VisitedPage page) {
        if (requestedUrl != null) fetchedUrls.add(requestedUrl);
        if (page.getUrl() != null) fetchedUrls.add(page.getUrl());
        pages.add(page);
    }

    public void recordFailure(boolean blockedRequest) {
        if (blockedRequest) this.blocked = true;
        else this.unavailable = true;
    }

    public boolean alreadyFetched(String url) {
        return url != null && fetchedUrls.contains(url);
    }

    public boolean hasPages() {
        return !pages.isEmpty();
    }

    public List<VisitedPage> getPages() {
        return List.copyOf(pages);
    }

    public Status getStatus() {
        if (initialStatus == Status.OFF) return Status.OFF;
        if (!pages.isEmpty()) return Status.USED;
        if (blocked) return Status.BLOCKED;
        if (unavailable) return Status.UNAVAILABLE;
        return initialStatus;
    }

    public String getPayload() {
        return payload;
    }

    public void setPayload(String payload) {
        this.payload = payload == null ? "" : payload;
    }
}
