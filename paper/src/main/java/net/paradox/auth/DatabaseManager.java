package net.paradox.auth;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;

/** Blocking calls: only use from async threads. All queries are prepared statements. */
final class DatabaseManager implements AutoCloseable {
    private final HikariDataSource source;

    DatabaseManager(ParadoxAuth plugin) {
        var c = plugin.getConfig();
        var h = new HikariConfig();
        if (c.getString("database.type", "sqlite").equalsIgnoreCase("sqlite")) {
            h.setDriverClassName("org.sqlite.JDBC");
            h.setJdbcUrl("jdbc:sqlite:" + plugin.getDataFolder().getAbsolutePath() + "/auth.db");
            h.setMaximumPoolSize(1);
        } else {
            h.setDriverClassName("org.mariadb.jdbc.Driver");
            h.setJdbcUrl("jdbc:mariadb://" + c.getString("database.host") + ":" + c.getInt("database.port") + "/"
                    + c.getString("database.name") + (c.getBoolean("database.ssl") ? "?sslMode=verify-full" : ""));
            h.setUsername(c.getString("database.user"));
            h.setPassword(c.getString("database.password"));
            h.setMaximumPoolSize(6);
        }
        source = new HikariDataSource(h);
        update("CREATE TABLE IF NOT EXISTS accounts(id VARCHAR(16) PRIMARY KEY, name VARCHAR(16) NOT NULL, hash VARCHAR(100) NOT NULL, premium VARCHAR(36), reg_ip VARCHAR(64))");
        update("CREATE TABLE IF NOT EXISTS sessions(id VARCHAR(16) PRIMARY KEY, ip VARCHAR(64), nonce VARCHAR(36), expires BIGINT)");
        update("CREATE TABLE IF NOT EXISTS attempts(k VARCHAR(80) PRIMARY KEY, fails INT, until_ms BIGINT)");
        update("CREATE TABLE IF NOT EXISTS ip_limits(ip VARCHAR(64) PRIMARY KEY, max_accounts INT)");
    }

    int update(String sql, Object... args) {
        try (var con = source.getConnection(); var st = prepare(con, sql, args)) {
            return st.executeUpdate();
        } catch (SQLException e) { throw new IllegalStateException(e); }
    }

    List<Object[]> query(String sql, Object... args) {
        try (var con = source.getConnection(); var st = prepare(con, sql, args); var rs = st.executeQuery()) {
            var rows = new ArrayList<Object[]>();
            int n = rs.getMetaData().getColumnCount();
            while (rs.next()) {
                var row = new Object[n];
                for (int i = 0; i < n; i++) row[i] = rs.getObject(i + 1);
                rows.add(row);
            }
            return rows;
        } catch (SQLException e) { throw new IllegalStateException(e); }
    }

    private static PreparedStatement prepare(Connection con, String sql, Object[] args) throws SQLException {
        var st = con.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) st.setObject(i + 1, args[i]);
        return st;
    }

    @Override public void close() { source.close(); }
}
