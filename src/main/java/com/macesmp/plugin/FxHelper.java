package com.macesmp.plugin;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/** Layered particle and sound effects (string sound keys are version-proof). */
public final class FxHelper {
    private FxHelper() {}

    public static void sound(Location loc, String key, float vol, float pitch) {
        World w = loc.getWorld();
        if (w == null) return;
        w.playSound(loc, "minecraft:" + key, SoundCategory.PLAYERS, vol, pitch);
    }

    public static void ring(Location center, double radius, Particle particle, int points, double yOffset) {
        World w = center.getWorld();
        if (w == null) return;
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            Location p = center.clone().add(Math.cos(a) * radius, yOffset, Math.sin(a) * radius);
            w.spawnParticle(particle, p, 1, 0, 0, 0, 0);
        }
    }

    public static void dustRing(Location center, double radius, Color color, float size, int points, double yOffset) {
        World w = center.getWorld();
        if (w == null) return;
        Particle.DustOptions opt = new Particle.DustOptions(color, size);
        for (int i = 0; i < points; i++) {
            double a = 2 * Math.PI * i / points;
            Location p = center.clone().add(Math.cos(a) * radius, yOffset, Math.sin(a) * radius);
            w.spawnParticle(Particle.DUST, p, 1, 0, 0, 0, 0, opt);
        }
    }

    public static void column(Location base, double height, Particle particle, int perBlock) {
        World w = base.getWorld();
        if (w == null) return;
        for (double y = 0; y < height; y += 1.0 / Math.max(1, perBlock)) {
            w.spawnParticle(particle, base.clone().add(0, y, 0), 1, 0.1, 0, 0.1, 0);
        }
    }

    public static void spiral(Location base, double height, double radius, Particle particle) {
        World w = base.getWorld();
        if (w == null) return;
        for (double y = 0; y < height; y += 0.15) {
            double a = y * 6.0;
            w.spawnParticle(particle, base.clone().add(Math.cos(a) * radius, y, Math.sin(a) * radius), 1, 0, 0, 0, 0);
        }
    }

    public static void line(Location a, Location b, Particle particle, double step) {
        World w = a.getWorld();
        if (w == null || b.getWorld() != w) return;
        Vector dir = b.toVector().subtract(a.toVector());
        double len = dir.length();
        if (len < 0.01) return;
        dir.normalize().multiply(step);
        Location cur = a.clone();
        for (double d = 0; d < len; d += step) {
            w.spawnParticle(particle, cur, 1, 0, 0, 0, 0);
            cur.add(dir);
        }
    }

    public static void burst(Location loc, Particle particle, int count, double spread, double speed) {
        World w = loc.getWorld();
        if (w == null) return;
        w.spawnParticle(particle, loc, count, spread, spread, spread, speed);
    }

    public static void burst(Location loc, Particle particle, int count, double spread, double speed, Object data) {
        World w = loc.getWorld();
        if (w == null) return;
        w.spawnParticle(particle, loc, count, spread, spread, spread, speed, data);
    }

    /** Smash impact, shared by all abilities. */
    public static void smashImpact(Location loc) {
        burst(loc, Particle.CRIT, 25, 0.5, 0.3);
        burst(loc, Particle.POOF, 8, 0.3, 0.05);
        ring(loc, 1.5, Particle.CLOUD, 20, 0.1);
        sound(loc, "item.mace.smash_ground_heavy", 0.8f, 1.0f);
    }

    public static void passiveTrigger(AbilityType type, Location loc) {
        switch (type) {
            case TELEPORT -> {
                burst(loc.clone().add(0, 1, 0), Particle.PORTAL, 60, 0.4, 0.8);
                burst(loc.clone().add(0, 1, 0), Particle.REVERSE_PORTAL, 30, 0.3, 0.2);
                sound(loc, "entity.enderman.teleport", 1.0f, 1.2f);
                sound(loc, "block.amethyst_block.chime", 1.0f, 0.6f);
            }
            case THUNDER -> {
                burst(loc.clone().add(0, 1, 0), Particle.ELECTRIC_SPARK, 40, 0.5, 0.4);
                column(loc, 4, Particle.END_ROD, 3);
                sound(loc, "entity.lightning_bolt.thunder", 0.9f, 1.4f);
                sound(loc, "item.trident.thunder", 0.8f, 1.2f);
            }
            case BLAST -> {
                ring(loc.clone().add(0, 0.2, 0), 3.0, Particle.FLAME, 36, 0);
                burst(loc, Particle.EXPLOSION, 3, 0.8, 0);
                sound(loc, "entity.generic.explode", 0.6f, 1.6f);
                sound(loc, "block.respawn_anchor.charge", 0.8f, 1.5f);
            }
            case TANK -> {
                burst(loc.clone().add(0, 1, 0), Particle.TOTEM_OF_UNDYING, 25, 0.5, 0.3);
                ring(loc.clone().add(0, 0.1, 0), 1.2, Particle.CRIT, 24, 0);
                sound(loc, "entity.iron_golem.damage", 1.0f, 0.7f);
                sound(loc, "item.armor.equip_netherite", 1.0f, 0.8f);
            }
            case SHIELDBREAKER -> {
                burst(loc.clone().add(0, 1, 0), Particle.CRIT, 30, 0.4, 0.4);
                sound(loc, "item.shield.break", 1.0f, 0.8f);
                sound(loc, "entity.player.attack.crit", 1.0f, 0.7f);
            }
            case TOMAHAWK -> {
                burst(loc, Particle.SWEEP_ATTACK, 3, 0.3, 0);
                sound(loc, "item.trident.riptide_3", 0.7f, 1.6f);
                sound(loc, "entity.phantom.swoop", 0.6f, 1.4f);
            }
            case SPEAR -> {
                burst(loc, Particle.CLOUD, 15, 0.3, 0.1);
                sound(loc, "item.trident.riptide_3", 0.8f, 1.0f);
            }
            case ANCHOR -> {
                burst(loc.clone().add(0, 0.5, 0), Particle.CLOUD, 15, 0.3, 0.05);
                sound(loc, "block.anvil.land", 0.6f, 0.6f);
            }
            case STONEWALL -> {
                burst(loc.clone().add(0, 1, 0), Particle.CRIT, 15, 0.3, 0.1);
                sound(loc, "block.stone.break", 0.8f, 0.7f);
            }
            case VAMPIRE -> {
                burst(loc.clone().add(0, 1, 0), Particle.DAMAGE_INDICATOR, 12, 0.3, 0.1);
                sound(loc, "entity.vex.charge", 0.6f, 0.8f);
            }
            case SOVEREIGN -> {
                burst(loc.clone().add(0, 1, 0), Particle.END_ROD, 12, 0.4, 0.02);
                sound(loc, "block.bell.use", 0.6f, 0.6f);
            }
            case CURSED_DOMAIN -> {
                burst(loc.clone().add(0, 1, 0), Particle.SOUL_FIRE_FLAME, 20, 0.4, 0.05);
                sound(loc, "entity.wither.hurt", 0.6f, 0.6f);
            }
        }
    }

    public static void ultimateActivate(AbilityType type, Player p) {
        Location l = p.getLocation();
        sound(l, "block.beacon.activate", 1.2f, 1.4f);
        sound(l, "entity.wither.spawn", 0.5f, 1.8f);
        sound(l, "entity.firework_rocket.blast", 1.0f, 0.9f);
        spiral(l, 3.0, 1.0, Particle.END_ROD);
        ring(l.clone().add(0, 0.1, 0), 2.0, Particle.FLAME, 40, 0);
        switch (type) {
            case SPEAR -> { burst(l.clone().add(0, 1, 0), Particle.CLOUD, 40, 0.6, 0.2); sound(l, "item.trident.thunder", 1.0f, 1.5f); }
            case TELEPORT -> { burst(l.clone().add(0, 1, 0), Particle.PORTAL, 120, 0.6, 1.0); sound(l, "entity.enderman.teleport", 1.0f, 0.5f); }
            case SHIELDBREAKER -> sound(l, "item.shield.break", 1.0f, 0.5f);
            case TOMAHAWK -> sound(l, "entity.phantom.swoop", 1.0f, 0.6f);
            case TANK -> { burst(l.clone().add(0, 1, 0), Particle.TOTEM_OF_UNDYING, 60, 0.6, 0.4); sound(l, "item.totem.use", 0.8f, 0.8f); }
            case THUNDER -> { sound(l, "entity.lightning_bolt.thunder", 1.2f, 0.8f); burst(l.clone().add(0, 1, 0), Particle.ELECTRIC_SPARK, 80, 0.7, 0.5); }
            case BLAST -> { sound(l, "entity.generic.explode", 0.8f, 0.7f); burst(l.clone().add(0, 1, 0), Particle.EXPLOSION, 4, 0.8, 0); }
            case ANCHOR -> { burst(l.clone().add(0, 0.3, 0), Particle.CLOUD, 40, 0.8, 0.05); sound(l, "block.anvil.land", 1.2f, 0.5f); }
            case STONEWALL -> { burst(l.clone().add(0, 1, 0), Particle.CRIT, 40, 0.7, 0.2); sound(l, "block.stone.break", 1.2f, 0.5f); }
            case VAMPIRE -> { burst(l.clone().add(0, 1, 0), Particle.DAMAGE_INDICATOR, 40, 0.6, 0.2); sound(l, "entity.vex.charge", 1.0f, 0.5f); }
            case SOVEREIGN -> { burst(l.clone().add(0, 1, 0), Particle.REVERSE_PORTAL, 80, 0.6, 0.5); sound(l, "block.bell.use", 1.2f, 0.5f); }
            case CURSED_DOMAIN -> { burst(l.clone().add(0, 1, 0), Particle.SOUL_FIRE_FLAME, 60, 0.7, 0.1); sound(l, "entity.wither.spawn", 1.0f, 0.6f); }
        }
    }

    public static void ultimateEnd(Player p) {
        Location l = p.getLocation();
        burst(l.clone().add(0, 1, 0), Particle.SMOKE, 30, 0.5, 0.05);
        sound(l, "block.respawn_anchor.charge", 0.6f, 0.5f);
    }
}
