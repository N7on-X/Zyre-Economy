package io.github.n7onx.astereconomy;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

import java.util.List;

/** balance, balance_short, balance_raw, points, rank, top_name_N, top_balance_N */
final class Placeholders extends PlaceholderExpansion {
    private final AsterEconomy plugin;

    Placeholders(AsterEconomy plugin) {
        this.plugin = plugin;
    }

    @Override public String getIdentifier() { return "astereconomy"; }
    @Override public String getAuthor() { return "N7on"; }
    @Override public String getVersion() { return plugin.getPluginMeta().getVersion(); }
    @Override public boolean persist() { return true; }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        List<Accounts.Top> top = plugin.accounts().top();
        if (params.matches("top_(name|balance)_\\d{1,4}")) {
            int rank = Integer.parseInt(params.substring(params.lastIndexOf('_') + 1)) - 1;
            if (rank < 0 || rank >= top.size()) return "-";
            return params.startsWith("top_name") ? top.get(rank).name() : plugin.format(top.get(rank).balance());
        }
        if (player == null) return null;
        double balance = plugin.accounts().balance(player);
        return switch (params) {
            case "balance" -> plugin.format(balance);
            case "balance_short" -> plugin.getConfig().getString("economy.symbol") + Money.compact(balance);
            case "balance_raw" -> String.valueOf(balance);
            case "points" -> String.valueOf(plugin.accounts().points(player.getUniqueId()));
            case "rank" -> {
                for (int i = 0; i < top.size(); i++) if (top.get(i).name().equals(player.getName())) yield String.valueOf(i + 1);
                yield "-";
            }
            default -> null;
        };
    }
}
