package net.paradox.auth;

/** Shared by both servers. Only the same proxy connection (nonce) crosses silently; every new join asks again. */
final class SessionManager {
    private final ParadoxAuth plugin;
    private final DatabaseManager db;

    SessionManager(ParadoxAuth plugin, DatabaseManager db) { this.plugin = plugin; this.db = db; }

    boolean valid(String name, String nonce) {
        return !db.query("SELECT 1 FROM sessions WHERE id=? AND nonce=?",
                AuthManager.id(name), nonce).isEmpty();
    }

    void create(String name, String ip, String nonce) {
        end(name);
        long expires = 0; // unused: sessions never carry over to a new connection
        db.update("INSERT INTO sessions(id,ip,nonce,expires) VALUES(?,?,?,?)", AuthManager.id(name), ip, nonce, expires);
    }

    void end(String name) { db.update("DELETE FROM sessions WHERE id=?", AuthManager.id(name)); }
}
