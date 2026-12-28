# AURA AI

**Phase 4D** supports [saved memory in chat](docs/memory-retrieval.md). With storage enabled, use **Memory** to include relevant approved facts in the next reply. **Memory extraction** controls suggestions separately. Expand **Memories used** to see the facts supplied to the model.

## Phase 4B · Memory suggestions

Open Chat and set **Memory extraction** to **Follow chat model**, an installed local model, or **Off**. The selection lives in the browser and applies to the next message. An unavailable selection disables extraction until the model returns or you switch it.

After a successful reply, AURA AI checks the latest user message for personal statements. Review suggested quotes before choosing **Save** or **Dismiss**. Save requires a saved conversation and the memory migration. Dismiss hides the suggestion locally. Refreshing or switching conversations clears the cards. The original conversation follows its own history settings. The Memory switch controls whether approved facts are eligible for later prompts.

## Phase 4A · Approved memories

The [memory API](docs/architecture.md#approved-memory-storage) stores individual facts separately from chat history. Create and edit requests require explicit approval. Archiving keeps the record and hides it from the active list.

Review [V2__memories.sql](backend/src/main/resources/db/migration/V2__memories.sql) before restarting with the MySQL profile. Flyway applies pending migrations on startup. Run `mvn test` from `backend/` to exercise the API with an isolated H2 database.

## Phase 3A · Local conversation history

The default **Tab only** mode requires no database. Refresh clears the active view. In **Saved chats** mode, use the history selector to reopen a conversation after refresh. New chat starts a separate thread. Stop and failed generations leave the last saved answer intact.

To enable storage, provision an empty local MySQL database named `aura_db` with utf8mb4 and a dedicated account scoped to that database. In `backend/`, copy `.env.example` to `.env` if you do not already have one. Set `AURA_DB_USER` and `AURA_DB_PASSWORD` privately. Spring reads this file as Java properties, so omit shell quotes and escape literal backslashes as `\\`. OS environment variables take precedence. Keep credentials out of the frontend and source control.

From `backend/`, run `mvn spring-boot:run "-Dspring-boot.run.profiles=mysql"` only when ready to apply Flyway migrations to `127.0.0.1:3306/aura_db`. The mysql profile loads `.env` relative to the working directory. Restart without this profile to disable access. Existing rows remain on disk.

Messages are stored as plain text. Keep this single-user API on loopback. A save failure keeps subsequent replies in this tab until a new chat or successful reopen. Copy any unsaved text before switching.

## Phase 2B.2 · Streaming chat

Open [Chat](http://127.0.0.1:3000/?view=chat) and select a local model. Enter sends, Shift+Enter adds a line. Stop interrupts a reply and Retry replaces the latest response. New chat or refreshing clears the in-memory conversation.

AURA AI is a local-first personal AI platform with a Next.js frontend and a Spring Boot backend. Maven builds the backend as `aura-ai`.

## Phase 2B.1 · Voice visualizations

Open **Voice** for a real-time audio visualization. **Try demo** uses synthetic levels without requesting a microphone. **Start listening** asks for microphone access and analyzes audio in the browser. Stop with the button or Escape. Switching to Models or hiding the tab also releases the microphone.

The [Particle Orb](http://127.0.0.1:3000/?theme=ink&orb=particle) renders a white dotted sphere on black using native WebGL. Voice changes local waves and highlights while the sphere keeps a steady overall size. Canvas 2D draws the same style when WebGL is unavailable. Old Neural Orb links and saved selections also resolve to Particle Orb. Use the palette button to change the theme.

The browser remembers the selected model and theme. While listening, the mic input meter shows the same volume envelope that drives particle movement. Visualization runs independently of Ollama and does not record, upload or transcribe audio. Voice commands are planned.

## Run locally

Use JDK 21 or later within the [Spring Boot supported range](https://docs.spring.io/spring-boot/4.1/system-requirements.html) and Maven 3.9.x. The first build needs Maven Central access. Ollama and the models are needed for inference. Startup does not download models.

From the repository root in PowerShell, run the following.

```powershell
Set-Location backend
mvn package
java -jar target/aura-ai-0.2.0.jar --server.port=8082
```

Look for the Tomcat port and `Started AuraAiApplication` in the startup log. For a configuration check that exits on its own, use the following command from `backend/`.

```powershell
java -jar target/aura-ai-0.2.0.jar --spring.main.web-application-type=none
```

This check starts the Spring context without serving HTTP or generating a response. Keep the normal server running for the UI.

With Node.js 22 LTS or a compatible newer version, open a second terminal at the root.

```powershell
Set-Location frontend
npm ci
npm run dev
```

Open [AURA AI](http://127.0.0.1:3000/) or compare [Ink](http://127.0.0.1:3000/?theme=ink), [Dune](http://127.0.0.1:3000/?theme=dune) and [Pulse](http://127.0.0.1:3000/?theme=pulse). Start local Ollama to populate the [model library](http://127.0.0.1:3000/?view=models). Click a model card to select it. Use **Model details** to see aliases and the advertised maximum context size.

## Configuration

Defaults live in [application.properties](backend/src/main/resources/application.properties). The [MySQL profile](backend/src/main/resources/application-mysql.properties) adds database settings.

| Setting | Default | Purpose |
| --- | --- | --- |
| `AURA_CHAT_MODEL` | `qwen3.5:9b` | Ollama model for generation |
| `AURA_EMBEDDING_MODEL` | `bge-m3` | Ollama model for embeddings |
| `SPRING_AI_OLLAMA_BASE_URL` | `http://localhost:11434` | Local Ollama API |
| `SERVER_PORT` | `8082` | Backend HTTP port |
| `AURA_BACKEND_URL` | `http://127.0.0.1:8082` | Spring endpoint used by the Next.js server |

Keep the endpoint local for private prompts. No MySQL, Pinecone or cloud API credentials are needed in this phase.

## Project guide

- [Architecture and data flow](docs/architecture.md)
- [Technology choices](docs/tech-stack.md)
- [Delivery roadmap](docs/roadmap.md)
- [Development and verification](docs/development-guide.md)
- [Privacy and guardrails](docs/guardrails.md)
- [Proposed workspace rule changes](docs/proposed-rule-changes.md)
