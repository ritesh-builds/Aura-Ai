# Phase 4D | Saved memory in chat

The **Memory** switch controls whether AURA AI looks up approved facts for the next message. **Memory extraction** independently controls whether a model suggests new facts to save. You can use your saved facts with extraction switched off. Suggestions still require approval.

With storage available, the browser defaults to Memory on and remembers your choice in `aura.useMemory`. Turning it off leaves existing memories and recent chat history intact. Start a **New chat** as well if the current conversation already contains a fact you want to exclude.

## Following a request

1. The chat client sends `memoryEnabled` with the message. An omitted flag disables retrieval for older API clients.
2. When enabled, the database strategy searches active keys and content using up to eight meaningful terms from the latest question. A small set of language and response style preferences can apply across topics.
3. The database returns up to 64 candidates, ordered by importance, update time and ID, descending. The application checks whole words and ranks candidates. Unrelated facts cannot qualify on importance or recency alone.
4. The prompt builder selects facts in score order within the count and byte limits. It serializes them as a separate JSON context. The system instruction treats this as untrusted data and gives priority to the current question. The latest question follows recent chat history.
5. The stream's `complete` event reports the retrieval result when requested. Expand **Memories used** to inspect the facts sent to the model for that reply. This shows what the model received. It cannot establish which facts influenced the answer.

| `memoryStatus` | Meaning |
| --- | --- |
| `USED` | `memoriesUsed` contains the key and content of each included fact. |
| `NONE` | No eligible fact made it into the prompt. |
| `UNAVAILABLE` | Retrieval was unavailable. The chat can continue without saved facts. |

The disclosure is temporary. Reopening saved history does not restore it. A generated answer can itself contain recalled details. Archiving a memory excludes it from future lookups and leaves earlier replies unchanged.

## Ranking and limits

The default score combines 60% keyword overlap, 25% normalized importance and 15% recency. Recency decays as `1 / (1 + ageInDays / 30)`. At 30 days it contributes half its original value. The default minimum score is 0.40.

| Setting in `application.properties` | Default | Scope |
| --- | ---: | --- |
| `aura.memory.max-facts` | 4 | Maximum facts per request |
| `aura.memory.max-bytes` | 1536 | UTF-8 bytes for the serialized memory context including its prefix |
| `aura.memory.min-score` | 0.40 | Minimum relevance score |

The byte limit covers only the memory section. Model token counts vary, and the latest question, recent turns and generated output also consume context. A lookup failure or timeout allows generation to proceed without memory. Storage startup and chat history failures are separate concerns.

The 64-row cap bounds application ranking work. Substring searches may still scan many database rows, and a strong match may fall outside the candidate set. Before increasing the cap, measure lookup latency, rows examined and missed relevant facts on a representative dataset. The retrieval strategy can change independently of the streaming API. This phase uses local storage and requires no vector service.

## Quick manual check

Use a temporary H2 session with a local chat model. Set **Memory extraction** to **Off**. Save an approved project fact such as “The codename for project Nebula is Lotus324.” Add an unrelated music preference. Use a different invented codename on each fresh test run.

Ask “What is the codename for project Nebula?” in a **new chat for each row**. Inspect the disclosure first since generated text can vary.

| Setup | Expected result |
| --- | --- |
| Memory on | The project fact appears under **Memories used**. The music preference is absent. |
| Memory off | No saved facts are sent. No disclosure appears. |
| Archive the project fact, then turn Memory on | The archived fact is absent. With no other applicable facts the status is `NONE`. |

If the first case fails, check that storage is available, the fact is active and the client sent `memoryEnabled: true`. A correct disclosure with an incorrect answer points to a different problem from an empty lookup.
