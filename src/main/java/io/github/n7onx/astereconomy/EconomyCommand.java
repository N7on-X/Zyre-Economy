package io.github.n7onx.astereconomy;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class EconomyCommand implements TabExecutor {
    private record Payment(UUID to, double amount, long expires) {}

    private final AsterEconomy plugin;
    private final Map<UUID, Payment> unconfirmed = new HashMap<>();

    EconomyCommand(AsterEconomy plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        switch (command.getName()) {
            case "money" -> show(sender, args, false);
            case "points" -> show(sender, args, true);
            case "pay" -> pay(sender, args);
            case "paytoggle" -> {
                if (sender instanceof Player player) {
                    plugin.send(player, plugin.accounts().togglePayments(player.getUniqueId()) ? "payments-on" : "payments-off");
                } else plugin.send(sender, "player-only");
            }
            case "baltop" -> top(sender, args);
            case "eco" -> admin(sender, args, false);
            case "pointadmin" -> admin(sender, args, true);
            default -> {
                return false;
            }
        }
        return true;
    }

    private UUID find(CommandSender sender, String name) {
        UUID id = plugin.accounts().find(name);
        if (id == null) plugin.send(sender, "unknown-player", "player", name);
        return id;
    }

    private void show(CommandSender sender, String[] args, boolean points) {
        UUID id;
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                plugin.send(sender, "player-only");
                return;
            }
            id = player.getUniqueId();
        } else {
            if (!sender.hasPermission(points ? "astereconomy.points.others" : "astereconomy.money.others")) {
                plugin.send(sender, "no-permission");
                return;
            }
            id = find(sender, args[0]);
            if (id == null) return;
        }
        String amount = points ? plugin.formatPoints(plugin.accounts().points(id)) : plugin.format(plugin.accounts().balance(id));
        plugin.send(sender, points ? "points" : "balance", "player", plugin.accounts().name(id), "amount", amount);
    }

    private void pay(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.send(sender, "player-only");
            return;
        }
        if (args.length == 1 && args[0].equalsIgnoreCase("confirm")) {
            Payment payment = unconfirmed.remove(player.getUniqueId());
            if (payment == null || payment.expires() < System.currentTimeMillis()) plugin.send(player, "nothing-to-confirm");
            else transfer(player, payment.to(), payment.amount());
            return;
        }
        if (args.length != 2) {
            plugin.send(player, "usage-pay");
            return;
        }
        UUID target = find(player, args[0]);
        if (target == null) return;
        if (target.equals(player.getUniqueId())) {
            plugin.send(player, "pay-self");
            return;
        }
        double amount = Money.parse(args[1]);
        if (amount < 0) {
            plugin.send(player, "invalid-amount");
            return;
        }
        if (amount < plugin.getConfig().getDouble("economy.minimum-payment")) {
            plugin.send(player, "minimum-payment", "amount", plugin.format(plugin.getConfig().getDouble("economy.minimum-payment")));
            return;
        }
        if (!plugin.accounts().acceptsPayments(target)) {
            plugin.send(player, "payments-blocked", "player", plugin.accounts().name(target));
            return;
        }
        double confirmFrom = plugin.getConfig().getDouble("economy.confirm-payments-from");
        if (confirmFrom > 0 && amount >= confirmFrom) {
            unconfirmed.put(player.getUniqueId(), new Payment(target, amount, System.currentTimeMillis() + 30_000));
            plugin.send(player, "confirm-payment", "player", plugin.accounts().name(target), "amount", plugin.format(amount));
            return;
        }
        transfer(player, target, amount);
    }

    private void transfer(Player player, UUID target, double amount) {
        double tax = Accounts.round(amount * Math.max(0, plugin.getConfig().getDouble("economy.payment-tax-percent")) / 100);
        String name = plugin.accounts().name(target);
        switch (plugin.accounts().pay(player.getUniqueId(), target, amount, tax)) {
            case NOT_ENOUGH -> plugin.send(player, "not-enough", "amount", plugin.format(amount + tax));
            case RECEIVER_FULL -> plugin.send(player, "receiver-full", "player", name);
            case INVALID -> plugin.send(player, "invalid-amount");
            case OK -> {
                plugin.send(player, tax > 0 ? "paid-tax" : "paid", "player", name, "amount", plugin.format(amount), "tax", plugin.format(tax));
                plugin.accounts().log(player.getUniqueId(), "Paid " + name + " " + plugin.format(amount));
                plugin.accounts().log(target, "Got " + plugin.format(amount) + " from " + player.getName());
                Player online = Bukkit.getPlayer(target);
                if (online != null) {
                    plugin.send(online, "received", "player", player.getName(), "amount", plugin.format(amount));
                    online.playSound(online.getLocation(), org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1.2f);
                }
            }
        }
    }

    private void top(CommandSender sender, String[] args) {
        List<Accounts.Top> top = plugin.accounts().top();
        int size = Math.max(1, plugin.getConfig().getInt("leaderboard-size"));
        int pages = Math.max(1, (top.size() + size - 1) / size);
        int page = 1;
        if (args.length > 0 && args[0].matches("\\d{1,6}")) page = Math.clamp(Integer.parseInt(args[0]), 1, pages);
        plugin.sendRaw(sender, "top-header", "page", page, "pages", pages);
        for (int i = (page - 1) * size; i < Math.min(top.size(), page * size); i++) {
            plugin.sendRaw(sender, i < 3 ? "top-line-" + (i + 1) : "top-line", "rank", i + 1, "player", top.get(i).name(),
                    "amount", plugin.format(top.get(i).balance()));
        }
        if (sender instanceof Player player) {
            for (int i = 0; i < top.size(); i++) {
                if (top.get(i).name().equals(player.getName())) plugin.sendRaw(sender, "top-you", "rank", i + 1);
            }
        }
    }

    private void admin(CommandSender sender, String[] args, boolean points) {
        String action = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (!points && action.equals("reload")) {
            plugin.reload();
            plugin.send(sender, "reloaded");
            return;
        }
        if (args.length < 2 || !List.of("give", "take", "set", "reset", "history").contains(action)) {
            plugin.send(sender, points ? "usage-points" : "usage-eco");
            return;
        }
        UUID id = find(sender, args[1]);
        if (id == null) return;
        String name = plugin.accounts().name(id);
        if (action.equals("history")) {
            history(sender, id, name);
            return;
        }
        if (action.equals("reset")) {
            plugin.accounts().reset(id, points);
        } else {
            boolean zero = action.equals("set") && args.length > 2 && args[2].matches("0+(\\.0+)?");
            double amount = args.length < 3 ? -1 : zero ? 0 : Money.parse(args[2]);
            if (amount < 0 || (points && amount != Math.rint(amount))) {
                plugin.send(sender, "invalid-amount");
                return;
            }
            boolean done = switch (action) {
                case "give" -> points ? plugin.accounts().addPoints(id, (long) amount) : plugin.accounts().deposit(id, amount);
                case "take" -> points ? plugin.accounts().addPoints(id, -(long) amount) : plugin.accounts().withdraw(id, amount);
                default -> {
                    if (points) plugin.accounts().setPoints(id, (long) amount);
                    else plugin.accounts().set(id, amount);
                    yield true;
                }
            };
            if (!done) {
                plugin.send(sender, action.equals("take") ? "target-not-enough" : "receiver-full", "player", name);
                return;
            }
        }
        String now = points ? plugin.formatPoints(plugin.accounts().points(id)) : plugin.format(plugin.accounts().balance(id));
        plugin.accounts().log(id, sender.getName() + ": " + action + (args.length > 2 ? " " + args[2] : "")
                + (points ? " points" : "") + ", now " + now);
        plugin.send(sender, "updated", "player", name, "amount", now);
    }

    private void history(CommandSender sender, UUID id, String name) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Collection<Database.Entry> entries = plugin.accounts().history(id, 15);
                plugin.sendRaw(sender, "history-header", "player", name);
                SimpleDateFormat format = new SimpleDateFormat("dd MMM HH:mm");
                for (Database.Entry entry : entries) {
                    plugin.sendRaw(sender, "history-line", "time", format.format(new Date(entry.time())), "text", entry.text());
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Could not read history: " + e.getMessage());
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = command.getName().equals("eco") || command.getName().equals("pointadmin");
        List<String> options = List.of();
        if (admin && args.length == 1) {
            options = command.getName().equals("eco") ? List.of("give", "take", "set", "reset", "history", "reload")
                    : List.of("give", "take", "set", "reset", "history");
        } else if (args.length == (admin ? 2 : 1)) {
            return command.getName().equals("baltop") || command.getName().equals("paytoggle") ? List.of() : null;
        } else if (args.length == (admin ? 3 : 2)) {
            options = List.of("100", "1k", "10k", "1m");
        }
        return options.stream().filter(o -> o.startsWith(args[args.length - 1].toLowerCase(Locale.ROOT))).toList();
    }
}
