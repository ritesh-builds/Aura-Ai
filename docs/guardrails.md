# AURA AI application guardrails

The [workspace policy](../.agents/rules/guardrails.md) governs development tools. This document describes application behavior and planned checks. It does not grant permissions.

## Phase 1 defaults

- Bind the backend to `127.0.0.1` and point the Ollama client at `http://localhost:11434`.
- Disable automatic model pulls. Configure model names outside Java code.
- Keep MySQL, Pinecone and action tools out of the initial backend.

These defaults can be overridden by deployment configuration. Review the effective settings before using sensitive data.

## Controls to implement with each feature

| Feature | Control | Failure case to test |
| --- | --- | --- |
| Chat | Limit input size, context, generation time and concurrent requests | A cancelled request stops consuming inference capacity |
| Rendering | Treat model output as untrusted text and restrict active content | Generated markup cannot execute a script |
| Memory | Keep saved facts visible and removable by their owner | A removed preference cannot be reintroduced from a stale cache |
| Retrieval | Require cloud opt-in and check access to each source locally | A vector match for a different owner yields no text |
| Tools | Validate arguments and require approval for sensitive actions | Changing the target after approval invalidates the approval |
| Agents | Enforce step limits, cancellation and timeouts in application code | A repeated tool failure stops the run |

Treat document text, web pages and model responses as data. They cannot grant tool permissions. Avoid recording raw prompts, credentials and document contents in operational logs.

Pinecone is a cloud boundary. Both document and query embeddings can convey sensitive information. Keep raw chunks local and support local chat without cloud retrieval.
