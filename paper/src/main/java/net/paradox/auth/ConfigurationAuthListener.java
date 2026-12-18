package net.paradox.auth;

import io.papermc.paper.connection.PlayerConfigurationConnection;
import com.destroystokyo.paper.event.player.PlayerConnectionCloseEvent;
import io.papermc.paper.event.connection.configuration.AsyncPlayerConnectionConfigureEvent;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import java.util.*;
import java.util.concurrent.*;

/** Holds the player in the configuration phase: no world, chunks or coordinates are sent until this returns. */
final class ConfigurationAuthListener implements Listener {
    private record Input(String password, String confirm) {}
    private final ParadoxAuth plugin;
    private final AuthManager auth;
    private final SessionManager sessions;
    private final LoginDialogManager dialogs;
    private final Map<UUID, CompletableFuture<Input>> waiting = new ConcurrentHashMap<>();
    private final Set<UUID> passed = ConcurrentHashMap.newKeySet();

    ConfigurationAuthListener(ParadoxAuth p, AuthManager a, SessionManager s, LoginDialogManager d) {
        plugin = p; auth = a; sessions = s; dialogs = d;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onConfigure(AsyncPlayerConnectionConfigureEvent event) {
        var con = event.getConnection();
        UUID uuid = con.getProfile().getId();
        try {
            String error = authenticate(con);
            if (error == null) passed.add(uuid);
            else con.disconnect(plugin.msg(error));
        } catch (Throwable t) {
            plugin.getSLF4JLogger().error("Auth failed for {}", con.getProfile().getName(), t);
            con.disconnect(plugin.msg("error"));
        }
    }

    /** @return null if authenticated, otherwise a messages.yml key */
    private String authenticate(PlayerConfigurationConnection con) throws Exception {
        String name = con.getProfile().getName();
        // Added by our Velocity plugin and protected by modern forwarding's signature.
        String tag = con.getProfile().getProperties().stream()
                .filter(p -> p.getName().equals("pdx")).map(p -> p.getValue()).findFirst().orElse(null);
        if (tag == null) return "no-proxy";
        String[] t = tag.split("\\|", -1); // type | mojang uuid | connection nonce
        String type = t[0], mojang = t[1], nonce = t[2];
        if (type.equals("bedrock")) return null;

        String ip = AuthManager.ip(con.getClientAddress().getAddress());
        var account = auth.find(name);
        if (account != null && !account.name().equals(name)) return "wrong-case";

        if (type.equals("premium")) {
            if (account != null && account.premium() != null)
                return account.premium().equals(mojang) ? null : "owner-mismatch";
            return newPassword(con, LoginDialogManager.Kind.BACKUP, password -> {
                if (account == null) return auth.register(name, password, mojang, ip);
                auth.link(name, mojang, password);
                return true;
            });
        }

        // Cracked from here on
        boolean premiumName = type.equals("cracked-premium-name");
        if (account == null) {
            if (premiumName) return "unsecured";
            if (auth.ipFull(name, ip)) return "ip-limit";
            String result = newPassword(con, LoginDialogManager.Kind.REGISTER,
                    password -> auth.register(name, password, null, ip));
            if (result == null) sessions.create(name, ip, nonce);
            return result;
        }
        if (sessions.valid(name, nonce)) {
            sessions.create(name, ip, nonce); // bind to this connection for border crossings
            return null;
        }
        Component error = null;
        long deadline = deadline();
        while (true) {
            if (auth.locked(name, ip)) return "locked";
            Input in = ask(con, LoginDialogManager.Kind.LOGIN, error, deadline);
            if (in == null) return "cancelled";
            var fresh = auth.find(name);
            if (fresh != null && auth.verify(fresh, in.password())) break;
            auth.fail(name, ip);
            error = plugin.msg("wrong");
        }
        auth.clearFails(name);
        sessions.create(name, ip, nonce);
        return null;
    }

    private interface Save { boolean apply(String password); }

    private String newPassword(PlayerConfigurationConnection con, LoginDialogManager.Kind kind, Save save) throws Exception {
        Component error = null;
        long deadline = deadline();
        while (true) {
            Input in = ask(con, kind, error, deadline);
            if (in == null) return "cancelled";
            if (!auth.validPassword(in.password())) error = plugin.msg("weak");
            else if (!in.password().equals(in.confirm())) error = plugin.msg("mismatch");
            else return save.apply(in.password()) ? null : "ip-limit";
        }
    }

    private long deadline() {
        return System.currentTimeMillis() + plugin.getConfig().getLong("login-timeout-seconds", 90) * 1000;
    }

    private Input ask(PlayerConfigurationConnection con, LoginDialogManager.Kind kind, Component error, long deadline) throws Exception {
        UUID uuid = con.getProfile().getId();
        var future = new CompletableFuture<Input>();
        waiting.put(uuid, future);
        con.getAudience().showDialog(dialogs.build(kind, error));
        try {
            return future.get(Math.max(1, deadline - System.currentTimeMillis()), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            con.disconnect(plugin.msg("timeout"));
            return null;
        } finally {
            waiting.remove(uuid, future);
        }
    }

    @EventHandler
    public void onClick(PlayerCustomClickEvent event) {
        if (!(event.getCommonConnection() instanceof PlayerConfigurationConnection con)) return;
        var future = waiting.get(con.getProfile().getId());
        if (future == null) return;
        if (event.getIdentifier().equals(LoginDialogManager.CANCEL)) future.complete(null);
        else if (event.getIdentifier().equals(LoginDialogManager.SUBMIT)) {
            var view = event.getDialogResponseView();
            if (view != null) future.complete(new Input(view.getText("password"), view.getText("confirm")));
        }
    }

    @EventHandler
    public void onClose(PlayerConnectionCloseEvent event) {
        passed.remove(event.getPlayerUniqueId());
        var future = waiting.remove(event.getPlayerUniqueId());
        if (future != null) future.complete(null);
    }

    /** Last line of defence: nobody stays in the world without passing above. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        if (!passed.contains(event.getPlayer().getUniqueId())) event.getPlayer().kick(plugin.msg("error"));
    }
}
