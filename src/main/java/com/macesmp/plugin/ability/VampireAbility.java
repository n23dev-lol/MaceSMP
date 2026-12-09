package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import org.bukkit.Color;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

public class VampireAbility extends MaceAbility {
    public VampireAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.VAMPIRE);
    }

    private double maxHealth(Player p) {
        Attribute attr = Registry.ATTRIBUTE.get(NamespacedKey.minecraft("max_health"));
        if (attr == null) return 20.0;
        AttributeInstance inst = p.getAttribute(attr);
        return inst == null ? 20.0 : inst.getValue();
    }

    @Override
    public void onHit(Player attacker, LivingEntity victim, EntityDamageByEntityEvent event, boolean smash) {
        PlayerData pd = plugin.data().get(attacker.getUniqueId());
        if (pd == null || !plugin.validTarget(attacker, victim)) return;
        final boolean ult = plugin.abilities().isUltActive(attacker);
        final int tier = pd.tier();

        // Blood Siphon: base + per-tier bonus
        double heal = Math.min(cfgD("heal-cap-per-hit", 3.0),
                cfgD("base-heal", 0.5) + cfgD("heal-per-tier", 0.3) * tier);
        final double dealt = event.getFinalDamage();
        if (ult) {
            // Crimson Feast: lifesteal on top, with its own strict per-hit cap
            heal += dealt * cfgD("ult-lifesteal-percent", 25.0) / 100.0;
            heal = Math.min(heal, cfgD("ult-heal-cap-per-hit", 4.0));
        }
        final double amount = heal;
        // heal one tick later and only if the hit really went through
        plugin.later(() -> {
            if (event.isCancelled() || !attacker.isOnline() || attacker.isDead() || amount <= 0) return;
            double max = maxHealth(attacker);
            double hp = attacker.getHealth();
            double space = Math.max(0.0, max - hp);
            double applied = Math.min(space, amount);
            if (applied > 0) attacker.setHealth(Math.min(max, hp + applied));
            double overflow = amount - applied;
            if (ult && overflow > 0) {
                double cap = cfgD("ult-max-absorption", 8.0);
                double cur = attacker.getAbsorptionAmount();
                attacker.setAbsorptionAmount(Math.min(cap, cur + overflow)); // overflow becomes Absorption hearts
            }
            attacker.getWorld().spawnParticle(Particle.DUST, victim.getLocation().add(0, 1, 0), ult ? 14 : 6,
                    0.3, 0.4, 0.3, 0, new Particle.DustOptions(Color.fromRGB(160, 0, 20), 1.2f));
            FxHelper.sound(attacker.getLocation(), "entity.vex.charge", 0.5f, ult ? 0.7f : 1.3f);
        });
    }

    @Override
    public boolean activateUltimate(Player p) {
        tell(p, "&4Crimson Feast &7- lifesteal for " + ultDurationSeconds() + "s! Overflow healing becomes Absorption.");
        FxHelper.burst(p.getLocation().add(0, 1, 0), Particle.DAMAGE_INDICATOR, 30, 0.5, 0.2);
        return true;
    }

    @Override
    public String statusText(Player p) {
        PlayerData pd = plugin.data().get(p.getUniqueId());
        if (pd == null) return null;
        double heal = Math.min(cfgD("heal-cap-per-hit", 3.0), cfgD("base-heal", 0.5) + cfgD("heal-per-tier", 0.3) * pd.tier());
        return "&7Siphon: &4+" + String.format("%.1f", heal / 2.0) + "&c❤";
    }
}
