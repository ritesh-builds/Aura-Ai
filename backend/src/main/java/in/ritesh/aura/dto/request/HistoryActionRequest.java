package in.ritesh.aura.dto.request;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class HistoryActionRequest {
    public enum Action {
        PIN, UNPIN, RENAME, TRASH, RESTORE, PURGE;

        @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
        public static Action parse(String value) { return valueOf(value); }
    }

    @NotNull
    private Action action;

    @NotNull
    @Min(0)
    private Long revision;

    @Size(max = 80)
    @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "Use a single line.")
    private String title;

    public Action getAction() { return action; }
    public void setAction(Action action) { this.action = action; }
    public Long getRevision() { return revision; }
    public void setRevision(Long revision) { this.revision = revision; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title == null ? null : title.strip(); }

    @AssertTrue(message = "Supply a nonblank title only for rename.")
    public boolean isTitleValid() {
        return action == Action.RENAME
                ? title != null && title.codePoints().anyMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c))
                : title == null;
    }
}
