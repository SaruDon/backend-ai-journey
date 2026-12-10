# Day 03: Multi-turn chat, streaming, embeddings (Java)

Plain Java 21 + `java.net.http`, no build tool. Jackson jars go in `lib/` (not committed).

## Status
- [x] Concept: LLMs are stateless, "memory" = the client resends the full history of `{role, content}` messages
- [x] `Message` record, request building, first successful call (HTTP 200)
- [x] Code written for multi-turn chat, streaming, embeddings + cosine similarity (`Chat.java`, `Embed.java`)
- [ ] Not yet run/understood end to end. **Tomorrow: walk through the code in detail** and run every mode.
- [ ] Embeddings need a free `VOYAGE_API_KEY` (not set up yet)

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
