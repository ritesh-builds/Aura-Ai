# Development guide

## Workspace map

- `backend/pom.xml` defines the Java release, Spring versions and starters.
- `backend/src/main/java/in/ritesh/aura/AuraAiApplication.java` starts Spring.
- `backend/src/main/resources/application.properties` contains local defaults. The old YAML file is deprecated and contains no settings.
- `application-mysql.properties` adds the local `aura_db` connection. Start from `backend/` with the mysql profile to use the optional `.env` file or supply credentials as environment variables. See the [setup guide](../README.md). The historytest profile uses H2.
- `frontend/src/app/page.tsx` switches between Voice and Models. The same-origin route in `api/v1/models/route.ts` forwards discovery requests to Spring.
- `docs/` contains the design and verification plan.

## Backend verification

Run the following from `backend/` with an approved Maven setup.

```powershell
mvn --version
mvn test
mvn package
java -jar target/aura-ai-0.2.0.jar --spring.main.web-application-type=none
```

1. Check the JDK Maven reports. It must support Java release 21.
2. Verify the three integration tests in `ModelCatalogTest`. They exercise the real controller with a loopback Ollama stub for aliases, capability filtering, partial results, empty catalogs and provider errors.
3. Check for `target/aura-ai-0.2.0.jar`. The file ending in `.original` is the intermediate artifact.
4. Confirm that the process reports `Started AuraAiApplication` and exits successfully. This checks configuration loading and bean creation. It does not exercise HTTP or model inference.

For the normal server command, see [Run locally](../README.md#run-locally). Before the first inference test, check that `ollama list` includes the configured model tags.

## Common issues

| Symptom | Check |
| --- | --- |
| Java release 21 unsupported | Compare the Java version reported by Maven with the IDE project SDK |
| Maven cannot create its repository | Check write access to the approved Maven cache |
| HTTP 404 at the root path | Expected until an application route is added |
| Model unavailable at inference time | Compare the local tags with `AURA_CHAT_MODEL` and `AURA_EMBEDDING_MODEL` |
| Port 8082 already in use | Set `SERVER_PORT` to a free local port and point `AURA_BACKEND_URL` at the same loopback address and port before starting Next.js |

## UI verification

1. Open Voice in a new browser profile. Verify Ink and Particle Orb are selected and the microphone is off. Check that the surface drifts without the entire sphere pulsing in and out.
2. Choose Try demo. Check for local ripples and brighter rim particles without a permission request. Press Escape to stop.
3. With synthetic input, check that the canvas responds to amplitude changes and Stop releases all audio tracks. Repeat with Reduce motion enabled.
4. Reject access and verify the demo still works. Cancel a pending request, then resolve it and check that the late stream is stopped.
5. Start input again. Switch to Models or hide the tab. Returning to Voice should show the idle state with no active microphone.
6. Check both `?orb=neural` and a stored `aura.orb` value of `neural`. The white dotted sphere should appear in both cases. Reloading must leave the mic off.
7. Simulate WebGL context loss. Check that the Canvas 2D particle fallback stays monochrome and reacts to demo audio.

Run `npm run build` from `frontend/`. With both services running, compare `GET /api/v1/models` on ports 8082 and 3000. Follow a model tag from the JSON into the card. Select another model, refresh and verify the selection persists. Search by alias and check the capability filters. Change themes and verify the same model stays selected.

To exercise the retry UI without changing Ollama, run a separate frontend instance with `AURA_BACKEND_URL` set to an unused loopback port. The library should show a backend error and a retry button.

## Chat recovery checks

Run `mvn test` in `backend/` for the isolated H2 replay and conflict tests. In `frontend/`, run `npm run typecheck` and `node --experimental-strip-types --test tests/chatHistoryStore.test.mjs` with a Node version supporting TypeScript stripping. These frontend tests mock the network. Use the following browser checks to exercise real IndexedDB.

1. Start the local backend without the MySQL profile. Send two normal messages in a new chat. Confirm a single Pending sync entry appears. Refresh the same origin and reopen that entry.
2. Use an already configured local test database. Review pending Flyway migrations before starting the backend with the MySQL profile. Keep the page visible and idle, or choose Sync now. Check the two replies appear once and in order.
3. Restart the backend with the same profile and database, reload the page and reopen the conversation from the sidebar. Send one more message. Confirm it stays in the original conversation.
4. Use Temporary chat with storage unavailable. Confirm no history PUT or pending record is created for that chat. Stop a normal reply and verify only the completed turns remain after refresh.
5. In separate tabs, continue the same saved conversation at the same revision with different prompts. A stale write must not overwrite the other reply. Check the pending branch, then reopen the saved version.
