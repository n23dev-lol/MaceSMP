package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.SpearUtil;
import org.bukkit.entity.Player;

public class SpearAbility extends MaceAbility {
    public SpearAbility(MaceSMPPlugin plugin) {
        super(plugin, AbilityType.SPEAR);
    }

    @Override
    public boolean activateUltimate(Player p) {
        SpearUtil.setCooldown(p, 0);
        plugin.spear().clearExternal(p);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        tell(p, "&bSpear Ultimate &7- infinite lunges for " + ultDurationSeconds() + "s!");
        return true;
    }

    @Override
    public void onTick(Player p, boolean ultimateActive) {
        if (!ultimateActive) return;
        p.setFoodLevel(20);
        p.setSaturation(20f);
        SpearUtil.setCooldown(p, 0);
        plugin.spear().clearExternal(p);
        if (p.isSprinting()) {
            FxHelper.burst(p.getLocation().add(0, 0.2, 0), org.bukkit.Particle.CLOUD, 2, 0.2, 0.01);
        }
    }

    @Override
    public void onUltimateEnd(Player p) {
        // the lunge window state is kept; the listener re-applies any remaining cooldown on next use
    }

    @Override
    public String statusText(Player p) {
        PlayerData pd = plugin.data().get(p.getUniqueId());
        if (pd == null) return null;
        int max = plugin.getConfig().getInt("spear-extra-charges-for-spear-ability", 3);
        long windowMs = plugin.getConfig().getLong("spear-lunge-window-seconds", 30) * 1000L;
        long now = System.currentTimeMillis();
        boolean expired = pd.spearWindowStart == 0L || now - pd.spearWindowStart >= windowMs;
        int used = expired ? 0 : pd.spearUsed;
        String s = "&7Lunges: &b" + Math.max(0, max - used) + "&7/" + max;
        if (!expired && used >= max) s += " &c(" + (windowMs - (now - pd.spearWindowStart) + 999) / 1000 + "s)";
        return s;
    }
}
