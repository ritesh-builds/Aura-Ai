# AURA AI architecture

## Saved memory in chat

Phase 4D connects the chat service to a replaceable memory retrieval strategy. The prompt builder bounds the selected context and the provider supplies it as untrusted data. The client can display the selected facts from the completion event without persisting a second copy in chat history. See [retrieval, scoring and failure handling](memory-retrieval.md).

## Phase 2A model discovery

AURA AI is a layered Spring Boot modular monolith. Its entry point is `in.ritesh.aura.AuraAiApplication`. The Next.js route handler forwards the catalog request to Spring on loopback. The browser needs no cross-origin permissions.

```text
Next.js library → GET /api/v1/models → ModelController → ModelService
                                                       ↓
                                                OllamaCatalogClient
                                           GET /api/tags + POST /api/show
```

The controller owns HTTP. The service groups tags by digest, prefers the configured tag and filters for local completion capability. The provider owns Ollama's JSON format and timeouts. No inference is needed to list models. The selected tag stays in browser storage. Refresh rechecks the catalog and falls back to an available model if a selection disappears.

The response contains `models`, `defaultModel` and `unavailableCount`. Embedding-only and remote entries are excluded. One unreadable model does not suppress working models. The controller advice returns 502 for unusable metadata, 503 for connection failures and 504 for timeouts. Discovery is sequential. The frontend imposes a 15-second total timeout.

## Approved memory storage

On a successful stream, DefaultChatService publishes a ChatCompletedEvent with the request ID, the current user message and the model selected at send time. Set `extractionEnabled` to false to opt out or pass an optional `extractionModel` in the chat body. The selection defaults to the chat model. PersonalFactPolicy filters likely personal statements and common sensitive patterns before the listener submits work. This heuristic can miss relevant facts or select irrelevant ones.

One worker accepts ten waiting jobs and defers starting while chat is busy. The 60 second budget includes queue time. Already running local inference can still compete for GPU time. Spring AI requests structured JSON. The parser accepts up to three validated, distinct suggestions quoting the supplied message. A failed check does not change the completed chat.

GET `/api/v1/chat/{requestId}/suggestions` returns 204 when no job is available. Otherwise it returns a state (PENDING, READY, BUSY or FAILED) and a suggestions array. The process keeps up to 128 jobs for five minutes, deduplicated by request ID. Results are temporary and lost on restart. Only an explicit Save sends the approved fact to the memory endpoint. No extraction task writes to the database.

The Spring backend exposes these loopback endpoints with the `mysql` profile and in isolated `historytest` tests. The default tab-only profile has no memory API. MemoryController delegates to MemoryService, which validates approval, content, source and revision before writing through MemoryRepository. No model calls this API.

| Method | Path | Result |
| --- | --- | --- |
| GET | `/api/v1/memories` | Active facts, most recently updated first |
| GET | `/api/v1/memories?status=ARCHIVED` | Archived facts |
| GET | `/api/v1/memories/search` | A page of facts filtered by status, category and text |
| POST | `/api/v1/memories` | Create a fact and return HTTP 201 with its ID and revision |
| PUT | `/api/v1/memories/{id}` | Edit an active fact using the latest revision in the body |
| PATCH | `/api/v1/memories/{id}/archive?revision=1` | Archive the specified revision and retain the row |
| PATCH | `/api/v1/memories/{id}/restore?revision=2` | Restore the current archived revision |

### Browsing memories

The Memories view calls Next.js at `GET /api/v1/memories`. The proxy forwards the query to Spring's `/api/v1/memories/search`. Existing callers of the original Spring list endpoint still receive an array.

The search response includes `items`, `page`, `size`, `totalElements` and `totalPages`. Pages start at zero with 20 rows by default and a maximum of 100. Status defaults to ACTIVE. Filter by `type` and up to 128 characters of `q` for a case-insensitive substring match on key or content. Percent signs and underscores match literally. Sort values are NEWEST and OLDEST by update time, IMPORTANCE highest first, or KEY alphabetically. The ID breaks ties. Archive and restore require the latest revision. An outdated revision or incompatible state returns 409.

The database limits returned rows. The existing status, updated time and ID index supports the default order. Substring searches, result counts and deep offsets can still be expensive. Measure these queries on representative MySQL data before adding indexes or switching to cursor pagination. Concurrent updates may move entries across page boundaries.

### Example of an approved save

```json
{
  "key": "user.language",
  "content": "Use Hinglish for explanations.",
  "type": "PREFERENCE",
  "importance": 7,
  "approved": true
}
```

For an edit, include the current numeric `revision` alongside the same fields. An optional `sourceConversationId` on creation must identify an existing local conversation. Source and key remain fixed. Keys are trimmed, lowercased and unique across both statuses. Use letters and digits separated by dots, underscores or hyphens, starting with a letter. Keys allow 128 characters and content allows 2,000. Importance ranges from 1 to 10. Types are PERSONAL, PREFERENCE, EDUCATION, PROFESSIONAL, PROJECT, GOAL and HABIT.

Missing approval or invalid input returns 400. Unknown IDs return 404. Duplicate keys, archived records and stale edits return 409. Timestamps use UTC. The last access time is reserved for future retrieval. Listing records leaves it unchanged.

The client must obtain permission before setting `approved`. This flag cannot authenticate a caller. Local storage is plain text. A filter rejects common credential labels and some token formats, but cannot recognize all secrets. Keep sensitive data out of requests. Archiving retains the original content, including any separate conversation history. Prompt retrieval and permanent removal remain future work.

## First chat flow

The optional mysql profile enables HistoryController, HistoryService and Spring Data JPA repositories. GET /api/v1/chat/history lists conversation summaries by most recent update. GET /api/v1/chat/history/{id} returns ordered turns and a revision. After a complete SSE reply the browser sends PUT to the same UUID with a turn (question, answer, model), revision (-1 for creation) and a replace flag for retry. This separate write means closing the tab before the save completes can lose that turn.

One transaction stores the conversation and its two message rows or updates the last assistant answer on retry. Hibernate optimistic locking protects concurrent edits. A stale revision returns 409. Reopening loads the full thread while the model receives only the latest six successful pairs. The historytest profile uses an isolated H2 database in MySQL compatibility mode during tests.

POST `/api/v1/chat/stream` accepts a UUID `id`, local `model`, `message` and `history` of up to six completed question and answer pairs. Each text field allows 16,000 characters. SSE data contains `type` (token, complete or error) and `text`. POST `/api/v1/chat/{id}/stop` signals cancellation. The browser excludes failed and stopped turns from context.

```text
Next.js chat UI
    | POST /api/v1/chat/stream with a streamed response via Next.js
    v
AURA AI on 127.0.0.1:8082
    | ChatController -> ChatService -> AiProvider -> OllamaProvider -> Spring AI ChatClient
    v
Ollama on localhost:11434
    | qwen3.5:9b
    v
Streamed answer back to the browser
```

The browser calls the Next.js proxy. ChatController maps service events to SSE. DefaultChatService validates history, manages cancellation and applies timeouts. GlobalExceptionHandler maps invalid requests to 400 and duplicate IDs to 409. Failures during generation use SSE error events. OllamaProvider checks the local catalog and builds prompts. ChatBootstrap configures the shared Spring AI client and system prompt without loading a model at startup. To switch providers, supply one AiProvider bean and its client configuration.

## Module boundaries

Use controller, service, provider, DTO and exception packages. Add feature subpackages as the corresponding workflows grow. Keep one backend deployment.

| Planned module | Responsibility |
| --- | --- |
| `chat` | Validate requests, stream answers and propagate cancellation |
| `memory` | Store conversations and select context within a token budget |
| `knowledge` | Ingest documents, retrieve relevant passages and return citations |
| `tools` | Validate action requests and enforce permissions before execution |

## Planned retrieval path

1. Split approved documents into chunks and save the text with stable IDs in local MySQL.
2. Generate vectors locally with BGE-M3. Send only approved vectors, opaque IDs and required filter metadata to Pinecone.
3. Embed a question locally and search the permitted collection. The query vector also leaves the machine.
4. Check access to the returned IDs in MySQL before loading text. Send selected passages and the question to the local chat model.
5. Return citations that resolve to the original passages. Report missing evidence when retrieval fails.

Local chat must remain usable when cloud retrieval is disabled or unavailable.

## Phase 2B.1 voice visualization

```text
Microphone -> Web Audio analyser --+
                                  +-> AudioFeatures ref -> OrbRenderer -> ParticleOrb
Silent demo -> synthetic levels ---+                    -> InputLevel
```

The browser owns this path. The model selector has no access to microphone data. The audio hook holds the current input session and tracks permission requests. A session number prevents a late permission result from restarting capture after cancellation.

The analyzer maps RMS amplitude from -63 to -17 dBFS into a normalized volume and averages three frequency bands. The envelope uses a 12 ms attack and 62 ms release. The meter and sphere read the same mutable ref without updating React state on every frame. Reduce motion freezes ambient rotation and attenuates live deformation.

Particle Orb uploads a seeded sphere once and draws the points in a single WebGL pass. Bass and mids drive local ripples, while treble and sudden volume changes lift scattered points along the rim. The radius has no global breathing cycle. On GPU failure the renderer switches to a fresh Canvas 2D surface without restarting the audio session.

To add a visual style, implement `OrbProps` under `frontend/src/components/orb/variants/` and register a label and renderer in `OrbRenderer.tsx`. Appearance shows a selector only when more than one renderer is registered. The old Neural Orb source is retained but unregistered. Keep microphone ownership in `useAudioAnalyzer` so changing renderers never requests a new stream.

## Future voice commands

Add an editable Hinglish transcript before routing commands. For an optional always-listening mode, keep wake-word detection on the laptop, show the live microphone state and provide a persistent mute switch. Discard pre-activation audio locally. Verify the local speech recognizer with mixed Hindi and English before enabling automatic routing. A wake word initiates listening only. Sensitive actions still require explicit review.
