package io.github.n7onx.astereconomy;

import net.milkbowl.vault.economy.AbstractEconomy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.List;
import java.util.UUID;

@SuppressWarnings("deprecation")
final class VaultEconomy extends AbstractEconomy {
    private final AsterEconomy plugin;

    VaultEconomy(AsterEconomy plugin) {
        this.plugin = plugin;
    }

    private OfflinePlayer player(String name) {
        UUID id = plugin.accounts().find(name);
        return id == null ? Bukkit.getOfflinePlayer(name) : Bukkit.getOfflinePlayer(id);
    }

    private EconomyResponse response(OfflinePlayer player, double amount, boolean success, String error) {
        return new EconomyResponse(success ? amount : 0, plugin.accounts().balance(player), success
                ? EconomyResponse.ResponseType.SUCCESS : EconomyResponse.ResponseType.FAILURE, success ? "" : error);
    }

    @Override public boolean isEnabled() { return plugin.isEnabled(); }
    @Override public String getName() { return "AsterEconomy"; }
    @Override public int fractionalDigits() { return 2; }
    @Override public String format(double amount) { return plugin.format(amount); }
    @Override public String currencyNamePlural() { return plugin.getConfig().getString("economy.plural"); }
    @Override public String currencyNameSingular() { return plugin.getConfig().getString("economy.singular"); }

    @Override public boolean hasAccount(OfflinePlayer player) { return plugin.accounts().exists(player.getUniqueId()); }
    @Override public boolean hasAccount(OfflinePlayer player, String world) { return hasAccount(player); }
    @Override public double getBalance(OfflinePlayer player) { return plugin.accounts().balance(player); }
    @Override public double getBalance(OfflinePlayer player, String world) { return getBalance(player); }
    @Override public boolean has(OfflinePlayer player, double amount) { return getBalance(player) >= amount; }
    @Override public boolean has(OfflinePlayer player, String world, double amount) { return has(player, amount); }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        return response(player, amount, plugin.accounts().withdraw(player, amount), "Not enough money or invalid amount.");
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        return response(player, amount, plugin.accounts().deposit(player, amount), "Invalid amount or balance limit reached.");
    }

    @Override public EconomyResponse withdrawPlayer(OfflinePlayer player, String world, double amount) { return withdrawPlayer(player, amount); }
    @Override public EconomyResponse depositPlayer(OfflinePlayer player, String world, double amount) { return depositPlayer(player, amount); }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        boolean created = !hasAccount(player);
        plugin.accounts().join(player);
        return created;
    }

    @Override public boolean createPlayerAccount(OfflinePlayer player, String world) { return createPlayerAccount(player); }

    @Override public boolean hasAccount(String name) { return plugin.accounts().find(name) != null; }
    @Override public boolean hasAccount(String name, String world) { return hasAccount(name); }
    @Override public double getBalance(String name) { return getBalance(player(name)); }
    @Override public double getBalance(String name, String world) { return getBalance(name); }
    @Override public boolean has(String name, double amount) { return has(player(name), amount); }
    @Override public boolean has(String name, String world, double amount) { return has(name, amount); }
    @Override public EconomyResponse withdrawPlayer(String name, double amount) { return withdrawPlayer(player(name), amount); }
    @Override public EconomyResponse withdrawPlayer(String name, String world, double amount) { return withdrawPlayer(name, amount); }
    @Override public EconomyResponse depositPlayer(String name, double amount) { return depositPlayer(player(name), amount); }
    @Override public EconomyResponse depositPlayer(String name, String world, double amount) { return depositPlayer(name, amount); }
    @Override public boolean createPlayerAccount(String name) { return createPlayerAccount(player(name)); }
    @Override public boolean createPlayerAccount(String name, String world) { return createPlayerAccount(name); }

    private static EconomyResponse noBanks() {
        return new EconomyResponse(0, 0, EconomyResponse.ResponseType.NOT_IMPLEMENTED, "AsterEconomy has no banks.");
    }

    @Override public boolean hasBankSupport() { return false; }
    @Override public EconomyResponse createBank(String name, String player) { return noBanks(); }
    @Override public EconomyResponse deleteBank(String name) { return noBanks(); }
    @Override public EconomyResponse bankBalance(String name) { return noBanks(); }
    @Override public EconomyResponse bankHas(String name, double amount) { return noBanks(); }
    @Override public EconomyResponse bankWithdraw(String name, double amount) { return noBanks(); }
    @Override public EconomyResponse bankDeposit(String name, double amount) { return noBanks(); }
    @Override public EconomyResponse isBankOwner(String name, String player) { return noBanks(); }
    @Override public EconomyResponse isBankMember(String name, String player) { return noBanks(); }
    @Override public List<String> getBanks() { return List.of(); }
}
