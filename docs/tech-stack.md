# Technology choices

| Component | Current choice | Reason |
| --- | --- | --- |
| Build | Maven, executable JAR, `in.ritesh:jarvis` | Single backend artifact |
| Java | Release 21 | Build with JDK 21 or a supported newer JDK, including JDK 25 |
| Spring Boot | 4.1.3 | Manages web dependencies and packaging |
| Spring Web | `spring-boot-starter-webmvc` | Servlet-based REST and future streaming endpoints |
| Spring AI | BOM 2.0.2 and `spring-ai-starter-model-ollama` | Local model integration with provider-neutral interfaces |
| Ollama | Qwen 3.5 9B and BGE-M3 | Separate generation and embedding workloads |
| UI | Next.js App Router, TypeScript, CSS, Lucide and local Inter fonts | Browser model selection with no external font requests |
| Tests | Spring Boot starter test, JUnit and local HTTP stub | Verify model discovery without downloading model weights |

The BOM aligns dependency versions. There are two direct application dependencies. Maven also resolves their transitive libraries.

## Later phases

MySQL will hold local history and original document text. Pinecone will provide optional cloud vector search. Neither service is required for model selection.

## References

- [Spring Initializr](https://start.spring.io/)
- [Spring Boot requirements](https://docs.spring.io/spring-boot/4.1/system-requirements.html)
- [Spring AI compatibility and dependency management](https://docs.spring.io/spring-ai/reference/getting-started.html)
- [Ollama chat integration](https://docs.spring.io/spring-ai/reference/2.0/api/chat/ollama-chat.html)
