package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class ShieldBreakerAbility extends MaceAbility {
    private final Map<UUID, Integer> lastCooldown = new HashMap<>();
    private final Map<UUID, Long> lastSelfReduce = new HashMap<>();

    public ShieldBreakerAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.SHIELDBREAKER);
    }

    private int extendedTicks(double percent) {
        int base = cfgI("base-shield-disable-ticks", 100);
        return (int) Math.round(base * (1.0 + percent / 100.0));
    }

    private boolean shieldUp(Player v) {
        if (v.isBlocking() || v.hasCooldown(Material.SHIELD)) return true;
        return v.isHandRaised() && v.getActiveItem() != null && v.getActiveItem().getType() == Material.SHIELD;
    }

    /** Clears the active item and enforces the extended cooldown, re-checked one tick later. */
    private void breakShield(Player victim, int ticks) {
        victim.clearActiveItem();
        victim.setCooldown(Material.SHIELD, Math.max(ticks, victim.getCooldown(Material.SHIELD)));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!victim.isOnline()) return;
            // vanilla axe/mace disabling may have overwritten us with a shorter value
            if (victim.getCooldown(Material.SHIELD) < ticks - 2) {
                victim.setCooldown(Material.SHIELD, Math.max(1, ticks - 1));
            }
        }, 1L);
    }

    @Override
    public void onHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event, boolean smash) {
        if (!(victim instanceof Player vp)) return;
        // swords and every other weapon break shields too (no axe needed)
        if (!cfgB("break-with-any-weapon", true)) {
            String weapon = attacker.getInventory().getItemInMainHand().getType().name();
            if (!weapon.endsWith("_AXE") && !weapon.equals("MACE")) return;
        }
        boolean shieldInHand = vp.getInventory().getItemInMainHand().getType() == Material.SHIELD
                || vp.getInventory().getItemInOffHand().getType() == Material.SHIELD;
        // fully blocked hit (0 damage) with a shield in hand also counts, even before the raise delay ends
        boolean blockedHit = shieldInHand && event.getFinalDamage() <= 0.0001;
        if (!shieldUp(vp) && !blockedHit) return;
        breakShield(vp, extendedTicks(cfgD("shield-cooldown-increase-percent", 40)));
        FxHelper.passiveTrigger(AbilityType.SHIELDBREAKER, vp.getLocation());
    }

    /** Self recovery: detect our own shield being disabled and shorten it. */
    @Override
    public void onTick(Player p, boolean ultimateActive) {
        UUID id = p.getUniqueId();
        int cur = p.getCooldown(Material.SHIELD);
        int prev = lastCooldown.getOrDefault(id, 0);
        long now = System.currentTimeMillis();
        if (cur > prev + 5 && cur > 20 && now - lastSelfReduce.getOrDefault(id, 0L) > 1500L) {
            double reduce = cfgD("own-cooldown-reduction-percent", 30) / 100.0;
            int reduced = Math.max(1, (int) Math.round(cur * (1.0 - reduce)));
            p.setCooldown(Material.SHIELD, reduced);
            lastSelfReduce.put(id, now);
            cur = reduced;
        }
        lastCooldown.put(id, cur);
    }

    @Override
    public boolean activateUltimate(Player p) {
        Location center = p.getLocation();
        double radius = cfgD("ult-radius", 10.0);
        int shieldTicks = cfgI("ult-shield-cooldown-ticks", 200);
        int slowTicks = cfgI("ult-slowness-seconds", 6) * 20;
        int weakTicks = cfgI("ult-weakness-seconds", 6) * 20;
        for (LivingEntity le : targetsNear(p, center, radius)) {
            if (le instanceof Player vp) {
                breakShield(vp, shieldTicks);
            }
            le.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, slowTicks, 1, false, true, true));
            le.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, weakTicks, 0, false, true, true));
        }
        int own = p.getCooldown(Material.SHIELD);
        if (own > 0) {
            double reduce = cfgD("own-cooldown-reduction-percent", 30) / 100.0;
            p.setCooldown(Material.SHIELD, Math.max(0, (int) Math.round(own * (1.0 - reduce))));
        }
        FxHelper.sound(center, "item.shield.break", 1.2f, 0.6f);
        FxHelper.sound(center, "entity.generic.explode", 0.7f, 1.3f);
        new BukkitRunnable() {
            double r = 1.0;
            @Override
            public void run() {
                if (r > radius || !p.isOnline()) {
                    cancel();
                    return;
                }
                FxHelper.ring(center.clone().add(0, 0.2, 0), r, Particle.CLOUD, (int) (r * 12), 0);
                FxHelper.ring(center.clone().add(0, 0.5, 0), r, Particle.CRIT, (int) (r * 8), 0);
                r += 1.25;
            }
        }.runTaskTimer(plugin, 0L, 1L);
        tell(p, "&9Shockwave unleashed!");
        return true;
    }

    @Override
    public void onRemoved(Player p) {
        lastCooldown.remove(p.getUniqueId());
        lastSelfReduce.remove(p.getUniqueId());
    }

    @Override
    public String statusText(Player p) {
        int cd = p.getCooldown(Material.SHIELD);
        return cd > 0 ? "&7Shield: &c" + (cd + 19) / 20 + "s" : "&7Shield: &aready";
    }

    @Override
    public void shutdown() {
        lastCooldown.clear();
        lastSelfReduce.clear();
    }
}
