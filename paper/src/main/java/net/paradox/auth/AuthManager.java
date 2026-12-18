package net.paradox.auth;

import at.favre.lib.crypto.bcrypt.BCrypt;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

final class AuthManager {
    record Account(String name, String hash, String premium) {}
    private final ParadoxAuth plugin;
    private final DatabaseManager db;

    AuthManager(ParadoxAuth plugin, DatabaseManager db) { this.plugin = plugin; this.db = db; }

    static String id(String name) { return name.toLowerCase(Locale.ROOT); }

    /** IPv4 as-is (mapped v6 is already v4 in Java); IPv6 grouped by /64. */
    static String ip(InetAddress a) {
        if (a instanceof Inet6Address) return HexFormat.of().formatHex(Arrays.copyOf(a.getAddress(), 8)) + "/64";
        return a.getHostAddress();
    }

    Account find(String name) {
        var rows = db.query("SELECT name, hash, premium FROM accounts WHERE id=?", id(name));
        if (rows.isEmpty()) return null;
        var r = rows.getFirst();
        return new Account((String) r[0], (String) r[1], (String) r[2]);
    }

    boolean validPassword(String p) {
        return p != null && p.length() >= plugin.getConfig().getInt("password.min-length", 8)
                && p.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    private String hash(String p) {
        return BCrypt.withDefaults().hashToString(plugin.getConfig().getInt("password.bcrypt-cost", 12), p.toCharArray());
    }

    boolean verify(Account a, String p) {
        return p != null && p.getBytes(StandardCharsets.UTF_8).length <= 72
                && BCrypt.verifyer().verify(p.toCharArray(), a.hash()).verified;
    }

    boolean ipFull(String name, String ip) {
        if (plugin.getConfig().getStringList("ip-limit-bypass-names").contains(name)) return false;
        var o = db.query("SELECT max_accounts FROM ip_limits WHERE ip=?", ip);
        int max = o.isEmpty() ? plugin.getConfig().getInt("ip-limit", 5) : ((Number) o.getFirst()[0]).intValue();
        return ((Number) db.query("SELECT COUNT(*) FROM accounts WHERE reg_ip=?", ip).getFirst()[0]).intValue() >= max;
    }

    // synchronized: stops simultaneous joins on this server racing past the IP limit
    synchronized boolean register(String name, String password, String premium, String ip) {
        if (find(name) != null || ipFull(name, ip)) return false;
        db.update("INSERT INTO accounts(id,name,hash,premium,reg_ip) VALUES(?,?,?,?,?)",
                id(name), name, hash(password), premium, ip);
        return true;
    }

    void setPassword(String name, String password) {
        if (db.update("UPDATE accounts SET hash=? WHERE id=?", hash(password), id(name)) == 0)
            db.update("INSERT INTO accounts(id,name,hash) VALUES(?,?,?)", id(name), name, hash(password));
    }

    void link(String name, String premium, String password) {
        db.update("UPDATE accounts SET premium=?, hash=? WHERE id=?", premium, hash(password), id(name));
    }

    boolean locked(String name, String ip) {
        long now = System.currentTimeMillis();
        for (String k : List.of("ip:" + ip, "n:" + id(name)))
            if (!db.query("SELECT 1 FROM attempts WHERE k=? AND fails>=? AND until_ms>?", k,
                    plugin.getConfig().getInt("bruteforce.attempts", 5), now).isEmpty()) return true;
        return false;
    }

    synchronized void fail(String name, String ip) {
        long now = System.currentTimeMillis();
        long until = now + plugin.getConfig().getLong("bruteforce.cooldown-minutes", 15) * 60_000;
        for (String k : List.of("ip:" + ip, "n:" + id(name))) {
            db.update("DELETE FROM attempts WHERE k=? AND until_ms<=?", k, now);
            if (db.update("UPDATE attempts SET fails=fails+1, until_ms=? WHERE k=?", until, k) == 0)
                db.update("INSERT INTO attempts(k,fails,until_ms) VALUES(?,1,?)", k, until);
        }
    }

    void clearFails(String name) { db.update("DELETE FROM attempts WHERE k=?", "n:" + id(name)); }
}
