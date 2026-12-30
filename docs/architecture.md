# AURA AI architecture

## Fast replies

`DefaultChatService` calls the injected `FastReplyService` before looking up the selected model. An empty result continues through model validation, language commands and generation. A match emits one `token` and one `complete` with the original conversation language. It skips retrieval, web reads and extraction events. Request validation, duplicate ID protection and cancellation still apply.

`DefaultFastReplyService` accepts only empty history when `aura.chat.fast-greetings` is enabled (the default). `FastReplyMatcher` checks the whole opener, up to 60 characters. This keeps a short confirmation after the first question in context. Only a match needs the existing chat or saved language. Temporary chats skip the saved preference. In automatic mode the matcher uses the script and wording of the opener.

`ReplySelector` loads the three UTF-8 JSON resources under `fast-replies/` once at startup. Each intent requires a nonempty list of unique, nonblank replies per language. Each pool tracks its last choice in memory and avoids immediate repeats when it has alternatives. Add wording in JSON. To support a new intent, add a `FastReplyIntent` value, a matcher entry and a list in each resource.

## Response language

Each stream accepts a validated `conversationLanguage` and a `temporary` flag. Older clients default to `DEFAULT` and false. The supported explicit languages are `HINGLISH`, `HINDI` and `ENGLISH`.

1. `UserPreferenceService` checks the latest message for a language command. One-reply instructions override the chat for a single response. A chat instruction replaces the current selection.
2. With no override, `DEFAULT` reads the single-user preference from MySQL. A missing or unavailable store falls back to `AUTO`, which follows the current message. Temporary chats bypass the stored default, memory lookup and extraction.
3. `SystemPromptService` builds a fresh model-specific prompt with the resolved language on every model turn. The preference survives the six-turn context limit and model switches. The language selection controls the prompt. Model compliance can vary.
4. On success, the SSE completion event returns the continuing `conversationLanguage`. The browser sends it with the history PUT, including pending browser writes. A retry with a different language at a stale revision conflicts. Older pending rows omit this field and preserve the stored value. Reopening restores the saved choice. A temporary session keeps its language in component state only.

Explicit requests such as “Remember to reply in Hinglish” can change the personal default. A short confirmation is accepted only immediately after a direct request for the same language. A bounded local classification call can suggest a chat or one-reply change for ambiguous wording. It cannot authorize a persistent default. A timeout or invalid classification keeps the previous setting.

The personal default is written separately from chat history after a nonempty model response completes. The completion event includes `preferenceStatus` for explicit saves. `SAVED` confirms the write, `NOT_SAVED` keeps the change in this chat and `TEMPORARY` indicates a session-only change. History sync never replays a global preference write. Migration V3 stores the conversation setting in `conversations.response_language` and the default in `user_preferences` under `response.language`.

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

On a successful normal stream with extraction enabled and no language command, DefaultChatService publishes a ChatCompletedEvent with the request ID, the current user message and the model selected at send time. Set `extractionEnabled` to false to opt out or pass an optional `extractionModel` in the chat body. The selection defaults to the chat model. PersonalFactPolicy filters likely personal statements and common sensitive patterns before the listener submits work. This heuristic can miss relevant facts or select irrelevant ones.

One worker accepts ten waiting jobs and defers starting while chat is busy. The 60 second budget includes queue time. Already running local inference can still compete for GPU time. Spring AI requests structured JSON. The parser accepts up to three validated, distinct suggestions quoting the supplied message. A failed check does not change the completed chat.

GET `/api/v1/chat/{requestId}/suggestions` returns 204 when no job is available. Otherwise it returns a state (PENDING, READY, BUSY or FAILED) and a suggestions array. The process keeps up to 128 jobs for five minutes, deduplicated by request ID. Results are temporary and lost on restart. Only an explicit Save sends the approved fact to the memory endpoint. No extraction task writes to the database.

The Spring backend exposes these loopback endpoints with the `mysql` profile and in isolated `historytest` tests. The default profile has no memory API. MemoryController delegates to MemoryService, which validates approval, content, source and revision before writing through MemoryRepository. No model calls this API.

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

The optional mysql profile enables HistoryController, HistoryService and Spring Data JPA repositories. GET /api/v1/chat/history lists active summaries with pinned conversations first. The sidebar requests `?includeTrashed=true` to also populate its Trash view. The response contains summaries only. GET /api/v1/chat/history/{id} returns ordered turns and a revision. After a complete SSE reply the browser stages the normal turn in IndexedDB before attempting PUT with the conversation UUID, expected revision (-1 for creation), question, answer and model. The browser keeps a separate key for pending branches. Temporary chats skip both writes. The queue excludes drafts, incomplete streams and retrieval metadata.

Startup, reconnect, returning to the tab and manual refresh can resume pending writes. A visible idle page checks again every 15 seconds while offline or waiting for sync. Each branch replays in revision order. A matching acknowledgement removes only its queued entry. A rejected write blocks the branch and leaves the local text available. Other branches can still sync. When browser storage is unavailable, the live tab retains unconfirmed turns in memory. Pending entries are scoped to this site's origin and browser profile.

One transaction stores the conversation and its two message rows or updates the last assistant answer on retry. Hibernate optimistic locking protects concurrent edits. If the requested revision is exactly one behind, the last change was a turn, and the question, answer, model and supplied language match, the API acknowledges the existing revision without writing again. Other stale revisions return 409. Reopening loads the full thread while the model receives only the latest six successful pairs. The historytest profile uses an isolated H2 database in MySQL compatibility mode during tests.

POST `/api/v1/chat/stream` accepts a UUID `id`, local `model`, `message` and `history` of up to six completed question and answer pairs. Each text field allows 16,000 characters. SSE data contains `type` (token, approval, approval_closed, complete or error) and `text`. Only token events contribute to the saved answer. POST `/api/v1/chat/{id}/stop` signals cancellation. The browser excludes failed and stopped turns from context.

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

The browser calls the Next.js proxy. ChatController maps service events to SSE. DefaultChatService validates history, manages cancellation and applies timeouts. GlobalExceptionHandler maps invalid requests to 400 and duplicate IDs to 409. Failures during generation use SSE error events. OllamaProvider checks the local catalog and builds prompts. ChatBootstrap configures the shared Spring AI client without loading a model at startup. OllamaProvider supplies the system prompt for each model request. To switch providers, supply one AiProvider bean and its client configuration.

## Tool providers

After fast replies, `DefaultChatService` asks the AI provider for the selected model's availability and tool support. Ollama uses a single catalog lookup for this decision. Unavailable models stop before tool preparation. The chat service prepares enabled tools alongside memory retrieval and passes their per-request contexts to the provider.

- Spring supplies `ToolRegistry` with the ordered list of `ToolProvider` beans. Blank or duplicate provider names fail startup. A disabled provider is skipped before preparation.
- `WebReadToolProvider` owns the Web Read toggle, prompt instructions and native handler. It uses `WebReaderService` to prefetch up to two links from the message or request approval to revisit one prior user link when the message has none. Models without native tools still receive the prefetched text.
- Each `ToolContext` separates trusted instructions from the untrusted payload. Only application instructions enter the system prompt. The Ollama adapter passes payloads as separate user messages and registers available handlers with Spring AI.
- The web handler has a two-call budget for additional visits within one generation. The completion hook reads the final visit list after streaming so the existing `webStatus` and `websitesVisited` fields include model-initiated visits. No tool state is shared between requests.

To add a read-only tool, implement `ToolProvider` as a Spring bean. Give it a unique name, check enablement before any I/O and create a fresh context per request. Supply a native handler only when the model supports calls. Keep external content out of instructions. Route every external action through the request's `ToolExecutor.Session` and define its policy explicitly. This integration covers read-only Web Read. MCP transport and write operations remain separate work.

### One-time approvals

`PermissionPolicy` blocks unknown tools and disabled Web Read. With Web Read enabled, a public URL supplied in the current message may be read automatically. Prior user links, model-proposed links and every redirect require approval before DNS lookup and HTTP GET. The backend determines the source. Existing URL, DNS, redirect and size checks still apply after approval.

1. A request-scoped session emits an `approval` event with a random approval ID, tool name, source, destination and expiry in epoch milliseconds. The server keeps the original action and destination. Each request can have one pending decision at a time.
2. Chat displays the destination above the composer. The Next.js proxy forwards a JSON POST to `/api/v1/chat/{requestId}/approval` containing `approvalId` and `decision` (`APPROVE` or `DENY`). No action arguments are taken from the decision body.
3. The first valid answer returns 204. Invalid input returns 400. Stale, mismatched and replayed decisions return 409. The server emits `approval_closed` to clear the prompt. Approval permits one visit to that destination. Redirects go through the policy again.
4. A synchronous tool waits up to 30 seconds. Denial or expiry skips the visit. Stop and stream cancellation close the session and release a pending call. Cancellation cannot undo a GET already sent. No permission is stored in chat history or carried to another request.

Decisions live in the local backend process. The request and approval IDs correlate the action with its stream. This single-user design needs authentication and authorization before remote access.

## Module boundaries

Use controller, service, provider, DTO and exception packages. Add feature subpackages as the corresponding workflows grow. Keep one backend deployment.

| Planned module | Responsibility |
| --- | --- |
| `chat` | Validate requests, stream answers and propagate cancellation |
| `memory` | Store conversations and select context within a token budget |
| `knowledge` | Ingest documents, retrieve relevant passages and return citations |
| `tool` | Validate action requests and enforce permissions before execution |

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

## Chat management

The sidebar uses `PATCH /api/v1/chat/history/{id}` through the same loopback proxy as the history API. Each request includes the current numeric `revision` plus an `action`. The backend returns the updated summary. Use the returned revision for subsequent edits and turns.

| Action | Result |
| --- | --- |
| PIN or UNPIN | Set or clear the pin timestamp. The most recently pinned chat appears first. |
| RENAME | Set the trimmed, single-line `title` (1 to 80 characters). |
| TRASH | Hide the chat from normal history and prevent reading or appending turns until restored. |
| RESTORE | Show the original conversation again with its messages, language and previous pin. |

Migration V4 adds nullable timestamps and a marker for the last metadata revision. Existing conversations start active and unpinned. Edits preserve the message activity timestamp. The revision marker prevents a stale append with identical text from being mistaken for a successful replay after an edit.

Invalid actions and titles return 400. Missing chats and reads of trashed chats return 404. Stale revisions, changes to trashed chats other than restore, and restoring active chats return 409. No mutation retries automatically. Pending turns use their own sync queue. Trash has no automatic purge and retains approved memories separately.
