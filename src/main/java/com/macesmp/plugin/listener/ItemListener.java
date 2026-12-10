package com.macesmp.plugin.listener;

import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.ability.MaceAbility;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** Shift + Right-Click ultimate and Tomahawk right-click throws. */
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
        if (item == null || !plugin.items().isSoulbound(item)) return;
        if (plugin.abilities().of(p) == null) return; // not a valid, registered mace

        if (plugin.abilities().isSilenced(p)) {
            e.setCancelled(true);
            plugin.abilities().actionBar(p, "&5Your abilities are sealed by a Cursed Domain!");
            return;
        }
        if (p.isSneaking()) {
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

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onConsume(PlayerItemConsumeEvent e) {
        Player p = e.getPlayer();
        MaceAbility ability = plugin.abilities().of(p);
        if (ability != null) ability.onConsume(p, e, plugin.abilities().isUltActive(p));
    }
}
