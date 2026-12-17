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

## First chat flow

```text
Next.js chat UI
    | POST /api/v1/chat/stream with a streamed response (planned)
    v
Jarvis on 127.0.0.1:8080
    | chat controller -> chat service -> Spring AI ChatModel
    v
Ollama on localhost:11434
    | qwen3.5:9b
    v
Streamed answer back to the browser
```

The browser calls Jarvis. It does not need Ollama credentials or provider-specific request fields. The chat service will depend on Spring AI interfaces. Switching an Ollama model changes configuration. Switching providers may also require a different starter, provider configuration and compatibility tests.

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
