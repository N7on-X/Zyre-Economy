package io.github.n7onx.astereconomy.util;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** A read-only chest menu. Recognised by its holder, so titles can be anything and items can't be taken. */
public class Menu implements InventoryHolder {
    private final Inventory inventory;
    private final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();

    public Menu(int rows, Component title) {
        inventory = Bukkit.createInventory(this, Math.clamp(rows, 1, 6) * 9, title);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public void set(int slot, ItemStack item) {
        set(slot, item, null);
    }

    public void set(int slot, ItemStack item, Consumer<InventoryClickEvent> action) {
        if (slot < 0 || slot >= inventory.getSize()) return;
        inventory.setItem(slot, item);
        if (action == null) actions.remove(slot);
        else actions.put(slot, action);
    }

    /** Clears the menu and fills it with a blank pane. */
    public void reset(Material pane) {
        actions.clear();
        ItemStack blank = icon(pane, " ", List.of());
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, blank);
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    protected void closed(Player player) {}

    public static ItemStack icon(Material material, String name, List<String> lore, Object... pairs) {
        return decorate(ItemStack.of(material), name, lore, pairs);
    }

    public static ItemStack decorate(ItemStack item, String name, List<String> lore, Object... pairs) {
        item.editMeta(meta -> {
            meta.displayName(Text.item(name, pairs));
            meta.lore(Text.items(lore, pairs));
            meta.addItemFlags(ItemFlag.values());
        });
        return item;
    }

    /** Call when the plugin disables. Without the listener, items in an open menu could be taken out. */
    public static void closeAll(Class<?> pluginClass) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Menu menu
                    && menu.getClass().getClassLoader() == pluginClass.getClassLoader()) {
                player.closeInventory();
            }
        }
    }

    public static final class Events implements Listener {
        @EventHandler(priority = EventPriority.HIGHEST)
        public void onClick(InventoryClickEvent event) {
            if (!(event.getView().getTopInventory().getHolder(false) instanceof Menu menu)) return;
            event.setCancelled(true);
            if (event.getClickedInventory() != event.getView().getTopInventory()) return;
            Consumer<InventoryClickEvent> action = menu.actions.get(event.getSlot());
            if (action != null) action.accept(event);
        }

        @EventHandler(priority = EventPriority.HIGHEST)
        public void onDrag(InventoryDragEvent event) {
            if (event.getView().getTopInventory().getHolder(false) instanceof Menu) event.setCancelled(true);
        }

        @EventHandler
        public void onClose(InventoryCloseEvent event) {
            if (event.getInventory().getHolder(false) instanceof Menu menu && event.getPlayer() instanceof Player player) {
                menu.closed(player);
            }
        }
    }
}
