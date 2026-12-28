package in.ritesh.aura.dto.request;

import in.ritesh.aura.enums.ResponseLanguage;
import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Objects;

public class HistoryRequest {
    @Valid
    @NotNull
    private Turn turn;

    @NotNull
    @Min(-1)
    private Long revision;

    private boolean replace;
    private ResponseLanguage conversationLanguage;

    public ResponseLanguage getConversationLanguage() { return conversationLanguage; }
    public void setConversationLanguage(ResponseLanguage language) { this.conversationLanguage = language; }

    @JsonCreator
    public HistoryRequest() {}

    public HistoryRequest(Turn turn, Long revision, boolean replace) {
        this.turn = turn;
        this.revision = revision;
        this.replace = replace;
    }

    public Turn getTurn() { return turn; }
    public void setTurn(Turn turn) { this.turn = turn; }

    public Long getRevision() { return revision; }
    public void setRevision(Long revision) { this.revision = revision; }

    public boolean getReplace() { return replace; }
    public void setReplace(boolean replace) { this.replace = replace; }

    public static class Turn {
        @NotBlank
        @Size(max = 16000)
        private String question;

        @NotBlank
        @Size(max = 1_000_000)
        private String answer;

        @NotBlank
        @Size(max = 255)
        private String model;

        @JsonCreator
        public Turn() {}

        public Turn(String question, String answer, String model) {
            this.question = question;
            this.answer = answer;
            this.model = model;
        }

        public String getQuestion() { return question; }
        public void setQuestion(String question) { this.question = question; }

        public String getAnswer() { return answer; }
        public void setAnswer(String answer) { this.answer = answer; }

        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Turn that)) return false;
            return Objects.equals(question, that.question)
                    && Objects.equals(answer, that.answer)
                    && Objects.equals(model, that.model);
        }

        @Override
        public int hashCode() {
            return Objects.hash(question, answer, model);
        }
    }
}
