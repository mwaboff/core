package com.aboff.core.service.dh.journal;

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
 * Listens to the live connection of a journal like a browser, over real HTTP.
 */
class JournalListener implements AutoCloseable {

    private static final Duration PATIENCE = Duration.ofSeconds(10);
    private static final HttpClient HTTP = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();

    /**
     * One event of the stream.
     *
     * @param name what it is called; {@code end} after the last one
     * @param data its JSON
     */
    record Event(String name, String data) {

        static final Event END = new Event("end", "");
    }

    private final HttpResponse<InputStream> response;
    private final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
    private final StringBuffer raw = new StringBuffer();

    private JournalListener(HttpResponse<InputStream> response) {
        this.response = response;
        Thread.startVirtualThread(this::read);
    }

    static JournalListener open(String url, String cookie) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url)).header("Accept", "text/event-stream");
        if (cookie != null) {
            request.header("Cookie", cookie);
        }
        return new JournalListener(HTTP.send(request.build(), HttpResponse.BodyHandlers.ofInputStream()));
    }

    int status() {
        return response.statusCode();
    }

    String header(String name) {
        return String.join(", ", response.headers().allValues(name));
    }

    /** Everything that has arrived, headers included, as it was sent. */
    String raw() {
        return response.headers().map() + "\n" + raw;
    }

    /** Waits for the next event, whatever it is. */
    Event next() throws InterruptedException {
        Event event = events.poll(PATIENCE.toMillis(), TimeUnit.MILLISECONDS);
        if (event == null) {
            throw new AssertionError("Nothing arrived in " + PATIENCE);
        }
        return event;
    }

    @Override
    public void close() throws IOException {
        response.body().close();
    }

    private void read() {
        String name = null;
        String data = null;
        try (BufferedReader lines = new BufferedReader(
                new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                raw.append(line).append('\n');
                if (line.startsWith("event:")) {
                    name = line.substring("event:".length());
                } else if (line.startsWith("data:")) {
                    data = line.substring("data:".length());
                } else if (line.isEmpty() && name != null) {
                    events.add(new Event(name, data));
                    name = null;
                }
            }
        } catch (IOException e) {
            // Closed by this side or cut off by the other: the stream has ended either way.
        }
        events.add(Event.END);
    }
}
