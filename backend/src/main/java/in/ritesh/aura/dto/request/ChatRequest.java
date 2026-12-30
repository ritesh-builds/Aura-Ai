package in.ritesh.aura.dto.request;

import in.ritesh.aura.enums.ResponseLanguage;
import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public class ChatRequest {
    @NotNull
    private UUID id;

    @NotBlank
    @Size(max = 255)
    private String model;

    @Size(max = 255)
    private String extractionModel;

    private boolean extractionEnabled = true;

    private boolean memoryEnabled;
    private boolean temporary;
    private boolean webAccessEnabled;

    @NotNull
    private ResponseLanguage conversationLanguage = ResponseLanguage.DEFAULT;

    public ResponseLanguage getConversationLanguage() { return conversationLanguage; }
    public void setConversationLanguage(ResponseLanguage language) { this.conversationLanguage = language; }
    public boolean isTemporary() { return temporary; }
    public void setTemporary(boolean temporary) { this.temporary = temporary; }

    public boolean isMemoryEnabled() { return memoryEnabled; }
    public void setMemoryEnabled(boolean memoryEnabled) { this.memoryEnabled = memoryEnabled; }

    public boolean isWebAccessEnabled() { return webAccessEnabled; }
    public void setWebAccessEnabled(boolean webAccessEnabled) { this.webAccessEnabled = webAccessEnabled; }

    @NotBlank
    @Size(max = 16000)
    private String message;

    @NotNull
    @Size(max = 6)
    private List<@NotNull @Valid Turn> history;

    @JsonCreator
    public ChatRequest() {}

    public ChatRequest(UUID id, String model, String message, List<Turn> history) {
        this.id = id;
        this.model = model;
        this.message = message;
        this.history = history;
    }

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }

    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }

    public String getExtractionModel() { return extractionModel; }
    public void setExtractionModel(String extractionModel) { this.extractionModel = extractionModel; }
    public boolean isExtractionEnabled() { return extractionEnabled; }
    public void setExtractionEnabled(boolean extractionEnabled) { this.extractionEnabled = extractionEnabled; }

    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }

    public List<Turn> getHistory() { return history; }
    public void setHistory(List<Turn> history) { this.history = history; }

    public static class Turn {
        @NotBlank
        @Size(max = 16000)
        private String question;

        @NotBlank
        @Size(max = 16000)
        private String answer;

        public String getQuestion() { return question; }
        public void setQuestion(String question) { this.question = question; }

        public String getAnswer() { return answer; }
        public void setAnswer(String answer) { this.answer = answer; }
    }
}
