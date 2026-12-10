import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Multi-turn chat against the Anthropic Messages API using plain java.net.http.
 *
 * Run (from this folder, with ANTHROPIC_API_KEY set in the terminal):
 *   java -cp "lib/*" Chat.java            -> non-streaming (whole reply at once)
 *   java -cp "lib/*" Chat.java stream     -> streaming (word by word)
 *   java -cp "lib/*" Chat.java raw        -> prints the raw streaming lines (to SEE what the server sends)
 *   java -cp "lib/*" Chat.java forget     -> "break it" mode: sends ONLY the latest message
 * Modes can be combined, e.g. "stream forget". Type "exit" to quit.
 */
public class Chat {

    // One chat message. The API needs to know WHO said it (role) and WHAT was said (content).
    record Message(String role, String content) {}

    static final String MODEL = "claude-haiku-5-5";
    static final int MAX_TOKENS = 1024;
    static final String SYSTEM_PROMPT = "You are a concise assistant that explains backend concepts simply.";

    static final HttpClient client = HttpClient.newHttpClient();
    static final ObjectMapper mapper = new ObjectMapper();

    // ---------- building the request ----------

    // Turns the history list into the JSON body the API expects.
    // Using Jackson to build JSON (instead of gluing strings) means quotes/newlines in
    // user text are escaped correctly for us.
    static String buildBody(List<Message> history, boolean stream) throws Exception {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", MODEL);
        root.put("max_tokens", MAX_TOKENS);
        root.put("system", SYSTEM_PROMPT);   // the system prompt is its own field, NOT a message
        root.put("stream", stream);
        ArrayNode messages = root.putArray("messages");
        for (Message m : history) {
            messages.addObject().put("role", m.role()).put("content", m.content());
        }
        return mapper.writeValueAsString(root);
    }

    // Describes the HTTP request. Nothing is sent until client.send(...) is called.
    static HttpRequest buildRequest(String body) {
        String key = System.getenv("ANTHROPIC_API_KEY");
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("ANTHROPIC_API_KEY is not set in this terminal.");
        }
        return HttpRequest.newBuilder()
                .uri(URI.create("https://api.anthropic.com/v1/messages"))
                .header("x-api-key", key)
                .header("anthropic-version", "2023-06-01")
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    // ---------- Step 1: non-streaming ----------

    // Sends the WHOLE history, waits for the complete reply, returns its text.
    static String callChat(List<Message> history) throws Exception {
        String body = buildBody(history, false);
        // ofString() = wait until the entire response body has arrived, give it as one String.
        HttpResponse<String> response = client.send(buildRequest(body), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new RuntimeException("API error " + response.statusCode() + ": " + response.body());
        }
        // reply shape: { "content": [ { "type": "text", "text": "..." } ], ... }
        JsonNode root = mapper.readTree(response.body());
        return root.get("content").get(0).get("text").asText();
    }

    // ---------- Step 2: streaming ----------

    // Same request but with "stream": true. The server sends Server-Sent Events (SSE): many small
    // lines like
    //   event: content_block_delta
    //   data: {"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hel"}}
    // We print each text piece immediately and also collect them to return the full reply.
    // If rawMode is true we only print the lines untouched (step 2a: "just look at what is sent").
    static String callChatStream(List<Message> history, boolean rawMode) throws Exception {
        String body = buildBody(history, true);
        // ofLines() = give me a Stream<String> that yields one line at a time AS THEY ARRIVE
        // (ofString() would block until the very end, defeating streaming).
        HttpResponse<Stream<String>> response =
                client.send(buildRequest(body), HttpResponse.BodyHandlers.ofLines());
        if (response.statusCode() != 200) {
            String err = response.body().collect(Collectors.joining("\n"));
            throw new RuntimeException("API error " + response.statusCode() + ": " + err);
        }

        StringBuilder full = new StringBuilder();
        try (Stream<String> lines = response.body()) {
            for (String line : (Iterable<String>) lines::iterator) {
                if (rawMode) {
                    System.out.println(line);
                    continue;
                }
                if (!line.startsWith("data: ")) continue;          // skip "event:" lines and blank separators
                JsonNode event = mapper.readTree(line.substring(6)); // drop the "data: " prefix
                if ("content_block_delta".equals(event.path("type").asText())) {
                    JsonNode delta = event.path("delta");
                    if ("text_delta".equals(delta.path("type").asText())) {
                        String piece = delta.path("text").asText();
                        System.out.print(piece);
                        System.out.flush();                          // show it NOW, don't wait for a full buffer
                        full.append(piece);
                    }
                }
            }
        }
        System.out.println();
        return full.toString();
    }

    // ---------- the chat loop ----------

    public static void main(String[] args) throws Exception {
        List<String> flags = List.of(args);
        boolean stream = flags.contains("stream");
        boolean raw = flags.contains("raw");
        boolean forget = flags.contains("forget");   // "break it" experiment

        List<Message> history = new ArrayList<>();
        Scanner in = new Scanner(System.in);
        System.out.println("Chat started (stream=" + stream + ", raw=" + raw + ", forget=" + forget + "). Type 'exit' to quit.");

        while (true) {
            System.out.print("\nyou> ");
            if (!in.hasNextLine()) break;
            String input = in.nextLine().trim();
            if (input.isEmpty()) continue;
            if (input.equalsIgnoreCase("exit")) break;

            history.add(new Message("user", input));

            // Normal: send the full history. "forget": send only the newest message -> model has no context.
            List<Message> toSend = forget ? List.of(history.get(history.size() - 1)) : history;

            System.out.print("ai> ");
            String reply = (stream || raw) ? callChatStream(toSend, raw) : callChat(toSend);
            if (!stream && !raw) System.out.println(reply);

            // Save the assistant reply so the NEXT request includes it (this is the "memory").
            // In raw mode we didn't collect text, so skip saving to keep history valid.
            if (!raw) history.add(new Message("assistant", reply));
            else history.remove(history.size() - 1);

            System.out.println("[history.size() = " + history.size() + "]");
        }
    }
}
