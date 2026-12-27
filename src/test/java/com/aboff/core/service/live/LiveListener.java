package com.aboff.core.service.live;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Listens to a live connection like a browser, over real HTTP. For the tests of every feature.
 */
public class LiveListener implements AutoCloseable {

    private static final Duration PATIENCE = Duration.ofSeconds(10);
    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
    private static final JsonMapper JSON = new JsonMapper();

    /** What {@link #nextMessage} returns after the last one. */
    static final String END = "end";

    /**
     * A message, for whoever listens to one topic only.
     *
     * @param name its type; {@code end} after the last one
     * @param data its JSON, empty if it has none
     */
    public record Event(String name, String data) {

        public static final Event END = new Event(LiveListener.END, "");
    }

    private final HttpResponse<InputStream> response;
    private final BlockingQueue<String> messages = new LinkedBlockingQueue<>();
    private final StringBuffer raw = new StringBuffer();

    private LiveListener(HttpResponse<InputStream> response) {
        this.response = response;
        Thread.startVirtualThread(this::read);
    }

    /**
     * Opens a connection.
     *
     * @param url the whole address, with the topics
     * @param cookie the sign-in, null for nobody
     * @return the listener, also if the server has refused
     */
    public static LiveListener open(String url, String cookie) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url)).header("Accept", "text/event-stream");
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return new LiveListener(HTTP.send(request.build(), HttpResponse.BodyHandlers.ofInputStream()));
    }

    public int status() {
        return response.statusCode();
    }

    public String header(String name) {
        return String.join(", ", response.headers().allValues(name));
    }

    /** Everything that has arrived, headers included, as it was sent. */
    public String raw() {
        return response.headers().map() + "\n" + raw;
    }

    /** Waits for the next message, whatever it is, and returns its type and data. */
    public Event next() throws InterruptedException {
        String message = nextMessage();
        if (message.equals(END)) {
            return Event.END;
        }
        JsonNode json = JSON.readTree(message);
        return new Event(json.get("type").asString(), json.has("data") ? json.get("data").toString() : "");
    }

    /** Waits for the next message, whatever it is, and returns it as it was sent. */
    public String nextMessage() throws InterruptedException {
        String message = messages.poll(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
        if (message == null) {
            throw new AssertionError("Nothing arrived in " + PATIENCE);
        }
        return message;
    }

    /** Fails if anything arrives within half a second, also the end. For after a hidden change. */
    public void hearsNothing() throws InterruptedException {
        String message = messages.poll(500, TimeUnit.MILLISECONDS);
        if (message != null) {
            throw new AssertionError("Heard " + message);
        }
    }

    @Override
    public void close() throws IOException {
        response.body().close();
    }

    private void read() {
        try (BufferedReader lines = new BufferedReader(
                new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                raw.append(line).append('\n');
                if (line.startsWith("data:")) {
                    messages.add(line.substring("data:".length()));
                }
            }
        } catch (IOException e) {
            // Closed by this side or cut off by the other: the stream has ended either way.
        }
        messages.add(END);
    }
}
