package com.macesmp.plugin.listener;

import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.enchantment.EnchantItemEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.enchantment.PrepareItemEnchantEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** Mace enchant lock and the indestructible Mace Upgrade item. */
public class RulesListener implements Listener {
    private final MaceSMPPlugin plugin;
    private final Map<UUID, Location> safe = new HashMap<>();

    public RulesListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getScheduler().runTaskTimer(plugin, this::rescueTick, 20L, 10L);
    }

    private boolean mace(ItemStack it) {
        return it != null && plugin.items().isSoulbound(it);
    }

    // ---------- enchant lock ----------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareEnchant(PrepareItemEnchantEvent e) {
        if (plugin.getConfig().getBoolean("mace-enchants-blocked", true) && mace(e.getItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEnchant(EnchantItemEvent e) {
        if (plugin.getConfig().getBoolean("mace-enchants-blocked", true) && mace(e.getItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent e) {
        if (!plugin.getConfig().getBoolean("mace-enchants-blocked", true)) return;
        ItemStack a = e.getInventory().getItem(0);
        ItemStack b = e.getInventory().getItem(1);
        if (mace(a) || mace(b)) e.setResult(null);
    }

    // ---------- indestructible upgrade item ----------

    private boolean upgrade(Entity en) {
        return en instanceof Item it && plugin.items().isUpgrade(it.getItemStack());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(ItemSpawnEvent e) {
        if (!plugin.getConfig().getBoolean("upgrade-item-indestructible", true)) return;
        Item it = e.getEntity();
        if (!plugin.items().isUpgrade(it.getItemStack())) return;
        it.setInvulnerable(true);
        if (plugin.getConfig().getBoolean("upgrade-item-never-despawns", false)) it.setUnlimitedLifetime(true);
        safe.put(it.getUniqueId(), it.getLocation().clone());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent e) {
        if (plugin.getConfig().getBoolean("upgrade-item-indestructible", true) && upgrade(e.getEntity())) {
            e.setCancelled(true);
        }
    }

    /** Invulnerable items still die in the void: pull them back to their last safe spot. */
    private void rescueTick() {
        Iterator<Map.Entry<UUID, Location>> iter = safe.entrySet().iterator();
        while (iter.hasNext()) {
            Map.Entry<UUID, Location> en = iter.next();
            Entity ent = Bukkit.getEntity(en.getKey());
            if (ent == null || !ent.isValid()) {
                iter.remove();
                continue;
            }
            Location l = ent.getLocation();
            if (l.getY() < l.getWorld().getMinHeight() + 2) {
                Location back = en.getValue().clone();
                if (back.getWorld() != null) {
                    ent.teleport(back);
                    ent.setVelocity(new org.bukkit.util.Vector(0, 0.2, 0));
                }
            } else if (ent.isOnGround()) {
                en.setValue(l.clone());
            }
        }
    }
}
