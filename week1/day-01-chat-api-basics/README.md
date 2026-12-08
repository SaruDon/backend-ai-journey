# Day 01 - How Chat APIs Work

**Date:** 2026-12-07
**Tools:** Python, Anthropic SDK, model `claude-haiku-5-5`

## What I learned in one line

A chat API is simple: I send a **request** (who the model should be + what the user said), and I get back a **response** (the answer + how many tokens it cost).

---

## Setup

```bash
pip install anthropic
```

Set the API key in the terminal (PowerShell):

```powershell
$env:ANTHROPIC_API_KEY="your-key-here"
```

The key lives in the environment, **never in the code**, so it can't leak to GitHub.

---

## Part 1: `chat.py` (built step by step)

### Step 1: Import and create the client

```python
import anthropic

client = anthropic.Anthropic()
```

- `import anthropic` loads the library that talks to the API for me.
- `anthropic.Anthropic()` creates the "phone" I use to call the API. It finds my key by itself from the environment. Nothing is sent yet.

> Watch out: my editor once auto-added `from xmlrpc import client`. That is a different library and gave a confusing error. Always check the first lines of the file.

### Step 2: Build the request

| Field | What it means |
|---|---|
| `model` | Which Claude model answers. Haiku is small, fast and cheap. |
| `max_tokens` | The maximum length of the reply. If the reply hits this limit, it gets cut off. |
| `system` | Instructions for the model's role and behavior ("be concise"). Written by me, the developer. |
| `messages` | The conversation so far, as a list of `{role, content}`. Roles are `user` and `assistant`. |

Important: the API **does not remember** anything between calls. For a real chat, I send the full history every time.

### Step 3: Make the call and look at the raw response

```python
response = client.messages.create(model=..., max_tokens=..., system=..., messages=...)
print(response.model_dump_json(indent=2))
```

What came back:

| Field | What it means |
|---|---|
| `id` | Unique ID of this response (good for logs). |
| `type` / `role` | Always `message` / `assistant`. |
| `model` | The model that answered. |
| `content` | The answer, as a **list of blocks**. Mine had one block with `type: "text"`. |
| `stop_reason` | Why it stopped. `end_turn` = finished normally. `max_tokens` = cut off by my limit. |
| `usage` | Token counts (this is what I pay for). |

### Step 4: Print only what I need

```python
print(response.content[0].text)           # the answer
print(response.stop_reason)               # why it stopped
print(response.usage.input_tokens)        # tokens I sent
print(response.usage.output_tokens)       # tokens it wrote
```

My result: `stop_reason: end_turn`, `input_tokens: 40`, `output_tokens: 100`.

**Experiment:** setting `max_tokens = 20` cuts the answer short and `stop_reason` becomes `max_tokens`.

---

## Part 2: Prompt caching (`cache_demo.py`)

### The idea

If I send the same long text again and again (a big system prompt, a document), the API has to read it every time. **Prompt caching** lets the API remember that long part, so the next call is **cheaper and faster**.

Think of it like this: the first time, the model reads a 50-page document. With caching, the next time it doesn't re-read the whole thing, it just picks up where it left off.

### How to turn it on

Caching is **opt-in**. It does nothing unless I add `cache_control` to the part I want remembered:

```python
system=[
    {
        "type": "text",
        "text": long_text,
        "cache_control": {"type": "ephemeral"},
    }
]
```

Note that `system` becomes a **list of blocks** here instead of a plain string.

### What I saw when I sent the same request twice

| | Call 1 | Call 2 |
|---|---|---|
| `input_tokens` | 16 | 16 |
| `cache_creation_input_tokens` | **3363** | 0 |
| `cache_read_input_tokens` | 0 | **3363** |

- **Call 1 = cache write.** The API read the long text and saved it.
- **Call 2 = cache hit.** The API loaded the saved text instead of re-reading it.
- `input_tokens: 16` is the user question. It comes **after** the cached part, so it's billed normally and can change without breaking the cache.

### Why caching only works for long input

There is a **minimum length** for the cached part. For Haiku 5.5 it is **512 tokens**.

- My `chat.py` prompt was only **40 tokens**, so it can never be cached, even with `cache_control`.
- My demo text was **3,363 tokens**, well over the minimum, so it worked.

Short prompts are too cheap to be worth caching. Caching helps when there is a **big chunk of text repeated across many calls**.

### Cost (Haiku 5.5, per million tokens, from the Anthropic docs)

| Type | Price | Compared to normal |
|---|---|---|
| Normal input | $0.10 | 1x |
| Cache write | $0.125 | slightly more (1.25x) |
| Cache read | $0.01 | **10x cheaper** |

So the first call costs a little extra, but every cache hit after that is 10x cheaper on that part.

### Important things to remember

- Caching saves the **input**, not the **answer**. The model writes a fresh reply every time (my answers had different wording each run).
- The repeated part must be **exactly identical** to hit the cache.
- The cache **expires** after about 5 minutes by default. If I wait too long, it gets written again.
- Good use cases: long system prompts, asking many questions about one big document, long chat histories.

---

## Key takeaways

1. A chat call = `model` + `max_tokens` + `system` + `messages`.
2. The reply text is in `response.content[0].text`.
3. `stop_reason` tells me **why** the model stopped.
4. `usage` tells me **what it cost**.
5. The API has no memory. I resend the history each time.
6. Caching is opt-in and only worth it for long, repeated input (512+ tokens on Haiku 5.5).

## Run the demos

```bash
python chat.py          # basic chat call
python cache_demo.py    # prompt caching demo
```
