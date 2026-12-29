package me.legendary;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

/** The /config screens: pick a weapon, then click a number to change it. */
public class ConfigMenu implements Listener {
    private final LegendaryPlugin plugin;
    private final Stats stats;

    private static final class Holder implements InventoryHolder {
        final Weapon weapon; // null on the first screen
        Inventory inventory;
        Holder(Weapon weapon) { this.weapon = weapon; }
        @Override public Inventory getInventory() { return inventory; }
    }

    ConfigMenu(LegendaryPlugin plugin, Stats stats) {
        this.plugin = plugin;
        this.stats = stats;
    }

    void open(Player p, Weapon weapon) {
        Holder holder = new Holder(weapon);
        holder.inventory = Bukkit.createInventory(holder, 9,
                Component.text(weapon == null ? "Configure weapons" : weapon.title));
        if (weapon == null) {
            for (Weapon w : Weapon.values()) holder.inventory.addItem(w.item(plugin));
        } else {
            fill(holder);
        }
        p.openInventory(holder.inventory);
    }

    private void fill(Holder holder) {
        List<Stats.Stat> list = Stats.of(holder.weapon);
        for (int i = 0; i < list.size(); i++) {
            Stats.Stat s = list.get(i);
            Material icon = s.isCooldown() ? Material.CLOCK
                    : s.key().startsWith("heal") ? Material.GLISTERING_MELON_SLICE : Material.REDSTONE;
            String unit = s.isCooldown() ? " seconds" : " hearts";
            holder.inventory.setItem(i, button(icon, s.label() + ": " + stats.get(holder.weapon, s.key()) + unit,
                    "Left click: +" + (s.isCooldown() ? "5" : "0.5"),
                    "Right click: -" + (s.isCooldown() ? "5" : "0.5"),
                    "Hold Shift for steps 4x bigger"));
        }
        holder.inventory.setItem(8, button(Material.ARROW, "Back"));
    }

    private static ItemStack button(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(name, NamedTextColor.YELLOW).decoration(TextDecoration.ITALIC, false));
        meta.lore(java.util.Arrays.stream(lore)
                .map(l -> (Component) Component.text(l, NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)).toList());
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player p) || !p.hasPermission("legendary.admin")) return;
        if (event.getClickedInventory() != event.getInventory()) return;
        boolean left = event.getClick().isLeftClick(), right = event.getClick().isRightClick();
        if (!left && !right) return;
        int slot = event.getSlot();
        if (holder.weapon == null) {
            Weapon w = Weapon.of(plugin, event.getCurrentItem());
            if (w != null) Bukkit.getScheduler().runTask(plugin, () -> open(p, w));
        } else if (slot == 8) {
            Bukkit.getScheduler().runTask(plugin, () -> open(p, null));
        } else if (slot >= 0 && slot < Stats.of(holder.weapon).size()) {
            Stats.Stat s = Stats.of(holder.weapon).get(slot);
            double step = (s.isCooldown() ? 5 : 0.5) * (event.getClick().isShiftClick() ? 4 : 1);
            stats.set(holder.weapon, s, stats.get(holder.weapon, s.key()) + (left ? step : -step));
            fill(holder);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Holder) event.setCancelled(true);
    }
}
