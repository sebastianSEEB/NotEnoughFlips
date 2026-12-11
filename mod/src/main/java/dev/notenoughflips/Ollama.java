package dev.notenoughflips;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Talks to Ollama running on your own PC (http://localhost:11434 by default). Nothing is sent anywhere else, and every
 * AI feature simply stays off while Ollama isn't running. One request at a time, off the game thread.
 *
 * The model only reads and writes text: numbers always come from NEF's own data and are handed to it, so it explains
 * rather than guesses. It never sends commands or clicks.
 */
final class Ollama {
	private Ollama() {}

	/** Models that run well on an 8 GB graphics card, best first. Any installed model works with /nef ai model <name>. */
	static final String[] PREFERRED = {"qwen3:8b", "qwen2.5:7b", "qwen2.5:7b-instruct", "llama3.1:8b", "gemma3:12b", "gemma3:4b",
			"mistral:7b", "llama3.2:3b", "qwen2.5:3b"};

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
	private static final Executor ONE = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "NEF-Ollama");
		t.setDaemon(true);
		return t;
	});

	private static volatile List<String> installed = List.of();
	private static volatile boolean up;
	private static volatile long checkedAt;
	private static volatile boolean busy;
	private static volatile String lastError;

	private static NefConfig cfg() {
		return NefClient.config();
	}

	private static String base() {
		NefConfig c = cfg();
		String u = c == null || c.ollamaUrl == null || c.ollamaUrl.isBlank() ? "http://localhost:11434" : c.ollamaUrl.trim();
		return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
	}

	/** Ollama reachable with at least one model (re-checked at most every 60 s, in the background). */
	static boolean ready() {
		refresh(false);
		NefConfig c = cfg();
		return c != null && c.ai && up && model() != null;
	}

	static boolean busy() {
		return busy;
	}

	static String lastError() {
		return lastError;
	}

	static List<String> installed() {
		return installed;
	}

	/** The model in use: yours if installed, else the best installed one from {@link #PREFERRED}, else the first. */
	static String model() {
		NefConfig c = cfg();
		return pick(c == null ? null : c.ollamaModel, installed);
	}

	/** Pure: which model to use. */
	static String pick(String wanted, List<String> have) {
		if (have == null || have.isEmpty()) return null;
		if (wanted != null && !wanted.isBlank()) {
			for (String m : have) if (m.equalsIgnoreCase(wanted) || m.equalsIgnoreCase(wanted + ":latest")) return m;
		}
		for (String p : PREFERRED) for (String m : have) if (m.equalsIgnoreCase(p) || m.toLowerCase(Locale.ROOT).startsWith(p + "-")) return m;
		for (String m : have) if (!m.toLowerCase(Locale.ROOT).contains("embed")) return m;
		return null;
	}

	/** One line for the Desk and /nef ai: is it running, which model, or how to set it up. */
	static String status() {
		NefConfig c = cfg();
		if (c != null && !c.ai) return "Local AI is off (/nef ai on).";
		refresh(false);
		if (!up) return "Ollama isn't running. Install it from ollama.com, then run: ollama pull qwen2.5:7b";
		String m = model();
		if (m == null) return "Ollama is running but has no model. Run: ollama pull qwen2.5:7b";
		return "Local AI ready: " + m + " (Ollama on this PC)" + (busy ? " · thinking…" : "");
	}

	static CompletableFuture<Void> refresh(boolean force) {
		long now = System.currentTimeMillis();
		if (!force && now - checkedAt < 60_000L) return CompletableFuture.completedFuture(null);
		checkedAt = now;
		HttpRequest req = HttpRequest.newBuilder(URI.create(base() + "/api/tags")).timeout(Duration.ofSeconds(3)).GET().build();
		return HTTP.sendAsync(req, HttpResponse.BodyHandlers.ofString()).handle((r, e) -> {
			if (e != null || r.statusCode() != 200) {
				up = false;
				return null;
			}
			try {
				installed = models(JsonParser.parseString(r.body()).getAsJsonObject());
				up = true;
			} catch (RuntimeException ex) {
				up = false;
			}
			return null;
		});
	}

	/** Pure: model names from Ollama's /api/tags answer. */
	static List<String> models(JsonObject tags) {
		List<String> out = new ArrayList<>();
		if (tags != null && tags.has("models"))
			for (JsonElement e : tags.getAsJsonArray("models")) {
				JsonObject o = e.getAsJsonObject();
				if (o.has("name")) out.add(o.get("name").getAsString());
			}
		return out;
	}

	/**
	 * Ask the model. With a {@code schema} (JSON Schema) the answer is forced into that shape (Ollama structured
	 * output) and comes back as JSON text. Completes exceptionally when Ollama is off or the call fails.
	 */
	static CompletableFuture<String> chat(String system, List<String[]> turns, JsonObject schema, double temperature, int timeoutS) {
		String m = model();
		if (m == null) return CompletableFuture.failedFuture(new IllegalStateException(status()));
		JsonObject body = new JsonObject();
		body.addProperty("model", m);
		body.addProperty("stream", false);
		body.addProperty("keep_alive", "10m");
		JsonArray msgs = new JsonArray();
		msgs.add(msg("system", system));
		for (String[] t : turns) msgs.add(msg(t[0], t[1]));
		body.add("messages", msgs);
		if (schema != null) body.add("format", schema);
		JsonObject opt = new JsonObject();
		opt.addProperty("temperature", temperature);
		opt.addProperty("num_ctx", 16384);
		body.add("options", opt);
		if (m.toLowerCase(Locale.ROOT).startsWith("qwen3")) body.addProperty("think", false);
		return CompletableFuture.supplyAsync(() -> {
			busy = true;
			try {
				HttpRequest req = HttpRequest.newBuilder(URI.create(base() + "/api/chat")).timeout(Duration.ofSeconds(timeoutS))
						.header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
				HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
				if (r.statusCode() != 200) throw new IllegalStateException("Ollama said " + r.statusCode() + ": " + cut(r.body(), 160));
				JsonObject o = JsonParser.parseString(r.body()).getAsJsonObject();
				String text = o.getAsJsonObject("message").get("content").getAsString();
				lastError = null;
				return clean(text);
			} catch (Exception e) {
				lastError = e.getMessage();
				up = false;
				checkedAt = 0;
				throw new java.util.concurrent.CompletionException(e);
			} finally {
				busy = false;
			}
		}, ONE);
	}

	static CompletableFuture<String> chat(String system, String user, JsonObject schema, double temperature, int timeoutS) {
		return chat(system, List.<String[]>of(new String[]{"user", user}), schema, temperature, timeoutS);
	}

	private static JsonObject msg(String role, String content) {
		JsonObject o = new JsonObject();
		o.addProperty("role", role);
		o.addProperty("content", content);
		return o;
	}

	/** Pure: drop a reasoning model's &lt;think&gt; block and stray code fences. */
	static String clean(String s) {
		if (s == null) return "";
		String t = s.replaceAll("(?s)<think>.*?</think>", "").trim();
		if (t.startsWith("```")) t = t.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("\\s*```$", "");
		return t.trim();
	}

	static String cut(String s, int n) {
		return s == null ? "" : s.length() <= n ? s : s.substring(0, n) + "…";
	}
}
