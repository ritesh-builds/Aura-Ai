# AURA architecture

## Phase 2A model discovery

Jarvis is a layered Spring Boot modular monolith. Its entry point is `in.ritesh.jarvis.JarvisApplication`. The Next.js route handler forwards the catalog request to Spring on loopback. The browser needs no cross-origin permissions.

```text
Next.js library → GET /api/v1/models → ModelController → ModelService
                                                       ↓
                                                OllamaCatalogClient
                                           GET /api/tags + POST /api/show
```

The controller owns HTTP. The service groups tags by digest, prefers the configured tag and filters for local completion capability. The provider owns Ollama's JSON format and timeouts. No inference is needed to list models. The selected tag stays in browser storage. Refresh rechecks the catalog and falls back to an available model if a selection disappears.

The response contains `models`, `defaultModel` and `unavailableCount`. Embedding-only and remote entries are excluded. One unreadable model does not suppress working models. The controller advice returns 502 for unusable metadata, 503 for connection failures and 504 for timeouts. Discovery is sequential. The frontend imposes a 15-second total timeout.

## Approved memory storage

The Spring backend exposes these loopback endpoints with the `mysql` profile and in isolated `historytest` tests. The default tab-only profile has no memory API. MemoryController delegates to MemoryService, which validates approval, content, source and revision before writing through MemoryRepository. No model calls this API.

| Method | Path | Result |
| --- | --- | --- |
| GET | `/api/v1/memories` | Active facts, most recently updated first |
| GET | `/api/v1/memories?status=ARCHIVED` | Archived facts |
| POST | `/api/v1/memories` | Create a fact and return HTTP 201 with its ID and revision |
| PUT | `/api/v1/memories/{id}` | Edit an active fact using the latest revision in the body |
| PATCH | `/api/v1/memories/{id}/archive?revision=1` | Archive the specified revision and retain the row |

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

The client must obtain permission before setting `approved`. This flag cannot authenticate a caller. Local storage is plain text. A filter rejects common credential labels and some token formats, but cannot recognize all secrets. Keep sensitive data out of requests. Archiving retains the original content, including any separate conversation history. Automatic extraction, prompt retrieval and permanent removal are outside Phase 4A.

## First chat flow

The optional mysql profile enables HistoryController, HistoryService and Spring Data JPA repositories. GET /api/v1/chat/history lists conversation summaries by most recent update. GET /api/v1/chat/history/{id} returns ordered turns and a revision. After a complete SSE reply the browser sends PUT to the same UUID with a turn (question, answer, model), revision (-1 for creation) and a replace flag for retry. This separate write means closing the tab before the save completes can lose that turn.

One transaction stores the conversation and its two message rows or updates the last assistant answer on retry. Hibernate optimistic locking protects concurrent edits. A stale revision returns 409. Reopening loads the full thread while the model receives only the latest six successful pairs. The historytest profile uses an isolated H2 database in MySQL compatibility mode during tests.

POST `/api/v1/chat/stream` accepts a UUID `id`, local `model`, `message` and `history` of up to six completed question and answer pairs. Each text field allows 16,000 characters. SSE data contains `type` (token, complete or error) and `text`. POST `/api/v1/chat/{id}/stop` signals cancellation. The browser excludes failed and stopped turns from context.

```text
Next.js chat UI
    | POST /api/v1/chat/stream with a streamed response via Next.js
    v
Jarvis on 127.0.0.1:8082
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

Particle Orb generates a projected hemisphere and scattered white points in two WebGL 2 draws. The vertex shader uses the point index to generate positions, with no per-frame geometry uploads. Bass expands the shell, mids deform the surface and treble moves the loose points. If context creation or shader linking fails, or the context is lost, Canvas 2D renders the dotted sphere using the same contour profile and audio session.

To add a visual style, implement `OrbProps` under `frontend/src/components/orb/variants/` and register a label and renderer in `OrbRenderer.tsx`. Appearance shows a selector only when more than one renderer is registered. The old Neural Orb source is retained but unregistered. Keep microphone ownership in `useAudioAnalyzer` so changing renderers never requests a new stream.

## Future voice commands

Add an editable Hinglish transcript before routing commands. For an optional always-listening mode, keep wake-word detection on the laptop, show the live microphone state and provide a persistent mute switch. Discard pre-activation audio locally. Verify the local speech recognizer with mixed Hindi and English before enabling automatic routing. A wake word initiates listening only. Sensitive actions still require explicit review.
