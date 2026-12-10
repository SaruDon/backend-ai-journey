# Master AI + Backend Development

A learning log. Each folder is one day/module with its own README (what I learned) and a runnable demo.

## Index

| Folder | Topic |
|---|---|
| [week1/day-01-chat-api-basics](week1/day-01-chat-api-basics/) | How chat APIs work (Anthropic Python SDK) |
| [week1/day-02-docker-basics](week1/day-02-docker-basics/) | Docker basics, Postgres in a container |
| [week1/day-03-multiturn-streaming-embeddings](week1/day-03-multiturn-streaming-embeddings/) | Multi-turn chat, streaming, embeddings (Java) |

## Setup

```bash
python -m venv .venv
.venv\Scripts\activate        # Windows
pip install anthropic
```

API keys live in the `ANTHROPIC_API_KEY` environment variable (see `.env.example`). Never commit real keys.
