# AURA AI

A local-first personal AI platform with a Next.js App Router frontend (Tailwind CSS v4) and a Spring Boot modular monolith backend (`aura-ai`) powered by local Ollama and optional MySQL storage.

**Phase 4D** supports [saved memory in chat](docs/memory-retrieval.md). With storage enabled, use **Use saved memories** (or the composer **Memory** pill) to include relevant approved facts in the next reply. **Memory extraction** controls suggestions separately. Expand **Memories used** to see the facts supplied to the model.

## Web Read

With Web Read on, public links in your current message can be read automatically. A link from earlier history, a model-requested page or a redirect requires a separate decision. Review the destination above the composer and choose **Approve once** or **Deny**. A pending request expires after 30 seconds. Stop cancels pending approval. Web Read also works in temporary chats, which can make external requests when it is on.

To try the flow, enable Web Read and ask for a summary of `https://example.org/`. In the same conversation, ask "What was the page title?" without a URL. Check that the earlier URL appears in the approval card. Try Deny, then repeat and choose Approve once. Turn Web Read off to skip page fetching and model-initiated visits.

The backend can fetch pages for chat-only models. Models advertising the `tools` capability can also request visits during generation. See [tool providers](docs/architecture.md#tool-providers) for the integration and limits.

## Fast replies

Start a new chat with `Hi`, `Namaste` or `Who made you?` for a local reply. The backend skips Ollama for matching openers. The UI still requires a selected model. Follow-ups such as `haan` after a question and mixed messages such as `Hi, explain Java streams` use the selected model.

Edit the English, Hinglish or Hindi text in [fast-replies](backend/src/main/resources/fast-replies) and rebuild the backend to change the wording. Set `aura.chat.fast-greetings=false` to send all turns through the model.

## Response language

In **Chat settings**, choose **Response language** or give a language instruction in chat. A chat setting takes effect on the next request and is saved with the next completed turn. Changing models keeps the same chat language.

| Request | Effect |
| --- | --- |
| Talk to me in Hinglish | Use Roman-script Hinglish throughout this chat |
| Give this answer in English | Use English once, then resume the chat language |
| Remember to reply in Hindi | Set Hindi for this chat and as the personal default after a successful reply |
| Reset language | Match the current message in this chat |
| Remember to reset language | Restore automatic detection as the personal default |

**Follow default** inherits your personal setting. **Auto-detect** follows your current message even if you saved a different default. Temporary chats start in automatic mode and keep changes only while open.

Review [V3__response_language.sql](backend/src/main/resources/db/migration/V3__response_language.sql) before starting the MySQL profile. Flyway runs pending migrations on startup. This migration adds a language column to existing conversations and seeds a single personal default. The app confirms successful default saves separately from model text. If a default save fails, the preference stays in the current chat. Repeat the explicit save request after MySQL reconnects.

## Phase 4B · Memory suggestions

Open Chat and set **Memory extraction** to **Follow chat model**, an installed local model, or **Off**. The selection lives in the browser and applies to the next message. An unavailable selection disables extraction until the model returns or you switch it.

After a successful reply, AURA AI checks the latest user message for personal statements. Review suggested quotes before choosing **Save** or **Dismiss**. Save requires a saved conversation and the memory migration. Dismiss hides the suggestion locally. Refreshing or switching conversations clears the cards. The original conversation follows its own history settings. The saved memories switch controls whether approved facts are eligible for later prompts.

## Phase 4A · Approved memories

The [memory API](docs/architecture.md#approved-memory-storage) stores individual facts separately from chat history. Create and edit requests require explicit approval. Archiving keeps the record and hides it from the active list.

Review [V2__memories.sql](backend/src/main/resources/db/migration/V2__memories.sql) before restarting with the MySQL profile. Flyway applies pending migrations on startup. Run `mvn test` from `backend/` to exercise the API with an isolated H2 database.

## Organize saved chats

Review [V4__chat_management.sql](backend/src/main/resources/db/migration/V4__chat_management.sql) and [V5__chat_purge.sql](backend/src/main/resources/db/migration/V5__chat_purge.sql) before starting the MySQL profile. Flyway applies pending migrations on startup.

Open **Chat** and use **⋯** beside a saved conversation. **Pin** moves it above the date groups. **Unpin** returns it to its original date group. **Rename** accepts a single line of 1 to 80 characters.

**Delete** asks for confirmation and moves the conversation to **Trash**. Use **Select** in the sidebar header to bulk-select active or pinned conversations and move them to Trash in one step. Unsynced conversations under **Pending sync** can be discarded directly from the sidebar (removing them from browser IndexedDB).

Open **Trash** at the bottom of the sidebar to **Restore** a conversation (retaining messages, language, and pin status), **Remove** it from Trash, or use **Clear all** (`PURGE` sets `purged_at` to hide trashed chats from the UI without deleting underlying rows or breaking saved memory references).

Temporary chats stay out of the sidebar. Pending chats must finish syncing before you can rename, pin, or move them to Trash. If another tab changes a conversation, reload the list and reopen it before editing again.

## Phase 3A · Local conversation history

Use the `mysql` profile on every backend launch to access saved conversations and memories. The sidebar lists saved conversations after a refresh. **Saved to MySQL** means the backend confirmed the turn. Restarting Spring Boot does not remove committed rows.

Completed normal turns are queued in this browser's IndexedDB until confirmed. **Pending sync** means the copy is local and will sync automatically when the MySQL profile is reachable. Use the same browser profile and origin, for example `http://127.0.0.1:3000`. Clearing site data or closing a private session can remove unsynced turns. The browser copy is not encrypted by the app. If browser storage is blocked, keep the tab open until confirmation.

**Temporary chat** bypasses the queue, saved history, memory lookup and extraction. Partial, stopped and failed replies are excluded from history.

To enable storage, provision an empty local MySQL database named `aura_db` with utf8mb4 and a dedicated account scoped to that database. In `backend/`, copy `.env.example` to `.env` if you do not already have one. Set `AURA_DB_USER` and `AURA_DB_PASSWORD` privately as plain values without `${...}` wrappers or shell quotes (Spring reads this file as Java properties, so escape literal backslashes as `\\`). OS environment variables take precedence. Keep credentials out of the frontend and source control.

From inside `backend/`, run `mvn spring-boot:run "-Dspring-boot.run.profiles=mysql"` only when ready to apply Flyway migrations to `127.0.0.1:3306/aura_db`. The mysql profile loads `.env` relative to the working directory, so always launch from `backend/`. Restart without this profile to disable access. Existing rows remain on disk.

Messages are stored as plain text. Keep this single-user API on loopback. A save failure keeps subsequent replies in this tab until a new chat or successful reopen. Copy any unsaved text before switching.

## Phase 2B.2 · Streaming chat & rich UI

Open [Chat](http://127.0.0.1:3000/?view=chat) and select a local model. Enter sends, Shift+Enter adds a line. Stop interrupts a reply. Retry appears on failed or stopped replies, and **Regenerate** updates the last completed answer in place. Use Sync now for pending saves without regenerating the answer.

- **2-Row Glass Composer**: Includes quick pills for **Memory** (toggle saved-memory lookup), **Diagram** (insert diagram prompt), and **Checklist** (insert study checklist prompt), plus an animated AURA AI logo indicator while waiting for the first token.
- **Interactive Checklists**: Renders ```` ```checklist ```` blocks and `- [ ]` task lists as clickable cards with a live progress counter (`done/total`) saved in browser `localStorage`. Hover any 3+ item list and click **Checklist** to convert it into a tickable card.
- **Mermaid Diagrams & Rich Markdown**: Renders ```` ```mermaid ```` blocks with `securityLevel: "strict"` and SVG sanitization (plus Zoom, Fullscreen modal, Code toggle, Copy, and SVG download), alongside Markdown tables, blockquotes, safe `http/https` links, code copy buttons, and prompt Copy/Edit actions.
- **Whole-App Light & Dark Modes**: Switch between **Light**, **Dark**, and **System** modes via the header toggle or **Appearance** dialog across **Ink**, **Dune**, and **Pulse** themes (using Tailwind CSS v4 animations and `prefers-reduced-motion` support).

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
