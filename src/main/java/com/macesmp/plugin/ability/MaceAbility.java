package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayList;
import java.util.List;

/** Base class of the 7 abilities. All numbers come from config.yml under abilities.&lt;key&gt;. */
public abstract class MaceAbility {
    protected final MaceSMPPlugin plugin;
    protected final AbilityType type;

    protected MaceAbility(MaceSMPPlugin plugin, AbilityType type) {
        this.plugin = plugin;
        this.type = type;
    }

    public AbilityType type() { return type; }

    // ---------------- config ----------------

    private String path(String key) { return "abilities." + type.key() + "." + key; }
    protected double cfgD(String key, double def) { return plugin.getConfig().getDouble(path(key), def); }
    protected int cfgI(String key, int def) { return plugin.getConfig().getInt(path(key), def); }
    protected boolean cfgB(String key, boolean def) { return plugin.getConfig().getBoolean(path(key), def); }

    public int ultCooldownSeconds() { return cfgI("ult-cooldown", 100); }
    /** 0 = instant ultimate (no active window). */
    public int ultDurationSeconds() { return cfgI("ult-duration", 0); }

    // ---------------- hooks (all optional) ----------------

    /**
     * Starts the ultimate. Return false if it could not start (no target, ...), in which case
     * no cooldown is applied.
     */
    public abstract boolean activateUltimate(Player player);

    /** Owner hit a target (melee or smash). Called after trust checks, before damage is applied. */
    public void onHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event, boolean smash) {}

    /**
     * Owner is the victim of a smash from an untrusted player. Return true if the event was
     * cancelled/handled and no further processing should happen.
     */
    public boolean onIncomingSmash(Player owner, Player attacker, EntityDamageByEntityEvent event) { return false; }

    /** Right click without sneaking while holding the Soulbound Mace. Return true if consumed. */
    public boolean onRightClick(Player player) { return false; }

    /** Runs every 2 ticks for online owners. */
    public void onTick(Player player, boolean ultimateActive) {}

    public void onUltimateEnd(Player player) {}

    public void onConsume(Player player, PlayerItemConsumeEvent event, boolean ultimateActive) {}

    public void onAssigned(Player player) {}

    public void onRemoved(Player player) {}

    /** Short passive status for the action bar, or null. */
    public String statusText(Player player) { return null; }

    public void shutdown() {}

    // ---------------- helpers ----------------

    protected void tell(Player p, String text) {
        plugin.msg(p, text);
    }

    protected List<LivingEntity> targetsNear(Player owner, Location center, double radius) {
        List<LivingEntity> out = new ArrayList<>();
        if (center.getWorld() == null) return out;
        for (LivingEntity le : center.getWorld().getNearbyLivingEntities(center, radius)) {
            if (plugin.validTarget(owner, le)) out.add(le);
        }
        return out;
    }

    /** Marked (recently maced) target, else crosshair target, else nearest valid target. */
    protected LivingEntity findTarget(Player p, double range) {
        return findTarget(p, range, e -> true);
    }

    /** Same search, limited to entities that also pass {@code filter}. */
    protected LivingEntity findTarget(Player p, double range, java.util.function.Predicate<Entity> filter) {
        LivingEntity marked = plugin.abilities().markedTarget(p);
        if (marked != null && marked.getWorld().equals(p.getWorld())
                && marked.getLocation().distanceSquared(p.getLocation()) <= range * range
                && plugin.validTarget(p, marked) && filter.test(marked)) {
            return marked;
        }
        RayTraceResult ray = p.getWorld().rayTraceEntities(p.getEyeLocation(), p.getEyeLocation().getDirection(),
                range, 1.0, e -> e instanceof LivingEntity && plugin.validTarget(p, e) && !e.equals(p) && filter.test(e));
        if (ray != null && ray.getHitEntity() instanceof LivingEntity le) return le;
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : p.getNearbyEntities(range, range, range)) {
            if (!(e instanceof LivingEntity le) || !plugin.validTarget(p, e) || !filter.test(e)) continue;
            double d = le.getLocation().distanceSquared(p.getLocation());
            if (d < bestD && d <= range * range) {
                bestD = d;
                best = le;
            }
        }
        return best;
    }
}
