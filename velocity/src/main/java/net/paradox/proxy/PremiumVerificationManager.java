package net.paradox.proxy;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Only answers "does a Mojang account own this name?". The proof of ownership is Velocity's encryption handshake. */
final class PremiumVerificationManager {
    private record Cached(boolean premium, long until) {}
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    boolean isPremiumName(String name) throws IOException, InterruptedException {
        String key = name.toLowerCase(Locale.ROOT);
        var hit = cache.get(key);
        if (hit != null && hit.until() > System.currentTimeMillis()) return hit.premium();
        var request = HttpRequest.newBuilder(URI.create("https://api.mojang.com/users/profiles/minecraft/" + name))
                .timeout(Duration.ofSeconds(4)).build();
        int code = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        if (code != 200 && code != 204 && code != 404) throw new IOException("Mojang API returned " + code);
        cache.put(key, new Cached(code == 200, System.currentTimeMillis() + 600_000));
        return code == 200;
    }
}
