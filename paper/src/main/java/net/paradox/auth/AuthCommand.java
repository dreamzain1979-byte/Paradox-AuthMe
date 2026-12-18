package net.paradox.auth;

import org.bukkit.command.*;
import org.bukkit.entity.Player;

/** No /login or /register: those would need an unauthenticated player in the world. */
record AuthCommand(ParadoxAuth plugin, AuthManager auth, SessionManager sessions) implements CommandExecutor {
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) return true;
        String name = player.getName();
        if (command.getName().equals("logout")) {
            plugin.async(() -> {
                sessions.end(name);
                player.getScheduler().run(plugin, t -> player.kick(net.kyori.adventure.text.Component.text("Logged out.")), null);
            });
            return true;
        }
        if (args.length != 2) return false;
        String ip = AuthManager.ip(player.getAddress().getAddress());
        plugin.async(() -> {
            var account = auth.find(name);
            if (account == null) player.sendRichMessage("<red>No password account.");
            else if (auth.locked(name, ip)) player.sendMessage(plugin.msg("locked"));
            else if (!auth.verify(account, args[0])) { auth.fail(name, ip); player.sendMessage(plugin.msg("wrong")); }
            else if (!auth.validPassword(args[1])) player.sendMessage(plugin.msg("weak"));
            else {
                auth.setPassword(name, args[1]);
                sessions.end(name);
                player.sendRichMessage("<green>Password changed.");
            }
        });
        return true;
    }
}
