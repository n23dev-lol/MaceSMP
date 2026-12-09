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

    @Override
    public void onHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event, boolean smash) {
        if (!smash) return;
        final Location center = victim.getLocation().clone();
        final boolean ult = plugin.abilities().isUltActive(attacker);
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
                t.setVelocity(pull.normalize().multiply(strength).setY(0.3));
            }
        }

        // damage and explosion run one tick later: never nested inside the damage event
        plugin.later(() -> {
            for (LivingEntity t : targets) {
                if (t.equals(victim) || t.isDead() || !t.isValid()) continue;
                plugin.internalDamage(t, shock, attacker);
            }
            if (ult) explode(attacker, center);
        });
    }

    private void explode(Player owner, Location center) {
        World w = center.getWorld();
        if (w == null) return;
        float power = (float) cfgD("ult-explosion-power", 3.5);
        boolean breakBlocks = cfgB("ult-break-blocks", false);
        plugin.setBlastOwner(owner.getUniqueId());
        try {
            w.createExplosion(center, power, false, breakBlocks);
        } finally {
            plugin.setBlastOwner(null);
        }
        FxHelper.ring(center.clone().add(0, 0.3, 0), 4.0, org.bukkit.Particle.FLAME, 48, 0);
        FxHelper.burst(center, org.bukkit.Particle.EXPLOSION, 5, 1.0, 0);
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
