# Proposed workspace rule changes

**Status: pending independent human review.** This proposal has no effect on agent permissions, hook registrations or the active workspace policy. The scope is limited to the project descriptions reviewed in Phase 1.

## AGENTS.md

```diff
-# My Todo agent instructions
+# AURA AI agent instructions
```

## .agents/rules/general-rules.md

```diff
-# My Todo agent rules
+# AURA AI agent rules

-- My Todo is a private, multi-user task manager using Next.js, Spring Boot and MySQL.
-- The optional planning assistant is restricted to the owner. Keep model providers interchangeable.
+- AURA AI is a local-first personal AI platform with a Next.js frontend and a Spring Boot modular monolith packaged as `aura-ai`.
+- Keep model providers interchangeable. Use local Ollama by default. Plan local MySQL storage and optional Pinecone retrieval with explicit cloud opt-in.
```

## .agents/rules/guardrails.md

```diff
-- Operations are strictly confined to the project directory: the My Todo workspace containing this policy. Resolve the root from the parent of the `.agents` directory.
+- Operations are strictly confined to the project directory: the AURA AI workspace containing this policy. Resolve the root from the parent of the `.agents` directory.
```

## .agents/README.md

```diff
-# My Todo agent guard
+# AURA AI agent guard
```

## Review boundary

Preserve the command approval workflow, workspace boundary, protected paths, audit behavior and all existing prohibitions. Review client-specific instructions separately before any maintenance change. No hook edits are proposed.
