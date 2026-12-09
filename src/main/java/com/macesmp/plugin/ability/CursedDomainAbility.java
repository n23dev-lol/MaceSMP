package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.Txt;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** SPECIAL (unobtainable). Passive: Curse Marks. Ultimate: Cursed Domain. */
public class CursedDomainAbility extends MaceAbility implements Listener {
    private static final class Mark {
        int stacks;
        long expire;
    }

    private static final class Domain {
        UUID owner;
        Location center;
        double radius;
        long end;
        final Set<UUID> trapped = new HashSet<>();
        final Map<UUID, Location> lastInside = new HashMap<>();
        final Set<UUID> struck = new HashSet<>();
        BukkitTask task;
    }

    private final Map<UUID, Map<UUID, Mark>> marks = new HashMap<>();
    private final Map<UUID, Domain> domains = new HashMap<>();   // owner -> domain
    private final Map<UUID, UUID> trappedBy = new HashMap<>();   // trapped -> owner
    private final Set<UUID> bypass = new HashSet<>();

    public CursedDomainAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.CURSED_DOMAIN);
    }

    public boolean isTrapped(Player p) {
        return trappedBy.containsKey(p.getUniqueId());
    }

    // ---------------- passive: Curse Marks ----------------

    @Override
    public void onHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event, boolean smash) {
        UUID aid = attacker.getUniqueId();
        UUID vid = victim.getUniqueId();
        long now = System.currentTimeMillis();
        Map<UUID, Mark> mine = marks.computeIfAbsent(aid, k -> new HashMap<>());
        Mark mk = mine.get(vid);
        if (mk != null && now > mk.expire) {
            mine.remove(vid);
            mk = null;
        }
        int max = Math.max(1, cfgI("max-marks", 5));
        int stacks = mk == null ? 0 : mk.stacks;

        // more damage per active mark
        if (stacks > 0) {
            event.setDamage(event.getDamage() * (1.0 + cfgD("bonus-damage-per-mark", 0.04) * stacks));
        }

        if (stacks >= max) {
            // 5 marks: consume them for a burst of true damage (attacker keeps credit)
            mine.remove(vid);
            final double burst = cfgD("burst-true-damage", 6.0);
            plugin.later(() -> {
                if (!victim.isDead() && victim.isValid()) plugin.trueDamage(victim, burst, attacker);
            });
            FxHelper.burst(victim.getLocation().add(0, 1, 0), Particle.SOUL_FIRE_FLAME, 40, 0.4, 0.15);
            FxHelper.sound(victim.getLocation(), "entity.wither.hurt", 0.9f, 0.7f);
            plugin.abilities().actionBar(attacker, "&5&lCURSE BURST!");
        } else {
            if (mk == null) mk = new Mark();
            mk.stacks = stacks + 1;
            mk.expire = now + cfgI("mark-expire-seconds", 10) * 1000L;
            mine.put(vid, mk);
            if (mk.stacks >= max) {
                victim.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS,
                        cfgI("slowness-seconds", 4) * 20, cfgI("slowness-amplifier", 1), false, true, true));
                FxHelper.sound(victim.getLocation(), "block.beacon.deactivate", 0.8f, 0.6f);
            }
            indicator(attacker, victim, mk.stacks, max);
        }

        // Domain: the first hit on each trapped enemy cannot be blocked
        Domain d = domains.get(aid);
        if (d != null && d.trapped.contains(vid) && d.struck.add(vid)
                && victim instanceof Player vp && vp.isBlocking()) {
            vp.clearActiveItem();
            vp.setCooldown(Material.SHIELD, cfgI("ult-shield-break-ticks", 100));
            event.setCancelled(true); // the blocked hit is replaced by a full-damage hit
            plugin.internalDamage(vp, event.getDamage(), attacker);
            FxHelper.sound(vp.getLocation(), "item.shield.break", 1.0f, 0.6f);
        }
    }

    private void indicator(Player attacker, LivingEntity victim, int stacks, int max) {
        StringBuilder bar = new StringBuilder("&5Curse Marks &8[");
        for (int i = 0; i < max; i++) bar.append(i < stacks ? "&d■" : "&8■");
        bar.append("&8] &7").append(stacks).append("/").append(max);
        plugin.abilities().actionBar(attacker, bar.toString());
        victim.getWorld().spawnParticle(Particle.DUST, victim.getLocation().add(0, victim.getHeight() + 0.4, 0),
                stacks * 3, 0.25, 0.1, 0.25, 0, new Particle.DustOptions(Color.fromRGB(150, 0, 200), 1.2f));
    }

    // ---------------- ultimate: Cursed Domain ----------------

    @Override
    public boolean activateUltimate(Player p) {
        UUID oid = p.getUniqueId();
        if (domains.containsKey(oid)) return false;
        Domain d = new Domain();
        d.owner = oid;
        d.center = p.getLocation().clone();
        d.radius = cfgD("ult-radius", 16.0);
        d.end = System.currentTimeMillis() + ultDurationSeconds() * 1000L;
        World w = d.center.getWorld();
        if (w == null) return false;

        for (Player t : w.getNearbyPlayers(d.center, d.radius)) {
            if (t.equals(p) || !plugin.validTarget(p, t)) continue;
            d.trapped.add(t.getUniqueId());
            d.lastInside.put(t.getUniqueId(), t.getLocation().clone());
            trappedBy.put(t.getUniqueId(), oid);
            plugin.abilities().endUltimate(t, false); // their active ultimates are cut off
            t.sendActionBar(Txt.c("&5&lYou are trapped in a Cursed Domain!"));
            FxHelper.sound(t.getLocation(), "entity.wither.spawn", 0.7f, 0.5f);
        }
        domains.put(oid, d);

        FxHelper.sound(d.center, "entity.wither.spawn", 1.4f, 0.6f);
        FxHelper.sound(d.center, "block.end_portal.spawn", 1.0f, 0.5f);
        FxHelper.sound(d.center, "entity.warden.sonic_boom", 1.0f, 0.5f);
        new BukkitRunnable() {
            double r = 1.0;

            @Override
            public void run() {
                if (r > d.radius || !domains.containsKey(oid)) {
                    cancel();
                    return;
                }
                FxHelper.dustRing(d.center.clone().add(0, 0.2, 0), r, Color.fromRGB(70, 0, 110), 1.6f, (int) (r * 6), 0);
                r += 1.6;
            }
        }.runTaskTimer(plugin, 0L, 1L);

        d.task = new BukkitRunnable() {
            int tick = 0;

            @Override
            public void run() {
                tick++;
                runDomain(d, tick);
            }
        }.runTaskTimer(plugin, 2L, 2L);
        tell(p, "&5Cursed Domain &7- " + d.trapped.size() + " trapped for " + ultDurationSeconds() + "s.");
        return true;
    }

    private void runDomain(Domain d, int tick) {
        long now = System.currentTimeMillis();
        Player owner = Bukkit.getPlayer(d.owner);
        if (owner == null || !owner.isOnline() || owner.isDead() || now >= d.end) {
            endDomain(d, true);
            return;
        }
        // caster buffs while inside the dome
        if (owner.getWorld().equals(d.center.getWorld())
                && owner.getLocation().distanceSquared(d.center) <= d.radius * d.radius) {
            owner.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 30,
                    cfgI("ult-caster-strength-amplifier", 0), true, false, true));
            owner.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 30,
                    cfgI("ult-caster-speed-amplifier", 1), true, false, true));
        }
        for (UUID tid : new ArrayList<>(d.trapped)) {
            Player t = Bukkit.getPlayer(tid);
            if (t == null || !t.isOnline() || t.isDead()) {
                d.trapped.remove(tid);
                trappedBy.remove(tid);
                continue;
            }
            t.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, 30,
                    cfgI("ult-weakness-amplifier", 0), true, false, true));
            Location loc = t.getLocation();
            if (!loc.getWorld().equals(d.center.getWorld())) continue;
            double dist = loc.distance(d.center);
            if (dist <= d.radius - 0.8) {
                d.lastInside.put(tid, loc.clone());
            } else if (dist > d.radius + 1.2) {
                // escaped (elytra, lag): put them back at the last valid inside position
                Location back = d.lastInside.getOrDefault(tid, d.center).clone();
                back.setYaw(loc.getYaw());
                back.setPitch(loc.getPitch());
                bypass.add(tid);
                try {
                    t.teleport(back);
                } finally {
                    bypass.remove(tid);
                }
                t.setVelocity(new Vector(0, 0, 0));
            } else {
                Vector in = d.center.toVector().subtract(loc.toVector());
                if (in.lengthSquared() > 0.0001) t.setVelocity(in.normalize().multiply(0.55));
            }
            if (tick % 10 == 0) {
                t.sendActionBar(Txt.c("&5Trapped in the Cursed Domain &7- " + Math.max(0, (d.end - now + 999) / 1000) + "s"));
            }
        }
        if (tick % 2 == 0) drawDome(d);
    }

    private void drawDome(Domain d) {
        World w = d.center.getWorld();
        if (w == null) return;
        Particle.DustOptions dark = new Particle.DustOptions(Color.fromRGB(60, 0, 100), 1.7f);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 70; i++) {
            Vector v = new Vector(r.nextGaussian(), r.nextGaussian(), r.nextGaussian());
            if (v.lengthSquared() < 0.0001) continue;
            v.normalize().multiply(d.radius);
            w.spawnParticle(Particle.DUST, d.center.clone().add(v), 1, 0, 0, 0, 0, dark);
        }
        FxHelper.dustRing(d.center.clone().add(0, 0.15, 0), d.radius, Color.fromRGB(120, 0, 160), 1.4f, 48, 0);
        if (r.nextInt(6) == 0) {
            FxHelper.sound(d.center, "ambient.cave", 0.6f, 0.6f);
        }
    }

    private void endDomain(Domain d, boolean notify) {
        if (d == null || domains.get(d.owner) != d) return;
        domains.remove(d.owner);
        if (d.task != null) d.task.cancel();
        for (UUID tid : d.trapped) {
            trappedBy.remove(tid);
            Player t = Bukkit.getPlayer(tid);
            if (t != null && notify) t.sendActionBar(Txt.c("&aThe Cursed Domain dissolves"));
        }
        d.trapped.clear();
        if (notify && d.center.getWorld() != null) {
            FxHelper.sound(d.center, "block.glass.break", 1.4f, 0.5f);
            FxHelper.sound(d.center, "entity.wither.break_block", 0.8f, 0.8f);
            FxHelper.burst(d.center, Particle.SOUL_FIRE_FLAME, 80, d.radius / 3.0, 0.05);
        }
    }

    @Override
    public void onUltimateEnd(Player p) {
        endDomain(domains.get(p.getUniqueId()), true);
    }

    @Override
    public void onRemoved(Player p) {
        endDomain(domains.get(p.getUniqueId()), false);
        marks.remove(p.getUniqueId());
    }

    // ---------------- locks ----------------

    /** No teleporting out of the dome (ender pearls, chorus fruit, commands, other abilities). */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onTeleport(PlayerTeleportEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        UUID owner = trappedBy.get(id);
        if (owner == null || bypass.contains(id)) return;
        Domain d = domains.get(owner);
        if (d == null) return;
        Location to = e.getTo();
        if (to == null || to.getWorld() == null || !to.getWorld().equals(d.center.getWorld())
                || to.distanceSquared(d.center) > (d.radius - 1.0) * (d.radius - 1.0)) {
            e.setCancelled(true);
            e.getPlayer().sendActionBar(Txt.c("&5The domain does not let you leave!"));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        UUID owner = trappedBy.remove(id);
        if (owner != null) {
            Domain d = domains.get(owner);
            if (d != null) d.trapped.remove(id);
        }
        marks.remove(id);
        endDomain(domains.get(id), false);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        UUID id = e.getEntity().getUniqueId();
        UUID owner = trappedBy.remove(id);
        if (owner != null) {
            Domain d = domains.get(owner);
            if (d != null) d.trapped.remove(id);
        }
        endDomain(domains.get(id), true);
    }

    @Override
    public String statusText(Player p) {
        Domain d = domains.get(p.getUniqueId());
        if (d == null) return null;
        return "&5Domain: &d" + Math.max(0, (d.end - System.currentTimeMillis() + 999) / 1000) + "s";
    }

    @Override
    public void shutdown() {
        for (Domain d : new ArrayList<>(domains.values())) endDomain(d, false);
        domains.clear();
        trappedBy.clear();
        marks.clear();
    }
}
