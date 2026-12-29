package me.legendary;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.List;

/** Every number you can change with /config. Damage and healing are in hearts, cooldowns in seconds. */
final class Stats {
    record Stat(String key, String label, double def, double boss) {
        boolean isCooldown() { return key.startsWith("cooldown"); }
    }

    private final LegendaryPlugin plugin;

    Stats(LegendaryPlugin plugin) { this.plugin = plugin; }

    static List<Stat> of(Weapon w) {
        return switch (w) {
            case LIFE_STAFF -> List.of(
                    new Stat("heal-shift", "Healing per second", 1, 0.5),
                    new Stat("cooldown-shift", "Healing Aura cooldown", 25, 0),
                    new Stat("melee-bonus", "Extra melee damage", 1, 0));
            case BLAZEBRINGER -> List.of(
                    new Stat("damage-shift", "Inferno true damage", 4, 3),
                    new Stat("cooldown-shift", "Inferno cooldown", 50, 0),
                    new Stat("damage-f", "Fireball damage", 5, 4),
                    new Stat("cooldown-f", "Fireball cooldown", 75, 0),
                    new Stat("melee-bonus", "Extra melee damage", 1, 0));
            case FROSTBITE -> List.of(
                    new Stat("damage-shift", "Deep Freeze damage", 2, 0),
                    new Stat("cooldown-shift", "Deep Freeze cooldown", 50, 0),
                    new Stat("damage-f", "Ice Spike damage", 2.5, 1.5),
                    new Stat("cooldown-f", "Ice Spikes cooldown", 75, 0),
                    new Stat("melee-bonus", "Extra melee damage", 1, 0));
            case WIND_WHIP -> List.of(
                    new Stat("damage-shift", "Gale Blast damage", 3, 0),
                    new Stat("cooldown-shift", "Gale Blast cooldown", 50, 0),
                    new Stat("damage-f", "Wind Dash damage", 3, 0),
                    new Stat("cooldown-f", "Wind Dash cooldown", 25, 0),
                    new Stat("melee-bonus", "Extra melee damage", 1, 0));
            case EARTH_BLADE -> List.of(
                    new Stat("damage-shift", "Entangle damage", 2, 0),
                    new Stat("cooldown-shift", "Entangle cooldown", 65, 0),
                    new Stat("damage-f", "Vine Pull damage", 3, 0),
                    new Stat("cooldown-f", "Vine Pull cooldown", 50, 0),
                    new Stat("melee-bonus", "Extra melee damage", 1, 0));
            case VOID_SCYTHE -> List.of(
                    new Stat("damage-shift", "Void Burst damage", 4, 3),
                    new Stat("cooldown-shift", "Void Burst cooldown", 75, 0),
                    new Stat("damage-f", "Scythe Throw damage", 3.5, 2.5),
                    new Stat("cooldown-f", "Scythe Throw cooldown", 25, 0),
                    new Stat("melee-bonus", "Extra melee damage", 1, 0));
            case TRINITY_TRIDENT -> List.of(
                    new Stat("damage-shift", "Water Shot damage", 3, 2),
                    new Stat("cooldown-shift", "Water Shots cooldown", 50, 0),
                    new Stat("damage-f", "Guardian Beam damage per hit", 0.75, 0.5),
                    new Stat("cooldown-f", "Guardian Beam cooldown", 75, 0),
                    new Stat("melee-bonus", "Extra melee damage", 1, 0));
            case DRAGON_DESTROYER -> List.of(
                    new Stat("damage-shift", "Dragon Breath damage", 4, 3),
                    new Stat("cooldown-shift", "Dragon Breath cooldown", 75, 0),
                    new Stat("cooldown-f", "Dragon Ride cooldown", 100, 0),
                    new Stat("melee-bonus", "Extra melee damage", 1, 0));
        };
    }

    static Stat find(Weapon w, String key) {
        return of(w).stream().filter(s -> s.key().equalsIgnoreCase(key)).findFirst().orElse(null);
    }

    private static String path(Weapon w, Stat s) { return "stats." + w.id() + "." + s.key(); }

    double get(Weapon w, String key) {
        Stat s = find(w, key);
        return s == null ? 0 : plugin.getConfig().getDouble(path(w, s), s.def());
    }

    void set(Weapon w, Stat s, double value) {
        double max = s.isCooldown() ? 600 : 50;
        plugin.getConfig().set(path(w, s), Math.max(0, Math.min(max, value)));
        plugin.saveConfig();
    }

    void reset() {
        plugin.getConfig().set("stats", null);
        plugin.saveConfig();
    }

    /** Damage in half-hearts. Bosses keep their own, gentler numbers. */
    double damage(LivingEntity caster, Weapon w, String key) {
        Stat s = find(w, key);
        if (s == null) return 0;
        return 2 * (caster instanceof Player ? get(w, key) : s.boss());
    }
}
