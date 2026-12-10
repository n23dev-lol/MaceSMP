package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.Txt;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Counter to mace players. Passive: smash resistance. Ultimate: a stone ring with no fall distance and no wind charges. */
public class StonewallAbility extends MaceAbility implements Listener {
    private static final class Ring {
        UUID owner;
        Location center;
        double radius;
        long end;
        long start;
        BukkitTask task;
    }

    private final Map<UUID, Ring> rings = new HashMap<>();
    private final BlockData stone = Material.STONE_BRICKS.createBlockData();

    public StonewallAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.STONEWALL);
    }

    /** True when {@code p} is inside an active ring of an owner who does not trust them. */
    public boolean inRing(Player p) {
        for (Ring r : rings.values()) {
            if (affects(r, p)) return true;
        }
        return false;
    }

    private boolean affects(Ring r, Player p) {
        Player owner = Bukkit.getPlayer(r.owner);
        if (owner == null || p.equals(owner) || !plugin.validTarget(owner, p)) return false;
        return inside(r, p.getLocation());
    }

    private boolean inside(Ring r, Location loc) {
        World w = r.center.getWorld();
        return w != null && w.equals(loc.getWorld()) && loc.distanceSquared(r.center) <= r.radius * r.radius;
    }

    // ---------------- passive ----------------

    @Override
    public boolean onIncomingSmash(Player owner, Player attacker, EntityDamageByEntityEvent event) {
        double reduction = Math.max(0.0, Math.min(90.0, cfgD("smash-damage-reduction-percent", 35))) / 100.0;
        event.setDamage(event.getDamage() * (1.0 - reduction));
        attacker.setFallDistance(0f); // no chained smash
        FxHelper.burst(owner.getLocation().add(0, 1, 0), Particle.BLOCK, 30, 0.4, 0.1, stone);
        FxHelper.sound(owner.getLocation(), "block.stone.break", 1.0f, 0.7f);
        FxHelper.sound(owner.getLocation(), "entity.iron_golem.damage", 0.8f, 0.6f);
        plugin.abilities().actionBar(owner, "&8Stonewall &7absorbed " + (int) (reduction * 100) + "% of the smash");
        return false;
    }

    // ---------------- ultimate: stone ring ----------------

    @Override
    public boolean activateUltimate(Player p) {
        if (rings.containsKey(p.getUniqueId())) return false;
        Ring r = new Ring();
        r.owner = p.getUniqueId();
        r.center = p.getLocation().clone();
        r.radius = cfgD("ult-radius", 8.0);
        r.start = System.currentTimeMillis();
        r.end = r.start + ultDurationSeconds() * 1000L;
        rings.put(r.owner, r);

        FxHelper.sound(r.center, "block.stone.break", 1.5f, 0.5f);
        FxHelper.sound(r.center, "entity.iron_golem.repair", 1.2f, 0.5f);
        FxHelper.sound(r.center, "block.anvil.land", 1.0f, 0.8f);
        r.task = new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                tick++;
                runRing(r, tick);
            }
        }.runTaskTimer(plugin, 1L, 1L);
        tell(p, "&8Stone Ring &7- enemies inside gain no fall distance for " + ultDurationSeconds() + "s.");
        return true;
    }

    private void runRing(Ring r, int tick) {
        Player owner = Bukkit.getPlayer(r.owner);
        World w = r.center.getWorld();
        long now = System.currentTimeMillis();
        if (owner == null || !owner.isOnline() || owner.isDead() || w == null || now >= r.end) {
            endRing(r);
            return;
        }
        for (Player t : w.getNearbyPlayers(r.center, r.radius)) {
            if (!affects(r, t)) continue;
            t.setFallDistance(0f);
            if (tick % 10 == 0) t.sendActionBar(Txt.c("&8&lSTONE RING &7- no fall distance, no wind charges"));
        }
        // the walls rise over the first 10 ticks, then stay up
        double maxH = cfgD("ult-ring-height", 3);
        double h = Math.min(maxH, maxH * ((now - r.start) / 500.0));
        if (tick % 3 == 0) {
            int points = 40;
            for (int i = 0; i < points; i++) {
                double a = 2 * Math.PI * i / points;
                double x = Math.cos(a) * r.radius;
                double z = Math.sin(a) * r.radius;
                for (double y = 0; y <= h; y += 1.0) {
                    w.spawnParticle(Particle.BLOCK, r.center.clone().add(x, y + 0.2, z), 1, 0.15, 0.15, 0.15, 0, stone);
                }
            }
        }
    }

    private void endRing(Ring r) {
        if (r == null || rings.get(r.owner) != r) return;
        rings.remove(r.owner);
        if (r.task != null) r.task.cancel();
        if (r.center.getWorld() != null) {
            FxHelper.sound(r.center, "block.stone.break", 1.2f, 0.4f);
            FxHelper.ring(r.center.clone().add(0, 0.3, 0), r.radius, Particle.CLOUD, 40, 0);
        }
    }

    // ---------------- wind charges and launches inside the ring ----------------

    private boolean isWindCharge(Entity e) {
        return e.getType().name().contains("WIND_CHARGE");
    }

    private Ring ringBlocking(Player shooter, Location at) {
        for (Ring r : rings.values()) {
            Player owner = Bukkit.getPlayer(r.owner);
            if (owner == null || shooter.equals(owner) || !plugin.validTarget(owner, shooter)) continue;
            if (inside(r, at)) return r;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (!cfgB("block-wind-charges", true) || !isWindCharge(e.getEntity())) return;
        if (e.getEntity().getShooter() instanceof Player shooter && ringBlocking(shooter, shooter.getLocation()) != null) {
            e.setCancelled(true);
            shooter.sendActionBar(Txt.c("&8Wind charges do nothing inside the Stone Ring"));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(ProjectileHitEvent e) {
        if (!cfgB("block-wind-charges", true) || !isWindCharge(e.getEntity())) return;
        Projectile proj = e.getEntity();
        if (proj.getShooter() instanceof Player shooter && ringBlocking(shooter, proj.getLocation()) != null) {
            e.setCancelled(true);
            proj.remove(); // gone before it can burst
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onVelocity(PlayerVelocityEvent e) {
        Player p = e.getPlayer();
        Vector v = e.getVelocity();
        if (v.getY() > 0.5 && ringBlocking(p, p.getLocation()) != null) {
            e.setVelocity(v.clone().setY(0));
        }
    }

    @Override
    public void onUltimateEnd(Player p) {
        endRing(rings.get(p.getUniqueId()));
    }

    @Override
    public void onRemoved(Player p) {
        endRing(rings.get(p.getUniqueId()));
    }

    @Override
    public String statusText(Player p) {
        return "&7Smash resist: &8-" + (int) cfgD("smash-damage-reduction-percent", 35) + "%";
    }

    @Override
    public void shutdown() {
        for (Ring r : new ArrayList<>(rings.values())) endRing(r);
        rings.clear();
    }
}
