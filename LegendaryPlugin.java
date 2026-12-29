package me.legendary;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.*;

public class LegendaryPlugin extends JavaPlugin implements Listener {
    private Abilities abilities;
    private BossManager bosses;
    private WeaponListener weapons;
    private ConfigMenu configMenu;
    private YamlConfiguration trust;
    private File trustFile;
    private final Map<Weapon, BossBar> rituals = new HashMap<>();

    private static final class Menu implements InventoryHolder {
        Inventory inventory;
        @Override public Inventory getInventory() { return inventory; }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        trustFile = new File(getDataFolder(), "trust.yml");
        trust = YamlConfiguration.loadConfiguration(trustFile);
        abilities = new Abilities(this);
        bosses = new BossManager(this, abilities);
        configMenu = new ConfigMenu(this, abilities.stats);
        getServer().getPluginManager().registerEvents(configMenu, this);
        getServer().getPluginManager().registerEvents(this, this);
        weapons = new WeaponListener(this, abilities);
        getServer().getPluginManager().registerEvents(weapons, this);
        getServer().getPluginManager().registerEvents(bosses, this);

        ShapelessRecipe recipe = new ShapelessRecipe(new NamespacedKey(this, "dragon_destroyer"),
                Weapon.DRAGON_DESTROYER.item(this));
        recipe.addIngredient(Material.DRAGON_EGG);
        getServer().addRecipe(recipe);

        getServer().getScheduler().runTaskTimer(this, this::holdingAura, 20L, 2L);
    }

    @Override
    public void onDisable() {
        rituals.values().forEach(bar -> Bukkit.getOnlinePlayers().forEach(p -> p.hideBossBar(bar)));
        if (weapons != null) weapons.removeBars();
        if (bosses != null) bosses.shutdown();
        if (abilities != null) abilities.shutdown();
    }

    /** Two coloured streaks circling anyone holding a legendary. */
    private void holdingAura() {
        if (!getConfig().getBoolean("holding-aura", true)) return;
        double time = System.currentTimeMillis() / 200.0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            Weapon w = Weapon.of(this, p.getInventory().getItemInMainHand());
            if (w == null || p.getGameMode() == GameMode.SPECTATOR || p.isInvisible()) continue;
            Color color = Color.fromRGB(switch (w) {
                case LIFE_STAFF -> 0x5DFF7A;
                case BLAZEBRINGER -> 0xFF5A00;
                case FROSTBITE -> 0x4FC8FF;
                case WIND_WHIP -> 0xD8FFF4;
                case EARTH_BLADE -> 0x3FAF2A;
                case VOID_SCYTHE -> 0x9B30FF;
                case TRINITY_TRIDENT -> 0x22E6FF;
                case DRAGON_DESTROYER -> 0xD43CFF;
            });
            for (int i = 0; i < 2; i++) {
                double a = time + i * Math.PI;
                Abilities.dust(p.getLocation().add(Math.cos(a) * 0.9, 0.7 + Math.sin(time / 2 + i) * 0.4,
                        Math.sin(a) * 0.9), color, 2, 0.03);
            }
        }
    }

    boolean isTrusted(UUID owner, UUID other) {
        return trust.getStringList(owner.toString()).contains(other.toString());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Players only.");
            return true;
        }
        String name = command.getName().toLowerCase(Locale.ROOT);
        if (name.equals("legendary")) {
            openMenu(p);
            return true;
        }
        if (name.equals("config")) {
            configCommand(p, args);
            return true;
        }
        if (args.length == 0) return false;
        if (name.equals("trust")) {
            toggleTrust(p, args[0]);
            return true;
        }
        Weapon w = Weapon.parse(String.join("", args));
        if (w == null) {
            p.sendMessage("Weapons: " + String.join(", ", Weapon.ids()));
        } else if (name.equals("legendboss")) {
            bosses.spawn(w, p.getLocation().add(p.getLocation().getDirection().setY(0).normalize().multiply(5)));
        } else {
            startRitual(p, w);
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName();
        if (name.equalsIgnoreCase("config")) {
            if (args.length == 1) return Weapon.ids().stream().filter(s -> s.startsWith(args[0])).toList();
            Weapon w = args.length == 2 ? Weapon.parse(args[0]) : null;
            return w == null ? List.of()
                    : Stats.of(w).stream().map(Stats.Stat::key).filter(s -> s.startsWith(args[1])).toList();
        }
        if (args.length != 1 || name.equalsIgnoreCase("trust")) return null; // null = player names
        return Weapon.ids().stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
    }

    /** /config opens the menu. /config <weapon> <setting> <value> sets an exact number. */
    private void configCommand(Player p, String[] args) {
        if (args.length == 0) {
            configMenu.open(p, null);
        } else if (args[0].equalsIgnoreCase("reset")) {
            abilities.stats.reset();
            p.sendMessage("All weapon numbers are back to default.");
        } else {
            Weapon w = Weapon.parse(args[0]);
            Stats.Stat s = w == null || args.length < 3 ? null : Stats.find(w, args[1]);
            if (s == null) {
                p.sendMessage("Use /config, /config reset, or /config <weapon> <setting> <value>");
                return;
            }
            try {
                double value = Double.parseDouble(args[2]);
                if (!Double.isFinite(value)) throw new NumberFormatException();
                abilities.stats.set(w, s, value);
                p.sendMessage(w.title + " " + s.label() + " is now " + abilities.stats.get(w, s.key()));
            } catch (NumberFormatException e) {
                p.sendMessage("That isn't a number: " + args[2]);
            }
        }
    }

    private void toggleTrust(Player p, String targetName) {
        Player target = Bukkit.getPlayerExact(targetName);
        if (target == null || target.equals(p)) {
            p.sendMessage(Component.text("That player needs to be online (and not you).", NamedTextColor.RED));
            return;
        }
        String path = p.getUniqueId().toString();
        List<String> list = new ArrayList<>(trust.getStringList(path));
        boolean removed = list.remove(target.getUniqueId().toString());
        if (!removed) list.add(target.getUniqueId().toString());
        trust.set(path, list);
        try {
            trust.save(trustFile);
        } catch (IOException e) {
            getLogger().warning("Could not save trust.yml: " + e.getMessage());
        }
        p.sendMessage(Component.text((removed ? "No longer trusting " : "Now trusting ") + target.getName(),
                NamedTextColor.GREEN));
    }

    private void openMenu(Player p) {
        Menu menu = new Menu();
        menu.inventory = Bukkit.createInventory(menu, 9, Component.text("Legendary Weapons"));
        for (Weapon w : Weapon.values()) menu.inventory.addItem(w.item(this));
        p.openInventory(menu.inventory);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof Menu)) return;
        event.setCancelled(true);
        Weapon w = Weapon.of(this, event.getCurrentItem());
        if (w == null || event.getClickedInventory() != event.getInventory()) return;
        if (event.getWhoClicked() instanceof Player p && p.hasPermission("legendary.admin")) {
            if (!p.getInventory().addItem(w.item(this)).isEmpty()) p.sendMessage("Your inventory is full.");
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        rituals.values().forEach(event.getPlayer()::showBossBar);
    }

    private void startRitual(Player p, Weapon w) {
        Block block = p.getTargetBlockExact(8);
        if (block == null) {
            p.sendMessage(Component.text("Look at a block first.", NamedTextColor.RED));
            return;
        }
        if (rituals.containsKey(w)) {
            p.sendMessage(Component.text("That ritual is already running.", NamedTextColor.RED));
            return;
        }
        Location at = block.getLocation().add(0.5, 1, 0.5);
        String coords = block.getX() + ", " + block.getY() + ", " + block.getZ();
        BossBar bar = BossBar.bossBar(Component.text(w.title + " ritual: " + coords, w.color), 1f,
                BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        rituals.put(w, bar);
        Bukkit.getOnlinePlayers().forEach(pl -> pl.showBossBar(bar));
        int total = Math.max(1, getConfig().getInt("ritual-seconds", 300)) * 20;
        abilities.every(total, t -> {
            bar.progress(1f - (float) t / total);
            if (t % 5 == 0 && at.isChunkLoaded()) {
                double a = t * 0.1;
                Abilities.particle(at.clone().add(Math.cos(a) * 1.5, 0.3, Math.sin(a) * 1.5),
                        Particle.END_ROD, 3, 0.1);
            }
            return true;
        }, () -> {
            rituals.remove(w);
            Bukkit.getOnlinePlayers().forEach(pl -> pl.hideBossBar(bar));
            if (getConfig().getBoolean("ritual-gives-weapon")) {
                at.getChunk().load();
                var drop = at.getWorld().dropItem(at, w.item(this));
                drop.setUnlimitedLifetime(true);
                drop.setInvulnerable(true);
                drop.setGlowing(true);
                Bukkit.broadcast(Component.text("The " + w.title + " ritual is complete at " + coords, w.color));
            }
        });
    }
}
