# Day 03: Conversation memory with Java + Spring AI (revision guide)

**Scope:** how a chat app "remembers", first by hand in plain Java, then with Spring AI (`ChatMemory`, then the newer `spring-ai-session`).
**Not covered here:** embeddings / RAG (`Embed.java` exists but was left out on purpose; no Voyage key set up).

## 1. Core idea (one paragraph to remember)
An LLM is **stateless**. Every request is independent, and the model sees only what is in that request. "Memory" is the **application** storing the earlier messages and **resending them** with every call. So memory = storage + a key (conversation/session id) + resending (with a limit on length).

## 2. What we built, in order
| # | Step | Where | Result |
|---|---|---|---|
| 1 | Hand-made multi-turn chat with `java.net.http` + Jackson | `Chat.java` | Concept proven. Status: code written, **not fully walked through or run in every mode** (`stream`, `raw`, `forget`) |
| 2 | Spring AI app, one blocking endpoint | `ai-dev/` `ChatConfig`, `ChatController` | `GET /chat?message=` works, but the model forgets the name |
| 3 | Memory v1 (deprecated API) | `MessageChatMemoryAdvisor` + `ChatMemory` | Remembers per `conversationId` |
| 4 | Memory v2 (replacement) | `spring-ai-session` | Remembers per `sessionId`, id is required |
| 5 | Two versions side by side | Spring **profiles** | `session` profile on = v2, otherwise v1 |

## 3. Plain Java notes (`Chat.java`)
- Anthropic: the system prompt is a separate `system` field. `messages` has only `user` / `assistant` roles.
- History grows by 2 per turn (user + assistant): size 2 -> 4 -> 6.
- Reply JSON path: `content[0].text` (`content` is an array of blocks).
- Streaming = Server-Sent Events. Read with `BodyHandlers.ofLines()`. Only `data: ` lines carry JSON, and the text is in `delta.text`.
- Run: `$env:ANTHROPIC_API_KEY = "..."` then `java -cp "lib/*" Chat.java` (modes: `stream | raw | forget`). Jackson 2.17.2 jars go in `lib/` (git-ignored).

## 4. Spring AI app (`ai-dev/`): Spring Boot 4.2, Spring AI 2.1.0, Java 21

### 4.1 Request flow of `GET /chat`
1. Tomcat + `DispatcherServlet` route the request to the controller method (routing, not a "redirect").
2. `chatClient.prompt().user(message)` builds the request. The default system prompt from the config is attached.
3. `.call()` sends the HTTP request to Anthropic and **blocks** until the full reply arrives.
4. `.content()` extracts the text (same as `content[0].text` by hand).
5. `@RestController` writes that string as the response body.

### 4.2 Dependency injection, the part that confused us
- The Anthropic starter **auto-configures** a `ChatClient.Builder` bean. Spring injects it by **type** into the `@Bean` method parameter.
- `ChatConfig` is a `@Configuration` class. At startup Spring calls its `@Bean` method **once** and stores the returned `ChatClient` as a singleton.
- The controller never touches `ChatConfig`. It asks for a `ChatClient` in its constructor, and Spring hands over that stored object.
- Benefit of building the client in one place: the system prompt (and memory advisor, model options, logging) is set once and every endpoint gets it.

### 4.3 Memory v1: `ChatMemory` (deprecated)
- `MessageChatMemoryAdvisor.builder(chatMemory).build()` added with `defaultAdvisors(...)`.
- Before each call it loads the stored history into the prompt. After the call it saves the new user + assistant messages.
- Key per request: `.advisors(a -> a.param(MemoryAdvisor.CONVERSATION_ID, id))`. Missing id fell back to `"default"` (everyone shared one history).
- `ChatMemory` is `@Deprecated(since 2.1.0, forRemoval)`, removal planned in 3.0.0. Still works in 2.1.0.

### 4.4 Memory v2: `spring-ai-session` (replacement)
Dependency: `spring-ai-session-advisor` (version comes from the Spring AI BOM, so no version tag).

| Old (deprecated) | New |
|---|---|
| `ChatMemory` | `SessionRepository` (storage) + `SessionService` (logic) |
| `MessageChatMemoryAdvisor` | `SessionMemoryAdvisor`, built via `SessionAdvisors` |
| `MemoryAdvisor.CONVERSATION_ID`, optional with default | `SessionAdvisors.session(id)`, **required** |
| trim by message count | compaction: triggers (`TurnCountTrigger`, `TokenCountTrigger`) + strategies |

`SessionChatConfig` (`@Profile("session")`) defines three beans:
1. `SessionRepository` -> `InMemorySessionRepository` (storage, RAM).
2. `SessionService` -> `DefaultSessionService` on that repository (create, find, append events, read active messages, compact).
3. `ChatClient` -> same system prompt as v1, plus `SessionAdvisors.builder(sessionService).build()` as default advisors.

`SessionChatController` (`@Profile("session")`): `GET /chat?message=..&sessionId=..`, request-scoped via `.advisors(SessionAdvisors.session(sessionId))`. No default for `sessionId`, so a missing one returns **400**.

### 4.5 Profiles (how both versions coexist)
- v1 classes: `@Profile("!session")`. v2 classes: `@Profile("session")`. They are opposites, so exactly one is active.
- No profile set -> v1. `session` profile -> v2.
- Without profiles, two `chatClient` beans (and two `/chat` mappings) would crash startup.

### 4.6 Run and test
```powershell
# v1 (default)
.\mvnw.cmd spring-boot:run
curl.exe -G "http://localhost:8080/chat" --data-urlencode "message=my name is Sarvesh" --data-urlencode "conversationId=a"
curl.exe -G "http://localhost:8080/chat" --data-urlencode "message=what is my name?" --data-urlencode "conversationId=a"

# v2
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=session"
curl.exe -G "http://localhost:8080/chat" --data-urlencode "message=my name is Sarvesh" --data-urlencode "sessionId=a"
curl.exe -G "http://localhost:8080/chat" --data-urlencode "message=what is my name?" --data-urlencode "sessionId=a"   # knows
curl.exe -G "http://localhost:8080/chat" --data-urlencode "message=what is my name?" --data-urlencode "sessionId=b"   # doesn't know
curl.exe -G "http://localhost:8080/chat" --data-urlencode "message=hello"                                            # 400 = v2 is running
```
- Use `curl.exe` (plain `curl` is a PowerShell alias) and `--data-urlencode` (spaces in the message).
- Eclipse: Run Configurations > Arguments > VM arguments `-Dspring.profiles.active=session` (or Program arguments `--spring.profiles.active=session`). After a pom change: Maven > Update Project.
- Check the log: `The following 1 profile is active: "session"`.
- API key comes from the `ANTHROPIC_API_KEY` env var / git-ignored `.env`, never hardcoded.

### 4.7 Gotchas we actually hit
- **Profile names are case-sensitive.** `@Profile("Session")` silently skipped the config class. Symptom: "No qualifying bean of type ChatClient" in the controller. The error names the missing bean, but the cause was the config not loading.
- **"Session b knew my name" once.** Probably v1 (or a leftover instance) was answering: v1 ignores `sessionId` and shares one `"default"` conversation. Tell them apart with the missing-`sessionId` test (v2 = 400, v1 answers). After a clean restart, isolation worked.
- Deprecation warnings for `ChatMemory` are expected in v1 (`@SuppressWarnings({"deprecation","removal"})` + a TODO).

## 5. Limits and next steps (noted, not built)
- History lives in **RAM**: lost on restart, not shared between app instances, grows without bound.
- **Postgres:** session storage can move to Postgres. Add `spring-ai-starter-model-session-jdbc`, set `spring.datasource.*`, and the JDBC `SessionRepository` replaces `InMemorySessionRepository`. Only that bean changes; service, advisors and controller stay the same.
- **Compaction:** `SessionAdvisors.builder(...).compaction(trigger, strategy)` (e.g. `TurnCountTrigger` + `WindowCompactionStrategy`) keeps long conversations from growing forever. Not tried.
- Not done: streaming in the Spring app, authentication, tests.

---

## 6. Q&A: what a senior dev might ask (with cross-questions)

**Q1. The model has no memory. How does your chatbot remember a name?**
It doesn't; the app does. We store each user/assistant message under a conversation key and resend the whole history on every call. The model just sees a longer prompt.
- *Cross: so what does that cost?* Input tokens grow every turn, so cost and latency grow, and eventually the context window is exceeded. Mitigations: trim to the last N messages, summarize old turns (compaction), and prompt caching for the stable prefix.
- *Cross: is the system prompt part of the history?* No. In Anthropic's API it is a separate field, set via `defaultSystem`. `DefaultSessionService` also rejects stored system messages by default (an `allowSystemMessages` option exists) so the prompt stays in one place.

**Q2. Why is `sessionId` required in v2, when v1 defaulted to `"default"`?**
A shared default means anyone who forgets the parameter reads and writes the same history, so users can see each other's data. A required id fails loudly (400) instead.
- *Cross: is a client-supplied id safe?* No. If ids are guessable, user A can pass B's id and read B's chat. In production, derive the session from the authenticated user (e.g. `userId + ":" + chatId`) on the server, or at least use unguessable ids and check ownership.

**Q3. Why did you split `SessionRepository` and `SessionService`?**
Separation of concerns: the repository only stores events, and the service holds the logic (create/find, append, active view, compaction). So storage is swappable (RAM -> JDBC) without touching logic or controllers.
- *Cross: what changes to move to Postgres?* The repository bean and `spring.datasource.*` config; nothing else.

**Q4. What breaks with the in-memory repository in production?**
(1) Restart loses all conversations. (2) With two instances behind a load balancer, a follow-up request may hit the other instance, which has no history (state is per-process). (3) Unbounded growth is a memory leak. Fix: a shared persistent store, plus TTL/cleanup. The service API has `deleteExpiredSessions(before)` and a default time-to-live option.
- *Cross: could sticky sessions fix it?* They hide problem 2 but not 1 or 3, and they hurt scaling and failover. A shared store is the proper fix.

**Q5. Two requests hit the same session at the same time. What happens?**
Risk: interleaved or lost messages and a confusing history. The service API includes optimistic concurrency: `appendEvents(sessionId, events, expectedVersion)` with `getEventVersion(...)`, so a write based on stale state can be detected and rejected. I have not tested this; I only saw it in the API.
- *Cross: how would you handle it for a chat UI?* Serialize per session (one in-flight request per conversation) on the client or server, or retry on version conflict.

**Q6. ChatMemory is deprecated. What did you do?**
Checked the Javadoc: deprecated since 2.1.0, for removal in 3.0.0, replaced by `spring-ai-session`. Built v1 to learn the concept (it still works), then v2 on the replacement. Kept both behind profiles for comparison.
- *Cross: would you ship the deprecated one?* No for new code. Removal is a major version away, but starting on a dead API creates migration work for free.
- *Cross: how did you find the replacement?* Read the `@deprecated` Javadoc in the sources jar, then the sources of the new module, rather than guessing the API.

**Q7. Why `@Profile` to switch versions? Is that the right tool?**
It was the simplest way to run two implementations of the same beans/endpoint in a learning repo. Strictly, profiles are for environments (dev/test/prod). For a feature toggle, `@ConditionalOnProperty` is more idiomatic. In a real app there'd be one implementation, with no toggle.
- *Cross: what went wrong with it?* The profile name is case-sensitive; `"Session"` silently disabled the config class.

**Q8. How is a Spring `@Bean` method different from calling `new ChatClient(...)` in the controller?**
Spring calls the bean method once, caches the result as a singleton, and injects it wherever the type is requested. One place to configure the system prompt/advisors/model options, and it's easy to replace in tests. With `new` in the controller, every endpoint would repeat the setup.
- *Cross: is `ChatClient` safe to share between threads?* It's designed to be a shared singleton; per-request state (user message, advisor params like the session id) lives in the `prompt()` spec, not in the client. (This is what the design implies; I didn't load-test it.)

**Q9. `.call()` blocks. What are the consequences, and what's the alternative?**
Each request holds a servlet thread while waiting for the model (seconds). That limits concurrency, and the user sees nothing until the full reply is ready. The alternative is streaming (`.stream()`, Server-Sent Events): tokens appear as they're generated, which is better UX. The session advisor has a streaming variant, but I haven't built a streaming endpoint yet.
- *Cross: how does streaming look in plain Java?* SSE over HTTP: read lines, only `data: ` lines carry JSON, and the text is in `delta.text`.

**Q10. What about secrets and privacy?**
The API key is read from an env var / `.env`, and `.env` is git-ignored. I checked that `application.properties` holds only a placeholder before committing. Stored chat history can contain personal data, so it needs access control, retention limits (TTL) and deletion on request.
- *Cross: what if a user pastes a secret into the chat?* It's now in the history store and gets resent to the provider on every turn. That's another reason for retention limits and, where needed, redaction before storing.

**Q11. How would you test this without calling the real API?**
Unit/slice-test the controller with a mocked `ChatClient` (or a fake `ChatModel`) and assert behavior around the session id: the 400 on a missing id, and that two ids stay isolated. Keep real-model calls for a few manual or integration checks, because they're slow, cost money and give non-deterministic text. We only tested manually with `curl.exe`; no automated tests exist yet.

**Q12. A teammate says "just keep the last 20 messages". What are the trade-offs versus summarizing?**
Trimming is cheap and predictable but silently forgets early facts (the name told in turn 1). Summarizing (compaction) keeps the gist but costs an extra model call, can lose detail or add errors, and adds latency. Triggers can be by turn count or by token count. Token-based is more accurate for the real limit and cost. Many systems combine them: keep recent turns verbatim, summarize the older ones.
