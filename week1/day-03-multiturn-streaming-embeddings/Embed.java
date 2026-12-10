import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

/**
 * Embeddings + cosine similarity.
 * Anthropic has no embeddings endpoint, so we use Voyage AI (needs VOYAGE_API_KEY).
 *
 * Run (from this folder):
 *   java -cp "lib/*" Embed.java
 * The cosine self-test runs first and needs no API key.
 */
public class Embed {

    static final String MODEL = "voyage-3.5-lite";
    static final HttpClient client = HttpClient.newHttpClient();
    static final ObjectMapper mapper = new ObjectMapper();

    // ---------- the math ----------

    // dot product: multiply matching positions and add up.  (1,2)·(2,4) = 1*2 + 2*4 = 10
    static double dot(double[] a, double[] b) {
        double sum = 0;
        for (int i = 0; i < a.length; i++) sum += a[i] * b[i];
        return sum;
    }

    // length (magnitude): sqrt of the dot product of a vector with itself.  |(1,2)| = sqrt(5)
    static double length(double[] a) {
        return Math.sqrt(dot(a, a));
    }

    // cosine similarity = dot(a,b) / (|a| * |b|)
    // It measures the ANGLE between the vectors: 1.0 = same direction (same meaning),
    // ~0 = unrelated, -1 = opposite. Length is divided out, so only direction matters.
    static double cosineSimilarity(double[] a, double[] b) {
        return dot(a, b) / (length(a) * length(b));
    }

    // ---------- calling the embeddings API ----------

    // One request, many sentences -> one vector (double[]) per sentence, in the same order.
    static List<double[]> embed(List<String> texts) throws Exception {
        String key = System.getenv("VOYAGE_API_KEY");
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("VOYAGE_API_KEY is not set in this terminal.");
        }
        ObjectNode root = mapper.createObjectNode();
        root.put("model", MODEL);
        root.putPOJO("input", texts);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("https://api.voyageai.com/v1/embeddings"))
                .header("Authorization", "Bearer " + key)
                .header("content-type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(root)))
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new RuntimeException("API error " + response.statusCode() + ": " + response.body());
        }

        // reply shape: { "data": [ { "index": 0, "embedding": [0.01, -0.2, ...] }, ... ] }
        List<double[]> vectors = new ArrayList<>();
        for (JsonNode item : mapper.readTree(response.body()).get("data")) {
            JsonNode emb = item.get("embedding");
            double[] v = new double[emb.size()];
            for (int i = 0; i < v.length; i++) v[i] = emb.get(i).asDouble();
            vectors.add(v);
        }
        return vectors;
    }

    public static void main(String[] args) throws Exception {
        // 3b: self-test of the math, no network needed.
        double test = cosineSimilarity(new double[]{1, 2}, new double[]{2, 4});
        System.out.println("cosine((1,2),(2,4)) = " + test + "   (expect 1.0)");

        // 3a + 3c: embed 5 sentences, print vector length and a similarity table.
        List<String> sentences = List.of(
                "I love playing with dogs.",
                "Puppies are my favourite animals.",
                "The stock market crashed today.",
                "Share prices fell sharply this morning.",
                "I enjoy cooking pasta at home.");

        List<double[]> vectors = embed(sentences);
        System.out.println("vector length = " + vectors.get(0).length);

        System.out.println("\nSimilarity table (rows/cols = sentence 1..5):");
        System.out.print("      ");
        for (int j = 0; j < sentences.size(); j++) System.out.printf("%7d", j + 1);
        System.out.println();
        for (int i = 0; i < sentences.size(); i++) {
            System.out.printf("%4d  ", i + 1);
            for (int j = 0; j < sentences.size(); j++) {
                System.out.printf("%7.3f", cosineSimilarity(vectors.get(i), vectors.get(j)));
            }
            System.out.println();
        }
    }
}
