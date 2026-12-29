package me.legendary;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.util.Vector;

/** Particle shapes. */
final class Fx {
    private Fx() {}

    static void glow(Location at, Color from, Color to, int count, double spread) {
        at.getWorld().spawnParticle(Particle.DUST_COLOR_TRANSITION, at, count, spread, spread, spread, 0,
                new Particle.DustTransition(from, to, 1.3f));
    }

    static void ring(Location center, double radius, Color from, Color to) {
        int points = (int) (radius * 14) + 8;
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2 / points;
            glow(center.clone().add(Math.cos(a) * radius, 0, Math.sin(a) * radius), from, to, 1, 0);
        }
    }

    /** A ring that grows outwards over a few ticks. */
    static void shockwave(Abilities abilities, Location center, double radius, Color from, Color to, Particle extra) {
        Location c = center.clone();
        abilities.every(8, t -> {
            double r = radius * (t + 1) / 8;
            ring(c.clone().add(0, 0.2, 0), r, from, to);
            for (int i = 0; i < 12; i++) {
                double a = i * Math.PI / 6 + t * 0.2;
                Abilities.particle(c.clone().add(Math.cos(a) * r, 0.3, Math.sin(a) * r), extra, 1, 0.05);
            }
            return true;
        }, null);
    }

    /** Two strands twisting around a moving point. */
    static void helix(Location at, Vector dir, Color from, Color to, double radius) {
        Vector side = dir.getCrossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < 0.001) side = new Vector(1, 0, 0);
        side.normalize();
        Vector up = side.getCrossProduct(dir).normalize();
        double time = at.getX() * 2.5 + at.getY() * 2.5 + at.getZ() * 2.5;
        for (int i = 0; i < 2; i++) {
            double a = time + i * Math.PI;
            Vector offset = side.clone().multiply(Math.cos(a) * radius).add(up.clone().multiply(Math.sin(a) * radius));
            glow(at.clone().add(offset), from, to, 2, 0.02);
        }
    }

    static void burst(Location at, Color from, Color to, Particle extra) {
        glow(at, from, to, 40, 0.6);
        Abilities.particle(at, extra, 25, 0.5);
        Abilities.particle(at, Particle.END_ROD, 8, 0.2);
    }
}
