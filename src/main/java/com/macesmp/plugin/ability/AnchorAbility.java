package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.Txt;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.entity.Projectile;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Counter to mace players. Passive: no upward launches nearby. Ultimate: gravity field. */
public class AnchorAbility extends MaceAbility implements Listener {
    private static final class Field {
        UUID owner;
        Location center;
        double radius;
        long end;
        BukkitTask task;
    }

    private final Map<UUID, Long> seen = new HashMap<>();      // owners ticking right now (passive)
    private final Map<UUID, Field> fields = new HashMap<>();   // active gravity fields
    private int fxCounter = 0;

    public AnchorAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.ANCHOR);
    }

    /** True when {@code p} is inside an active gravity field of an owner who does not trust them. */
    public boolean inField(Player p) {
        for (Field f : fields.values()) {
            if (affects(f, p)) return true;
        }
        return false;
    }

    private boolean affects(Field f, Player p) {
        Player owner = Bukkit.getPlayer(f.owner);
        if (owner == null || p.equals(owner) || !plugin.validTarget(owner, p)) return false;
        World w = f.center.getWorld();
        return w != null && w.equals(p.getWorld()) && p.getLocation().distanceSquared(f.center) <= f.radius * f.radius;
    }

    // ---------------- passive ----------------

    @Override
    public void onTick(Player owner, boolean ultimateActive) {
        seen.put(owner.getUniqueId(), System.currentTimeMillis());
        double radius = cfgD("passive-radius", 6.0);
        if (cfgB("disable-elytra-near", false)) {
            for (Player t : owner.getWorld().getNearbyPlayers(owner.getLocation(), radius)) {
                if (!t.equals(owner) && plugin.validTarget(owner, t) && t.isGliding()) t.setGliding(false);
            }
        }
        if (++fxCounter % 8 == 0) {
            FxHelper.dustRing(owner.getLocation().add(0, 0.1, 0), radius, Color.fromRGB(40, 90, 120), 1.0f, 16, 0);
        }
    }

    // ---------------- passive: wind charges of enemies do nothing near an Anchor ----------------

    private boolean isWindCharge(org.bukkit.entity.Entity e) {
        return e.getType().name().contains("WIND_CHARGE");
    }

    /** The Anchor owner (if any) within passive-radius of {@code at} who does not trust {@code shooter}. */
    private Player anchorNear(Player shooter, Location at) {
        long now = System.currentTimeMillis();
        double radius = cfgD("passive-radius", 6.0);
        for (Map.Entry<UUID, Long> en : seen.entrySet()) {
            if (now - en.getValue() > 600L) continue;
            Player owner = Bukkit.getPlayer(en.getKey());
            if (owner == null || owner.isDead() || shooter.equals(owner) || !plugin.validTarget(owner, shooter)) continue;
            if (!owner.getWorld().equals(at.getWorld())) continue;
            if (owner.getLocation().distanceSquared(at) <= radius * radius) return owner;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWindLaunch(ProjectileLaunchEvent e) {
        if (!cfgB("block-wind-charges", true) || !isWindCharge(e.getEntity())) return;
        if (!(e.getEntity().getShooter() instanceof Player shooter)) return;
        Player owner = anchorNear(shooter, shooter.getLocation());
        if (owner != null) {
            e.setCancelled(true);
            shooter.sendActionBar(Txt.c("&3" + owner.getName() + "'s Anchor stops your wind charges"));
            FxHelper.burst(shooter.getLocation().add(0, 1, 0), Particle.CLOUD, 10, 0.3, 0.02);
        }
    }

    /** Charges thrown from outside that land near an Anchor are removed before they burst. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWindHit(ProjectileHitEvent e) {
        if (!cfgB("block-wind-charges", true) || !isWindCharge(e.getEntity())) return;
        Projectile proj = e.getEntity();
        if (!(proj.getShooter() instanceof Player shooter)) return;
        if (anchorNear(shooter, proj.getLocation()) != null) {
            e.setCancelled(true);
            proj.remove();
            FxHelper.burst(proj.getLocation(), Particle.CLOUD, 10, 0.2, 0.02);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onVelocity(PlayerVelocityEvent e) {
        Player p = e.getPlayer();
        Vector v = e.getVelocity().clone();
        boolean changed = false;

        // gravity field: nothing goes up
        for (Field f : fields.values()) {
            if (affects(f, p) && v.getY() > 0.05) {
                v.setY(0);
                changed = true;
            }
        }

        // passive: wind charge boosts and other big upward launches near an Anchor
        long now = System.currentTimeMillis();
        double radius = cfgD("passive-radius", 6.0);
        double threshold = cfgD("launch-threshold", 0.5);
        double mult = cfgD("passive-knockback-multiplier", 1.0);
        for (Map.Entry<UUID, Long> en : seen.entrySet()) {
            if (now - en.getValue() > 600L) continue;
            Player owner = Bukkit.getPlayer(en.getKey());
            if (owner == null || owner.isDead() || p.equals(owner) || !plugin.validTarget(owner, p)) continue;
            if (!owner.getWorld().equals(p.getWorld())
                    || owner.getLocation().distanceSquared(p.getLocation()) > radius * radius) continue;
            if (v.getY() > threshold) {
                v.setY(0);
                changed = true;
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, cfgI("slowness-seconds", 3) * 20,
                        cfgI("slowness-amplifier", 0), false, true, true));
                FxHelper.burst(p.getLocation().add(0, 0.2, 0), Particle.CLOUD, 12, 0.3, 0.02);
                FxHelper.sound(p.getLocation(), "block.anvil.land", 0.6f, 0.6f);
                owner.sendActionBar(Txt.c("&3Anchor &7held " + p.getName() + " down"));
            }
            if (mult != 1.0) {
                v.setX(v.getX() * mult);
                v.setZ(v.getZ() * mult);
                changed = true;
            }
        }
        if (changed) e.setVelocity(v);
    }

    // ---------------- ultimate: gravity field ----------------

    @Override
    public boolean activateUltimate(Player p) {
        if (fields.containsKey(p.getUniqueId())) return false;
        Field f = new Field();
        f.owner = p.getUniqueId();
        f.center = p.getLocation().clone();
        f.radius = cfgD("ult-radius", 12.0);
        f.end = System.currentTimeMillis() + ultDurationSeconds() * 1000L;
        fields.put(f.owner, f);

        FxHelper.sound(f.center, "block.anvil.land", 1.4f, 0.5f);
        FxHelper.sound(f.center, "entity.warden.heartbeat", 1.2f, 0.6f);
        FxHelper.sound(f.center, "block.beacon.ambient", 1.0f, 0.5f);
        f.task = new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                tick++;
                runField(f, tick);
            }
        }.runTaskTimer(plugin, 1L, 1L);
        tell(p, "&3Gravity Field &7- enemies are pulled down for " + ultDurationSeconds() + "s.");
        return true;
    }

    private void runField(Field f, int tick) {
        Player owner = Bukkit.getPlayer(f.owner);
        World w = f.center.getWorld();
        if (owner == null || !owner.isOnline() || owner.isDead() || w == null || System.currentTimeMillis() >= f.end) {
            endField(f);
            return;
        }
        double pull = cfgD("ult-pull-down-speed", 1.0);
        int jumpAmp = cfgI("ult-jump-block-amplifier", 128);
        for (Player t : w.getNearbyPlayers(f.center, f.radius)) {
            if (!affects(f, t)) continue;
            t.setFallDistance(0f); // no fall distance = no smash bonus
            if (t.isGliding()) t.setGliding(false);
            if (!t.isOnGround()) {
                Vector v = t.getVelocity();
                t.setVelocity(new Vector(v.getX() * 0.5, -Math.abs(pull), v.getZ() * 0.5));
            }
            PotionEffect cur = t.getPotionEffect(PotionEffectType.JUMP_BOOST);
            if (cur == null || cur.getDuration() < 6) {
                t.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 12, jumpAmp, true, false, false));
            }
            if (tick % 10 == 0) t.sendActionBar(Txt.c("&3&lGRAVITY FIELD &7- you cannot leave the ground"));
        }
        if (tick % 3 == 0) {
            FxHelper.dustRing(f.center.clone().add(0, 0.15, 0), f.radius, Color.fromRGB(30, 80, 130), 1.5f, 56, 0);
            for (int i = 0; i < 14; i++) {
                double a = Math.random() * Math.PI * 2;
                double r = Math.random() * f.radius;
                Location top = f.center.clone().add(Math.cos(a) * r, 3 + Math.random() * 3, Math.sin(a) * r);
                w.spawnParticle(Particle.SMOKE, top, 0, 0, -0.8, 0, 1.0);
            }
        }
    }

    private void endField(Field f) {
        if (f == null || fields.get(f.owner) != f) return;
        fields.remove(f.owner);
        if (f.task != null) f.task.cancel();
        World w = f.center.getWorld();
        if (w == null) return;
        int jumpAmp = cfgI("ult-jump-block-amplifier", 128);
        for (Player t : new ArrayList<>(w.getNearbyPlayers(f.center, f.radius + 4))) {
            PotionEffect cur = t.getPotionEffect(PotionEffectType.JUMP_BOOST);
            if (cur != null && cur.getAmplifier() == jumpAmp) t.removePotionEffect(PotionEffectType.JUMP_BOOST);
        }
        FxHelper.sound(f.center, "block.beacon.deactivate", 1.0f, 0.6f);
    }

    @Override
    public void onUltimateEnd(Player p) {
        endField(fields.get(p.getUniqueId()));
    }

    @Override
    public void onRemoved(Player p) {
        endField(fields.get(p.getUniqueId()));
        seen.remove(p.getUniqueId());
    }

    @Override
    public String statusText(Player p) {
        return "&7Air: &3locked within " + (int) cfgD("passive-radius", 6.0) + " blocks";
    }

    @Override
    public void shutdown() {
        for (Field f : new ArrayList<>(fields.values())) endField(f);
        fields.clear();
        seen.clear();
    }
}
