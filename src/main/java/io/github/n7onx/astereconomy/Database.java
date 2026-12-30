package io.github.n7onx.astereconomy;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** SQLite storage. The driver comes with Paper. */
final class Database implements AutoCloseable {
    record Entry(UUID account, long time, String text) {}

    private final Connection connection;

    Database(Path file) throws SQLException {
        connection = DriverManager.getConnection("jdbc:sqlite:" + file.toAbsolutePath());
        try (Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA journal_mode=WAL");
            statement.execute("PRAGMA synchronous=NORMAL");
            statement.execute("CREATE TABLE IF NOT EXISTS accounts (uuid TEXT PRIMARY KEY, name TEXT, "
                    + "balance REAL NOT NULL, points INTEGER NOT NULL, payments INTEGER NOT NULL DEFAULT 1)");
            statement.execute("CREATE TABLE IF NOT EXISTS history (id INTEGER PRIMARY KEY, uuid TEXT NOT NULL, "
                    + "time INTEGER NOT NULL, text TEXT NOT NULL)");
            statement.execute("CREATE INDEX IF NOT EXISTS history_account ON history (uuid, id)");
        }
    }

    synchronized List<Account> load() throws SQLException {
        List<Account> accounts = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT uuid, name, balance, points, payments FROM accounts")) {
            while (rows.next()) {
                Account account = new Account(UUID.fromString(rows.getString(1)));
                account.name = rows.getString(2);
                account.balance = rows.getDouble(3);
                account.points = rows.getLong(4);
                account.payments = rows.getBoolean(5);
                accounts.add(account);
            }
        }
        return accounts;
    }

    /** Saves everything or nothing, so a transfer is never half saved. */
    synchronized void save(Collection<Account> accounts, Collection<Entry> history) throws SQLException {
        connection.setAutoCommit(false);
        try (PreparedStatement account = connection.prepareStatement(
                "INSERT OR REPLACE INTO accounts (uuid, name, balance, points, payments) VALUES (?, ?, ?, ?, ?)");
             PreparedStatement entry = connection.prepareStatement(
                     "INSERT INTO history (uuid, time, text) VALUES (?, ?, ?)")) {
            for (Account a : accounts) {
                account.setString(1, a.id.toString());
                account.setString(2, a.name);
                account.setDouble(3, a.balance);
                account.setLong(4, a.points);
                account.setBoolean(5, a.payments);
                account.addBatch();
            }
            account.executeBatch();
            for (Entry e : history) {
                entry.setString(1, e.account().toString());
                entry.setLong(2, e.time());
                entry.setString(3, e.text());
                entry.addBatch();
            }
            entry.executeBatch();
            connection.commit();
        } catch (SQLException e) {
            connection.rollback();
            throw e;
        } finally {
            connection.setAutoCommit(true);
        }
    }

    synchronized List<Entry> history(UUID account, int limit) throws SQLException {
        List<Entry> entries = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT time, text FROM history WHERE uuid = ? ORDER BY id DESC LIMIT ?")) {
            statement.setString(1, account.toString());
            statement.setInt(2, limit);
            try (ResultSet rows = statement.executeQuery()) {
                while (rows.next()) entries.add(new Entry(account, rows.getLong(1), rows.getString(2)));
            }
        }
        return entries;
    }

    synchronized void deleteHistoryBefore(long time) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("DELETE FROM history WHERE time < ?")) {
            statement.setLong(1, time);
            statement.executeUpdate();
        }
    }

    @Override
    public synchronized void close() throws SQLException {
        connection.close();
    }
}
