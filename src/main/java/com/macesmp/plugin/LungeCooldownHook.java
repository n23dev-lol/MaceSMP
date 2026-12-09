package com.macesmp.plugin;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

/**
 * Soft link to the LungeCooldown plugin (dev.plugin.lungecooldown). Uses reflection so MaceSMP
 * builds without that jar. LungeCooldown enforces the block (cancels the swing and suppresses the
 * lunge); MaceSMP decides how many lunges a player gets and for how long they are blocked.
 */
public class LungeCooldownHook {
    private final MaceSMPPlugin plugin;
    private Method getManager;
    private Method isOnCooldown;
    private Method setCooldown;
    private Method clearCooldown;
    private boolean broken = false;
    private boolean announced = false;

    public LungeCooldownHook(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    private Plugin lc() {
        Plugin p = Bukkit.getPluginManager().getPlugin("LungeCooldown");
        return (p != null && p.isEnabled()) ? p : null;
    }

    /** True when LungeCooldown is installed, enabled and its API could be resolved. */
    public boolean available() {
        if (broken) return false;
        Plugin lc = lc();
        if (lc == null) return false;
        if (getManager == null) {
            try {
                getManager = lc.getClass().getMethod("getCooldownManager");
                Class<?> mc = getManager.getReturnType();
                isOnCooldown = mc.getMethod("isOnCooldown", Player.class);
                setCooldown = mc.getMethod("setCooldown", Player.class, long.class);
                clearCooldown = mc.getMethod("clearCooldown", Player.class);
            } catch (ReflectiveOperationException | RuntimeException ex) {
                broken = true;
                plugin.getLogger().warning("LungeCooldown found but its API could not be used: " + ex);
                return false;
            }
        }
        if (!announced) {
            announced = true;
            plugin.getLogger().info("Hooked into LungeCooldown: it now enforces MaceSMP spear lunge limits.");
        }
        return true;
    }

    private Object manager() throws ReflectiveOperationException {
        return getManager.invoke(lc());
    }

    public boolean isOnCooldown(Player p) {
        try {
            return (boolean) isOnCooldown.invoke(manager(), p);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return false;
        }
    }

    public void set(Player p, long millis) {
        if (millis <= 0) return;
        try {
            setCooldown.invoke(manager(), p, millis);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().warning("LungeCooldown setCooldown failed: " + ex);
        }
    }

    public void clear(Player p) {
        try {
            clearCooldown.invoke(manager(), p);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            plugin.getLogger().warning("LungeCooldown clearCooldown failed: " + ex);
        }
    }
}
