import anthropic

client = anthropic.Anthropic()

long_text = "Backend notes: REST APIs use HTTP methods on resources identified by URLs. " * 120


for call in (1, 2):
    response = client.messages.create(
        model="claude-haiku-5-5",
        max_tokens=100,
        system=[
            {
                "type": "text",
                "text": long_text,
                "cache_control": {"type": "ephemeral"},
            }
        ],
        messages=[{"role": "user", "content": "What is REST in one sentence?"}],
    )
    print(f"--- call {call} ---")
    print("input_tokens:", response.usage.input_tokens)
    print("cache_creation_input_tokens:", response.usage.cache_creation_input_tokens)
    print("cache_read_input_tokens:", response.usage.cache_read_input_tokens)