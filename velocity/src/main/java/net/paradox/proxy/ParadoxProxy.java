package net.paradox.proxy;

import com.google.inject.Inject;
import com.velocitypowered.api.event.*;
import com.velocitypowered.api.event.connection.*;
import com.velocitypowered.api.event.player.GameProfileRequestEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.util.GameProfile;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Plugin(id = "paradoxauth", name = "ParadoxAuthProxy", version = "1.0.0",
        dependencies = @Dependency(id = "floodgate", optional = true))
public final class ParadoxProxy {
    /** Players joining this hostname skip Microsoft login and must use a password. */
    private static final String CRACKED_PREFIX = "cracked.";
    private final PremiumVerificationManager premium = new PremiumVerificationManager();
    private final Map<String, Boolean> premiumName = new ConcurrentHashMap<>();
    private final Logger log;

    @Inject public ParadoxProxy(Logger log) { this.log = log; }

    @Subscribe
    public EventTask onPreLogin(PreLoginEvent event) {
        String name = event.getUsername();
        if (!name.matches("\\w{3,16}")) return null; // Bedrock prefix etc.; checked at LoginEvent
        return EventTask.async(() -> {
            try {
                boolean owned = premium.isPremiumName(name);
                premiumName.put(name, owned);
                boolean cracked = event.getConnection().getVirtualHost()
                        .map(h -> h.getHostString().toLowerCase(Locale.ROOT).startsWith(CRACKED_PREFIX)).orElse(false);
                if (owned && !cracked) event.setResult(PreLoginEvent.PreLoginComponentResult.forceOnlineMode());
            } catch (Exception e) {
                log.warn("Premium lookup failed for {}", name, e);
                event.setResult(PreLoginEvent.PreLoginComponentResult.denied(
                        Component.text("Can't reach Mojang right now. Try again shortly.")));
            }
        });
    }

    @Subscribe(order = PostOrder.LAST)
    public void onProfile(GameProfileRequestEvent event) {
        var current = event.getGameProfile();
        String name = current.getName();
        String type, mojang = "";
        UUID id = current.getId();
        if (isBedrock(id)) {
            type = "bedrock";
        } else {
            if (event.isOnlineMode()) { type = "premium"; mojang = id.toString(); }
            else type = premiumName.getOrDefault(name, true) ? "cracked-premium-name" : "cracked";
            // Same UUID whichever way they join, matching your current offline-mode player data.
            id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        }
        var props = new ArrayList<>(current.getProperties());
        props.removeIf(p -> p.getName().equals("pdx"));
        props.add(new GameProfile.Property("pdx", type + "|" + mojang + "|" + UUID.randomUUID(), ""));
        event.setGameProfile(current.withId(id).withProperties(props));
    }

    @Subscribe
    public void onLogin(LoginEvent event) {
        var p = event.getPlayer();
        if (!p.getUsername().matches("\\w{3,16}") && !isBedrock(p.getUniqueId()))
            event.setResult(ResultedEvent.ComponentResult.denied(Component.text("Invalid username.")));
    }

    private boolean isBedrock(UUID id) {
        try {
            Class<?> api = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
            Object instance = api.getMethod("getInstance").invoke(null);
            return (boolean) api.getMethod("isFloodgatePlayer", UUID.class).invoke(instance, id);
        } catch (ClassNotFoundException e) {
            return false;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
