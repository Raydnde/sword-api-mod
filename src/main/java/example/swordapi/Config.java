package example.swordapi;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** config/swordapi.json; written with the defaults on first start. */
public final class Config {
	/** Your key, from the API's owner: "sk_...". */
	public String apiKey = "";
	public String url = "wss://api.raydn.de/v1/sword";
	/** A fight is the nearest other player within this many blocks. */
	public int range = 32;
	/** "auto": the bot remembers each opponent for up to 8 rounds (15 min); "wipe": every round starts fresh. */
	public String memory = "auto";
	/** Respawn by itself after dying, so rounds can go on. */
	public boolean autoRespawn = true;
	/** Switch to a sword in the hotbar when a round starts (the bot never switches slots itself). */
	public boolean selectSword = true;
	/** How long the start of a tick waits for the answer to the last state, in ms. */
	public int waitMs = 30;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("swordapi.json");
	}

	static Config load() {
		Path p = path();
		Config c = new Config();
		try {
			if (Files.exists(p)) {
				c = GSON.fromJson(Files.readString(p), Config.class);
				if (c == null) {
					c = new Config();
				}
			}
			Files.writeString(p, GSON.toJson(c));
		} catch (Exception e) {
			SwordApiMod.LOG.error("swordapi: can't read or write {}", p, e);
		}
		return c;
	}
}
