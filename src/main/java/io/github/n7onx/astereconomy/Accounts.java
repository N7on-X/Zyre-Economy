package io.github.n7onx.astereconomy;

import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Every account, kept in memory and written to the database about once a second. Safe to use from any thread,
 * which matters because other plugins call Vault from async tasks.
 */
final class Accounts {
    enum Result { OK, NOT_ENOUGH, RECEIVER_FULL, INVALID }

    record Top(String name, double balance) {}

    private final Database database;
    private final Logger logger;
    private final Map<UUID, Account> accounts = new HashMap<>();
    private final Map<String, UUID> names = new HashMap<>();
    private final Set<Account> changed = new HashSet<>();
    private final List<Database.Entry> history = new ArrayList<>();
    private volatile List<Top> top = List.of();
    private double startingBalance;
    private double maximumBalance;
    private long startingPoints;
    private long maximumPoints;

    Accounts(Database database, Logger logger) throws SQLException {
        this.database = database;
        this.logger = logger;
        for (Account account : database.load()) {
            accounts.put(account.id, account);
            if (account.name != null) names.put(account.name.toLowerCase(Locale.ROOT), account.id);
        }
    }

    synchronized void configure(FileConfiguration config) {
        startingBalance = config.getDouble("economy.starting-balance");
        maximumBalance = config.getDouble("economy.maximum-balance");
        startingPoints = config.getLong("points.starting-balance");
        maximumPoints = config.getLong("points.maximum-balance");
    }

    /** Brings in data.yml from ZyreEconomy, then renames it so it is only read once. */
    synchronized void importYaml(File file) throws IOException, SQLException {
        if (!file.isFile() || !accounts.isEmpty()) return;
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file);
        } catch (org.bukkit.configuration.InvalidConfigurationException e) {
            throw new IOException("data.yml is damaged", e);
        }
        ConfigurationSection section = yaml.getConfigurationSection("accounts");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Account account;
                try {
                    account = new Account(UUID.fromString(key));
                } catch (IllegalArgumentException e) {
                    logger.warning("Skipped an account with an invalid UUID: " + key);
                    continue;
                }
                account.balance = section.getDouble(key + ".balance");
                account.points = section.getLong(key + ".points");
                rename(account, section.getString(key + ".name"));
                accounts.put(account.id, account);
                changed.add(account);
            }
            database.save(changed, List.of());
            changed.clear();
        }
        Path path = file.toPath();
        Files.move(path, path.resolveSibling("data.yml.imported"));
        logger.info("Imported " + accounts.size() + " accounts from data.yml.");
    }

    // ---- lookup ----

    private Account account(UUID id, String name) {
        Account account = accounts.computeIfAbsent(id, key -> {
            Account created = new Account(key);
            created.balance = startingBalance;
            created.points = startingPoints;
            changed.add(created);
            return created;
        });
        if (name != null && !name.equals(account.name)) {
            rename(account, name);
            changed.add(account);
        }
        return account;
    }

    private Account account(OfflinePlayer player) {
        // Offline lookups of the name can read player files, so only ask when it isn't known yet.
        Account known = accounts.get(player.getUniqueId());
        return known != null && !player.isOnline() ? known : account(player.getUniqueId(), player.getName());
    }

    private void rename(Account account, String name) {
        if (account.name != null) names.remove(account.name.toLowerCase(Locale.ROOT), account.id);
        account.name = name;
        if (name != null) names.put(name.toLowerCase(Locale.ROOT), account.id);
    }

    synchronized void join(OfflinePlayer player) {
        account(player);
    }

    synchronized boolean exists(UUID id) {
        return accounts.containsKey(id);
    }

    /** @return the account's id, or null if nobody with that name has an account */
    synchronized UUID find(String name) {
        return names.get(name.toLowerCase(Locale.ROOT));
    }

    synchronized String name(UUID id) {
        Account account = accounts.get(id);
        return account == null || account.name == null ? id.toString() : account.name;
    }

    synchronized double balance(OfflinePlayer player) {
        return account(player).balance;
    }

    synchronized double balance(UUID id) {
        return account(id, null).balance;
    }

    synchronized long points(UUID id) {
        return account(id, null).points;
    }

    // ---- changes ----

    static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    private static boolean valid(double amount) {
        return Double.isFinite(amount) && amount >= 0;
    }

    synchronized boolean deposit(OfflinePlayer player, double amount) {
        account(player);
        return deposit(player.getUniqueId(), amount);
    }

    synchronized boolean deposit(UUID id, double amount) {
        Account account = account(id, null);
        if (!valid(amount) || account.balance + amount > maximumBalance) return false;
        account.balance = round(account.balance + amount);
        changed.add(account);
        return true;
    }

    synchronized boolean withdraw(OfflinePlayer player, double amount) {
        account(player);
        return withdraw(player.getUniqueId(), amount);
    }

    synchronized boolean withdraw(UUID id, double amount) {
        Account account = account(id, null);
        if (!valid(amount) || account.balance < amount) return false;
        account.balance = round(account.balance - amount);
        changed.add(account);
        return true;
    }

    synchronized void set(UUID id, double amount) {
        Account account = account(id, null);
        account.balance = round(Math.clamp(amount, 0, maximumBalance));
        changed.add(account);
    }

    /** Moves money in one step, so it can't be lost or created half way. The tax is removed from the economy. */
    synchronized Result pay(UUID from, UUID to, double amount, double tax) {
        if (!valid(amount) || !valid(tax) || amount == 0 || from.equals(to)) return Result.INVALID;
        Account sender = account(from, null);
        Account receiver = account(to, null);
        if (sender.balance < amount + tax) return Result.NOT_ENOUGH;
        if (receiver.balance + amount > maximumBalance) return Result.RECEIVER_FULL;
        sender.balance = round(sender.balance - amount - tax);
        receiver.balance = round(receiver.balance + amount);
        changed.add(sender);
        changed.add(receiver);
        return Result.OK;
    }

    /** @return false if it would go below zero or over the maximum */
    synchronized boolean addPoints(UUID id, long amount) {
        Account account = account(id, null);
        long next;
        try {
            next = Math.addExact(account.points, amount);
        } catch (ArithmeticException e) {
            return false;
        }
        if (next < 0 || next > maximumPoints) return false;
        account.points = next;
        changed.add(account);
        return true;
    }

    synchronized void setPoints(UUID id, long amount) {
        Account account = account(id, null);
        account.points = Math.clamp(amount, 0, maximumPoints);
        changed.add(account);
    }

    synchronized void reset(UUID id, boolean points) {
        if (points) setPoints(id, startingPoints);
        else set(id, startingBalance);
    }

    synchronized boolean acceptsPayments(UUID id) {
        return account(id, null).payments;
    }

    synchronized boolean togglePayments(UUID id) {
        Account account = account(id, null);
        account.payments = !account.payments;
        changed.add(account);
        return account.payments;
    }

    synchronized void log(UUID id, String text) {
        history.add(new Database.Entry(id, System.currentTimeMillis(), text));
    }

    // ---- saving and ranking ----

    /** Writes everything that changed. Anything that can't be written is tried again next time. */
    void flush() {
        List<Account> pending;
        List<Account> copies = new ArrayList<>();
        List<Database.Entry> entries;
        synchronized (this) {
            if (changed.isEmpty() && history.isEmpty()) return;
            pending = List.copyOf(changed);
            entries = List.copyOf(history);
            changed.clear();
            history.clear();
            for (Account account : pending) {
                Account copy = new Account(account.id);
                copy.name = account.name;
                copy.balance = account.balance;
                copy.points = account.points;
                copy.payments = account.payments;
                copies.add(copy);
            }
        }
        try {
            database.save(copies, entries);
        } catch (SQLException e) {
            logger.severe("Could not save balances, trying again: " + e.getMessage());
            synchronized (this) {
                changed.addAll(pending);
                history.addAll(0, entries);
            }
        }
    }

    void rank() {
        List<Top> list = new ArrayList<>();
        synchronized (this) {
            for (Account account : accounts.values()) {
                if (account.name != null) list.add(new Top(account.name, account.balance));
            }
        }
        list.sort(Comparator.comparingDouble(Top::balance).reversed());
        top = List.copyOf(list);
    }

    List<Top> top() {
        return top;
    }

    Collection<Database.Entry> history(UUID id, int limit) throws SQLException {
        return database.history(id, limit);
    }
}
