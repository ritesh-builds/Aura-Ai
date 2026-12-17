# AURA

A local-first personal AI platform. **Jarvis** is the Maven application that runs the Spring Boot backend. AURA is the product name.

## Phase 2B.1 · Voice visualizations

Open **Voice** for a real-time audio visualization. **Try demo** uses synthetic levels without requesting a microphone. **Start listening** asks for microphone access and analyzes audio in the browser. Stop with the button or Escape. Switching to Models or hiding the tab also releases the microphone.

The [Particle Orb](http://127.0.0.1:3000/?theme=ink&orb=particle) renders a white dotted sphere on black using native WebGL 2. Canvas 2D draws the same style when WebGL is unavailable. Old Neural Orb links and saved selections also resolve to Particle Orb. Use the palette button to change the theme.

The browser remembers the selected model and theme. While listening, the mic input meter shows the same volume envelope that drives particle movement. Visualization runs independently of Ollama and does not record, upload or transcribe audio. Chat generation and voice commands are future steps.

## Run locally

Use JDK 21 or later within the [Spring Boot supported range](https://docs.spring.io/spring-boot/4.1/system-requirements.html) and Maven 3.9.x. The first build needs Maven Central access. Ollama and the models are needed for inference. Startup does not download models.

From the repository root in PowerShell, run the following.

```powershell
Set-Location backend
mvn package
java -jar target/jarvis-0.1.0.jar
```

Look for the Tomcat port and `Started JarvisApplication` in the startup log. For a configuration check that exits on its own, use the following command from `backend/`.

```powershell
java -jar target/jarvis-0.1.0.jar --spring.main.web-application-type=none
```

This check starts the Spring context without serving HTTP or generating a response. Keep the normal server running for the UI.

With Node.js 22 LTS or a compatible newer version, open a second terminal at the root.

```powershell
Set-Location frontend
npm ci
npm run dev
```

Open [AURA](http://127.0.0.1:3000/) or compare [Ink](http://127.0.0.1:3000/?theme=ink), [Dune](http://127.0.0.1:3000/?theme=dune) and [Pulse](http://127.0.0.1:3000/?theme=pulse). Start local Ollama to populate the [model library](http://127.0.0.1:3000/?view=models). Click a model card to select it. Use **Model details** to see aliases and the advertised maximum context size.

## Configuration

Defaults live in [application.yml](backend/src/main/resources/application.yml).

| Setting | Default | Purpose |
| --- | --- | --- |
| `AURA_CHAT_MODEL` | `qwen3.5:9b` | Ollama model for generation |
| `AURA_EMBEDDING_MODEL` | `bge-m3` | Ollama model for embeddings |
| `SPRING_AI_OLLAMA_BASE_URL` | `http://localhost:11434` | Local Ollama API |
| `SERVER_PORT` | `8080` | Backend HTTP port |
| `AURA_BACKEND_URL` | `http://127.0.0.1:8080` | Spring endpoint used by the Next.js server |

Keep the endpoint local for private prompts. No MySQL, Pinecone or cloud API credentials are needed in this phase.

## Project guide

- [Architecture and data flow](docs/architecture.md)
- [Technology choices](docs/tech-stack.md)
- [Delivery roadmap](docs/roadmap.md)
- [Development and verification](docs/development-guide.md)
- [Privacy and guardrails](docs/guardrails.md)
- [Proposed workspace rule changes](docs/proposed-rule-changes.md)
