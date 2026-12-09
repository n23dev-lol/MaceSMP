package com.macesmp.plugin.listener;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.LungeCooldownHook;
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
import org.bukkit.event.player.PlayerAnimationEvent;
import org.bukkit.event.player.PlayerAnimationType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerRiptideEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Global lunge limiter. Non-Spear players get 1 lunge per window (30s), Spear players get 3.
 * When the allowance is used up the client cooldown is set on every *_SPEAR material for the
 * rest of the window and further attempts are cancelled. An active Spear ultimate is unlimited.
 */
public class SpearListener implements Listener {
    private final MaceSMPPlugin plugin;
    private final Enchantment lunge;
    private final LungeCooldownHook hook;
    private final Map<UUID, Boolean> wasOnCooldown = new HashMap<>();

    public SpearListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        this.hook = new LungeCooldownHook(plugin);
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
        boolean external = hook.available();
        if (plugin.abilities().isUltActive(p)) {
            if (external) hook.clear(p); else SpearUtil.setCooldown(p, 0);
            return;
        }
        long now = System.currentTimeMillis();
        if (pd.spearWindowStart == 0L || now - pd.spearWindowStart >= windowMs()) return;
        if (pd.spearUsed >= allowed(pd)) {
            if (external) hook.set(p, windowMs() - (now - pd.spearWindowStart));
            else SpearUtil.setCooldown(p, remainingTicks(pd, now));
        }
    }

    /** Clears the LungeCooldown cooldown (Spear ultimate, ability change). No-op without the plugin. */
    public void clearExternal(Player p) {
        if (hook.available()) hook.clear(p);
    }

    public boolean usingLungeCooldownPlugin() {
        return hook.available();
    }

    // ---------------- LungeCooldown integration (PlayerAnimationEvent) ----------------

    /** Runs before LungeCooldown: make its cooldown match our window. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwingBefore(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        if (!hook.available()) return;
        Player p = e.getPlayer();
        wasOnCooldown.remove(p.getUniqueId());
        if (!counts(p.getInventory().getItemInMainHand())) return;
        PlayerData pd = plugin.pd(p);

        if (pd.ability() == AbilityType.SPEAR && plugin.abilities().isUltActive(p)) {
            hook.clear(p); // infinite lunges
            wasOnCooldown.put(p.getUniqueId(), false);
            return;
        }
        long now = System.currentTimeMillis();
        if (pd.spearWindowStart == 0L || now - pd.spearWindowStart >= windowMs()) {
            pd.spearWindowStart = 0L;
            pd.spearUsed = 0;
        }
        if (pd.spearUsed >= allowed(pd)) {
            // allowance spent: make sure LungeCooldown blocks for the rest of the window
            if (!hook.isOnCooldown(p)) hook.set(p, windowMs() - (now - pd.spearWindowStart));
        } else if (hook.isOnCooldown(p)) {
            hook.clear(p); // stale cooldown while charges are left
        }
        wasOnCooldown.put(p.getUniqueId(), hook.isOnCooldown(p));
    }

    /** Runs after LungeCooldown: count an accepted lunge and set the cooldown for the window. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onSwingAfter(PlayerAnimationEvent e) {
        if (e.getAnimationType() != PlayerAnimationType.ARM_SWING) return;
        Player p = e.getPlayer();
        Boolean before = wasOnCooldown.remove(p.getUniqueId());
        if (before == null || before || e.isCancelled()) return; // not a spear swing, or it was blocked
        if (!hook.available()) return;
        PlayerData pd = plugin.pd(p);
        if (pd.ability() == AbilityType.SPEAR && plugin.abilities().isUltActive(p)) {
            hook.clear(p);
            return;
        }
        long now = System.currentTimeMillis();
        if (pd.spearUsed == 0) pd.spearWindowStart = now;
        pd.spearUsed++;
        pd.spearLastCount = now;
        if (pd.spearUsed >= allowed(pd)) {
            hook.set(p, windowMs() - (now - pd.spearWindowStart)); // blocked until the window resets
        } else {
            hook.clear(p); // charges remain: allow the next lunge immediately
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
        if (hook.available()) return; // LungeCooldown integration handles lunges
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
        if (hook.available()) return;
        if (!(e.getDamager() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK) return;
        if (!counts(p.getInventory().getItemInMainHand())) return;
        if (!attempt(p)) e.setCancelled(true);
    }

    @EventHandler
    public void onRiptide(PlayerRiptideEvent e) {
        if (hook.available()) return;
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
