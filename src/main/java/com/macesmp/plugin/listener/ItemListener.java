package com.macesmp.plugin.listener;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.ability.MaceAbility;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Reroll / upgrade items, Shift + Right-Click ultimate and Tomahawk right-click throws. */
public class ItemListener implements Listener {
    private final MaceSMPPlugin plugin;

    public ItemListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        ItemStack item = e.getItem();
        if (item == null) return;

        if (plugin.items().isReroll(item)) {
            e.setUseItemInHand(Event.Result.DENY);
            e.setCancelled(true);
            reroll(p, item);
            return;
        }
        if (plugin.items().isUpgrade(item)) {
            e.setUseItemInHand(Event.Result.DENY);
            e.setCancelled(true);
            upgrade(p, item);
            return;
        }
        if (!plugin.items().isSoulbound(item)) return;

        if (plugin.abilities().isSilenced(p)) {
            e.setCancelled(true);
            plugin.abilities().actionBar(p, "&5Your abilities are sealed by a Cursed Domain!");
            return;
        }
        if (p.isSneaking()) {
            // direct +5 ultimate: no smash hit needed
            e.setCancelled(true);
            plugin.abilities().tryActivateUltimate(p);
            return;
        }
        if (a == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null
                && e.getClickedBlock().getType().isInteractable()) {
            return; // let doors, chests, ... work normally
        }
        MaceAbility ability = plugin.abilities().of(p);
        if (ability != null && ability.onRightClick(p)) {
            e.setCancelled(true);
        }
    }

    private void consumeOne(Player p, ItemStack hand) {
        if (hand.getAmount() <= 1) {
            p.getInventory().setItemInMainHand(null);
        } else {
            hand.setAmount(hand.getAmount() - 1);
            p.getInventory().setItemInMainHand(hand);
        }
    }

    private void reroll(Player p, ItemStack hand) {
        PlayerData pd = plugin.pd(p);
        AbilityType old = pd.ability();
        if (!old.obtainable()) {
            plugin.msg(p, "&cYour special ability cannot be rerolled.");
            return;
        }
        AbilityType next = plugin.randomAbility(old);
        consumeOne(p, hand);
        plugin.setAbility(p, next); // resets counters, enforces armor, updates mace, saves
        FxHelper.burst(p.getLocation().add(0, 1, 0), Particle.ENCHANT, 80, 0.6, 1.0);
        FxHelper.sound(p.getLocation(), "entity.player.levelup", 1.0f, 0.8f);
        FxHelper.sound(p.getLocation(), "block.end_portal.spawn", 0.4f, 1.6f);
        plugin.msg(p, "Ability rerolled: " + old.color() + old.display() + " &7-> " + next.color() + "&l" + next.display());
    }

    private void upgrade(Player p, ItemStack hand) {
        PlayerData pd = plugin.pd(p);
        if (pd.tier() >= plugin.maxTier()) {
            plugin.msg(p, "&cYour Mace is already at the maximum tier.");
            return;
        }
        consumeOne(p, hand);
        plugin.setTier(p, pd.tier() + 1);
        FxHelper.burst(p.getLocation().add(0, 1, 0), Particle.TOTEM_OF_UNDYING, 40, 0.5, 0.4);
        FxHelper.sound(p.getLocation(), "entity.player.levelup", 1.0f, 1.3f);
        plugin.msg(p, "Mace upgraded to &e+" + plugin.pd(p).tier() + "&7!");
        if (plugin.pd(p).tier() >= plugin.maxTier()) {
            plugin.msg(p, "&6Ultimate unlocked! &7Shift + Right-Click with your Mace.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        MaceAbility ability = plugin.abilities().of(p);
        if (ability != null) ability.onConsume(p, e, plugin.abilities().isUltActive(p));
    }
}
