package net.paradox.auth;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;
import java.io.File;

public final class ParadoxAuth extends JavaPlugin {
    private volatile YamlConfiguration messages;
    private DatabaseManager db;

    @Override public void onEnable() {
        try {
            saveDefaultConfig();
            if (!new File(getDataFolder(), "messages.yml").exists()) saveResource("messages.yml", false);
            reloadAll();
            db = new DatabaseManager(this);
            var sessions = new SessionManager(this, db);
            var auth = new AuthManager(this, db);
            var listener = new ConfigurationAuthListener(this, auth, sessions, new LoginDialogManager(this));
            getServer().getPluginManager().registerEvents(listener, this);
            var user = new AuthCommand(this, auth, sessions);
            getCommand("changepassword").setExecutor(user);
            getCommand("logout").setExecutor(user);
            getCommand("authadmin").setExecutor(new AuthAdminCommand(this, auth, sessions, db));
        } catch (Throwable t) {
            // Fail closed: a server without auth must not stay open.
            getSLF4JLogger().error("ParadoxAuth failed to start, shutting down", t);
            Bukkit.shutdown();
        }
    }

    @Override public void onDisable() { if (db != null) db.close(); }

    void reloadAll() {
        reloadConfig();
        messages = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "messages.yml"));
    }

    Component msg(String key) { return MiniMessage.miniMessage().deserialize(messages.getString(key, key)); }

    void async(Runnable r) { Bukkit.getAsyncScheduler().runNow(this, t -> r.run()); }
}
