package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public class TeleportAbility extends MaceAbility {
    private final Map<UUID, UUID> ultTarget = new HashMap<>();
    private final Map<UUID, Boolean> wasAirborne = new HashMap<>();
    private final Map<UUID, Long> lastUltTeleport = new HashMap<>();

    public TeleportAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.TELEPORT);
    }

    // ---------------- passive ----------------

    @Override
    public boolean onIncomingSmash(Player owner, Player attacker, EntityDamageByEntityEvent event) {
        if (plugin.abilities().passiveRemainingMs(owner) > 0) return false;
        if (plugin.abilities().isTeleportLocked(owner)) return false; // frozen or trapped in a domain
        Location dest = findBlinkSpot(owner, attacker);
        if (dest == null) return false;

        Location from = owner.getLocation();
        event.setCancelled(true);
        FxHelper.passiveTrigger(AbilityType.TELEPORT, from);
        Location facing = dest.clone();
        facing.setDirection(attacker.getLocation().toVector().subtract(dest.toVector()).setY(0));
        owner.teleport(facing);
        owner.setFallDistance(0f);
        FxHelper.passiveTrigger(AbilityType.TELEPORT, dest);
        plugin.abilities().setPassiveCooldown(owner, cfgD("passive-cooldown", 20));
        plugin.abilities().actionBar(owner, "&5Blinked away!");
        return true;
    }

    /** 3-4 blocks behind / beside the attacker using horizontal (yaw only) directions. */
    private Location findBlinkSpot(Player owner, Player attacker) {
        World w = attacker.getWorld();
        double yaw = Math.toRadians(attacker.getLocation().getYaw());
        // forward vector from yaw only (never from pitch)
        double fx = -Math.sin(yaw);
        double fz = Math.cos(yaw);
        double min = cfgD("min-distance", 3.0);
        double max = Math.max(min, cfgD("max-distance", 4.0));
        double[] angles = {180, 135, 225, 90, 270};
        for (double deg : angles) {
            double rad = Math.toRadians(deg);
            double dx = fx * Math.cos(rad) - fz * Math.sin(rad);
            double dz = fx * Math.sin(rad) + fz * Math.cos(rad);
            double dist = min + ThreadLocalRandom.current().nextDouble() * (max - min);
            double x = attacker.getLocation().getX() + dx * dist;
            double z = attacker.getLocation().getZ() + dz * dist;
            Location spot = groundAt(w, x, z, attacker.getLocation().getBlockY() + 2);
            if (spot != null && Math.abs(spot.getY() - owner.getLocation().getY()) <= 30.0) return spot;
        }
        return null;
    }

    /** Scans down from startY for a standing spot (2 free blocks over a solid block). */
    private Location groundAt(World w, double x, double z, int startY) {
        int bx = (int) Math.floor(x);
        int bz = (int) Math.floor(z);
        int minY = Math.max(w.getMinHeight() + 1, startY - 28);
        for (int y = startY; y >= minY; y--) {
            Block feet = w.getBlockAt(bx, y, bz);
            Block head = w.getBlockAt(bx, y + 1, bz);
            Block below = w.getBlockAt(bx, y - 1, bz);
            if (feet.isPassable() && !feet.isLiquid() && head.isPassable() && !head.isLiquid()
                    && below.getType().isSolid() && below.getType() != Material.MAGMA_BLOCK) {
                Location loc = new Location(w, bx + 0.5, y, bz + 0.5);
                return w.getWorldBorder().isInside(loc) ? loc : null;
            }
        }
        return null;
    }

    // ---------------- ultimate ----------------

    @Override
    public boolean activateUltimate(Player p) {
        if (plugin.abilities().isTeleportLocked(p)) {
            tell(p, "&cYou cannot teleport right now.");
            return false;
        }
        LivingEntity target = findTarget(p, cfgD("ult-range", 40.0), e -> e instanceof Player);
        if (target == null) {
            tell(p, "&cNo player in range.");
            return false;
        }
        if (!teleportAbove(p, target)) {
            tell(p, "&cNo room above the target.");
            return false;
        }
        ultTarget.put(p.getUniqueId(), target.getUniqueId());
        wasAirborne.put(p.getUniqueId(), true);
        return true;
    }

    private boolean teleportAbove(Player p, LivingEntity target) {
        World w = target.getWorld();
        Location base = target.getLocation();
        int height = (int) Math.max(1, Math.round(cfgD("ult-height", 4.0)));
        for (int h = height; h >= 1; h--) {
            Block a = w.getBlockAt(base.getBlockX(), base.getBlockY() + h, base.getBlockZ());
            Block b = w.getBlockAt(base.getBlockX(), base.getBlockY() + h + 1, base.getBlockZ());
            if (a.isPassable() && b.isPassable() && !a.isLiquid()) {
                Location dest = new Location(w, base.getX(), base.getY() + h, base.getZ(), p.getLocation().getYaw(), 80f);
                FxHelper.passiveTrigger(AbilityType.TELEPORT, p.getLocation());
                p.teleport(dest);
                p.setFallDistance(0f);
                p.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
                FxHelper.passiveTrigger(AbilityType.TELEPORT, dest);
                lastUltTeleport.put(p.getUniqueId(), System.currentTimeMillis());
                // high Slowness so the target cannot sprint away during the smash combo
                target.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.SLOWNESS,
                        cfgI("ult-slowness-seconds", 6) * 20, cfgI("ult-slowness-amplifier", 2), false, true, true));
                return true;
            }
        }
        return false;
    }

    @Override
    public void onTick(Player p, boolean ultimateActive) {
        UUID id = p.getUniqueId();
        if (!ultimateActive) {
            if (ultTarget.containsKey(id)) cleanup(id);
            return;
        }
        boolean air = !p.isOnGround();
        boolean was = wasAirborne.getOrDefault(id, false);
        wasAirborne.put(id, air);
        if (!was || air) return; // only react to a landing

        long delay = cfgI("ult-retarget-delay-ticks", 20) * 50L;
        if (System.currentTimeMillis() - lastUltTeleport.getOrDefault(id, 0L) < delay) return;

        double range = cfgD("ult-range", 40.0);
        LivingEntity target = null;
        UUID tid = ultTarget.get(id);
        if (tid != null) {
            org.bukkit.entity.Entity e = org.bukkit.Bukkit.getEntity(tid);
            if (e instanceof LivingEntity le && plugin.validTarget(p, le) && le.getWorld().equals(p.getWorld())
                    && le.getLocation().distanceSquared(p.getLocation()) <= range * range) {
                target = le;
            }
        }
        if (target == null) target = findTarget(p, range, e -> e instanceof Player);
        if (target != null && teleportAbove(p, target)) {
            ultTarget.put(id, target.getUniqueId());
            wasAirborne.put(id, true);
        }
    }

    @Override
    public void onUltimateEnd(Player p) {
        cleanup(p.getUniqueId());
    }

    @Override
    public void onRemoved(Player p) {
        cleanup(p.getUniqueId());
    }

    private void cleanup(UUID id) {
        ultTarget.remove(id);
        wasAirborne.remove(id);
        lastUltTeleport.remove(id);
    }

    @Override
    public String statusText(Player p) {
        long rem = plugin.abilities().passiveRemainingMs(p);
        return rem > 0 ? "&7Blink: &c" + (rem + 999) / 1000 + "s" : "&7Blink: &aready";
    }

    @Override
    public void shutdown() {
        ultTarget.clear();
        wasAirborne.clear();
        lastUltTeleport.clear();
    }
}
