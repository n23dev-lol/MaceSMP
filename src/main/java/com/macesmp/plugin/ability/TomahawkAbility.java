package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class TomahawkAbility extends MaceAbility {
    private static final class Charges {
        int count;
        long lastRegen;
    }

    private final Map<UUID, Charges> charges = new HashMap<>();
    private final Set<Flight> flights = new HashSet<>();

    public TomahawkAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.TOMAHAWK);
    }

    // ---------------- charges ----------------

    private int max() { return Math.max(1, cfgI("max-charges", 3)); }

    private Charges state(UUID id) {
        Charges c = charges.get(id);
        if (c == null) {
            c = new Charges();
            c.count = max();
            c.lastRegen = System.currentTimeMillis();
            charges.put(id, c);
        }
        long rechargeMs = Math.max(1, cfgI("recharge-seconds", 30)) * 1000L;
        long now = System.currentTimeMillis();
        while (c.count < max() && now - c.lastRegen >= rechargeMs) {
            c.count++;
            c.lastRegen += rechargeMs;
        }
        if (c.count >= max()) {
            c.count = max();
            c.lastRegen = now;
        }
        return c;
    }

    @Override
    public void onAssigned(Player p) {
        charges.remove(p.getUniqueId());
    }

    @Override
    public void onRemoved(Player p) {
        charges.remove(p.getUniqueId());
    }

    // ---------------- passive throw ----------------

    @Override
    public boolean onRightClick(Player p) {
        Charges c = state(p.getUniqueId());
        if (c.count <= 0) {
            long rechargeMs = cfgI("recharge-seconds", 30) * 1000L;
            long left = Math.max(0, rechargeMs - (System.currentTimeMillis() - c.lastRegen));
            plugin.abilities().actionBar(p, "&cNo throws left - next in " + (left + 999) / 1000 + "s");
            return true;
        }
        if (c.count >= max()) c.lastRegen = System.currentTimeMillis();
        c.count--;
        Flight f = new Flight(p, p.getEyeLocation().getDirection(), cfgD("throw-speed", 1.3),
                cfgD("throw-range", 22.0), cfgD("throw-damage", 8.0), null);
        f.start();
        FxHelper.passiveTrigger(AbilityType.TOMAHAWK, p.getLocation());
        return true;
    }

    // ---------------- ultimate ----------------

    @Override
    public boolean activateUltimate(Player p) {
        double range = cfgD("ult-range", 25.0);
        LivingEntity target = findTarget(p, range);
        if (target == null) {
            tell(p, "&cNo target within " + (int) range + " blocks.");
            return false;
        }
        Flight f = new Flight(p, p.getEyeLocation().getDirection(), cfgD("ult-speed", 1.7),
                range * 2, Math.min(cfgD("ult-damage-cap", 20.0), cfgD("ult-damage", 18.0)), target);
        f.start();
        return true;
    }

    // ---------------- projectile ----------------

    private final class Flight extends BukkitRunnable {
        private final Player owner;
        private final Vector dir;
        private final double speed;
        private final double range;
        private final double damage;
        private final LivingEntity homing;
        private final Set<UUID> hit = new HashSet<>();
        private ItemDisplay display;
        private Location pos;
        private double travelled = 0;
        private boolean returning = false;
        private int ticks = 0;
        private float spin = 0f;

        Flight(Player owner, Vector dir, double speed, double range, double damage, LivingEntity homing) {
            this.owner = owner;
            this.dir = dir.clone().normalize();
            this.speed = speed;
            this.range = range;
            this.damage = damage;
            this.homing = homing;
        }

        void start() {
            World w = owner.getWorld();
            pos = owner.getEyeLocation().add(dir.clone().multiply(0.8));
            display = w.spawn(pos, ItemDisplay.class, d -> {
                d.setItemStack(new ItemStack(Material.MACE));
                d.setBillboard(Display.Billboard.FIXED);
                d.setPersistent(false);
                d.setInterpolationDuration(2);
                d.setTeleportDuration(2);
            });
            flights.add(this);
            runTaskTimer(plugin, 1L, 1L);
        }

        @Override
        public void run() {
            ticks++;
            if (!owner.isOnline() || owner.isDead() || display == null || !display.isValid()
                    || !owner.getWorld().equals(pos.getWorld()) || ticks > 240) {
                finish();
                return;
            }
            if (homing != null) stepHoming(); else stepNormal();
            if (!isCancelled()) {
                display.teleport(pos);
                spin += 0.9f;
                display.setInterpolationDelay(0);
                display.setTransformation(new Transformation(new Vector3f(0, 0, 0),
                        new Quaternionf().rotateZ(spin), new Vector3f(1.6f, 1.6f, 1.6f), new Quaternionf()));
                World w = pos.getWorld();
                w.spawnParticle(Particle.CRIT, pos, 2, 0.1, 0.1, 0.1, 0.02);
                if (homing != null) w.spawnParticle(Particle.END_ROD, pos, 1, 0, 0, 0, 0);
            }
        }

        private void stepNormal() {
            if (!returning) {
                Location next = pos.clone().add(dir.clone().multiply(speed));
                if (!next.getBlock().isPassable()) {
                    returning = true;
                } else {
                    pos = next;
                    travelled += speed;
                    if (travelled >= range) returning = true;
                }
            } else {
                Vector toOwner = owner.getEyeLocation().toVector().subtract(pos.toVector());
                if (toOwner.length() < 1.6) {
                    FxHelper.sound(owner.getLocation(), "item.trident.return", 0.8f, 1.2f);
                    finish();
                    return;
                }
                pos.add(toOwner.normalize().multiply(speed * 1.15));
            }
            checkHits(1.3);
        }

        private void stepHoming() {
            if (!plugin.validTarget(owner, homing)) {
                finish();
                return;
            }
            Vector toTarget = homing.getEyeLocation().toVector().subtract(pos.toVector());
            if (toTarget.length() <= speed + 0.8) {
                strike(homing);
                finish();
                return;
            }
            pos.add(toTarget.normalize().multiply(speed));
            checkHits(1.0);
        }

        private void checkHits(double radius) {
            if (homing != null) {
                if (pos.distanceSquared(homing.getEyeLocation()) <= radius * radius && !hit.contains(homing.getUniqueId())) {
                    strike(homing);
                    finish();
                }
                return;
            }
            for (LivingEntity le : pos.getWorld().getNearbyLivingEntities(pos, radius)) {
                if (hit.contains(le.getUniqueId()) || !plugin.validTarget(owner, le)) continue;
                strike(le);
                hit.add(le.getUniqueId());
                returning = true;
            }
        }

        private void strike(LivingEntity target) {
            plugin.internalDamage(target, damage, owner);
            if (homing != null) {
                target.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS,
                        cfgI("ult-slowness-seconds", 15) * 20, cfgI("ult-slowness-amplifier", 1), false, true, true));
                target.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.GLOWING,
                        cfgI("ult-glowing-seconds", 30) * 20, 0, false, false, true));
            }
            Vector kb = target.getLocation().toVector().subtract(pos.toVector()).setY(0.2);
            if (kb.lengthSquared() > 0.0001) target.setVelocity(target.getVelocity().add(kb.normalize().multiply(0.4)));
            FxHelper.smashImpact(target.getLocation());
            FxHelper.passiveTrigger(AbilityType.TOMAHAWK, target.getLocation());
            plugin.abilities().markTarget(owner, target);
        }

        void finish() {
            flights.remove(this);
            if (display != null && display.isValid()) {
                FxHelper.burst(display.getLocation(), Particle.POOF, 6, 0.2, 0.02);
                display.remove();
            }
            if (!isCancelled()) cancel();
        }
    }

    @Override
    public String statusText(Player p) {
        Charges c = state(p.getUniqueId());
        return "&7Throws: &6" + c.count + "&7/" + max();
    }

    @Override
    public void shutdown() {
        for (Flight f : new HashSet<>(flights)) f.finish();
        flights.clear();
        charges.clear();
    }
}
