# Technology choices

| Component | Phase 1 choice | Reason |
| --- | --- | --- |
| Build | Maven, executable JAR, `in.ritesh:jarvis` | Single backend artifact |
| Java | Release 21 | Build with JDK 21 or a supported newer JDK, including JDK 25 |
| Spring Boot | 4.1.3 | Manages web dependencies and packaging |
| Spring Web | `spring-boot-starter-webmvc` | Servlet-based REST and future streaming endpoints |
| Spring AI | BOM 2.0.2 and `spring-ai-starter-model-ollama` | Local model integration with provider-neutral interfaces |
| Ollama | Qwen 3.5 9B and BGE-M3 | Separate generation and embedding workloads |

The BOM aligns dependency versions. There are two direct application dependencies. Maven also resolves their transitive libraries.

## Later phases

Next.js and TypeScript will host the chat UI. MySQL will hold local history and original document text. Pinecone will provide optional cloud vector search. These services are outside the Phase 1 runtime.

## References

- [Spring Initializr](https://start.spring.io/)
- [Spring Boot requirements](https://docs.spring.io/spring-boot/4.1/system-requirements.html)
- [Spring AI compatibility and dependency management](https://docs.spring.io/spring-ai/reference/getting-started.html)
- [Ollama chat integration](https://docs.spring.io/spring-ai/reference/2.0/api/chat/ollama-chat.html)
