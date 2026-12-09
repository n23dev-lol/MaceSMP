package com.macesmp.plugin.listener;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.SpearUtil;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * Global lunge limiter. Non-Spear players get 1 lunge per window (30s), Spear players get 3.
 * When the allowance is used up the client cooldown is set on every *_SPEAR material for the
 * rest of the window and further attempts are cancelled. An active Spear ultimate is unlimited.
 */
public class SpearListener implements Listener {
    private final MaceSMPPlugin plugin;
    private final Enchantment lunge;

    public SpearListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        Enchantment found = null;
        try {
            found = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("lunge"));
        } catch (RuntimeException ignored) {
            // enchantment not present on this server version
        }
        this.lunge = found;
    }

    private long windowMs() {
        return Math.max(1, plugin.getConfig().getLong("spear-lunge-window-seconds", 30)) * 1000L;
    }

    private int allowed(PlayerData pd) {
        return pd.ability() == AbilityType.SPEAR
                ? plugin.getConfig().getInt("spear-extra-charges-for-spear-ability", 3)
                : plugin.getConfig().getInt("spear-lunges-without-ability", 1);
    }

    private boolean counts(ItemStack item) {
        if (item == null || !SpearUtil.isSpear(item.getType())) return false;
        boolean require = plugin.getConfig().getBoolean("spear-require-lunge-enchant", true);
        return !require || lunge == null || item.containsEnchantment(lunge);
    }

    /** Re-applies the remaining window cooldown to all spears (join, respawn, hotbar change). */
    public void sync(Player p) {
        PlayerData pd = plugin.data().get(p.getUniqueId());
        if (pd == null) return;
        if (plugin.abilities().isUltActive(p)) {
            SpearUtil.setCooldown(p, 0);
            return;
        }
        long now = System.currentTimeMillis();
        if (pd.spearWindowStart == 0L || now - pd.spearWindowStart >= windowMs()) return;
        if (pd.spearUsed >= allowed(pd)) {
            SpearUtil.setCooldown(p, remainingTicks(pd, now));
        }
    }

    private int remainingTicks(PlayerData pd, long now) {
        long left = windowMs() - (now - pd.spearWindowStart);
        return (int) Math.max(1, (left + 49) / 50);
    }

    /** @return true when this lunge attempt is allowed. */
    public boolean attempt(Player p) {
        PlayerData pd = plugin.pd(p);
        if (plugin.abilities().isUltActive(p) && pd.ability() == AbilityType.SPEAR) {
            SpearUtil.setCooldown(p, 0);
            return true;
        }
        long now = System.currentTimeMillis();
        if (pd.spearWindowStart == 0L || now - pd.spearWindowStart >= windowMs()) {
            pd.spearWindowStart = 0L;
            pd.spearUsed = 0;
        }
        int allowed = allowed(pd);
        if (pd.spearUsed >= allowed) {
            SpearUtil.setCooldown(p, remainingTicks(pd, now));
            plugin.abilities().actionBar(p, "&cLunge on cooldown: " + (windowMs() - (now - pd.spearWindowStart) + 999) / 1000 + "s");
            return false;
        }
        if (pd.spearUsed > 0 && now - pd.spearLastCount < 400L) return true; // same swing, do not double count
        if (pd.spearUsed == 0) pd.spearWindowStart = now;
        pd.spearUsed++;
        pd.spearLastCount = now;
        if (pd.spearUsed >= allowed) {
            SpearUtil.setCooldown(p, remainingTicks(pd, now));
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() == Action.PHYSICAL) return;
        ItemStack item = e.getItem();
        if (!counts(item)) return;
        if (!attempt(e.getPlayer())) {
            e.setUseItemInHand(Event.Result.DENY);
            e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!counts(p.getInventory().getItemInMainHand())) return;
        if (!attempt(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onRiptide(PlayerRiptideEvent e) {
        Player p = e.getPlayer();
        if (!SpearUtil.isSpear(e.getItem().getType())) return;
        if (!attempt(p)) {
            // the launch velocity is applied after this event, so remove it next tick
            plugin.later(() -> p.setVelocity(new Vector(0, 0, 0)));
        }
    }

    @EventHandler
    public void onHeld(PlayerItemHeldEvent e) {
        sync(e.getPlayer());
    }
}
