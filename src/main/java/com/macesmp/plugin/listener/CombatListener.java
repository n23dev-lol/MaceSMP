package com.macesmp.plugin.listener;

import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.ability.MaceAbility;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDamageEvent.DamageCause;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** Routes melee/smash hits to the abilities. Internal damage is ignored to prevent recursion. */
public class CombatListener implements Listener {
    private final MaceSMPPlugin plugin;

    public CombatListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    public static boolean isSmash(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        return hand.getType() == Material.MACE && p.getFallDistance() > 1.5f && !p.isGliding();
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (plugin.isInternalDamage()) return;
        if (!(e.getDamager() instanceof Player attacker)) return;
        if (!(e.getEntity() instanceof LivingEntity victim)) return;
        DamageCause cause = e.getCause();
        if (cause != DamageCause.ENTITY_ATTACK && cause != DamageCause.ENTITY_SWEEP_ATTACK) return;

        PlayerData ad = plugin.data().get(attacker.getUniqueId());
        if (ad == null) return;

        boolean smash = cause == DamageCause.ENTITY_ATTACK && isSmash(attacker);
        if (plugin.abilities().fallLocked(attacker)) {
            attacker.setFallDistance(0f); // Anchor field / Stonewall ring: no smash bonus
            smash = false;
        }
        ItemStack hand = attacker.getInventory().getItemInMainHand();
        boolean soulbound = plugin.items().isSoulbound(hand);

        // victim passive: incoming smash from an untrusted attacker
        if (smash && victim instanceof Player vp && !plugin.isTrusted(vp.getUniqueId(), attacker)) {
            MaceAbility victimAbility = plugin.abilities().of(vp);
            if (victimAbility != null && victimAbility.onIncomingSmash(vp, attacker, e)) {
                return; // cancelled / fully handled
            }
        }
        if (e.isCancelled()) return;

        // attacker abilities never affect trusted players
        if (victim instanceof Player vp2 && plugin.isTrusted(attacker.getUniqueId(), vp2)) return;
        if (plugin.isTrusted(attacker.getUniqueId(), victim)) return;

        if (smash || soulbound) plugin.abilities().markTarget(attacker, victim);

        MaceAbility ability = plugin.abilities().of(attacker);
        if (ability != null) {
            ability.onHit(attacker, victim, e, smash);
        }
        if (smash) {
            com.macesmp.plugin.FxHelper.smashImpact(victim.getLocation());
        }
    }

    /** mace.damage-cap: no single Mace hit (smash included) can deal more than this much damage (0 = off). */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMaceDamageCap(EntityDamageByEntityEvent e) {
        double cap = plugin.getConfig().getDouble("mace.damage-cap", 0.0);
        if (cap <= 0 || plugin.isInternalDamage()) return;
        if (!(e.getDamager() instanceof Player attacker)) return;
        DamageCause c = e.getCause();
        if (c != DamageCause.ENTITY_ATTACK && c != DamageCause.ENTITY_SWEEP_ATTACK) return;
        if (attacker.getInventory().getItemInMainHand().getType() != Material.MACE) return;
        double fin = e.getFinalDamage();
        if (fin > cap && fin > 0) e.setDamage(e.getDamage() * (cap / fin));
    }

    /** Own-explosion immunity, trust protection and damage cap for Blast ultimate explosions. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplosionDamage(EntityDamageEvent e) {
        UUID owner = plugin.blastOwner();
        if (owner == null) return;
        DamageCause c = e.getCause();
        if (c != DamageCause.BLOCK_EXPLOSION && c != DamageCause.ENTITY_EXPLOSION) return;
        Entity victim = e.getEntity();
        if (plugin.isTrusted(owner, victim)) {
            e.setCancelled(true);
            return;
        }
        double cap = plugin.getConfig().getDouble("abilities.blast.ult-damage-cap", 14.0);
        if (e.getDamage() > cap) e.setDamage(cap);
    }
}
