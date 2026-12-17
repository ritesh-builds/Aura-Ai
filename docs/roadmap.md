# AURA roadmap

Deliver one working feature at a time. From Phase 2, pair the backend contract with its frontend and failure states.

| Phase | Deliverable | Acceptance check |
| --- | --- | --- |
| 1. Bootstrap | Spring MVC, Spring AI and local Ollama settings | Package an executable JAR and start the Spring context without pulling models |
| 2. Chat | Next.js chat, streaming replies, Stop and retry | First text renders before completion, Stop cancels upstream work and unavailable Ollama produces a useful error |
| 3. History | MySQL conversations, migrations and history sidebar | Reopen a conversation after restart without mixing sessions |
| 4. Memory | Bounded context and user-controlled saved preferences | Forget a preference and verify that later prompts omit it |
| 5. Retrieval | Local documents, BGE-M3, optional Pinecone and citations | Verify citations against source passages and handle missing evidence |
| 6. Tools | Typed tool calls, review screen and execution limits | Reject a changed or unapproved action before it reaches a tool |
| 7. Automation | Evaluate MCP, voice and desktop control separately | Demonstrate a preview, scoped permissions and a reliable stop control in a test workspace |

## Learning checkpoints

For each feature, trace one successful request and one failure from the browser to the backend. Record the design choice and a repeatable check. For chat, measure time to first text and cancellation latency. For retrieval, compare answers against a small set of questions with known source passages.
