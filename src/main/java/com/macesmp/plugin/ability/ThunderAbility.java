package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class ThunderAbility extends MaceAbility {
    private final Map<UUID, Long> lastUltStrike = new HashMap<>();
    private final Map<UUID, Long> lastSwing = new HashMap<>();   // only used if the attack cooldown API is missing
    private static final long FALLBACK_COOLDOWN_MS = 1700L;     // Mace attack speed 0.6 = about 1.67s
    private Method cooldownMethod;
    private boolean cooldownTakesFloat;
    private boolean cooldownLookedUp;
    private boolean warnedFallback;

    public ThunderAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.THUNDER);
    }

    @Override
    public void onHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event, boolean smash) {
        PlayerData pd = plugin.data().get(attacker.getUniqueId());
        if (pd == null) return;
        boolean ult = plugin.abilities().isUltActive(attacker);
        boolean sweep = event.getCause() == EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK;

        if (ult) {
            double bonus = cfgD("ult-melee-bonus-percent", 15) / 100.0;
            event.setDamage(event.getDamage() * (1.0 + bonus));
            if (sweep) return;
            if (!cooldownReady(attacker)) return; // spam clicking never calls lightning
            long now = System.currentTimeMillis();
            long throttle = cfgI("ult-hit-throttle-ticks", 4) * 50L;
            if (now - lastUltStrike.getOrDefault(attacker.getUniqueId(), 0L) >= throttle) {
                lastUltStrike.put(attacker.getUniqueId(), now);
                strike(attacker, victim, cfgD("ult-strike-damage", 3.0), false);
            }
            return;
        }

        if (sweep) return;
        if (!cooldownReady(attacker)) return; // only fully recharged hits count towards the strike
        int every = Math.max(1, cfgI("every-nth-hit", 4));
        pd.thunderHits++;
        if (pd.thunderHits >= every) {
            pd.thunderHits = 0;
            strike(attacker, victim, cfgD("true-damage", 3.0), true);
        }
    }

    /**
     * True when the weapon's attack cooldown is completely recharged at the moment of the hit. Read through
     * reflection so a different server version can never break the build. The damage event fires before the
     * server resets the cooldown, so this is the charge the swing actually had.
     */
    private boolean cooldownReady(Player p) {
        if (!cooldownLookedUp) {
            cooldownLookedUp = true;
            try {
                cooldownMethod = Player.class.getMethod("getCooledAttackStrength", float.class);
                cooldownTakesFloat = true;
            } catch (NoSuchMethodException e1) {
                try {
                    cooldownMethod = Player.class.getMethod("getAttackCooldown");
                } catch (NoSuchMethodException e2) {
                    cooldownMethod = null;
                }
            }
        }
        if (cooldownMethod != null) {
            try {
                Object v = cooldownTakesFloat ? cooldownMethod.invoke(p, 0.5f) : cooldownMethod.invoke(p);
                return v instanceof Number n && n.floatValue() >= 0.99f;
            } catch (ReflectiveOperationException | RuntimeException ex) {
                cooldownMethod = null;
            }
        }
        if (!warnedFallback) {
            warnedFallback = true;
            plugin.getLogger().warning("Attack cooldown API not found: Thunder uses a fixed 1.7s timer between hits instead.");
        }
        long now = System.currentTimeMillis();
        Long last = lastSwing.put(p.getUniqueId(), now);
        return last == null || now - last >= FALLBACK_COOLDOWN_MS;
    }

    /** Lightning visual (no fire, no vanilla damage) plus deferred true damage. */
    private void strike(Player attacker, LivingEntity victim, double damage, boolean glowing) {
        victim.getWorld().strikeLightningEffect(victim.getLocation());
        FxHelper.passiveTrigger(AbilityType.THUNDER, victim.getLocation());
        if (glowing) {
            victim.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING,
                    cfgI("glowing-seconds", 6) * 20, 0, false, false, true));
        }
        // deferred so we never apply damage from inside the damage event that triggered us
        plugin.later(() -> {
            if (!victim.isDead() && victim.isValid()) plugin.trueDamage(victim, damage, attacker);
        });
    }

    @Override
    public boolean activateUltimate(Player p) {
        tell(p, "&eThunder Ultimate &7- every hit calls lightning for " + ultDurationSeconds() + "s!");
        return true;
    }

    @Override
    public void onRemoved(Player p) {
        lastUltStrike.remove(p.getUniqueId());
        lastSwing.remove(p.getUniqueId());
    }

    @Override
    public String statusText(Player p) {
        PlayerData pd = plugin.data().get(p.getUniqueId());
        if (pd == null) return null;
        return "&7Strike: &e" + pd.thunderHits + "&7/" + Math.max(1, cfgI("every-nth-hit", 4));
    }

    @Override
    public void shutdown() {
        lastUltStrike.clear();
        lastSwing.clear();
    }
}
