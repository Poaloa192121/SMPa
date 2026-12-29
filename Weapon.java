package me.legendary;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.List;
import java.util.Locale;

public enum Weapon {
    LIFE_STAFF("Life Staff", NamedTextColor.GREEN, "Shift+F: heal trusted allies"),
    BLAZEBRINGER("Blazebringer", NamedTextColor.GOLD, "Shift+F: inferno (true damage)", "F: fireball"),
    FROSTBITE("Frostbite", NamedTextColor.AQUA, "Shift+F: freeze target", "F: ice spikes (left click to fire)"),
    WIND_WHIP("Wind Whip", NamedTextColor.WHITE, "Shift+F: gale blast", "F: wind dash"),
    EARTH_BLADE("Earth Blade", NamedTextColor.DARK_GREEN, "Shift+F: entangling vines", "F: vine pull"),
    VOID_SCYTHE("Void Scythe", NamedTextColor.DARK_PURPLE, "Shift+F: void burst", "F: scythe throw"),
    TRINITY_TRIDENT("Trinity Trident", NamedTextColor.BLUE, "Shift+F: water shots (left click to fire)", "F: guardian beam"),
    DRAGON_DESTROYER("Dragon Destroyer", NamedTextColor.LIGHT_PURPLE, "Shift+F: dragon breath (3 charges)", "F: ride a dragon");

    public final String title;
    public final NamedTextColor color;
    private final String[] help;

    Weapon(String title, NamedTextColor color, String... help) {
        this.title = title;
        this.color = color;
        this.help = help;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    private static NamespacedKey key(Plugin plugin) { return new NamespacedKey(plugin, "weapon"); }

    public ItemStack item(Plugin plugin) {
        ItemStack item = new ItemStack(Material.NETHERITE_SWORD);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(title, color).decorate(TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(java.util.Arrays.stream(help)
                .map(s -> (Component) Component.text(s, NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)).toList());
        meta.setItemModel(new NamespacedKey("legendary", id()));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(key(plugin), PersistentDataType.STRING, id());
        item.setItemMeta(meta);
        return item;
    }

    public static Weapon of(Plugin plugin, ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key(plugin), PersistentDataType.STRING);
        return id == null ? null : parse(id);
    }

    /** Accepts life_staff, lifestaff, "life staff" and so on. */
    public static Weapon parse(String text) {
        String clean = text.toLowerCase(Locale.ROOT).replace("_", "").replace(" ", "");
        for (Weapon w : values()) if (w.id().replace("_", "").equals(clean)) return w;
        return null;
    }

    public static List<String> ids() { return java.util.Arrays.stream(values()).map(Weapon::id).toList(); }
}
