package com.macesmp.plugin.listener;

import com.macesmp.plugin.ArmorUtil;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Join/quit/death handling, tiers and the Soulbound Mace protections. */
public class CoreListener implements Listener {
    private static final Set<InventoryType> WORKSTATIONS = EnumSet.of(
            InventoryType.ANVIL, InventoryType.ENCHANTING, InventoryType.GRINDSTONE, InventoryType.SMITHING);

    private final MaceSMPPlugin plugin;

    public CoreListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    // ---------------- join / quit / respawn ----------------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        PlayerData pd = plugin.ensureData(p);
        plugin.later(() -> {
            if (!p.isOnline()) return;
            if (plugin.items().ensureMace(p, pd)) {
                plugin.msg(p, "You received your &6Soulbound Mace&7 with ability " + pd.ability().color() + pd.ability().display() + "&7.");
            }
            plugin.items().updateMaces(p, pd);
            ArmorUtil.enforce(plugin, p);
            plugin.spear().sync(p);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        plugin.abilities().onQuit(p);
        plugin.data().save();
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        plugin.later(() -> {
            if (!p.isOnline()) return;
            PlayerData pd = plugin.pd(p);
            plugin.items().ensureMace(p, pd);
            plugin.items().updateMaces(p, pd);
            ArmorUtil.enforce(plugin, p);
        });
    }

    // ---------------- death: tiers + soulbound ----------------

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Player killer = victim.getKiller();
        plugin.abilities().endUltimate(victim, false);

        // keep the Soulbound Mace, revert Tank-made netherite in the drops
        List<ItemStack> drops = e.getDrops();
        for (int i = drops.size() - 1; i >= 0; i--) {
            ItemStack s = drops.get(i);
            if (plugin.items().isSoulbound(s)) {
                e.getItemsToKeep().add(s);
                drops.remove(i);
            } else {
                drops.set(i, ArmorUtil.revertIfMarked(plugin, s));
            }
        }

        PlayerData vd = plugin.pd(victim);
        int loss = plugin.getConfig().getInt("death-tier-loss", 1);
        int newVictim = Math.max(plugin.minTier(), vd.tier() - loss);
        boolean changedVictim = newVictim != vd.tier();
        vd.setTier(newVictim);

        if (killer != null && !killer.equals(victim)) {
            PlayerData kd = plugin.pd(killer);
            boolean friendly = plugin.isTrusted(killer.getUniqueId(), victim)
                    || plugin.isTrusted(victim.getUniqueId(), killer);
            if (!friendly) {
                int gain = plugin.getConfig().getInt("kill-tier-gain", 1);
                int before = kd.tier();
                kd.setTier(Math.min(plugin.maxTier(), before + gain));
                if (kd.tier() != before) {
                    plugin.items().updateMaces(killer, kd);
                    plugin.msg(killer, "Tier increased to &e+" + kd.tier() + "&7.");
                    if (kd.tier() >= plugin.maxTier()) {
                        plugin.msg(killer, "&6Your ultimate is unlocked! &7Shift + Right-Click with your Mace.");
                    }
                }
            }
        }
        if (changedVictim) plugin.msg(victim, "Tier decreased to &e+" + vd.tier() + "&7.");
        plugin.data().save();
    }

    // ---------------- soulbound protection ----------------

    private boolean sb(ItemStack s) {
        return plugin.items().isSoulbound(s);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrop(PlayerDropItemEvent e) {
        if (sb(e.getItemDrop().getItemStack())) {
            e.setCancelled(true);
            plugin.abilities().actionBar(e.getPlayer(), "&cYour Soulbound Mace cannot be dropped.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onItemSpawn(ItemSpawnEvent e) {
        if (sb(e.getEntity().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityInteract(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof ItemFrame) && !(e.getRightClicked() instanceof ArmorStand)) return;
        Player p = e.getPlayer();
        ItemStack hand = e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND
                ? p.getInventory().getItemInMainHand() : p.getInventory().getItemInOffHand();
        if (sb(hand)) e.setCancelled(true);
    }

    private boolean isForeignSlot(InventoryView view, int raw) {
        int top = view.getTopInventory().getSize();
        if (raw < 0 || raw >= top) return false;
        InventoryType t = view.getTopInventory().getType();
        if (t == InventoryType.CRAFTING) return raw <= 4; // crafting grid + result only
        return !WORKSTATIONS.contains(t);
    }

    private boolean shiftWouldStore(InventoryView view) {
        InventoryType t = view.getTopInventory().getType();
        return t != InventoryType.CRAFTING && !WORKSTATIONS.contains(t);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        HumanEntity who = e.getWhoClicked();
        if (!(who instanceof Player p)) return;
        InventoryView view = e.getView();
        int raw = e.getRawSlot();
        ItemStack cursor = e.getCursor();
        ItemStack current = e.getCurrentItem();
        ClickType click = e.getClick();
        boolean foreign = isForeignSlot(view, raw);
        boolean cancel = false;

        if (foreign && sb(cursor)) cancel = true;
        if (foreign && click == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0
                && sb(p.getInventory().getItem(e.getHotbarButton()))) cancel = true;
        if (foreign && click == ClickType.SWAP_OFFHAND && sb(p.getInventory().getItemInOffHand())) cancel = true;
        if (e.isShiftClick() && raw >= view.getTopInventory().getSize() && sb(current) && shiftWouldStore(view)) cancel = true;
        if (raw == -999 && sb(cursor)) cancel = true; // click outside the window would drop it
        if ((click == ClickType.DROP || click == ClickType.CONTROL_DROP) && sb(current)) cancel = true;

        if (cancel) {
            e.setCancelled(true);
            plugin.abilities().actionBar(p, "&cYour Soulbound Mace must stay in your own inventory.");
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (!sb(e.getOldCursor())) return;
        for (int raw : e.getRawSlots()) {
            if (isForeignSlot(e.getView(), raw)) {
                e.setCancelled(true);
                return;
            }
        }
    }

}
