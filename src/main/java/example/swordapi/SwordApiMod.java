package example.swordapi;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import example.swordapi.mixin.KeyMappingAccess;
import example.swordapi.mixin.LivingEntityAccess;
import example.swordapi.mixin.MinecraftAccess;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Example client for the sword bot API (wss://api.raydn.de/v1/sword). Press K to let the bot fight: a round is
 * the nearest other player within range while both are alive. Each client tick:
 * - start of the tick: apply the bot's answer to the last state (keys, attack clicks, yaw/pitch);
 * - end of the tick: send the new state (one in flight at a time).
 */
public final class SwordApiMod implements ClientModInitializer {
	static final Logger LOG = LoggerFactory.getLogger("swordapi");
	/** Late ticks in a row after which the answer is given up on (and dropped when it still comes). */
	private static final int GIVE_UP = 40;

	private static KeyMapping[] played = new KeyMapping[0];

	private KeyMapping toggle;
	private Config cfg = new Config();
	private ApiClient api = new ApiClient();
	/** The bot has the fight: the player's own mouse and fight keys are off (see the mixins). */
	private static volatile boolean fighting;
	private boolean enabled, inflight, reset;
	private long round, lastConnect;
	private int t, waited, discard;

	@Override
	public void onInitializeClient() {
		cfg = Config.load();
		toggle = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.swordapi.toggle", GLFW.GLFW_KEY_K, KeyMapping.Category.MISC));
		ClientTickEvents.START_CLIENT_TICK.register(this::startTick);
		ClientTickEvents.END_CLIENT_TICK.register(this::endTick);
	}

	public static boolean inControl() {
		return fighting;
	}

	/** Whether a press of this key by the player is kept from the game: one the bot plays, while it fights. */
	public static boolean blocksKey(InputConstants.Key key) {
		if (!fighting) {
			return false;
		}
		for (KeyMapping km : played) {
			if (KeyBindingHelper.getBoundKeyOf(km).equals(key)) {
				return true;
			}
		}
		return false;
	}

	private static KeyMapping[] playedKeys(Options o) {
		KeyMapping[] k = new KeyMapping[12 + o.keyHotbarSlots.length];
		KeyMapping[] fixed = {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint, o.keyAttack,
			o.keyUse, o.keySwapOffhand, o.keyDrop, o.keyInventory};
		System.arraycopy(fixed, 0, k, 0, fixed.length);
		System.arraycopy(o.keyHotbarSlots, 0, k, fixed.length, o.keyHotbarSlots.length);
		return k;
	}

	private static void say(Minecraft mc, String s) {
		if (mc.player != null) {
			mc.gui.getChat().addMessage(Component.literal("§6[Sword API]§r " + s));
		}
		LOG.info(s);
	}

	// ------------------------------------------------------------------ on / off and the connection

	private void setEnabled(Minecraft mc, boolean on) {
		if (on) {
			cfg = Config.load();   // edits to the config apply at the next toggle
			if (cfg.apiKey.isBlank()) {
				say(mc, "no API key: put it in " + Config.path() + " (\"apiKey\")");
				return;
			}
			enabled = true;
			api = new ApiClient();
			lastConnect = 0;
			say(mc, "on, connecting...");
		} else {
			if (fighting) {
				endRound(mc, "off");
			}
			enabled = false;
			api.close();
			say(mc, "off");
		}
	}

	private void keepConnected(Minecraft mc) {
		String ev;
		while ((ev = api.events.poll()) != null) {
			say(mc, ev);
		}
		if (!enabled) {
			return;
		}
		if (api.fatal) {
			if (fighting) {
				fighting = false;
				inflight = false;
				releaseAll(mc.options);
			}
			enabled = false;
			say(mc, "stopped (" + api.closed + "). Press K to try again.");
			return;
		}
		if (!api.open() && !api.connecting()) {
			if (fighting) {
				fighting = false;
				inflight = false;
				releaseAll(mc.options);
			}
			long now = System.currentTimeMillis();
			if (now - lastConnect > 5000) {
				lastConnect = now;
				discard = 0;
				api.replies.clear();
				api.connect(cfg);
			}
		}
	}

	// ------------------------------------------------------------------ start of the tick: the bot's answer

	private void startTick(Minecraft mc) {
		LocalPlayer p = mc.player;
		if (p == null) {
			return;
		}
		if (enabled && cfg.autoRespawn && mc.screen instanceof DeathScreen) {
			p.respawn();
			mc.setScreen(null);
		}
		if (!fighting || !inflight) {
			return;
		}
		JsonObject r = api.poll(cfg.waitMs);
		while (r != null && discard > 0) {          // answers to states we gave up on
			discard--;
			r = api.poll(cfg.waitMs);
		}
		if (r == null) {
			// Late: keep the keys as they are; the answer is played when it comes.
			if (++waited > GIVE_UP) {
				inflight = false;
				discard++;
				releaseAll(mc.options);
			}
			return;
		}
		inflight = false;
		waited = 0;
		play(mc, p, r);
	}

	private void play(Minecraft mc, LocalPlayer p, JsonObject r) {
		Options o = mc.options;
		if (!r.has("keys")) {                       // {"idle":true}
			releaseAll(o);
			return;
		}
		// Turn the short way to the bot's yaw (it is wrapped to -180..180), so the player's yaw stays continuous.
		p.setYRot(p.getYRot() + Mth.wrapDegrees(r.get("yaw").getAsFloat() - p.getYRot()));
		p.setXRot(r.get("pitch").getAsFloat());
		// Chat and the pause menu: it keeps fighting behind them (MinecraftMixin). Any other screen (inventory...):
		// like vanilla, no movement or clicks.
		if (mc.screen != null && !(mc.screen instanceof ChatScreen) && !(mc.screen instanceof PauseScreen)) {
			releaseAll(o);
			return;
		}
		JsonObject k = r.getAsJsonObject("keys");
		hold(o.keyUp, k.get("forward").getAsBoolean());
		hold(o.keyDown, k.get("back").getAsBoolean());
		hold(o.keyLeft, k.get("left").getAsBoolean());
		hold(o.keyRight, k.get("right").getAsBoolean());
		hold(o.keyJump, k.get("jump").getAsBoolean());
		hold(o.keyShift, k.get("sneak").getAsBoolean());
		hold(o.keySprint, k.get("sprint").getAsBoolean());
		click(o.keyAttack, r.get("attacks").getAsInt());
	}

	/** Held or not, as is (not setDown: with toggle sprint/sneak on, that flips the toggle on every press). */
	private static void hold(KeyMapping km, boolean down) {
		((KeyMappingAccess) km).swordapi$setHeld(down);
	}

	/** n presses, counted as a real key press counts them (and not blocked as the player's own are). */
	private static void click(KeyMapping km, int n) {
		if (n > 0) {
			KeyMappingAccess a = (KeyMappingAccess) km;
			a.swordapi$setClicks(a.swordapi$clicks() + n);
		}
	}

	private static void releaseAll(Options o) {
		for (KeyMapping km : new KeyMapping[] {o.keyUp, o.keyDown, o.keyLeft, o.keyRight, o.keyJump, o.keyShift, o.keySprint, o.keyAttack}) {
			hold(km, false);
		}
	}

	// ------------------------------------------------------------------ end of the tick: rounds and the state

	private void endTick(Minecraft mc) {
		while (toggle.consumeClick()) {
			setEnabled(mc, !enabled);
		}
		keepConnected(mc);
		if (played.length == 0) {
			played = playedKeys(mc.options);
		}
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			if (fighting) {
				fighting = false;
				inflight = false;
			}
			return;
		}
		Player opp = opponent(mc, p);
		boolean on = enabled && api.open() && opp != null && p.isAlive() && opp.isAlive();
		if (on && !fighting) {
			beginRound(mc, p);
		} else if (!on && fighting) {
			endRound(mc, !p.isAlive() ? "died" : opp == null || !opp.isAlive() ? "opponent down or gone" : "disconnected");
		}
		if (!fighting || inflight) {
			return;
		}
		if (api.send(state(mc, p, opp))) {
			inflight = true;
			waited = 0;
			reset = false;
			t++;
		}
	}

	private void beginRound(Minecraft mc, LocalPlayer p) {
		round = Math.max(round + 1, System.currentTimeMillis() / 1000);   // unique per round
		t = 0;
		reset = true;
		inflight = false;
		waited = 0;
		releaseAll(mc.options);
		if (cfg.selectSword) {
			selectSword(mc, p);
		}
		fighting = true;
	}

	private void endRound(Minecraft mc, String text) {
		fighting = false;
		if (inflight) {
			discard++;                              // its answer may still come
			inflight = false;
		}
		releaseAll(mc.options);
		JsonObject o = new JsonObject();
		o.addProperty("type", "round_end");
		o.addProperty("round", round);
		o.addProperty("text", text);
		api.send(o);
	}

	/** The nearest other living, non-spectator player within range. */
	private Player opponent(Minecraft mc, LocalPlayer me) {
		Player best = null;
		double bd = (double) cfg.range * cfg.range;
		for (Player q : mc.level.players()) {
			if (q == me || q.isSpectator() || !q.isAlive()) {
				continue;
			}
			double d = q.distanceToSqr(me);
			if (d <= bd) {
				bd = d;
				best = q;
			}
		}
		return best;
	}

	/** The bot never switches slots: hold a sword from the hotbar, as a player pressing its number key would. */
	private static void selectSword(Minecraft mc, LocalPlayer p) {
		var inv = p.getInventory();
		if (inv.getItem(inv.getSelectedSlot()).is(ItemTags.SWORDS)) {
			return;
		}
		for (int i = 0; i < 9; i++) {
			if (inv.getItem(i).is(ItemTags.SWORDS)) {
				click(mc.options.keyHotbarSlots[i], 1);
				return;
			}
		}
	}

	/** One tick's state, as the API wants it (all values as this client sees them, raw). */
	private JsonObject state(Minecraft mc, LocalPlayer p, Player q) {
		JsonObject js = new JsonObject();
		js.addProperty("type", "tick");
		if (reset) {
			js.addProperty("reset", true);
			if ("wipe".equals(cfg.memory)) {
				js.addProperty("memory", "wipe");
			}
		}
		js.addProperty("round", round);
		js.addProperty("t", t);
		js.addProperty("g", mc.level.getGameTime());
		PlayerInfo info = p.connection.getPlayerInfo(p.getUUID());
		js.addProperty("ping_ms", info != null ? info.getLatency() : 0);

		JsonObject me = new JsonObject();
		me.addProperty("x", p.getX());
		me.addProperty("y", p.getY());
		me.addProperty("z", p.getZ());
		me.addProperty("vx", p.getDeltaMovement().x);
		me.addProperty("vy", p.getDeltaMovement().y);
		me.addProperty("vz", p.getDeltaMovement().z);
		me.addProperty("yaw", p.getYRot());
		me.addProperty("pitch", p.getXRot());
		me.addProperty("ground", p.onGround());
		me.addProperty("hcol", p.horizontalCollision);
		me.addProperty("sprint", p.isSprinting());
		me.addProperty("crouch", p.isCrouching());
		me.addProperty("fall", p.fallDistance);
		me.addProperty("hp", p.getHealth());
		me.addProperty("abs", p.getAbsorptionAmount());
		me.addProperty("food", p.getFoodData().getFoodLevel());
		me.addProperty("sat", p.getFoodData().getSaturationLevel());
		me.addProperty("ats", ((LivingEntityAccess) p).swordapi$attackStrengthTicker());
		me.addProperty("miss", ((MinecraftAccess) mc).swordapi$missTime());
		me.addProperty("hurt", p.hurtTime);
		me.addProperty("sens", mc.options.sensitivity().get());
		js.add("me", me);

		JsonObject op = new JsonObject();
		op.addProperty("uuid", q.getUUID().toString());
		op.addProperty("name", q.getName().getString());
		op.addProperty("x", q.getX());
		op.addProperty("y", q.getY());
		op.addProperty("z", q.getZ());
		op.addProperty("xo", q.xo);
		op.addProperty("yo", q.yo);
		op.addProperty("zo", q.zo);
		op.addProperty("yaw", q.getYRot());
		op.addProperty("pitch", q.getXRot());
		op.addProperty("ground", q.onGround());
		op.addProperty("crouch", q.isCrouching());
		op.addProperty("sprint", q.isSprinting());
		op.addProperty("hp", q.getHealth());
		op.addProperty("abs", q.getAbsorptionAmount());
		op.addProperty("hurt", q.hurtTime);
		op.addProperty("swing", q.swinging ? q.swingTime : -1);
		js.add("opp", op);
		return js;
	}
}
