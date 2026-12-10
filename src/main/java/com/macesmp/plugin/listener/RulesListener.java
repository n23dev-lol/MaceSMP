package com.macesmp.plugin.listener;

import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareGrindstoneEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.ItemStack;

/** Maces cannot be enchanted, disenchanted, renamed, repaired or modified anywhere. */
public class RulesListener implements Listener {
    private final MaceSMPPlugin plugin;

    public RulesListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean mace(ItemStack it) {
        return it != null && plugin.items().isSoulbound(it);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareEnchant(PrepareItemEnchantEvent e) {
        if (mace(e.getItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEnchant(EnchantItemEvent e) {
        if (mace(e.getItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent e) {
        if (mace(e.getInventory().getItem(0)) || mace(e.getInventory().getItem(1))) e.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onGrindstone(PrepareGrindstoneEvent e) {
        if (mace(e.getInventory().getUpperItem()) || mace(e.getInventory().getLowerItem())) e.setResult(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmithing(PrepareSmithingEvent e) {
        for (ItemStack s : e.getInventory().getContents()) {
            if (mace(s)) {
                e.setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack s : e.getInventory().getMatrix()) {
            if (mace(s)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }
}
