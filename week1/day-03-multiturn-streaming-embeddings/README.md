# Day 03: Multi-turn chat, streaming, embeddings (Java)

Plain Java 21 + `java.net.http`, no build tool. Jackson jars go in `lib/` (not committed).

## Status
- [x] Concept: LLMs are stateless, "memory" = the client resends the full history of `{role, content}` messages
- [x] `Message` record, request building, first successful call (HTTP 200)
- [x] Code written for multi-turn chat, streaming, embeddings + cosine similarity (`Chat.java`, `Embed.java`)
- [ ] Not yet run/understood end to end. **Tomorrow: walk through the code in detail** and run every mode.
- [ ] Embeddings need a free `VOYAGE_API_KEY` (not set up yet)

## Spring AI app (`ai-dev/`): Spring Boot 4.2 + Spring AI 2.1.0
- [x] `ChatConfig` builds one `ChatClient` bean with a default system prompt. The `ChatClient.Builder` is auto-configured by the Anthropic starter and injected by type.
- [x] `GET /chat?message=...` in `ChatController`. Flow: `prompt().user()` builds the request, `.call()` sends it to Anthropic (blocking), `.content()` extracts the text.
- [x] Proved the model is stateless: without memory, "what is my name?" fails.
- [x] Added memory (version 1, deprecated API): `MessageChatMemoryAdvisor` + `ChatMemory`, keyed by `conversationId` (`MemoryAdvisor.CONVERSATION_ID`).
  - Tested: conversation `a` remembers "Sarvesh", conversation `b` does not (isolated histories).
- [x] `ChatMemory` is `@Deprecated(since 2.1.0, forRemoval)`, removal in 3.0.0. Replacement: `spring-ai-session` (`SessionService`).
- [x] **Version 2 (spring-ai-session), working.** Added `spring-ai-session-advisor` to the pom (version comes from the Spring AI BOM).
  - `SessionChatConfig` (`@Profile("session")`) defines 3 beans: `SessionRepository` (storage, in-memory), `SessionService` (manager on top of the repository), `ChatClient` (with `SessionAdvisors.builder(sessionService).build()` as default advisors).
  - `SessionChatController` (`@Profile("session")`): `GET /chat?message=..&sessionId=..`, request-scoped via `.advisors(SessionAdvisors.session(sessionId))`.
  - Version 1 (`ChatConfig`, `ChatController`) now has `@Profile("!session")`, so exactly one version is active: no profile = version 1, `session` profile = version 2.
  - Tested: session `a` remembers "Sarvesh", session `b` does not, and a request without `sessionId` returns 400 (no shared "default" session, so histories can't mix by accident).
- [x] Session memory learned; **Postgres persistence skipped on purpose (info only).** History lives in RAM here: lost on restart, not shared between app instances. In production, session storage can be moved to Postgres: add `spring-ai-starter-model-session-jdbc`, point `spring.datasource.*` at the database, and the JDBC `SessionRepository` replaces `InMemorySessionRepository`. Only the repository bean changes; `SessionService`, advisors and controller stay the same.
- [x] Compaction (`TurnCountTrigger` + `WindowCompactionStrategy`, via `SessionAdvisors.builder(...).compaction(...)`) exists to keep long conversations from growing forever. Not tried, only noted.

### Session vs old ChatMemory
| Old (deprecated) | New |
|---|---|
| `ChatMemory` | `SessionRepository` (storage) + `SessionService` (logic) |
| `MessageChatMemoryAdvisor` | `SessionMemoryAdvisor` via `SessionAdvisors` |
| `MemoryAdvisor.CONVERSATION_ID` (optional, default) | `SessionAdvisors.session(id)` (required) |

### Run version 2
- Maven: `.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=session"`
- Eclipse: Run Configurations > Arguments > VM arguments `-Dspring.profiles.active=session` (or Program arguments `--spring.profiles.active=session`). After changing the pom: right-click project > Maven > Update Project.
- Check the log for `The following 1 profile is active: "session"`.

### Gotchas hit
- `@Profile` names are case-sensitive: `@Profile("Session")` silently skipped the config, so the controller failed with "No qualifying bean of type ChatClient". Error says "missing bean" but the real cause was the config class not loading.
- Seeing session `b` know the name once: probably version 1 (or a leftover instance) was answering, because v1 ignores `sessionId` and uses one shared `"default"` conversation. Verify which version runs with the missing-`sessionId` test: v2 returns 400, v1 answers. After a clean restart, isolation worked.
- Two beans named `chatClient` would fail at startup, which is why the two configs use mutually exclusive profiles.

Test commands (PowerShell, use `curl.exe` and URL-encode the message):
```powershell
.\mvnw.cmd spring-boot:run
curl.exe -G "http://localhost:8080/chat" --data-urlencode "message=my name is Sarvesh" --data-urlencode "conversationId=a"
curl.exe -G "http://localhost:8080/chat" --data-urlencode "message=what is my name?" --data-urlencode "conversationId=a"
```

## Notes
- Anthropic: the system prompt is a separate `system` field; `messages` only has `user` / `assistant` roles.
- History grows by 2 each turn (user + assistant): size 2 → 4 → 6.
- Memory in production = resend text history (trim/summarize when long). Embeddings are for *retrieving* relevant text (RAG), not for memory itself.
- Reply JSON path: `content[0].text` (`content` is an array of blocks).
- Streaming = Server-Sent Events; read with `BodyHandlers.ofLines()`, only `data: ` lines carry JSON, text is in `delta.text`.
- Cosine similarity = dot(a,b) / (|a|·|b|); floating-point gives 0.9999999999999998, so compare with a tolerance.

## Setup
Download the Jackson jars (2.17.2: core, annotations, databind) from Maven Central into `lib/`.

```powershell
$env:ANTHROPIC_API_KEY = "..."      # this terminal only
java -cp "lib/*" Chat.java            # also: stream | raw | forget
$env:VOYAGE_API_KEY = "..."
java -cp "lib/*" Embed.java
```
