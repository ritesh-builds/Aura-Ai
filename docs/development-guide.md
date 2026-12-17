# Development guide

## Workspace map

- `backend/pom.xml` defines the Java release, Spring versions and starters.
- `backend/src/main/java/in/ritesh/jarvis/JarvisApplication.java` starts Spring.
- `backend/src/main/resources/application.yml` contains local defaults.
- `frontend/package.json` is the initial frontend manifest. There is no runnable Next.js app yet.
- `docs/` contains the design and verification plan.

## Phase 1 verification

Run the following from `backend/` with an approved Maven setup.

```powershell
mvn --version
mvn test
mvn package
java -jar target/jarvis-0.1.0.jar --spring.main.web-application-type=none
```

1. Check the JDK Maven reports. It must support Java release 21.
2. Verify compilation succeeds. With no test sources, a green test phase only confirms the build reached that phase.
3. Check for `target/jarvis-0.1.0.jar`. The file ending in `.original` is the intermediate artifact.
4. Confirm that the process reports `Started JarvisApplication` and exits successfully. This checks configuration loading and bean creation. It does not exercise HTTP or model inference.

For the normal server command, see [Run locally](../README.md#run-locally). Before the first inference test, check that `ollama list` includes the configured model tags.

## Common issues

| Symptom | Check |
| --- | --- |
| Java release 21 unsupported | Compare the Java version reported by Maven with the IDE project SDK |
| Maven cannot create its repository | Check write access to the approved Maven cache |
| HTTP 404 at the root path | Expected until an application route is added |
| Model unavailable at inference time | Compare the local tags with `AURA_CHAT_MODEL` and `AURA_EMBEDDING_MODEL` |
| Port 8080 already in use | Set `SERVER_PORT` to a free local port before startup |

When adding the first endpoint, include tests for a successful response, invalid input, cancelled requests and an unavailable provider. Keep live model checks separate from deterministic tests.
