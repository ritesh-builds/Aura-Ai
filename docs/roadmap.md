# AURA AI roadmap

**Phase 4D implemented**. Chat can now retrieve approved active facts, rank them locally and disclose which facts were sent per reply. The [manual checks](memory-retrieval.md#quick-manual-check) cover retrieval on, retrieval off and archived facts. Future scaling work can measure query latency and recall against this baseline.

Deliver one working feature at a time. From Phase 2, pair the backend contract with its frontend and failure states.

| Phase | Deliverable | Acceptance check |
| --- | --- | --- |
| 1. Bootstrap | Spring MVC, Spring AI and local Ollama settings | Package an executable JAR and start the Spring context without pulling models |
| 2A. Model library | Local model selection, metadata, themes and retry | Filter embedding models, group aliases and remember the selected tag |
| 2B.1. Particle Orb | Ink workspace, pluggable visualizer, Web Audio and silent demo | Demo needs no device, live input moves the orb and stop releases the track |
| 2B.2. Chat (implemented) | Next.js chat, streaming replies, Stop and retry | First text renders before completion, Stop cancels upstream work and unavailable Ollama produces a useful error |
| 2C. Voice input | Local speech recognition and editable transcripts | Test Hinglish commands and confirm microphone access can be revoked |
| 3A. History | Optional MySQL storage, Flyway and history selector | H2 tests cover reopen, continuation and retry |
| 3B. Local MySQL integration | Next.js and Spring Boot share port 8082 for backend requests | Verified a Gemma reply, browser refresh, reopen and context-aware follow-up against MySQL. Server restart untested |
| 4A. Memory storage | Approved save, list, edit and archive APIs | Reject unapproved saves, duplicate keys and stale edits |
| 4B. Extraction | Temporary suggestions and independent extraction model selection | Follow the chat model by default and preserve an explicit override |
| 4C. Memory controls | Browse, search, add, edit, archive and restore | Handle stale edits and an empty last page without deleting facts |
| 4D. Retrieval | Bounded context from relevant active memories | Omit archived and forgotten preferences from later prompts |
| 5. Retrieval | Local documents, BGE-M3, optional Pinecone and citations | Verify citations against source passages and handle missing evidence |
| 6. Tools | Typed tool calls, review screen and execution limits | Reject a changed or unapproved action before it reaches a tool |
| 7. Automation | Evaluate MCP, voice and desktop control separately | Demonstrate a preview, scoped permissions and a reliable stop control in a test workspace |

## Learning checkpoints

For each feature, trace one successful request and one failure from the browser to the backend. Record the design choice and a repeatable check. For chat, measure time to first text and cancellation latency. For retrieval, compare answers against a small set of questions with known source passages.
