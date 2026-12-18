package net.paradox.auth;

import org.bukkit.command.*;
import java.net.InetAddress;
import java.util.stream.Collectors;

record AuthAdminCommand(ParadoxAuth plugin, AuthManager auth, SessionManager sessions, DatabaseManager db) implements CommandExecutor {
    @Override public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) return false;
        if (args[0].equalsIgnoreCase("reload")) {
            plugin.reloadAll();
            sender.sendMessage("Reloaded (database changes need a restart).");
            return true;
        }
        if (args.length < 2) return false;
        plugin.async(() -> {
            try {
                String target = args[1];
                switch (args[0].toLowerCase()) {
                    case "forceunregister" -> {
                        int n = db.update("DELETE FROM accounts WHERE id=?", AuthManager.id(target));
                        sessions.end(target);
                        auth.clearFails(target);
                        sender.sendMessage("Removed " + n + " account(s).");
                    }
                    case "changepass" -> {
                        if (args.length != 3 || !auth.validPassword(args[2]) || !target.matches("\\w{3,16}")) {
                            sender.sendMessage("Usage: changepass <ExactName> <newpass, 8+ chars>");
                            return;
                        }
                        auth.setPassword(target, args[2]);
                        sessions.end(target);
                        auth.clearFails(target);
                        sender.sendMessage("Password set.");
                    }
                    case "unlink" -> {
                        db.update("UPDATE accounts SET premium=NULL WHERE id=?", AuthManager.id(target));
                        sessions.end(target);
                        sender.sendMessage("Microsoft link removed; backup password kept.");
                    }
                    case "setiplimit" -> {
                        String ip = normal(target);
                        db.update("DELETE FROM ip_limits WHERE ip=?", ip);
                        db.update("INSERT INTO ip_limits(ip,max_accounts) VALUES(?,?)", ip, Integer.parseInt(args[2]));
                        sender.sendMessage("Limit set.");
                    }
                    case "checkip" -> sender.sendMessage("Accounts: " + db.query("SELECT name FROM accounts WHERE reg_ip=?", normal(target))
                            .stream().map(r -> (String) r[0]).collect(Collectors.joining(", ")));
                    default -> sender.sendMessage("Unknown subcommand.");
                }
            } catch (Exception e) {
                sender.sendMessage("Failed: check the arguments and console.");
                plugin.getSLF4JLogger().warn("authadmin failed", e);
            }
        });
        return true;
    }

    private static String normal(String ip) throws Exception {
        if (!ip.matches("[0-9a-fA-F:.]+")) throw new IllegalArgumentException("not an IP");
        return AuthManager.ip(InetAddress.getByName(ip));
    }
}
