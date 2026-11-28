/*
 * NEF Secrets - dungeon secret waypoints for Hypixel SkyBlock.
 * Room fingerprints (.skeleton) and secret locations come from Dungeon Rooms Mod by Quantizr (GPL-3.0),
 * https://github.com/Quantizr/DungeonRoomsMod. GPL-3.0, see LICENSE.
 */
package dev.nefsecrets;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.ObjectInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.InflaterInputStream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** The room data shipped in the jar: fingerprints per room category, and every room's secrets. */
final class Rooms {
	private Rooms() {}

	record Secret(String name, String category, int x, int y, int z) {}

	/** category ("1x1", "L-shape", "Puzzle"…) → room name → sorted fingerprint keys. */
	static final Map<String, Map<String, long[]>> FINGERPRINTS = new HashMap<>();
	static final Map<String, List<Secret>> SECRETS = new HashMap<>();
	static final Map<String, Integer> SECRET_COUNT = new HashMap<>();
	private static volatile boolean loaded;
	static volatile String error;

	private static InputStream res(String path) {
		return Rooms.class.getResourceAsStream("/assets/nefsecrets/" + path);
	}

	/** Loads everything once (a second or so), off the game thread. */
	static synchronized void load() {
		if (loaded) return;
		try {
			try (BufferedReader r = new BufferedReader(new InputStreamReader(res("catacombs/index.txt"), StandardCharsets.UTF_8))) {
				String line;
				while ((line = r.readLine()) != null) {
					line = line.trim();
					if (line.isEmpty()) continue;
					String cat = line.substring(0, line.indexOf('/')), room = line.substring(line.indexOf('/') + 1);
					try (ObjectInputStream in = new ObjectInputStream(new InflaterInputStream(res("catacombs/" + line + ".skeleton")))) {
						long[] keys = (long[]) in.readObject();
						java.util.Arrays.sort(keys);
						FINGERPRINTS.computeIfAbsent(cat, k -> new HashMap<>()).put(room, keys);
					}
				}
			}
			JsonObject s = parse("secretlocations.json");
			for (Map.Entry<String, JsonElement> e : s.entrySet()) {
				if (!e.getValue().isJsonArray()) continue;                     // copyright / license lines
				List<Secret> list = new ArrayList<>();
				for (JsonElement w : e.getValue().getAsJsonArray()) {
					JsonObject o = w.getAsJsonObject();
					list.add(new Secret(o.get("secretName").getAsString(), o.get("category").getAsString().toLowerCase(),
							o.get("x").getAsInt(), o.get("y").getAsInt(), o.get("z").getAsInt()));
				}
				SECRETS.put(e.getKey(), list);
			}
			JsonObject rooms = parse("dungeonrooms.json");
			for (Map.Entry<String, JsonElement> e : rooms.entrySet())
				if (e.getValue().isJsonObject() && e.getValue().getAsJsonObject().has("secrets"))
					SECRET_COUNT.put(e.getKey(), e.getValue().getAsJsonObject().get("secrets").getAsInt());
			loaded = true;
		} catch (Exception e) {
			error = String.valueOf(e);
			System.err.println("[NEF Secrets] couldn't load room data: " + e);
		}
	}

	static boolean loaded() {
		return loaded;
	}

	private static JsonObject parse(String path) throws java.io.IOException {
		try (var r = new InputStreamReader(res(path), StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(r).getAsJsonObject();
		}
	}
}
