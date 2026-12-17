# AURA architecture

## Phase 1 boundary

Jarvis is a single Spring Boot application. The entry point is `in.ritesh.jarvis.JarvisApplication`. Spring Boot discovers components below this package. Spring MVC handles HTTP and Spring AI configures the Ollama clients. There are no application endpoints, database connections or agent actions yet.

## First chat flow

```text
Next.js chat UI
    | POST /api/chat with a streamed response (planned)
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

Add packages by feature when the feature is implemented. Keep one deployment and avoid empty layers.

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
