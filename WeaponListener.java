package me.legendary;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class WeaponListener implements Listener {
    private final LegendaryPlugin plugin;
    private final Abilities abilities;
    private final Map<String, Long> cooldowns = new HashMap<>();
    private final Map<String, Long> durations = new HashMap<>();
    private final Map<UUID, BossBar[]> bars = new HashMap<>();
    private final Map<UUID, Integer> breathUsed = new HashMap<>();

    WeaponListener(LegendaryPlugin plugin, Abilities abilities) {
        this.plugin = plugin;
        this.abilities = abilities;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::updateBars, 2L, 2L);
    }

    private static String[] abilityNames(Weapon w) {
        return switch (w) {
            case LIFE_STAFF -> new String[] {"Healing Aura"};
            case BLAZEBRINGER -> new String[] {"Inferno", "Fireball"};
            case FROSTBITE -> new String[] {"Deep Freeze", "Ice Spikes"};
            case WIND_WHIP -> new String[] {"Gale Blast", "Wind Dash"};
            case EARTH_BLADE -> new String[] {"Entangle", "Vine Pull"};
            case VOID_SCYTHE -> new String[] {"Void Burst", "Scythe Throw"};
            case TRINITY_TRIDENT -> new String[] {"Water Shots", "Guardian Beam"};
            case DRAGON_DESTROYER -> new String[] {"Dragon Breath", "Dragon Ride"};
        };
    }

    /** One boss bar per ability while a legendary is held. */
    private void updateBars() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Weapon w = Weapon.of(plugin, p.getInventory().getItemInMainHand());
            if (w == null) {
                hideBars(p);
                continue;
            }
            BossBar[] mine = bars.computeIfAbsent(p.getUniqueId(), id -> new BossBar[] {newBar(), newBar()});
            String[] names = abilityNames(w);
            for (int i = 0; i < 2; i++) {
                if (i >= names.length) {
                    p.hideBossBar(mine[i]);
                    continue;
                }
                String key = p.getUniqueId() + w.id() + (i == 0 ? ":shift" : ":f");
                long left = cooldowns.getOrDefault(key, 0L) - System.currentTimeMillis();
                String label = (i == 0 ? "[Shift+F] " : "[F] ") + names[i];
                if (left > 0) {
                    long total = Math.max(1, durations.getOrDefault(key, left));
                    mine[i].name(Component.text(label + " - " + (left + 999) / 1000 + "s", NamedTextColor.RED));
                    mine[i].color(BossBar.Color.RED);
                    mine[i].progress(Math.max(0f, Math.min(1f, 1f - (float) left / total)));
                } else {
                    String extra = w == Weapon.DRAGON_DESTROYER && i == 0
                            ? " " + (3 - breathUsed.getOrDefault(p.getUniqueId(), 0)) + "/3" : " READY";
                    mine[i].name(Component.text(label + extra, w.color));
                    mine[i].color(BossBar.Color.GREEN);
                    mine[i].progress(1f);
                }
                p.showBossBar(mine[i]);
            }
        }
    }

    private static BossBar newBar() {
        return BossBar.bossBar(Component.empty(), 1f, BossBar.Color.GREEN, BossBar.Overlay.PROGRESS);
    }

    private void hideBars(Player p) {
        BossBar[] mine = bars.remove(p.getUniqueId());
        if (mine != null) for (BossBar bar : mine) p.hideBossBar(bar);
    }

    void removeBars() {
        plugin.getServer().getOnlinePlayers().forEach(this::hideBars);
    }

    private boolean ready(Player p, String ability) {
        long left = cooldowns.getOrDefault(p.getUniqueId() + ability, 0L) - System.currentTimeMillis();
        if (left <= 0) return true;
        return false;
    }

    /** Starts the cooldown set in /config for this ability. */
    private void cooldown(Player p, String ability) {
        Weapon w = Weapon.parse(ability.substring(0, ability.indexOf(':')));
        String key = ability.endsWith(":shift") ? "cooldown-shift" : "cooldown-f";
        cooldown(p, ability, (int) Math.round(abilities.stats.get(w, key)));
    }

    private void cooldown(Player p, String ability, int seconds) {
        cooldowns.put(p.getUniqueId() + ability, System.currentTimeMillis() + seconds * 1000L);
        durations.put(p.getUniqueId() + ability, seconds * 1000L);
    }

    /** F is the "swap hands" key. */
    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        Player p = event.getPlayer();
        Weapon w = Weapon.of(plugin, p.getInventory().getItemInMainHand());
        if (w == null) return;
        event.setCancelled(true);
        if (abilities.isFrozen(p)) return;
        boolean shift = p.isSneaking();
        String key = w.id() + (shift ? ":shift" : ":f");
        if (!ready(p, key)) return;
        var aim = p.getEyeLocation().getDirection();

        switch (w) {
            case LIFE_STAFF -> {
                if (shift) { abilities.heal(p); cooldown(p, key); }
            }
            case BLAZEBRINGER -> {
                if (shift) { abilities.inferno(p); cooldown(p, key); }
                else { abilities.fireball(p, aim); cooldown(p, key); }
            }
            case FROSTBITE -> {
                if (shift) {
                    var hit = p.getWorld().rayTraceEntities(p.getEyeLocation(), aim, 20, 0.6,
                            e -> abilities.isEnemy(p, e));
                    if (hit != null && hit.getHitEntity() instanceof org.bukkit.entity.LivingEntity t) {
                        abilities.hurt(p, t, abilities.stats.damage(p, w, "damage-shift"));
                        abilities.freeze(t, 100);
                        Abilities.particle(t.getLocation().add(0, 1, 0), org.bukkit.Particle.SNOWFLAKE, 60, 0.5);
                        cooldown(p, key);
                    } else p.sendActionBar(Component.text("No target", NamedTextColor.GRAY));
                } else {
                    abilities.summonCharges(p, w, 3, org.bukkit.Material.PACKED_ICE, 300);
                    cooldown(p, key);
                }
            }
            case WIND_WHIP -> {
                if (shift) { abilities.gale(p); cooldown(p, key); }
                else { abilities.dash(p); cooldown(p, key); }
            }
            case EARTH_BLADE -> {
                if (shift) { abilities.vines(p); cooldown(p, key); }
                else if (abilities.vinePull(p)) cooldown(p, key);
            }
            case VOID_SCYTHE -> {
                if (shift) { abilities.voidBurst(p, aim); cooldown(p, key); }
                else { abilities.scytheThrow(p, aim); cooldown(p, key); }
            }
            case TRINITY_TRIDENT -> {
                if (shift) {
                    abilities.summonCharges(p, w, 2, org.bukkit.Material.HEART_OF_THE_SEA, 100);
                    cooldown(p, key);
                } else { abilities.beam(p, null); cooldown(p, key); }
            }
            case DRAGON_DESTROYER -> {
                if (shift) {
                    abilities.breath(p, aim);
                    int used = breathUsed.merge(p.getUniqueId(), 1, Integer::sum);
                    if (used >= 3) {
                        breathUsed.remove(p.getUniqueId());
                        abilities.empower(p);
                        cooldown(p, key);
                    } else {
                        p.sendActionBar(Component.text("Charges left: " + (3 - used), NamedTextColor.LIGHT_PURPLE));
                        cooldown(p, key, 1);
                    }
                } else if (abilities.ride(p)) cooldown(p, key);
            }
        }
    }

    /** Left click fires ice spikes or water shots. */
    @EventHandler
    public void onSwing(PlayerAnimationEvent event) {
        if (event.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = event.getPlayer();
        var charges = abilities.charges.get(p.getUniqueId());
        if (charges != null && Weapon.of(plugin, p.getInventory().getItemInMainHand()) == charges.weapon)
            abilities.fireCharge(p, p.getEyeLocation().getDirection());
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!abilities.isFrozen(event.getPlayer())) return;
        Location from = event.getFrom(), to = event.getTo().clone();
        if (from.getX() == to.getX() && from.getZ() == to.getZ() && to.getY() <= from.getY()) return;
        to.setX(from.getX());
        to.setZ(from.getZ());
        to.setY(Math.min(from.getY(), to.getY())); // may fall, may not jump
        event.setTo(to);
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent event) {
        if (abilities.isFrozen(event.getPlayer())
                && event.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDoubleDamage(EntityDamageByEntityEvent event) {
        if (!abilities.dealing && event.getDamager() instanceof Player p
                && event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
            Weapon w = Weapon.of(plugin, p.getInventory().getItemInMainHand());
            if (w != null) event.setDamage(event.getDamage() + 2 * abilities.stats.get(w, "melee-bonus"));
        }
        if (abilities.doubleDamage.getOrDefault(event.getDamager().getUniqueId(), 0L) > System.currentTimeMillis())
            event.setDamage(event.getDamage() * 2);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        Entity e = event.getEntity();
        if (abilities.mounts.containsValue(e)) event.setCancelled(true);
        if (event.getCause() == EntityDamageEvent.DamageCause.FALL
                && abilities.noFall.getOrDefault(e.getUniqueId(), 0L) > System.currentTimeMillis())
            event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        hideBars(event.getPlayer());
        abilities.endRide(event.getPlayer());
        abilities.clearCharges(event.getPlayer().getUniqueId());
    }

    /** The egg recipe only works in a 3x3 crafting table. */
    @EventHandler
    public void onCraft(PrepareItemCraftEvent event) {
        ItemStack result = event.getInventory().getResult();
        if (Weapon.of(plugin, result) == Weapon.DRAGON_DESTROYER && event.getInventory().getMatrix().length < 9)
            event.getInventory().setResult(null);
    }
}
