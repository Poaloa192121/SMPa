package me.legendary;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.Input;
import org.bukkit.attribute.Attribute;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.IntPredicate;

/** Every power. Casters can be players or bosses. All damage is in half-hearts (2 = 1 heart). */
public class Abilities {
    private final LegendaryPlugin plugin;
    final Map<UUID, Long> frozen = new HashMap<>();
    final Map<UUID, Long> doubleDamage = new HashMap<>();
    final Map<UUID, Long> noFall = new HashMap<>();
    final Map<UUID, Charges> charges = new HashMap<>();
    final Map<UUID, Pig> mounts = new HashMap<>();
    final Set<Entity> temporary = new HashSet<>();
    private final Set<UUID> aiDisabled = new HashSet<>();

    final Stats stats;
    boolean dealing; // true while an ability is hurting someone, so melee bonus isn't added

    Abilities(LegendaryPlugin plugin) {
        this.plugin = plugin;
        this.stats = new Stats(plugin);
    }

    static final class Charges {
        final Weapon weapon;
        final Deque<ItemDisplay> orbs = new ArrayDeque<>();
        long lastShot;
        Charges(Weapon weapon) { this.weapon = weapon; }
    }

    // ---------- helpers ----------

    /** Runs every tick until the predicate returns false or time runs out. */
    void every(int ticks, IntPredicate body, Runnable end) {
        new BukkitRunnable() {
            int t = 0;
            @Override public void run() {
                if (t >= ticks || !body.test(t++)) {
                    cancel();
                    if (end != null) end.run();
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    static void particle(Location at, Particle p, int count, double spread) {
        // Some particles require a data value in newer versions
        Object data = p.getDataType() == Float.class ? Float.valueOf(1f)
                : p.getDataType() == Color.class ? Color.PURPLE : null;
        at.getWorld().spawnParticle(p, at, count, spread, spread, spread, 0.01, data);
    }

    static void dust(Location at, Color color, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST, at, count, spread, spread, spread, 0,
                new Particle.DustOptions(color, 1.6f));
    }

    boolean isEnemy(LivingEntity caster, Entity other) {
        if (!(other instanceof LivingEntity) || other.equals(caster) || other instanceof ArmorStand || other.isDead())
            return false;
        if (other.equals(mounts.get(caster.getUniqueId()))) return false;
        if (other instanceof Player p) {
            if (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR) return false;
            return !(caster instanceof Player c && plugin.isTrusted(c.getUniqueId(), p.getUniqueId()));
        }
        return caster instanceof Player; // bosses only hurt players
    }

    List<LivingEntity> enemies(LivingEntity caster, Location center, double radius) {
        List<LivingEntity> list = new ArrayList<>();
        for (Entity e : center.getWorld().getNearbyEntities(center, radius, radius, radius))
            if (isEnemy(caster, e) && e.getLocation().distanceSquared(center) <= radius * radius)
                list.add((LivingEntity) e);
        return list;
    }

    void hurt(LivingEntity caster, LivingEntity target, double amount) {
        if (amount <= 0) return;
        target.setNoDamageTicks(0); // so rapid shots all register
        dealing = true;
        try {
            target.damage(amount, caster);
        } finally {
            dealing = false;
        }
    }

    /** Ignores armour, enchantments and absorption. Totems still work. */
    void trueDamage(LivingEntity caster, LivingEntity target, double amount) {
        if (target.getHealth() > amount) {
            target.setHealth(target.getHealth() - amount);
            target.playHurtAnimation(0);
        } else {
            target.setNoDamageTicks(0);
            target.damage(10000, DamageSource.builder(DamageType.MAGIC).withCausingEntity(caster)
                    .withDirectEntity(caster).build());
        }
    }

    private ItemDisplay display(Location at, ItemStack stack, float size) {
        ItemDisplay d = at.getWorld().spawn(at, ItemDisplay.class, e -> {
            e.setItemStack(stack);
            e.setPersistent(false);
            e.setBillboard(Display.Billboard.CENTER);
            e.setTeleportDuration(1);
        });
        var tr = d.getTransformation();
        tr.getScale().set(size);
        d.setTransformation(tr);
        temporary.add(d);
        return d;
    }

    private void discard(Entity e) {
        temporary.remove(e);
        e.remove();
    }

    /** A projectile: flies from the caster's eyes and calls onHit for the first enemy it touches. */
    void bolt(LivingEntity caster, Vector aim, double speed, double range, ItemStack look,
              Consumer<Location> trail, Consumer<LivingEntity> onHit) {
        Vector dir = aim.clone().normalize();
        Location pos = caster.getEyeLocation().add(dir);
        ItemDisplay visual = look == null ? null : display(pos, look, 0.9f);
        int life = (int) Math.ceil(range / speed);
        every(life, t -> {
            World w = pos.getWorld();
            RayTraceResult hit = w.rayTrace(pos, dir, speed, FluidCollisionMode.NEVER, true, 0.4,
                    e -> isEnemy(caster, e));
            if (hit != null) {
                if (hit.getHitEntity() instanceof LivingEntity target) onHit.accept(target);
                trail.accept(hit.getHitPosition().toLocation(w));
                return false;
            }
            pos.add(dir.clone().multiply(speed));
            trail.accept(pos);
            if (visual != null) visual.teleport(pos);
            return true;
        }, () -> { if (visual != null) discard(visual); });
    }

    void freeze(LivingEntity target, int ticks) {
        UUID id = target.getUniqueId();
        long until = System.currentTimeMillis() + ticks * 50L;
        frozen.put(id, until);
        if (target instanceof Mob mob && mob.hasAI()) {
            mob.setAI(false);
            aiDisabled.add(id);
        }
        every(ticks, t -> !target.isDead() && frozen.containsKey(id), () -> {
            if (frozen.getOrDefault(id, 0L) > until) return; // a newer freeze is running
            frozen.remove(id);
            if (aiDisabled.remove(id) && target instanceof Mob mob) mob.setAI(true);
        });
    }

    boolean isFrozen(Entity e) { return frozen.getOrDefault(e.getUniqueId(), 0L) > System.currentTimeMillis(); }

    /** Hurts each enemy the caster flies through, once. */
    void sweep(LivingEntity caster, int ticks, double amount) {
        Set<UUID> hit = new HashSet<>();
        every(ticks, t -> {
            for (LivingEntity e : enemies(caster, caster.getLocation(), 2.8)) {
                if (!hit.add(e.getUniqueId())) continue;
                hurt(caster, e, amount);
                particle(e.getLocation().add(0, 1, 0), Particle.SWEEP_ATTACK, 3, 0.4);
            }
            return !caster.isDead();
        }, null);
    }

    // ---------- Life Staff ----------

    void heal(Player caster) {
        every(100, t -> {
            if (!caster.isOnline() || caster.isDead()) return false;
            if (t % 20 != 0) return true;
            for (Player p : caster.getWorld().getPlayers()) {
                boolean ally = p.equals(caster) || plugin.isTrusted(caster.getUniqueId(), p.getUniqueId());
                if (!ally || p.isDead() || p.getLocation().distanceSquared(caster.getLocation()) > 100) continue;
                double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
                p.setHealth(Math.min(max, p.getHealth() + 2 * stats.get(Weapon.LIFE_STAFF, "heal-shift")));
                particle(p.getLocation().add(0, 2.2, 0), Particle.HEART, 3, 0.3);
                particle(p.getLocation().add(0, 1, 0), Particle.HAPPY_VILLAGER, 12, 0.6);
                Fx.shockwave(this, p.getLocation(), 1.6, Color.LIME, Color.YELLOW, Particle.END_ROD);
            }
            return true;
        }, null);
    }

    // ---------- Blazebringer ----------

    void inferno(LivingEntity caster) {
        Location c = caster.getLocation();
        c.getWorld().playSound(c, Sound.ENTITY_BLAZE_SHOOT, 2f, 0.6f);
        Fx.shockwave(this, c, 6, Color.ORANGE, Color.RED, Particle.FLAME);
        particle(c.clone().add(0, 1, 0), Particle.LAVA, 40, 2);
        particle(c.clone().add(0, 1, 0), Particle.LARGE_SMOKE, 30, 2);
        every(15, t -> {
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4 + t * 0.35;
                particle(c.clone().add(Math.cos(a) * 3.5, t * 0.22, Math.sin(a) * 3.5), Particle.FLAME, 4, 0.12);
            }
            return true;
        }, null);
        for (LivingEntity e : enemies(caster, c, 6)) {
            e.setFireTicks(60);
            trueDamage(caster, e, stats.damage(caster, Weapon.BLAZEBRINGER, "damage-shift"));
        }
    }

    void fireball(LivingEntity caster, Vector aim) {
        caster.getWorld().playSound(caster.getLocation(), Sound.ITEM_FIRECHARGE_USE, 2f, 0.8f);
        bolt(caster, aim, 1.2, 40, new ItemStack(Material.FIRE_CHARGE),
                at -> {
                    Fx.helix(at, aim, Color.YELLOW, Color.RED, 0.6);
                    particle(at, Particle.FLAME, 14, 0.2);
                    particle(at, Particle.LARGE_SMOKE, 2, 0.1);
                },
                e -> {
                    hurt(caster, e, stats.damage(caster, Weapon.BLAZEBRINGER, "damage-f"));
                    e.setFireTicks(60);
                    Fx.burst(e.getLocation().add(0, 1, 0), Color.ORANGE, Color.RED, Particle.LAVA);
                });
    }

    // ---------- shared charge system (Frostbite spikes, Trident water) ----------

    void summonCharges(LivingEntity caster, Weapon weapon, int count, Material look, int lifeTicks) {
        clearCharges(caster.getUniqueId());
        Charges c = new Charges(weapon);
        for (int i = 0; i < count; i++)
            c.orbs.add(display(caster.getEyeLocation(), new ItemStack(look), 0.6f));
        charges.put(caster.getUniqueId(), c);
        every(lifeTicks, t -> {
            if (caster.isDead() || charges.get(caster.getUniqueId()) != c || c.orbs.isEmpty()) return false;
            int i = 0;
            for (ItemDisplay orb : c.orbs) {
                double a = t * 0.1 + i++ * Math.PI * 2 / count;
                Location at = caster.getLocation().add(Math.cos(a) * 1.2, 1.6, Math.sin(a) * 1.2);
                orb.teleport(at);
                particle(at, weapon == Weapon.FROSTBITE ? Particle.SNOWFLAKE : Particle.SPLASH, 2, 0.1);
                Fx.glow(at, weapon == Weapon.FROSTBITE ? Color.WHITE : Color.AQUA,
                        weapon == Weapon.FROSTBITE ? Color.AQUA : Color.BLUE, 3, 0.15);
            }
            return true;
        }, () -> { if (charges.get(caster.getUniqueId()) == c) clearCharges(caster.getUniqueId()); });
    }

    void clearCharges(UUID id) {
        Charges c = charges.remove(id);
        if (c != null) c.orbs.forEach(this::discard);
    }

    void fireCharge(LivingEntity caster, Vector aim) {
        Charges c = charges.get(caster.getUniqueId());
        if (c == null || System.currentTimeMillis() - c.lastShot < 300) return;
        ItemDisplay orb = c.orbs.poll();
        if (orb == null) return;
        c.lastShot = System.currentTimeMillis();
        discard(orb);
        boolean ice = c.weapon == Weapon.FROSTBITE;
        caster.getWorld().playSound(caster.getLocation(),
                ice ? Sound.BLOCK_GLASS_BREAK : Sound.ENTITY_PLAYER_SPLASH, 1.5f, 1.4f);
        bolt(caster, aim, 1.5, 35, new ItemStack(ice ? Material.PACKED_ICE : Material.HEART_OF_THE_SEA),
                at -> {
                    Fx.helix(at, aim, ice ? Color.WHITE : Color.AQUA, ice ? Color.AQUA : Color.BLUE, 0.35);
                    particle(at, ice ? Particle.SNOWFLAKE : Particle.SPLASH, 10, 0.15);
                },
                e -> {
                    hurt(caster, e, ice ? stats.damage(caster, Weapon.FROSTBITE, "damage-f")
                            : stats.damage(caster, Weapon.TRINITY_TRIDENT, "damage-shift"));
                    Fx.burst(e.getLocation().add(0, 1, 0), ice ? Color.WHITE : Color.AQUA, Color.BLUE,
                            ice ? Particle.ITEM_SNOWBALL : Particle.BUBBLE_POP);
                });
    }

    // ---------- Wind Whip ----------

    void gale(LivingEntity caster) {
        Location c = caster.getLocation();
        c.getWorld().playSound(c, Sound.ENTITY_BREEZE_SHOOT, 2f, 0.7f);
        particle(c.clone().add(0, 1, 0), Particle.GUST, 20, 3);
        Fx.shockwave(this, c, 6, Color.WHITE, Color.TEAL, Particle.CLOUD);
        for (LivingEntity e : enemies(caster, c, 6)) {
            Vector away = e.getLocation().toVector().subtract(c.toVector()).setY(0);
            if (away.lengthSquared() < 0.01) away = new Vector(1, 0, 0);
            hurt(caster, e, stats.damage(caster, Weapon.WIND_WHIP, "damage-shift"));
            e.setVelocity(away.normalize().multiply(1.4).setY(0.5)); // about 10 blocks
        }
    }

    void dash(Player caster) {
        sweep(caster, 20, stats.damage(caster, Weapon.WIND_WHIP, "damage-f"));
        noFall.put(caster.getUniqueId(), System.currentTimeMillis() + 6000);
        caster.setVelocity(caster.getEyeLocation().getDirection().multiply(1.5));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 80, 2));
        particle(caster.getLocation(), Particle.CLOUD, 30, 0.4);
        every(20, t -> {
            Location at = caster.getLocation().add(0, 1, 0);
            Fx.helix(at, caster.getLocation().getDirection(), Color.WHITE, Color.TEAL, 0.9);
            particle(at, Particle.CLOUD, 4, 0.2);
            return caster.isOnline();
        }, null);
    }

    // ---------- Earth Blade ----------

    void vines(LivingEntity caster) {
        for (LivingEntity e : enemies(caster, caster.getLocation(), 8)) {
            hurt(caster, e, stats.damage(caster, Weapon.EARTH_BLADE, "damage-shift"));
            freeze(e, 80);
            e.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 1));
            every(80, t -> {
                if (t % 5 == 0) for (double y = 0; y < 2; y += 0.3)
                    Fx.glow(e.getLocation().add(Math.cos(y * 5 + t * 0.1) * 0.7, y, Math.sin(y * 5 + t * 0.1) * 0.7),
                            Color.LIME, Color.fromRGB(30, 90, 20), 1, 0);
                return !e.isDead();
            }, null);
        }
        caster.getWorld().playSound(caster.getLocation(), Sound.BLOCK_VINE_BREAK, 2f, 0.6f);
        Fx.shockwave(this, caster.getLocation(), 8, Color.LIME, Color.fromRGB(90, 60, 20), Particle.HAPPY_VILLAGER);
    }

    /** Returns false if no block is in range, so no cooldown is used. */
    boolean vinePull(Player caster) {
        Block block = caster.getTargetBlockExact(30);
        if (block == null) return false;
        Location goal = block.getLocation().add(0.5, 1, 0.5);
        boolean others = "players".equalsIgnoreCase(plugin.getConfig().getString("earthblade-pull"));
        List<LivingEntity> pulled = others ? enemies(caster, caster.getLocation(), 30) : List.of(caster);
        if (!others) sweep(caster, 20, stats.damage(caster, Weapon.EARTH_BLADE, "damage-f"));
        for (LivingEntity e : pulled) {
            if (others) hurt(caster, e, stats.damage(caster, Weapon.EARTH_BLADE, "damage-f"));
            Location from = e.getLocation().add(0, 1, 0);
            Vector line = goal.toVector().subtract(from.toVector());
            for (double d = 0; d < 1; d += 0.02)
                Fx.helix(from.clone().add(line.clone().multiply(d)), line, Color.LIME, Color.GREEN, 0.25);
            Vector v = line.multiply(0.13);
            if (v.length() > 2.8) v.normalize().multiply(2.8);
            e.setVelocity(v.add(new Vector(0, 0.35, 0)));
            noFall.put(e.getUniqueId(), System.currentTimeMillis() + 6000);
        }
        return true;
    }

    // ---------- Void Scythe ----------

    void voidBurst(LivingEntity caster, Vector aim) {
        caster.getWorld().playSound(caster.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 2f, 0.5f);
        bolt(caster, aim, 1.0, 25, null, at -> {
                    Fx.helix(at, aim, Color.FUCHSIA, Color.PURPLE, 0.8);
                    Fx.glow(at, Color.PURPLE, Color.BLACK, 15, 0.3);
                    particle(at, Particle.REVERSE_PORTAL, 10, 0.2);
                },
                e -> {
                    hurt(caster, e, stats.damage(caster, Weapon.VOID_SCYTHE, "damage-shift"));
                    Fx.burst(e.getLocation().add(0, 1, 0), Color.FUCHSIA, Color.PURPLE, Particle.WITCH);
                });
    }

    void scytheThrow(LivingEntity caster, Vector aim) {
        bolt(caster, aim, 1.1, 30, Weapon.VOID_SCYTHE.item(plugin),
                at -> {
                    Fx.helix(at, aim, Color.PURPLE, Color.BLACK, 0.7);
                    particle(at, Particle.SWEEP_ATTACK, 1, 0);
                    particle(at, Particle.WITCH, 4, 0.2);
                },
                e -> {
                    hurt(caster, e, stats.damage(caster, Weapon.VOID_SCYTHE, "damage-f"));
                    e.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 300, 0));
                });
    }

    // ---------- Trinity Trident beam ----------

    void beam(LivingEntity caster, LivingEntity bossTarget) {
        every(160, t -> {
            if (caster.isDead() || (caster instanceof Player p && !p.isOnline())) return false;
            Location eye = caster.getEyeLocation();
            Vector dir = bossTarget == null ? eye.getDirection()
                    : bossTarget.getEyeLocation().toVector().subtract(eye.toVector()).normalize();
            RayTraceResult block = eye.getWorld().rayTraceBlocks(eye, dir, 25, FluidCollisionMode.NEVER, true);
            double length = block == null ? 25 : block.getHitPosition().distance(eye.toVector());
            for (double d = 1; d < length; d += 0.5)
                {
                Location at = eye.clone().add(dir.clone().multiply(d));
                Fx.helix(at, dir, Color.AQUA, Color.BLUE, 0.3);
                particle(at, Particle.BUBBLE_POP, 1, 0.05);
                if (((int) (d * 2) + t) % 6 == 0) particle(at, Particle.ELECTRIC_SPARK, 2, 0.1);
            }
            if (t % 10 == 0) {
                RayTraceResult hit = eye.getWorld().rayTraceEntities(eye, dir, length, 0.3, e -> isEnemy(caster, e));
                if (hit != null && hit.getHitEntity() instanceof LivingEntity target)
                    hurt(caster, target, stats.damage(caster, Weapon.TRINITY_TRIDENT, "damage-f"));
                eye.getWorld().playSound(eye, Sound.ENTITY_GUARDIAN_ATTACK, 0.6f, 1.2f);
            }
            if (t % 5 == 0 && block != null && caster instanceof Player p) breakBlock(p, block.getHitBlock());
            return true;
        }, null);
    }

    private void breakBlock(Player p, Block b) {
        float hardness = b.getType().getHardness();
        if (!plugin.getConfig().getBoolean("beam-breaks-blocks") || hardness < 0 || hardness >= 50
                || b.getState() instanceof TileState) return; // spares bedrock, obsidian, chests
        BlockBreakEvent event = new BlockBreakEvent(b, p); // lets land-claim plugins veto
        Bukkit.getPluginManager().callEvent(event);
        if (!event.isCancelled()) b.breakNaturally();
    }

    // ---------- Dragon Destroyer ----------

    void breath(LivingEntity caster, Vector aim) {
        caster.getWorld().playSound(caster.getLocation(), Sound.ENTITY_ENDER_DRAGON_SHOOT, 1.5f, 1f);
        bolt(caster, aim, 1.1, 30, new ItemStack(Material.DRAGON_BREATH),
                at -> {
                    Fx.helix(at, aim, Color.FUCHSIA, Color.PURPLE, 0.6);
                    particle(at, Particle.DRAGON_BREATH, 25, 0.35);
                },
                e -> {
                    hurt(caster, e, stats.damage(caster, Weapon.DRAGON_DESTROYER, "damage-shift"));
                    Fx.burst(e.getLocation().add(0, 1, 0), Color.FUCHSIA, Color.PURPLE, Particle.DRAGON_BREATH);
                });
    }

    void empower(Player p) {
        doubleDamage.put(p.getUniqueId(), System.currentTimeMillis() + 10000);
        p.sendActionBar(Component.text("DOUBLE DAMAGE for 10 seconds!", NamedTextColor.LIGHT_PURPLE));
        p.playSound(p, Sound.ENTITY_ENDER_DRAGON_GROWL, 1f, 1f);
        every(200, t -> {
            if (t % 4 == 0) Fx.helix(p.getLocation().add(0, 1, 0), new Vector(0, 1, 0), Color.FUCHSIA, Color.PURPLE, 0.8);
            return p.isOnline() && !p.isDead();
        }, null);
    }

    /** You sit on an invisible, weightless seat and the dragon model is drawn under you. */
    boolean ride(Player p) {
        if (mounts.containsKey(p.getUniqueId()) || p.isInsideVehicle()) return false;
        Location start = p.getLocation();
        if (start.clone().add(0, 2, 0).getBlock().isPassable()) start.add(0, 1.5, 0);
        Pig seat = p.getWorld().spawn(start, Pig.class, s -> {
            s.setInvisible(true);
            s.setSilent(true);
            s.setInvulnerable(true);
            s.setGravity(false);
            s.setAware(false);
            s.setCollidable(false);
            s.setPersistent(false);
            s.setAdult();
        });
        if (!seat.addPassenger(p)) {
            seat.remove();
            return false;
        }
        mounts.put(p.getUniqueId(), seat);
        temporary.add(seat);
        Rig dragon = Rig.dragon(plugin, seat.getLocation());
        int length = Math.max(1, plugin.getConfig().getInt("dragon-ride-seconds", 10)) * 20;
        p.sendActionBar(Component.text("W to fly where you look, SPACE to rise, SHIFT to get off",
                NamedTextColor.LIGHT_PURPLE));
        every(length, t -> {
            if (!p.isOnline() || p.isDead() || seat.isDead() || !seat.getPassengers().contains(p)) return false;
            Input input = p.getCurrentInput();
            float yaw = p.getLocation().getYaw();
            Vector forward = p.getEyeLocation().getDirection();
            double rad = Math.toRadians(yaw);
            Vector right = new Vector(-Math.cos(rad), 0, -Math.sin(rad));
            Vector move = new Vector();
            if (input.isForward()) move.add(forward);
            if (input.isBackward()) move.subtract(forward);
            if (input.isRight()) move.add(right);
            if (input.isLeft()) move.subtract(right);
            if (input.isJump()) move.add(new Vector(0, 1, 0));
            if (move.lengthSquared() > 0.001) move.normalize().multiply(input.isSprint() ? 1.3 : 0.8);
            seat.setVelocity(move);
            seat.setRotation(yaw, 0);
            double flap = Math.sin(t * 0.35) * 0.55;
            dragon.update(seat.getLocation().add(0, -0.1, 0), yaw, new double[] {0, Math.sin(t * 0.18) * 0.06,
                    flap, -flap, 0});
            Location behind = seat.getLocation().subtract(forward.clone().setY(0).multiply(3));
            Fx.glow(behind, Color.FUCHSIA, Color.PURPLE, 4, 0.3);
            particle(behind, Particle.REVERSE_PORTAL, 4, 0.3);
            if (t % 12 == 0) p.getWorld().playSound(seat.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 2f, 1f);
            return true;
        }, () -> {
            dragon.remove();
            endRide(p);
        });
        return true;
    }

    void endRide(Player p) {
        Pig seat = mounts.remove(p.getUniqueId());
        if (seat == null) return;
        seat.eject();
        discard(seat);
        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 200, 0));
        noFall.put(p.getUniqueId(), System.currentTimeMillis() + 10000);
    }

    void shutdown() {
        Rig.removeAll();
        temporary.forEach(Entity::remove);
        temporary.clear();
        for (UUID id : aiDisabled)
            if (Bukkit.getEntity(id) instanceof Mob mob) mob.setAI(true);
    }
}
