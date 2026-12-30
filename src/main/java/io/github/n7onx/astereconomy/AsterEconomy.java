package io.github.n7onx.astereconomy;

import io.github.n7onx.astereconomy.util.Migration;
import io.github.n7onx.astereconomy.util.Text;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.sql.SQLException;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public final class AsterEconomy extends JavaPlugin implements Listener {
    private Database database;
    private Accounts accounts;

    @Override
    public void onEnable() {
        if (!Migration.from(this, "ZyreEconomy")) {
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        saveDefaultConfig();
        try {
            database = new Database(getDataFolder().toPath().resolve("economy.db"));
            accounts = new Accounts(database, getLogger());
            accounts.configure(getConfig());
            accounts.importYaml(new File(getDataFolder(), "data.yml"));
            int days = getConfig().getInt("keep-history-days");
            if (days > 0) database.deleteHistoryBefore(System.currentTimeMillis() - TimeUnit.DAYS.toMillis(days));
        } catch (SQLException | IOException e) {
            getLogger().log(Level.SEVERE, "Could not load balances. Not starting, so nothing gets overwritten.", e);
            accounts = null;
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        accounts.rank();

        Bukkit.getServicesManager().register(Economy.class, new VaultEconomy(this), this, ServicePriority.Highest);
        EconomyCommand executor = new EconomyCommand(this);
        for (String name : List.of("money", "pay", "paytoggle", "baltop", "eco", "points", "pointadmin")) {
            PluginCommand command = Objects.requireNonNull(getCommand(name));
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        for (Player player : Bukkit.getOnlinePlayers()) accounts.join(player);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, accounts::flush, 20L, 20L);
        Bukkit.getScheduler().runTaskTimerAsynchronously(this, accounts::rank, 600L, 600L);
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) new Placeholders(this).register();
    }

    @Override
    public void onDisable() {
        Bukkit.getServicesManager().unregisterAll(this);
        if (accounts != null) accounts.flush();
        if (database == null) return;
        try {
            database.close();
        } catch (SQLException e) {
            getLogger().warning("Could not close the database: " + e.getMessage());
        }
    }

    void reload() {
        reloadConfig();
        accounts.configure(getConfig());
    }

    // Before other plugins, which may give a joining player money.
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        accounts.join(event.getPlayer());
    }

    Accounts accounts() {
        return accounts;
    }

    String format(double amount) {
        return getConfig().getString("economy.symbol") + Money.full(amount);
    }

    String formatPoints(long points) {
        return getConfig().getString("points.symbol") + String.format(java.util.Locale.US, "%,d", points);
    }

    void send(CommandSender to, String key, Object... pairs) {
        to.sendMessage(Text.of(getConfig().getString("messages.prefix")).append(Text.of(getConfig().getString("messages." + key), pairs)));
    }

    void sendRaw(CommandSender to, String key, Object... pairs) {
        to.sendMessage(Text.of(getConfig().getString("messages." + key), pairs));
    }
}
