import anthropic

client = anthropic.Anthropic()


model = "claude-haiku-5-5"
max_tokens = 256
system_prompt = "You are a concise assistant that explains backend concepts simply."
messages = [
    {"role": "user", "content": "What is a REST API in two sentences?"}
]


response = client.messages.create(
    model=model,
    max_tokens=max_tokens,
    system=system_prompt,
    messages=messages,
)

#print(response.model_dump_json(indent=2))

print(response.content[0].text)
print("stop_reason:", response.stop_reason)
print("input_tokens:", response.usage.input_tokens)
print("output_tokens:", response.usage.output_tokens)
print("cache_creation_input_tokens:", response.usage.cache_creation_input_tokens)
print("cache_read_input_tokens:", response.usage.cache_read_input_tokens)