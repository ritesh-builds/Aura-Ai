# AURA

A local-first personal AI platform. **Jarvis** is the Maven application that runs the Spring Boot backend. AURA is the product name.

## Phase 1

The backend starts a Spring MVC server on `127.0.0.1:8080` and configures Spring AI for local Ollama. No chat routes exist yet. Opening `/` returns HTTP 404. The frontend directory contains an initial package manifest only.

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

This check starts the Spring context without serving HTTP or generating a response. Phase 1 has no automated test suite.

## Configuration

Defaults live in [application.yml](backend/src/main/resources/application.yml).

| Setting | Default | Purpose |
| --- | --- | --- |
| `AURA_CHAT_MODEL` | `qwen3.5:9b` | Ollama model for generation |
| `AURA_EMBEDDING_MODEL` | `bge-m3` | Ollama model for embeddings |
| `SPRING_AI_OLLAMA_BASE_URL` | `http://localhost:11434` | Local Ollama API |
| `SERVER_PORT` | `8080` | Backend HTTP port |

Keep the endpoint local for private prompts. No MySQL, Pinecone or cloud API credentials are needed in this phase.

## Project guide

- [Architecture and data flow](docs/architecture.md)
- [Technology choices](docs/tech-stack.md)
- [Delivery roadmap](docs/roadmap.md)
- [Development and verification](docs/development-guide.md)
- [Privacy and guardrails](docs/guardrails.md)
- [Proposed workspace rule changes](docs/proposed-rule-changes.md)
