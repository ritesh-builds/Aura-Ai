package in.ritesh.jarvis.dto.request;

import in.ritesh.jarvis.enums.MemoryStatus;
import in.ritesh.jarvis.enums.MemoryType;
import jakarta.validation.constraints.*;

public class MemorySearch {
    private static final int MAX_PAGE_SIZE = 100;

    @Min(0)
    @Max(Integer.MAX_VALUE / MAX_PAGE_SIZE)
    private int page;

    @Min(1) @Max(MAX_PAGE_SIZE)
    private int size = 20;

    @NotNull @Size(max = 128)
    private String q = "";

    @NotNull
    private MemoryStatus status = MemoryStatus.ACTIVE;

    private MemoryType type;

    public enum Order { NEWEST, OLDEST, IMPORTANCE, KEY }

    @NotNull
    private Order sort = Order.NEWEST;

    public int getPage() { return page; }
    public void setPage(int page) { this.page = page; }
    public int getSize() { return size; }
    public void setSize(int size) { this.size = size; }
    public String getQ() { return q; }
    public void setQ(String q) { this.q = q; }
    public MemoryStatus getStatus() { return status; }
    public void setStatus(MemoryStatus status) { this.status = status; }
    public MemoryType getType() { return type; }
    public void setType(MemoryType type) { this.type = type; }
    public Order getSort() { return sort; }
    public void setSort(Order sort) { this.sort = sort; }
}
