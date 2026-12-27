package com.aboff.core.security;

import java.io.IOException;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Sends requests to the running application and keeps its cookies, as a browser does.
 * Does not follow redirects, so tests can look at each one.
 */
public class TestBrowser {

    private final HttpClient client = HttpClient.newHttpClient();
    private final Map<String, String> cookies = new TreeMap<>();
    private final String baseUrl;

    public TestBrowser(int port) {
        this.baseUrl = "http://localhost:" + port;
    }

    /**
     * Sends a GET request.
     *
     * @param path the path and query
     * @return the response
     */
    public HttpResponse<String> get(String path) {
        return send(request(path).GET());
    }

    /**
     * Sends a POST request with a JSON body.
     *
     * @param path the path
     * @param json the body
     * @return the response
     */
    public HttpResponse<String> post(String path, String json) {
        return post(path, "application/json", json.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Sends a POST request with any body.
     *
     * @param path the path
     * @param contentType what the body is
     * @param body the body
     * @return the response
     */
    public HttpResponse<String> post(String path, String contentType, byte[] body) {
        return send(request(path).header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)));
    }

    /**
     * Returns a cookie the application has set.
     *
     * @param name the cookie name
     * @return its value, or null if it is not set
     */
    public String cookie(String name) {
        return cookies.get(name);
    }

    /**
     * Sets a cookie, or removes it when the value is null.
     *
     * @param name  the cookie name
     * @param value the new value, or null
     */
    public void setCookie(String name, String value) {
        if (value == null) {
            cookies.remove(name);
        } else {
            cookies.put(name, value);
        }
    }

    private HttpRequest.Builder request(String path) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + path));
        if (!cookies.isEmpty()) {
            request.header("Cookie", cookies.entrySet().stream()
                    .map(cookie -> cookie.getKey() + "=" + cookie.getValue())
                    .collect(Collectors.joining("; ")));
        }
        return request;
    }

    private HttpResponse<String> send(HttpRequest.Builder request) {
        try {
            HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
            response.headers().allValues("Set-Cookie").stream()
                    .flatMap(header -> HttpCookie.parse(header).stream())
                    .forEach(cookie -> setCookie(cookie.getName(), cookie.getMaxAge() == 0 ? null : cookie.getValue()));
            return response;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
