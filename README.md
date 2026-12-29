# Legendary Weapons (Paper 1.21.11, Java 21)

## Build the plugin jar
Easiest (nothing to install): make a GitHub repository, upload the CONTENTS of this folder
(including the hidden .github folder), open the Actions tab, wait for the green tick,
and download the "LegendaryWeapons" artifact.

Or with JDK 21 and Maven installed: run `mvn package`; the jar appears in target/.

## Install
1. Put the jar in your server's plugins folder and restart.
2. Texture pack: put LegendaryWeapons-ResourcePack.zip in .minecraft/resourcepacks and enable it
   (each player needs it, or host it and set resource-pack in server.properties).

## Controls (F = swap hands key)
| Weapon | Shift+F (cooldown) | F (cooldown) |
|---|---|---|
| Life Staff | Heal you + trusted within 10 blocks, half a heart/s for 5s (30s) | - |
| Blazebringer | Inferno, 3 hearts true damage, 6 blocks (60s) | Fireball, 4 hearts (90s) |
| Frostbite | Freeze the player you look at, 5s (60s) | 3 ice spikes, left click, 1.5 hearts each (90s) |
| Wind Whip | Launch nearby about 10 blocks (60s) | Dash + Speed III 4s (30s) |
| Earth Blade | Vines: freeze 4s, Poison II 5s, 8 blocks (75s) | Vine grapple, 30 blocks (60s) |
| Void Scythe | Purple burst, 3 hearts (90s) | Throw, 2.5 hearts + Wither 15s (30s) |
| Trinity Trident | 2 water shots, left click within 5s, 2 hearts (60s) | Guardian beam 8s (90s) |
| Dragon Destroyer | Breath, 3 charges, 3rd gives 2x damage 10s (90s) | Ride dragon 10s: W/A/S/D to fly, Space up, Shift off (120s) |

Damage other than "true damage" is reduced by armour.

## Commands
/trust <player>  (run again to untrust)
/legendary  (op) weapon menu
/ritual <weapon>  (op) look at a block; bossbar, then the weapon drops after 5 minutes
/legendboss <weapon>  (op) summon that weapon's boss (100 hearts, one power every 7s)

Dragon egg alone in a crafting table = Dragon Destroyer. Settings are in plugins/LegendaryWeapons/config.yml.

A boss bar for each ability shows its cooldown while you hold a weapon.
Bosses and the dragon need the resource pack to look right.

## /config (op)
Opens a menu to change damage, healing and cooldowns. The numbers in the table above are the
originals; current defaults are higher and shown in the menu.
/config <weapon> <setting> <value> sets an exact number. /config reset restores the defaults.
