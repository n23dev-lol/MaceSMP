package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.List;

public class BlastAbility extends MaceAbility {
    public BlastAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.BLAST);
    }

    /** Keeps enemies grounded: removes horizontal and upward velocity, still lets them fall. */
    private void ground(List<LivingEntity> list) {
        for (LivingEntity t : list) {
            if (t.isDead() || !t.isValid()) continue;
            Vector v = t.getVelocity();
            t.setVelocity(new Vector(0, Math.min(0.0, v.getY()), 0));
        }
    }

    @Override
    public void onHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event, boolean smash) {
        if (!smash) return;
        final Location center = victim.getLocation().clone();
        final boolean ult = plugin.abilities().isUltActive(attacker);
        final boolean noKnockback = ult && cfgB("ult-no-knockback", true);
        final double radius = cfgD("pull-radius", 5.0);
        final double strength = cfgD("pull-strength", 0.9);
        final int slowTicks = cfgI("slowness-seconds", 4) * 20;
        final double shock = ult ? cfgD("ult-shock-damage", 6.0) : cfgD("shock-damage", 4.0);

        FxHelper.passiveTrigger(AbilityType.BLAST, center);
        List<LivingEntity> targets = targetsNear(attacker, center, radius);
        for (LivingEntity t : targets) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, 1, false, true, true));
            if (t.equals(victim)) continue;
            Vector pull = center.toVector().subtract(t.getLocation().toVector());
            if (pull.lengthSquared() > 0.01) {
                // during the ultimate the pull stays flat so nobody is launched upward
                t.setVelocity(pull.normalize().multiply(strength).setY(noKnockback ? 0.0 : 0.3));
            }
        }

        // damage and explosion run one tick later: never nested inside the damage event
        plugin.later(() -> {
            if (noKnockback) {
                // smash knockback has been applied by now: cancel it for the victim and bystanders
                targets.add(victim);
                ground(targets);
            }
            for (LivingEntity t : targets) {
                if (t.equals(victim) || t.isDead() || !t.isValid()) continue;
                plugin.internalDamage(t, shock, attacker);
            }
            if (ult) explode(attacker, center, noKnockback);
        });
        if (noKnockback) {
            // also catch the knockback that vanilla applies right after this event
            plugin.later(() -> plugin.later(() -> {
                List<LivingEntity> all = new java.util.ArrayList<>(targets);
                all.add(victim);
                ground(all);
            }));
        }
    }

    private void explode(Player owner, Location center, boolean noKnockback) {
        World w = center.getWorld();
        if (w == null) return;
        float power = (float) cfgD("ult-explosion-power", 3.5);
        boolean breakBlocks = cfgB("ult-break-blocks", false);
        double reach = power * 2.0 + 2.0;
        // everyone the explosion can push: enemies get grounded afterwards, the caster keeps their velocity
        List<LivingEntity> enemies = targetsNear(owner, center, reach);
        Vector casterBefore = owner.getVelocity().clone();
        plugin.setBlastOwner(owner.getUniqueId());
        try {
            w.createExplosion(center, power, false, breakBlocks);
        } finally {
            plugin.setBlastOwner(null);
        }
        if (noKnockback) ground(enemies);
        if (owner.isOnline() && !owner.isDead()) owner.setVelocity(casterBefore); // no self-knockback
        FxHelper.ring(center.clone().add(0, 0.3, 0), 4.0, org.bukkit.Particle.FLAME, 48, 0);
        FxHelper.burst(center, org.bukkit.Particle.EXPLOSION, 5, 1.0, 0);
        if (noKnockback) {
            plugin.later(() -> ground(enemies));
        }
    }

    @Override
    public boolean activateUltimate(Player p) {
        tell(p, "&cBlast Ultimate &7- your next smashes detonate for " + ultDurationSeconds() + "s!");
        return true;
    }

    @Override
    public String statusText(Player p) {
        return "&7Smash: &cpull + slow";
    }
}
