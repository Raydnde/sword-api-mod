package example.swordapi;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.time.Duration;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The WebSocket to the API. Replies to states ({"keys":...} or {"idle":true}) go to {@link #poll}; everything else
 * (welcome, errors, pong) to {@link #events}. All network callbacks run on the HTTP client's threads.
 */
final class ApiClient implements WebSocket.Listener {
	final LinkedBlockingQueue<JsonObject> replies = new LinkedBlockingQueue<>();
	final LinkedBlockingQueue<String> events = new LinkedBlockingQueue<>();
	private final StringBuilder partial = new StringBuilder();
	private volatile WebSocket ws;
	private volatile boolean open, connecting;
	/** Why the last connection ended or failed; null while fine. */
	volatile String closed;
	/** The server refused us for good (bad key, disabled, quota): don't retry until the config or the toggle changes. */
	volatile boolean fatal;
	JsonObject welcome;

	boolean open() {
		return open;
	}

	boolean connecting() {
		return connecting;
	}

	void connect(Config cfg) {
		if (open || connecting) {
			return;
		}
		connecting = true;
		closed = null;
		HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()
			.newWebSocketBuilder()
			.header("Authorization", "Bearer " + cfg.apiKey.trim())
			.header("X-Client", "sword-api-example-mod/1.0")
			.buildAsync(URI.create(cfg.url), this)
			.whenComplete((w, err) -> {
				connecting = false;
				if (err != null) {
					Throwable c = err.getCause() != null ? err.getCause() : err;
					if (c instanceof WebSocketHandshakeException h) {
						int code = h.getResponse().statusCode();
						Object body = h.getResponse().body();
						closed = "HTTP " + code + (body != null ? ": " + body.toString().trim() : "");
						// 401 unknown key, 403 disabled, 429 quota: retrying won't help. 409 / 503 may clear up.
						fatal = code == 401 || code == 403 || code == 429;
					} else {
						closed = c.getClass().getSimpleName() + ": " + c.getMessage();
					}
					events.add("connection failed: " + closed);
				}
			});
	}

	/** One message; true if it went out. */
	boolean send(JsonObject o) {
		WebSocket w = ws;
		if (!open || w == null) {
			return false;
		}
		try {
			w.sendText(o.toString(), true).get(2, TimeUnit.SECONDS);
			return true;
		} catch (Exception e) {
			return false;
		}
	}

	/** The next reply to a state, waiting up to ms; null if none came. */
	JsonObject poll(long ms) {
		try {
			return replies.poll(ms, TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		}
	}

	void close() {
		WebSocket w = ws;
		open = false;
		if (w != null) {
			w.sendClose(WebSocket.NORMAL_CLOSURE, "bye");
			ws = null;
		}
		replies.clear();
	}

	@Override
	public void onOpen(WebSocket w) {
		ws = w;
		open = true;
		w.request(1);
	}

	@Override
	public CompletionStage<?> onText(WebSocket w, CharSequence data, boolean last) {
		partial.append(data);
		if (last) {
			String text = partial.toString();
			partial.setLength(0);
			try {
				JsonObject o = JsonParser.parseString(text).getAsJsonObject();
				String type = o.has("type") ? o.get("type").getAsString() : "";
				switch (type) {
					case "welcome" -> {
						welcome = o;
						events.add("connected: model " + o.get("model").getAsString() + ", "
							+ o.get("quota_hours_left").getAsDouble() + " h of fights left this month");
					}
					case "error" -> events.add("error " + o.get("code").getAsString() + ": " + o.get("msg").getAsString());
					case "pong", "forgot" -> { }
					default -> replies.add(o);
				}
			} catch (Exception e) {
				events.add("unreadable message from the API");
			}
		}
		w.request(1);
		return null;
	}

	@Override
	public CompletionStage<?> onClose(WebSocket w, int code, String reason) {
		open = false;
		ws = null;
		closed = code + " " + reason;
		// 4409 not continuous, 4429 rate/quota: our own fault or used up; stop until toggled again.
		fatal = code == 4409 || code == 4429 || code == 4400;
		events.add("disconnected: " + closed);
		return null;
	}

	@Override
	public void onError(WebSocket w, Throwable err) {
		open = false;
		ws = null;
		closed = err.getClass().getSimpleName() + ": " + err.getMessage();
		events.add("connection lost: " + closed);
	}
}
