package com.macesmp.plugin.listener;

import com.macesmp.plugin.ArmorUtil;
import com.macesmp.plugin.MaceSMPPlugin;
import io.papermc.paper.event.player.PlayerArmorChangeEvent;
import org.bukkit.Material;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockDispenseArmorEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.concurrent.ThreadLocalRandom;

/** Global Netherite cap, Tank conversion/reversion and Tank armor durability bonus. */
public class ArmorListener implements Listener {
    private final MaceSMPPlugin plugin;

    public ArmorListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean capped(Player p) {
        return !ArmorUtil.isTank(plugin, p);
    }

    private void deny(Player p) {
        plugin.abilities().actionBar(p, "&cOnly the &7Tank&c ability can wear Netherite armor.");
    }

    /** Applies the rules again on the next tick and sweeps the open container for Tank-made netherite. */
    private void recheck(Player p) {
        plugin.later(() -> {
            if (!p.isOnline()) return;
            ArmorUtil.enforce(plugin, p);
            Inventory top = p.getOpenInventory().getTopInventory();
            if (top.getType() == InventoryType.CRAFTING) return;
            ItemStack[] contents = top.getContents();
            boolean changed = false;
            for (int i = 0; i < contents.length; i++) {
                ItemStack s = contents[i];
                if (ArmorUtil.isNetheriteArmor(s) && ArmorUtil.isMarked(plugin, s)) {
                    contents[i] = ArmorUtil.toDiamond(plugin, s);
                    changed = true;
                }
            }
            if (changed) top.setContents(contents);
        });
    }

    // ---------------- inventory clicks ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        HumanEntity who = e.getWhoClicked();
        if (!(who instanceof Player p)) return;
        if (capped(p)) {
            boolean intoArmor = e.getSlotType() == InventoryType.SlotType.ARMOR;
            ItemStack incoming = null;
            if (intoArmor) {
                ClickType click = e.getClick();
                if (click == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0) {
                    incoming = p.getInventory().getItem(e.getHotbarButton());
                } else if (click == ClickType.SWAP_OFFHAND) {
                    incoming = p.getInventory().getItemInOffHand();
                } else {
                    incoming = e.getCursor();
                }
            }
            boolean block = intoArmor && ArmorUtil.isNetheriteArmor(incoming);
            if (!block && e.isShiftClick() && !intoArmor && ArmorUtil.isNetheriteArmor(e.getCurrentItem())
                    && e.getClickedInventory() == p.getInventory()) {
                block = true; // shift-click would auto-equip it
            }
            if (block) {
                e.setCancelled(true);
                deny(p);
                return;
            }
        }
        recheck(p);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (capped(p) && ArmorUtil.isNetheriteArmor(e.getOldCursor())) {
            for (int raw : e.getRawSlots()) {
                if (e.getView().getSlotType(raw) == InventoryType.SlotType.ARMOR) {
                    e.setCancelled(true);
                    deny(p);
                    return;
                }
            }
        }
        recheck(p);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player p) recheck(p);
    }

    // ---------------- right-click equip / dispenser ----------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        Action a = e.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack item = e.getItem();
        if (!ArmorUtil.isNetheriteArmor(item)) return;
        Player p = e.getPlayer();
        if (capped(p)) {
            e.setUseItemInHand(Event.Result.DENY);
            e.setCancelled(true);
            deny(p);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDispense(BlockDispenseArmorEvent e) {
        if (!(e.getTargetEntity() instanceof Player p)) return;
        if (capped(p) && ArmorUtil.isNetheriteArmor(e.getItem())) e.setCancelled(true);
    }

    /** Safety net for every other way armor can change (Paper). */
    @EventHandler
    public void onArmorChange(PlayerArmorChangeEvent e) {
        recheck(e.getPlayer());
    }

    // ---------------- drops ----------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrop(PlayerDropItemEvent e) {
        ItemStack s = e.getItemDrop().getItemStack();
        if (ArmorUtil.isNetheriteArmor(s) && ArmorUtil.isMarked(plugin, s)) {
            e.getItemDrop().setItemStack(ArmorUtil.toDiamond(plugin, s));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        // keepInventory: items stay, so revert them in place; otherwise drops are reverted in CoreListener
        if (e.getKeepInventory()) recheck(e.getEntity());
    }

    // ---------------- Tank: 30% less armor durability damage ----------------

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent e) {
        Player p = e.getPlayer();
        if (!ArmorUtil.isTank(plugin, p)) return;
        Material m = e.getItem().getType();
        if (!ArmorUtil.isArmorPiece(m)) return;
        double reduction = plugin.getConfig().getDouble("tank-armor-durability-reduction", 0.30);
        double scaled = e.getDamage() * (1.0 - reduction);
        int whole = (int) Math.floor(scaled);
        double frac = scaled - whole;
        if (frac > 0 && ThreadLocalRandom.current().nextDouble() < frac) whole++;
        e.setDamage(whole);
    }
}
