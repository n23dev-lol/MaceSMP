package com.macesmp.plugin;

import org.bukkit.Material;

import java.util.Locale;

public enum AbilityType {
    SPEAR("Spear", "&b", Material.TRIDENT,
            "Passive: 3 lunges per 30s window.",
            "Ultimate: infinite lunges + full hunger for 15s."),
    TELEPORT("Teleport", "&5", Material.ENDER_PEARL,
            "Passive: blink behind attackers who smash you.",
            "Ultimate: teleport above a target, again after each landing."),
    SHIELDBREAKER("Shieldbreaker", "&9", Material.SHIELD,
            "Passive: your hits extend enemy shield cooldowns; yours recovers faster.",
            "Ultimate: shockwave that disables shields and slows enemies."),
    TOMAHAWK("Tomahawk", "&6", Material.IRON_AXE,
            "Passive: 3 regenerating throws of a spinning Mace.",
            "Ultimate: homing Mace that hits a target within 25 blocks."),
    TANK("Tank", "&7", Material.NETHERITE_CHESTPLATE,
            "Passive: diamond armor becomes netherite, -30% armor wear, smash buff.",
            "Ultimate: smash damage cap and super golden apples."),
    THUNDER("Thunder", "&e", Material.LIGHTNING_ROD,
            "Passive: every 4th hit strikes lightning for true damage.",
            "Ultimate: every hit calls lightning, +15% melee damage."),
    BLAST("Blast", "&c", Material.TNT,
            "Passive: smash pulls enemies in, shocks and slows them.",
            "Ultimate: smash detonates an explosion.");

    private final String display;
    private final String color;
    private final Material icon;
    private final String passiveText;
    private final String ultimateText;

    AbilityType(String display, String color, Material icon, String passiveText, String ultimateText) {
        this.display = display;
        this.color = color;
        this.icon = icon;
        this.passiveText = passiveText;
        this.ultimateText = ultimateText;
    }

    public String display() { return display; }
    public String color() { return color; }
    public Material icon() { return icon; }
    public String passiveText() { return passiveText; }
    public String ultimateText() { return ultimateText; }
    public String key() { return name().toLowerCase(Locale.ROOT); }

    public static AbilityType parse(String s) {
        if (s == null) return null;
        for (AbilityType t : values()) {
            if (t.name().equalsIgnoreCase(s)) return t;
        }
        return null;
    }
}
