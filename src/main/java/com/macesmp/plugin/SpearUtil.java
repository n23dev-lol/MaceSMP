package com.macesmp.plugin;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class SpearUtil {
    private static final List<Material> SPEARS;

    static {
        List<Material> list = new ArrayList<>();
        for (Material m : Material.values()) {
            String n = m.name();
            if (n.endsWith("_SPEAR") && !n.startsWith("LEGACY_")) list.add(m);
        }
        SPEARS = Collections.unmodifiableList(list);
    }

    private SpearUtil() {}

    public static boolean isSpear(Material m) {
        return m != null && SPEARS.contains(m);
    }

    public static List<Material> all() {
        return SPEARS;
    }

    /** Syncs the client cooldown across every spear material. 0 clears it. */
    public static void setCooldown(Player p, int ticks) {
        for (Material m : SPEARS) {
            p.setCooldown(m, Math.max(0, ticks));
        }
    }
}
