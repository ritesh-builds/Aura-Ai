package in.ritesh.jarvis.dto.response;

import java.util.List;
import org.springframework.data.domain.Page;

public class MemoryPage {
    private final List<MemoryResponse> items;
    private final int page;
    private final int size;
    private final long totalElements;
    private final int totalPages;

    public MemoryPage(Page<MemoryResponse> result) {
        items = result.getContent();
        page = result.getNumber();
        size = result.getSize();
        totalElements = result.getTotalElements();
        totalPages = result.getTotalPages();
    }

    public List<MemoryResponse> getItems() { return items; }
    public int getPage() { return page; }
    public int getSize() { return size; }
    public long getTotalElements() { return totalElements; }
    public int getTotalPages() { return totalPages; }
}
