package me.legendary;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustByBlockEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;

import java.util.*;

public class BossManager implements Listener {
    private final LegendaryPlugin plugin;
    private final Abilities abilities;
    private final Map<Mob, BossBar> bosses = new HashMap<>();
    private final Map<Mob, Weapon> kinds = new HashMap<>();
    private final Map<Mob, Rig> rigs = new HashMap<>();
    private final Set<Mob> casting = new HashSet<>();

    BossManager(LegendaryPlugin plugin, Abilities abilities) {
        this.plugin = plugin;
        this.abilities = abilities;
    }

    void spawn(Weapon w, Location at) {
        double health = Math.max(20, Math.min(1024, plugin.getConfig().getDouble("boss-health", 200)));
        String name = w.title + " Guardian";
        Husk boss = at.getWorld().spawn(at, Husk.class);
        boss.leaveVehicle();
        boss.setInvisible(true);
        boss.setSilent(true);
        boss.setCanPickupItems(false);
        boss.getEquipment().clear();
        boss.getAttribute(Attribute.SPAWN_REINFORCEMENTS).setBaseValue(0);
        boss.customName(Component.text(name, w.color));
        boss.setCustomNameVisible(true);
        boss.setRemoveWhenFarAway(false);
        boss.setPersistent(false);
        boss.getAttribute(Attribute.MAX_HEALTH).setBaseValue(health);
        boss.setHealth(health);
        boss.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(0); // the sword already adds 7
        boss.getAttribute(Attribute.SCALE).setBaseValue(1.25);
        boss.setAdult();
        boss.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(7);
        kinds.put(boss, w);
        Rig rig = Rig.boss(plugin, w, at);
        rigs.put(boss, rig);
        double[] walk = {0};
        Location[] last = {boss.getLocation()};
        BossBar bar = BossBar.bossBar(Component.text(name, w.color), 1f, BossBar.Color.PURPLE, BossBar.Overlay.NOTCHED_10);
        bosses.put(boss, bar);

        abilities.every(Integer.MAX_VALUE, t -> {
            if (boss.isDead() || !boss.isValid()) return false;
            bar.progress((float) Math.max(0, Math.min(1, boss.getHealth() / health)));
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (near(boss, p, 40)) p.showBossBar(bar);
                else p.hideBossBar(bar);
            }
            if (t % 140 == 100) attack(w, boss); // one power every 7 seconds
            Location now = boss.getLocation();
            double moved = now.getWorld().equals(last[0].getWorld()) ? Math.min(0.3, now.distance(last[0])) : 0;
            last[0] = now;
            walk[0] += moved * 4;
            double swing = moved > 0.01 ? Math.sin(walk[0]) * 0.7 : 0;
            double idle = Math.sin(t * 0.08) * 0.08;
            boolean raised = casting.contains(boss);
            rig.update(now, boss.getBodyYaw(), new double[] {0, idle * 0.5,
                    raised ? 2.4 : -swing + idle, raised ? 2.4 : swing - idle, swing, -swing, 0});
            if (t % 3 == 0) Fx.helix(now.clone().add(0, 0.3 + (t % 60) / 25.0, 0), new org.bukkit.util.Vector(0, 1, 0),
                    Color.fromRGB(w.color.value()), Color.BLACK, 0.9);
            return true;
        }, () -> remove(boss));
    }

    private boolean near(Mob boss, Player p, double range) {
        return p.getWorld().equals(boss.getWorld()) && p.getLocation().distanceSquared(boss.getLocation()) < range * range;
    }

    private void attack(Weapon w, Mob boss) {
        Player target = boss.getWorld().getPlayers().stream()
                .filter(p -> abilities.isEnemy(boss, p) && near(boss, p, 24) && boss.hasLineOfSight(p))
                .min(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(boss.getLocation())))
                .orElse(null);
        if (target == null) return;
        boss.setTarget(target);
        // one-second warning so players can dodge
        Abilities.particle(boss.getEyeLocation().add(0, 0.6, 0), Particle.ANGRY_VILLAGER, 6, 0.4);
        Fx.shockwave(abilities, boss.getLocation(), 2.5, Color.fromRGB(w.color.value()), Color.WHITE, Particle.END_ROD);
        casting.add(boss);
        boolean alternate = Math.random() < 0.5;
        abilities.every(20, t -> !boss.isDead(), () -> {
            casting.remove(boss);
            if (boss.isDead() || !target.isOnline()) return;
            var aim = target.getEyeLocation().toVector().subtract(boss.getEyeLocation().toVector()).normalize();
            switch (w) {
                case LIFE_STAFF -> {
                    boss.setHealth(Math.min(boss.getAttribute(Attribute.MAX_HEALTH).getValue(), boss.getHealth() + 8));
                    Abilities.particle(boss.getLocation().add(0, 2.5, 0), Particle.HEART, 8, 0.5);
                }
                case BLAZEBRINGER -> {
                    if (alternate && near(boss, target, 6)) abilities.inferno(boss);
                    else abilities.fireball(boss, aim);
                }
                case FROSTBITE -> {
                    if (alternate) abilities.freeze(target, 40);
                    else {
                        abilities.summonCharges(boss, w, 3, Material.PACKED_ICE, 100);
                        abilities.every(61, i -> {
                            if (i % 20 == 0) abilities.fireCharge(boss,
                                    target.getEyeLocation().toVector().subtract(boss.getEyeLocation().toVector()));
                            return !boss.isDead();
                        }, null);
                    }
                }
                case WIND_WHIP -> abilities.gale(boss);
                case EARTH_BLADE -> abilities.vines(boss);
                case VOID_SCYTHE -> {
                    if (alternate) abilities.voidBurst(boss, aim);
                    else abilities.scytheThrow(boss, aim);
                }
                case TRINITY_TRIDENT -> {
                    if (alternate) abilities.beam(boss, target);
                    else abilities.bolt(boss, aim, 1.2, 30, null,
                            at -> Abilities.particle(at, Particle.SPLASH, 15, 0.2),
                            e -> abilities.hurt(boss, e, 4));
                }
                case DRAGON_DESTROYER -> abilities.breath(boss, aim);
            }
        });
    }

    private void remove(Mob boss) {
        BossBar bar = bosses.remove(boss);
        if (bar != null) Bukkit.getOnlinePlayers().forEach(p -> p.hideBossBar(bar));
        abilities.clearCharges(boss.getUniqueId());
        kinds.remove(boss);
        casting.remove(boss);
        Rig rig = rigs.remove(boss);
        if (rig != null) rig.remove();
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Mob boss) || !bosses.containsKey(boss)) return;
        event.setDroppedExp(500);
        Weapon w = kinds.get(boss);
        event.getDrops().clear();
        if (w != null && plugin.getConfig().getBoolean("boss-drops-weapon")) event.getDrops().add(w.item(plugin));
        remove(boss);
    }

    /** Stops bosses burning in daylight. */
    @EventHandler
    public void onCombust(EntityCombustEvent event) {
        if (event.getEntity() instanceof Mob m && bosses.containsKey(m)
                && !(event instanceof EntityCombustByBlockEvent) && !(event instanceof EntityCombustByEntityEvent))
            event.setCancelled(true);
    }

    /** Keeps the invisible husk from turning into a zombie in water. */
    @EventHandler
    public void onTransform(EntityTransformEvent event) {
        if (event.getEntity() instanceof Mob m && bosses.containsKey(m)) event.setCancelled(true);
    }

    /** The model can't flash red, so show hits with particles. */
    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageEvent event) {
        if (event.getEntity() instanceof Mob m && bosses.containsKey(m))
            Abilities.particle(m.getLocation().add(0, 1.4, 0), Particle.DAMAGE_INDICATOR, 4, 0.3);
    }

    void shutdown() {
        for (Mob boss : new ArrayList<>(bosses.keySet())) {
            remove(boss);
            boss.remove();
        }
    }
}
