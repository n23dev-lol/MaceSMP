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
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.entity.ProjectileLaunchEvent;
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
import java.util.List;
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
        List<Vector> shell;
        int cursor;
    }

    private final Map<UUID, Map<UUID, Mark>> marks = new HashMap<>();
    private final Map<UUID, Domain> domains = new HashMap<>();   // owner -> domain
    private final Map<UUID, UUID> trappedBy = new HashMap<>();   // trapped -> owner
    private final Set<UUID> bypass = new HashSet<>();
    private final Map<UUID, Long> lastIndicator = new HashMap<>();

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
            int initial = cfgI("ult-initial-marks", 1);
            if (initial > 0) {
                Mark mk = new Mark();
                mk.stacks = Math.min(Math.max(1, cfgI("max-marks", 5)) - 1, initial);
                mk.expire = d.end + 3000L;
                marks.computeIfAbsent(oid, k -> new HashMap<>()).put(t.getUniqueId(), mk);
            }
            t.sendActionBar(Txt.c("&5&lYou are trapped in a Cursed Domain!"));
            FxHelper.sound(t.getLocation(), "entity.wither.spawn", 0.7f, 0.5f);
        }
        d.shell = buildShell(d.radius);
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
                FxHelper.dustRing(d.center.clone().add(0, 0.2, 0), r, Color.fromRGB(190, 0, 0), 1.6f, Math.min(60, (int) (r * 4)), 0);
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
                    cfgI("ult-weakness-amplifier", 9), true, false, true));
            t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 30,
                    cfgI("ult-slowness-amplifier", 2), true, false, true));
            if (tick % 10 == 1) {
                t.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA,
                        Math.max(3, cfgI("ult-nausea-seconds", 8)) * 20, 0, true, false, true));
            }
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

    /** Wireframe dome (upper hemisphere): latitude rings, meridians and a ground ring. Built once. */
    private List<Vector> buildShell(double radius) {
        List<Vector> pts = new ArrayList<>();
        int rings = 5;
        for (int i = 0; i <= rings; i++) {
            double lat = (Math.PI / 2) * i / (rings + 0.0001);
            double ringR = radius * Math.cos(lat);
            double y = radius * Math.sin(lat);
            int n = Math.max(6, (int) (ringR * 2 * Math.PI / 2.0));
            for (int k = 0; k < n; k++) {
                double a = 2 * Math.PI * k / n;
                pts.add(new Vector(Math.cos(a) * ringR, y, Math.sin(a) * ringR));
            }
        }
        int meridians = 10;
        int steps = Math.max(6, (int) (radius * Math.PI / 2 / 2.0));
        for (int m = 0; m < meridians; m++) {
            double a = 2 * Math.PI * m / meridians;
            for (int k = 1; k <= steps; k++) {
                double lat = (Math.PI / 2) * k / steps;
                pts.add(new Vector(Math.cos(a) * radius * Math.cos(lat), radius * Math.sin(lat),
                        Math.sin(a) * radius * Math.cos(lat)));
            }
        }
        return pts;
    }

    private void drawDome(Domain d) {
        World w = d.center.getWorld();
        if (w == null || d.shell == null || d.shell.isEmpty()) return;
        Particle.DustOptions red = new Particle.DustOptions(Color.fromRGB(200, 0, 0), 1.5f);
        int budget = Math.max(10, Math.min(200, cfgI("dome-particles-per-pass", 80)));
        for (int i = 0; i < budget; i++) {
            Vector v = d.shell.get(d.cursor);
            d.cursor = (d.cursor + 1) % d.shell.size();
            w.spawnParticle(Particle.DUST, d.center.getX() + v.getX(), d.center.getY() + v.getY(),
                    d.center.getZ() + v.getZ(), 1, 0, 0, 0, 0, red);
        }
        if (ThreadLocalRandom.current().nextInt(12) == 0) {
            FxHelper.sound(d.center, "ambient.cave", 0.6f, 0.6f);
        }
    }

    // ---------------- cursed mark indicator ----------------

    @Override
    public void onTick(Player owner, boolean ultimateActive) {
        Map<UUID, Mark> mine = marks.get(owner.getUniqueId());
        if (mine == null || mine.isEmpty()) return;
        long now = System.currentTimeMillis();
        Long last = lastIndicator.get(owner.getUniqueId());
        if (last != null && now - last < 500L) return;
        lastIndicator.put(owner.getUniqueId(), now);
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(190, 0, 40), 1.3f);
        mine.entrySet().removeIf(en -> {
            Mark mk = en.getValue();
            if (now > mk.expire) return true;
            Entity ent = Bukkit.getEntity(en.getKey());
            if (!(ent instanceof LivingEntity le) || le.isDead() || !le.isValid()) return true;
            Location head = le.getLocation().add(0, le.getHeight() + 0.5, 0);
            World w = head.getWorld();
            if (w != null) {
                w.spawnParticle(Particle.DUST, head, 4 + mk.stacks * 2, 0.25, 0.15, 0.25, 0, dust);
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, head, 1, 0.1, 0.05, 0.1, 0.01);
            }
            if (le instanceof Player vp) {
                vp.sendActionBar(Txt.c("&4&l\u2620 &cCursed Mark x" + mk.stacks));
            }
            return false;
        });
    }

    /** Trapped players cannot deal any damage (melee or projectile). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTrappedAttack(EntityDamageByEntityEvent e) {
        if (!cfgB("ult-no-damage", true)) return;
        Entity dmg = e.getDamager();
        if (dmg instanceof Projectile pr && pr.getShooter() instanceof Entity sh) dmg = sh;
        if (dmg instanceof Player p && trappedBy.containsKey(p.getUniqueId())) {
            e.setCancelled(true);
        }
    }

    // ---------------- no wind charges inside the dome ----------------

    private boolean isWindCharge(Entity e) {
        return e.getType().name().contains("WIND_CHARGE");
    }

    /** An active domain around {@code at} whose owner is not {@code shooter} and does not trust them. */
    private Domain hostileDomainAt(Player shooter, Location at) {
        for (Domain d : domains.values()) {
            if (d.center.getWorld() == null || !d.center.getWorld().equals(at.getWorld())) continue;
            if (d.owner.equals(shooter.getUniqueId())) continue;
            if (!trappedBy.containsKey(shooter.getUniqueId()) && plugin.isTrusted(d.owner, shooter)) continue;
            if (d.center.distanceSquared(at) <= d.radius * d.radius) return d;
        }
        return null;
    }

    /** Wind charges cannot be thrown from inside an enemy Cursed Domain (and trapped players can never throw them). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWindLaunch(ProjectileLaunchEvent e) {
        if (!cfgB("ult-block-wind-charges", true) || !isWindCharge(e.getEntity())) return;
        if (!(e.getEntity().getShooter() instanceof Player shooter)) return;
        if (trappedBy.containsKey(shooter.getUniqueId()) || hostileDomainAt(shooter, shooter.getLocation()) != null) {
            e.setCancelled(true);
            shooter.sendActionBar(Txt.c("&5The Cursed Domain stops your wind charges"));
            FxHelper.burst(shooter.getLocation().add(0, 1, 0), Particle.SOUL_FIRE_FLAME, 10, 0.3, 0.02);
        }
    }

    /** Charges thrown from outside that land inside the dome are removed before they burst. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onWindHit(ProjectileHitEvent e) {
        if (!cfgB("ult-block-wind-charges", true) || !isWindCharge(e.getEntity())) return;
        Projectile proj = e.getEntity();
        if (!(proj.getShooter() instanceof Player shooter)) return;
        if (hostileDomainAt(shooter, proj.getLocation()) != null) {
            e.setCancelled(true);
            proj.remove();
            FxHelper.burst(proj.getLocation(), Particle.SOUL_FIRE_FLAME, 10, 0.2, 0.02);
        }
    }

    private void endDomain(Domain d, boolean notify) {
        if (d == null || domains.get(d.owner) != d) return;
        domains.remove(d.owner);
        if (d.task != null) d.task.cancel();
        for (UUID tid : d.trapped) {
            trappedBy.remove(tid);
            Player t = Bukkit.getPlayer(tid);
            if (t != null) {
                t.removePotionEffect(PotionEffectType.NAUSEA);
                t.removePotionEffect(PotionEffectType.WEAKNESS);
                t.removePotionEffect(PotionEffectType.SLOWNESS);
                if (notify) t.sendActionBar(Txt.c("&aThe Cursed Domain dissolves"));
            }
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
