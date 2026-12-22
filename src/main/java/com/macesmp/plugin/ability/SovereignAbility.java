package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.Txt;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.EnderPearl;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerBucketEmptyEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** SPECIAL (unobtainable). Passive: Temporal Drag. Ultimate: Time Stop. */
public class SovereignAbility extends MaceAbility implements Listener {
    private static final class Frozen {
        final Location lock;
        final long until;

        Frozen(Location lock, long until) {
            this.lock = lock;
            this.until = until;
        }
    }

    private final Map<UUID, Frozen> frozen = new HashMap<>();
    private final Map<UUID, Long> lastFrozenEnd = new HashMap<>();
    private final Set<UUID> bypass = new HashSet<>();
    private BukkitTask task;
    private int fxCounter = 0;

    public SovereignAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.SOVEREIGN);
    }

    public boolean isFrozen(Player p) {
        return frozen.containsKey(p.getUniqueId());
    }

    // ---------------- passive: Temporal Drag ----------------

    @Override
    public void onTick(Player p, boolean ultimateActive) {
        double radius = cfgD("passive-radius", 5.5);
        int amp = cfgI("passive-slowness-amplifier", 0);
        for (Player t : p.getWorld().getNearbyPlayers(p.getLocation(), radius)) {
            if (t.equals(p) || !plugin.validTarget(p, t)) continue;
            PotionEffect cur = t.getPotionEffect(PotionEffectType.SLOWNESS);
            if (cur == null || cur.getDuration() < 12 || cur.getAmplifier() < amp) {
                t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30, amp, true, false, false));
            }
        }
        if (++fxCounter % 6 == 0) {
            FxHelper.ring(p.getLocation().add(0, 0.1, 0), radius, Particle.END_ROD, 14, 0);
            FxHelper.burst(p.getLocation().add(0, 1, 0), Particle.ENCHANT, 6, 0.6, 0.3);
        }
    }

    // ---------------- ultimate: Time Stop ----------------

    @Override
    public boolean activateUltimate(Player p) {
        double radius = cfgD("ult-radius", 18.0);
        int ticks = cfgI("ult-freeze-ticks", 140);
        long capMs = cfgI("freeze-target-cooldown-seconds", 20) * 1000L;
        long now = System.currentTimeMillis();
        java.util.List<Player> targets = new ArrayList<>();
        for (Player t : p.getWorld().getNearbyPlayers(p.getLocation(), radius)) {
            if (t.equals(p) || !plugin.validTarget(p, t) || isFrozen(t)) continue;
            if (now < lastFrozenEnd.getOrDefault(t.getUniqueId(), 0L) + capMs) continue; // per-target cap
            targets.add(t);
        }
        if (targets.isEmpty()) {
            tell(p, "&cNo eligible targets in range.");
            return false;
        }
        for (Player t : targets) freeze(t, ticks, now);
        ensureTask();

        Location c = p.getLocation();
        FxHelper.sound(c, "block.bell.use", 1.5f, 0.5f);
        FxHelper.sound(c, "entity.warden.sonic_boom", 1.0f, 1.4f);
        FxHelper.sound(c, "block.end_portal.spawn", 0.8f, 1.8f);
        new BukkitRunnable() {
            double r = 1.0;

            @Override
            public void run() {
                if (r > radius || !p.isOnline()) {
                    cancel();
                    return;
                }
                FxHelper.ring(c.clone().add(0, 0.2, 0), r, Particle.END_ROD, (int) (r * 6), 0);
                FxHelper.ring(c.clone().add(0, 1.5, 0), r, Particle.REVERSE_PORTAL, (int) (r * 4), 0);
                r += 1.5;
            }
        }.runTaskTimer(plugin, 0L, 1L);
        tell(p, "&fTime Stop &7- " + targets.size() + " target(s) frozen.");
        return true;
    }

    private void freeze(Player t, int ticks, long now) {
        long until = now + ticks * 50L;
        frozen.put(t.getUniqueId(), new Frozen(t.getLocation().clone(), until));
        lastFrozenEnd.put(t.getUniqueId(), until);
        t.setVelocity(new Vector(0, 0, 0));
        t.setSprinting(false);
        if (t.isGliding()) t.setGliding(false);
        t.showTitle(Title.title(Txt.c("&b&lTIME STOPPED"), Txt.c("&7You cannot move"),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(1200), Duration.ofMillis(300))));
        FxHelper.sound(t.getLocation(), "block.beacon.deactivate", 1.0f, 0.5f);
    }

    private void unfreeze(UUID id, boolean notify) {
        unfreeze(id, notify, false);
    }

    /** @param slow apply the post-freeze Slowness (only when the freeze ran out normally) */
    private void unfreeze(UUID id, boolean notify, boolean slow) {
        Frozen f = frozen.remove(id);
        if (f == null) return;
        Player t = Bukkit.getPlayer(id);
        if (t != null && notify) {
            t.sendActionBar(Txt.c("&aTime flows again"));
            FxHelper.sound(t.getLocation(), "block.beacon.activate", 0.8f, 1.6f);
        }
        if (t != null && slow && t.isOnline() && !t.isDead()) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                    cfgI("post-freeze-slowness-seconds", 6) * 20, cfgI("post-freeze-slowness-amplifier", 2), false, true, true));
        }
    }

    private void ensureTask() {
        if (task != null) return;
        task = new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                tick++;
                long now = System.currentTimeMillis();
                for (UUID id : new ArrayList<>(frozen.keySet())) {
                    Frozen f = frozen.get(id);
                    Player t = Bukkit.getPlayer(id);
                    if (f == null) continue;
                    if (t == null || !t.isOnline() || t.isDead() || now >= f.until) {
                        unfreeze(id, true, now >= f.until);
                        continue;
                    }
                    t.setVelocity(new Vector(0, 0, 0));
                    if (t.getLocation().distanceSquared(f.lock) > 0.04) {
                        bypass.add(id);
                        try {
                            Location back = f.lock.clone();
                            back.setYaw(t.getLocation().getYaw());
                            back.setPitch(t.getLocation().getPitch());
                            t.teleport(back);
                        } finally {
                            bypass.remove(id);
                        }
                    }
                    if (tick % 4 == 0) drawClock(t, f, now);
                    if (tick % 10 == 0) {
                        long left = (f.until - now + 999) / 1000;
                        t.sendActionBar(Txt.c("&b&lTIME STOPPED &7- " + left + "s"));
                    }
                }
                if (frozen.isEmpty()) {
                    cancel();
                    task = null;
                }
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Clock face above the frozen player with a sweeping hand. */
    private void drawClock(Player t, Frozen f, long now) {
        Location top = t.getLocation().add(0, 2.6, 0);
        FxHelper.ring(top, 0.5, Particle.END_ROD, 12, 0);
        double angle = ((now % 2000L) / 2000.0) * Math.PI * 2;
        for (double d = 0.1; d < 0.5; d += 0.1) {
            top.getWorld().spawnParticle(Particle.ENCHANT, top.clone().add(Math.cos(angle) * d, 0, Math.sin(angle) * d), 1, 0, 0, 0, 0);
        }
    }

    // ---------------- locks ----------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onMove(PlayerMoveEvent e) {
        Frozen f = frozen.get(e.getPlayer().getUniqueId());
        if (f == null || e.getTo() == null) return;
        Location from = e.getFrom();
        Location to = e.getTo();
        if (from.getX() != to.getX() || from.getY() != to.getY() || from.getZ() != to.getZ()) {
            Location lock = f.lock.clone();
            lock.setYaw(to.getYaw());
            lock.setPitch(to.getPitch());
            e.setTo(lock);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTeleport(PlayerTeleportEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        if (frozen.containsKey(id) && !bypass.contains(id)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPearl(ProjectileLaunchEvent e) {
        if (e.getEntity() instanceof EnderPearl pearl && pearl.getShooter() instanceof Player p && isFrozen(p)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        if (e.getItem().getType() == Material.CHORUS_FRUIT && isFrozen(e.getPlayer())) e.setCancelled(true);
    }

    /** Time Stop: a frozen player cannot place anything (no cobweb bubbles, water, boats, crystals, ...). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isFrozen(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(Txt.c("&bTime is stopped - you cannot place anything"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBucket(PlayerBucketEmptyEvent e) {
        if (isFrozen(e.getPlayer())) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(Txt.c("&bTime is stopped - you cannot place anything"));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPlace(EntityPlaceEvent e) {
        if (e.getPlayer() != null && isFrozen(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        unfreeze(e.getPlayer().getUniqueId(), false);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        unfreeze(e.getEntity().getUniqueId(), false);
    }

    @Override
    public boolean onRightClick(Player p) {
        return false;
    }

    @Override
    public String statusText(Player p) {
        return "&7Drag radius: &f" + (int) cfgD("passive-radius", 5.5);
    }

    @Override
    public void shutdown() {
        for (UUID id : new ArrayList<>(frozen.keySet())) unfreeze(id, false);
        frozen.clear();
        lastFrozenEnd.clear();
        if (task != null) {
            task.cancel();
            task = null;
        }
    }
}
