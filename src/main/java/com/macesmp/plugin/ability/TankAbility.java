package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.ArmorUtil;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

public class TankAbility extends MaceAbility {
    public TankAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.TANK);
    }

    @Override
    public void onAssigned(Player p) {
        plugin.later(() -> ArmorUtil.enforce(plugin, p));
    }

    @Override
    public boolean onIncomingSmash(Player owner, Player attacker, EntityDamageByEntityEvent event) {
        if (plugin.abilities().isUltActive(owner)) {
            double cap = cfgD("ult-smash-damage-cap", 10.0);
            if (event.getDamage() > cap) event.setDamage(cap);
        }
        int res = cfgI("smash-resistance-seconds", 6) * 20;
        int abs = cfgI("smash-absorption-seconds", 10) * 20;
        owner.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, res, 0, false, true, true));
        owner.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, abs, 1, false, true, true));
        FxHelper.passiveTrigger(AbilityType.TANK, owner.getLocation());
        return false;
    }

    @Override
    public boolean activateUltimate(Player p) {
        tell(p, "&7Tank Ultimate &8- &7smash damage capped and golden apples empowered for "
                + ultDurationSeconds() + "s.");
        return true;
    }

    @Override
    public void onConsume(Player p, PlayerItemConsumeEvent event, boolean ultimateActive) {
        if (!ultimateActive) return;
        Material m = event.getItem().getType();
        if (m != Material.GOLDEN_APPLE && m != Material.ENCHANTED_GOLDEN_APPLE) return;
        // vanilla applies its effects after this event, so override one tick later
        plugin.later(() -> {
            if (!p.isOnline()) return;
            int ticks = cfgI("ult-effect-seconds", 15) * 20;
            p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, ticks, cfgI("ult-absorption-amplifier", 3), false, true, true));
            p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, ticks, cfgI("ult-regeneration-amplifier", 2), false, true, true));
            p.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, ticks, 0, false, true, true));
            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, 0, false, true, true));
            FxHelper.burst(p.getLocation().add(0, 1, 0), org.bukkit.Particle.TOTEM_OF_UNDYING, 30, 0.5, 0.3);
        });
    }

    @Override
    public String statusText(Player p) {
        return "&7Armor wear: &a-" + (int) (plugin.getConfig().getDouble("tank-armor-durability-reduction", 0.30) * 100) + "%";
    }
}
