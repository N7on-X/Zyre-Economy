package fun.zyremc.economy;

import net.milkbowl.vault.economy.AbstractEconomy;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class ZyreEconomyPlugin extends JavaPlugin implements Listener, CommandExecutor {

    private File dataFile;
    private YamlConfiguration data;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadData();

        VaultProvider provider = new VaultProvider();
        Bukkit.getServicesManager().register(Economy.class, provider, this, ServicePriority.Highest);

        Bukkit.getPluginManager().registerEvents(this, this);
        for (String command : List.of("money", "pay", "baltop", "eco", "points", "pointadmin")) {
            Objects.requireNonNull(getCommand(command), "Missing command in plugin.yml: " + command)
                    .setExecutor(this);
        }

        for (Player player : Bukkit.getOnlinePlayers()) {
            ensureAccount(player);
        }

        getLogger().info("ZyreEconomy v" + getDescription().getVersion() + " enabled successfully.");
    }

    @Override
    public void onDisable() {
        saveData();
        Bukkit.getServicesManager().unregisterAll(this);
    }

    private void loadData() {
        if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
            throw new IllegalStateException("Could not create ZyreEconomy data folder.");
        }
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
    }

    private synchronized void saveData() {
        if (data == null || dataFile == null) return;
        try {
            data.save(dataFile);
        } catch (IOException exception) {
            getLogger().severe("Could not save data.yml: " + exception.getMessage());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        ensureAccount(event.getPlayer());
    }

    private synchronized void ensureAccount(OfflinePlayer player) {
        String root = "accounts." + player.getUniqueId();
        boolean changed = false;

        if (!data.contains(root + ".balance")) {
            data.set(root + ".balance", getConfig().getDouble("economy.starting-balance", 500.0));
            changed = true;
        }
        if (!data.contains(root + ".points")) {
            data.set(root + ".points", getConfig().getLong("points.starting-balance", 0L));
            changed = true;
        }

        String name = player.getName();
        if (name != null && !name.equals(data.getString(root + ".name"))) {
            data.set(root + ".name", name);
            changed = true;
        }

        if (changed) saveData();
    }

    private synchronized double getMoney(OfflinePlayer player) {
        ensureAccount(player);
        return data.getDouble("accounts." + player.getUniqueId() + ".balance", 0.0);
    }

    private synchronized long getPoints(OfflinePlayer player) {
        ensureAccount(player);
        return data.getLong("accounts." + player.getUniqueId() + ".points", 0L);
    }

    private synchronized boolean setMoney(OfflinePlayer player, double amount) {
        if (!Double.isFinite(amount)) return false;
        ensureAccount(player);
        double maximum = getConfig().getDouble("economy.maximum-balance", 1_000_000_000.0);
        double safe = Math.max(0.0, Math.min(amount, maximum));
        data.set("accounts." + player.getUniqueId() + ".balance", safe);
        saveData();
        return true;
    }

    private synchronized boolean setPoints(OfflinePlayer player, long amount) {
        ensureAccount(player);
        long maximum = getConfig().getLong("points.maximum-balance", 1_000_000_000L);
        long safe = Math.max(0L, Math.min(amount, maximum));
        data.set("accounts." + player.getUniqueId() + ".points", safe);
        saveData();
        return true;
    }

    private boolean deposit(OfflinePlayer player, double amount) {
        return validAmount(amount) && setMoney(player, getMoney(player) + amount);
    }

    private boolean withdraw(OfflinePlayer player, double amount) {
        if (!validAmount(amount) || getMoney(player) < amount) return false;
        return setMoney(player, getMoney(player) - amount);
    }

    private boolean validAmount(double amount) {
        return Double.isFinite(amount) && amount > 0.0;
    }

    private String moneyFormat(double amount) {
        return String.format(Locale.US, "%,.2f", amount);
    }

    private String prefix() {
        return ChatColor.AQUA + "" + ChatColor.BOLD + "ZYRE " + ChatColor.DARK_GRAY + "» " + ChatColor.RESET;
    }

    private String displayName(OfflinePlayer player) {
        return player.getName() == null ? player.getUniqueId().toString() : player.getName();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);

        switch (name) {
            case "money" -> handleMoney(sender, args);
            case "pay" -> handlePay(sender, args);
            case "baltop" -> handleBalanceTop(sender);
            case "eco" -> handleEco(sender, args);
            case "points" -> handlePoints(sender, args);
            case "pointadmin" -> handlePointAdmin(sender, args);
            default -> { return false; }
        }
        return true;
    }

    private void handleMoney(CommandSender sender, String[] args) {
        OfflinePlayer target;
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Use /money <player>");
                return;
            }
            target = player;
        } else {
            if (!sender.hasPermission("zyreeconomy.money.others")) {
                sender.sendMessage(prefix() + ChatColor.RED + "You do not have permission.");
                return;
            }
            target = Bukkit.getOfflinePlayer(args[0]);
        }

        sender.sendMessage(prefix() + ChatColor.WHITE + "Balance of " + ChatColor.AQUA + displayName(target)
                + ChatColor.WHITE + ": " + ChatColor.GREEN
                + getConfig().getString("economy.symbol", "$") + moneyFormat(getMoney(target)));
    }

    private void handlePay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can use /pay.");
            return;
        }
        if (!sender.hasPermission("zyreeconomy.pay")) {
            sender.sendMessage(prefix() + ChatColor.RED + "You do not have permission.");
            return;
        }
        if (args.length != 2) {
            player.sendMessage(prefix() + ChatColor.RED + "Usage: /pay <player> <amount>");
            return;
        }

        OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
        if (target.getUniqueId().equals(player.getUniqueId())) {
            player.sendMessage(prefix() + ChatColor.RED + "You cannot pay yourself.");
            return;
        }
        if (!target.hasPlayedBefore() && !target.isOnline()) {
            player.sendMessage(prefix() + ChatColor.RED + "Player not found.");
            return;
        }

        double amount;
        try {
            amount = Double.parseDouble(args[1]);
        } catch (NumberFormatException exception) {
            player.sendMessage(prefix() + ChatColor.RED + "Invalid amount.");
            return;
        }

        double minimum = getConfig().getDouble("economy.minimum-payment", 1.0);
        double tax = amount * Math.max(0.0, getConfig().getDouble("economy.payment-tax-percent", 0.0)) / 100.0;
        double total = amount + tax;

        if (!validAmount(amount) || amount < minimum || !withdraw(player, total)) {
            player.sendMessage(prefix() + ChatColor.RED + "Invalid amount or insufficient funds.");
            return;
        }

        if (!deposit(target, amount)) {
            deposit(player, total);
            player.sendMessage(prefix() + ChatColor.RED + "Payment failed and was refunded.");
            return;
        }

        player.sendMessage(prefix() + ChatColor.GREEN + "Paid " + displayName(target) + " "
                + getConfig().getString("economy.symbol", "$") + moneyFormat(amount)
                + ChatColor.GRAY + " (tax: " + moneyFormat(tax) + ")");

        if (target.isOnline() && target.getPlayer() != null) {
            target.getPlayer().sendMessage(prefix() + ChatColor.GREEN + "Received "
                    + getConfig().getString("economy.symbol", "$") + moneyFormat(amount)
                    + " from " + player.getName() + ".");
        }
    }

    private void handleBalanceTop(CommandSender sender) {
        if (!sender.hasPermission("zyreeconomy.baltop")) {
            sender.sendMessage(prefix() + ChatColor.RED + "You do not have permission.");
            return;
        }

        List<BalanceEntry> entries = new ArrayList<>();
        if (data.isConfigurationSection("accounts")) {
            for (String uuid : Objects.requireNonNull(data.getConfigurationSection("accounts")).getKeys(false)) {
                String name = data.getString("accounts." + uuid + ".name", uuid);
                double balance = data.getDouble("accounts." + uuid + ".balance", 0.0);
                entries.add(new BalanceEntry(name, balance));
            }
        }
        entries.sort(Comparator.comparingDouble(BalanceEntry::balance).reversed());

        sender.sendMessage(ChatColor.AQUA + "" + ChatColor.BOLD + "ZyreMC Richest Players");
        int limit = Math.min(getConfig().getInt("leaderboard-size", 10), entries.size());
        for (int index = 0; index < limit; index++) {
            BalanceEntry entry = entries.get(index);
            sender.sendMessage(ChatColor.GRAY + "#" + (index + 1) + " " + ChatColor.WHITE + entry.name()
                    + ChatColor.DARK_GRAY + " - " + ChatColor.GREEN
                    + getConfig().getString("economy.symbol", "$") + moneyFormat(entry.balance()));
        }
    }

    private void handleEco(CommandSender sender, String[] args) {
        if (!sender.hasPermission("zyreeconomy.admin")) {
            sender.sendMessage(prefix() + ChatColor.RED + "You do not have permission.");
            return;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            reloadConfig();
            sender.sendMessage(prefix() + ChatColor.GREEN + "Configuration reloaded.");
            return;
        }

        if (args.length < 2) {
            sender.sendMessage(prefix() + ChatColor.RED + "Usage: /eco <give|take|set|reset|reload> <player> [amount]");
            return;
        }

        String action = args[0].toLowerCase(Locale.ROOT);
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        double amount = 0.0;

        if (!action.equals("reset")) {
            if (args.length < 3) {
                sender.sendMessage(prefix() + ChatColor.RED + "Enter an amount.");
                return;
            }
            try {
                amount = Double.parseDouble(args[2]);
            } catch (NumberFormatException exception) {
                sender.sendMessage(prefix() + ChatColor.RED + "Invalid amount.");
                return;
            }
            if (!Double.isFinite(amount) || amount < 0.0) {
                sender.sendMessage(prefix() + ChatColor.RED + "Invalid amount.");
                return;
            }
        }

        boolean success = switch (action) {
            case "give" -> deposit(target, amount);
            case "take" -> withdraw(target, amount);
            case "set" -> setMoney(target, amount);
            case "reset" -> setMoney(target, getConfig().getDouble("economy.starting-balance", 500.0));
            default -> false;
        };

        sender.sendMessage(prefix() + (success ? ChatColor.GREEN + "Updated " + displayName(target)
                + " to " + moneyFormat(getMoney(target)) + "." : ChatColor.RED + "Action failed."));
    }

    private void handlePoints(CommandSender sender, String[] args) {
        OfflinePlayer target;
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage("Use /points <player>");
                return;
            }
            target = player;
        } else {
            if (!sender.hasPermission("zyreeconomy.points.others")) {
                sender.sendMessage(prefix() + ChatColor.RED + "You do not have permission.");
                return;
            }
            target = Bukkit.getOfflinePlayer(args[0]);
        }

        sender.sendMessage(prefix() + ChatColor.WHITE + "Points of " + ChatColor.AQUA + displayName(target)
                + ChatColor.WHITE + ": " + ChatColor.LIGHT_PURPLE
                + getConfig().getString("points.symbol", "✦") + String.format("%,d", getPoints(target)));
    }

    private void handlePointAdmin(CommandSender sender, String[] args) {
        if (!sender.hasPermission("zyreeconomy.points.admin")) {
            sender.sendMessage(prefix() + ChatColor.RED + "You do not have permission.");
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(prefix() + ChatColor.RED + "Usage: /pointadmin <give|take|set|reset> <player> [amount]");
            return;
        }

        String action = args[0].toLowerCase(Locale.ROOT);
        OfflinePlayer target = Bukkit.getOfflinePlayer(args[1]);
        long amount = 0L;

        if (!action.equals("reset")) {
            if (args.length < 3) {
                sender.sendMessage(prefix() + ChatColor.RED + "Enter an amount.");
                return;
            }
            try {
                amount = Long.parseLong(args[2]);
            } catch (NumberFormatException exception) {
                sender.sendMessage(prefix() + ChatColor.RED + "Invalid amount.");
                return;
            }
            if (amount < 0L) {
                sender.sendMessage(prefix() + ChatColor.RED + "Invalid amount.");
                return;
            }
        }

        long current = getPoints(target);
        boolean success = switch (action) {
            case "give" -> amount > 0 && setPoints(target, current + amount);
            case "take" -> amount > 0 && current >= amount && setPoints(target, current - amount);
            case "set" -> setPoints(target, amount);
            case "reset" -> setPoints(target, getConfig().getLong("points.starting-balance", 0L));
            default -> false;
        };

        sender.sendMessage(prefix() + (success ? ChatColor.GREEN + "Updated " + displayName(target)
                + " to " + getPoints(target) + " points." : ChatColor.RED + "Action failed."));
    }

    private record BalanceEntry(String name, double balance) {}

    private final class VaultProvider extends AbstractEconomy {

        @Override public boolean isEnabled() { return ZyreEconomyPlugin.this.isEnabled(); }
        @Override public String getName() { return "ZyreEconomy"; }
        @Override public boolean hasBankSupport() { return false; }
        @Override public int fractionalDigits() { return 2; }
        @Override public String format(double amount) { return getConfig().getString("economy.symbol", "$") + moneyFormat(amount); }
        @Override public String currencyNamePlural() { return getConfig().getString("economy.plural", "Coins"); }
        @Override public String currencyNameSingular() { return getConfig().getString("economy.singular", "Coin"); }

        @Override public boolean hasAccount(OfflinePlayer player) { ensureAccount(player); return true; }
        @Override public boolean hasAccount(OfflinePlayer player, String worldName) { return hasAccount(player); }
        @Override public double getBalance(OfflinePlayer player) { return getMoney(player); }
        @Override public double getBalance(OfflinePlayer player, String worldName) { return getMoney(player); }
        @Override public boolean has(OfflinePlayer player, double amount) { return getMoney(player) >= amount; }
        @Override public boolean has(OfflinePlayer player, String worldName, double amount) { return has(player, amount); }

        @Override public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
            boolean success = withdraw(player, amount);
            return response(success, success ? amount : 0.0, getMoney(player), success ? "" : "Insufficient funds or invalid amount.");
        }
        @Override public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) { return withdrawPlayer(player, amount); }
        @Override public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
            boolean success = deposit(player, amount);
            return response(success, success ? amount : 0.0, getMoney(player), success ? "" : "Invalid amount.");
        }
        @Override public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) { return depositPlayer(player, amount); }
        @Override public boolean createPlayerAccount(OfflinePlayer player) { ensureAccount(player); return true; }
        @Override public boolean createPlayerAccount(OfflinePlayer player, String worldName) { return createPlayerAccount(player); }

        @SuppressWarnings("deprecation") @Override public boolean hasAccount(String playerName) { return hasAccount(Bukkit.getOfflinePlayer(playerName)); }
        @SuppressWarnings("deprecation") @Override public boolean hasAccount(String playerName, String worldName) { return hasAccount(Bukkit.getOfflinePlayer(playerName), worldName); }
        @SuppressWarnings("deprecation") @Override public double getBalance(String playerName) { return getBalance(Bukkit.getOfflinePlayer(playerName)); }
        @SuppressWarnings("deprecation") @Override public double getBalance(String playerName, String worldName) { return getBalance(Bukkit.getOfflinePlayer(playerName), worldName); }
        @SuppressWarnings("deprecation") @Override public boolean has(String playerName, double amount) { return has(Bukkit.getOfflinePlayer(playerName), amount); }
        @SuppressWarnings("deprecation") @Override public boolean has(String playerName, String worldName, double amount) { return has(Bukkit.getOfflinePlayer(playerName), worldName, amount); }
        @SuppressWarnings("deprecation") @Override public EconomyResponse withdrawPlayer(String playerName, double amount) { return withdrawPlayer(Bukkit.getOfflinePlayer(playerName), amount); }
        @SuppressWarnings("deprecation") @Override public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) { return withdrawPlayer(Bukkit.getOfflinePlayer(playerName), worldName, amount); }
        @SuppressWarnings("deprecation") @Override public EconomyResponse depositPlayer(String playerName, double amount) { return depositPlayer(Bukkit.getOfflinePlayer(playerName), amount); }
        @SuppressWarnings("deprecation") @Override public EconomyResponse depositPlayer(String playerName, String worldName, double amount) { return depositPlayer(Bukkit.getOfflinePlayer(playerName), worldName, amount); }
        @SuppressWarnings("deprecation") @Override public boolean createPlayerAccount(String playerName) { return createPlayerAccount(Bukkit.getOfflinePlayer(playerName)); }
        @SuppressWarnings("deprecation") @Override public boolean createPlayerAccount(String playerName, String worldName) { return createPlayerAccount(Bukkit.getOfflinePlayer(playerName), worldName); }

        @Override public EconomyResponse createBank(String name, String player) { return unsupported(); }
        @Override public EconomyResponse createBank(String name, OfflinePlayer player) { return unsupported(); }
        @Override public EconomyResponse deleteBank(String name) { return unsupported(); }
        @Override public EconomyResponse bankBalance(String name) { return unsupported(); }
        @Override public EconomyResponse bankHas(String name, double amount) { return unsupported(); }
        @Override public EconomyResponse bankWithdraw(String name, double amount) { return unsupported(); }
        @Override public EconomyResponse bankDeposit(String name, double amount) { return unsupported(); }
        @Override public EconomyResponse isBankOwner(String name, String playerName) { return unsupported(); }
        @Override public EconomyResponse isBankOwner(String name, OfflinePlayer player) { return unsupported(); }
        @Override public EconomyResponse isBankMember(String name, String playerName) { return unsupported(); }
        @Override public EconomyResponse isBankMember(String name, OfflinePlayer player) { return unsupported(); }
        @Override public List<String> getBanks() { return Collections.emptyList(); }

        private EconomyResponse response(boolean success, double amount, double balance, String message) {
            return new EconomyResponse(amount, balance,
                    success ? EconomyResponse.ResponseType.SUCCESS : EconomyResponse.ResponseType.FAILURE,
                    message);
        }

        private EconomyResponse unsupported() {
            return new EconomyResponse(0.0, 0.0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "Bank support is disabled.");
        }
    }
}
