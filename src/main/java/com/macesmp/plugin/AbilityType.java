package com.macesmp.plugin;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public enum AbilityType {
    SPEAR("Spear", "&b", Material.TRIDENT, true,
            "Passive: 3 lunges per 30s window.",
            "Ultimate: infinite lunges + full hunger for 15s."),
    TELEPORT("Teleport", "&5", Material.ENDER_PEARL, true,
            "Passive: blink behind attackers who smash you.",
            "Ultimate: teleport above a target, again after each landing."),
    SHIELDBREAKER("Shieldbreaker", "&9", Material.SHIELD, true,
            "Passive: your hits extend enemy shield cooldowns; yours recovers faster.",
            "Ultimate: shockwave that disables shields and slows enemies."),
    TOMAHAWK("Tomahawk", "&6", Material.IRON_AXE, true,
            "Passive: 3 regenerating throws of a spinning Mace.",
            "Ultimate: homing Mace that hits hard and leaves Slowness and Glowing."),
    TANK("Tank", "&7", Material.NETHERITE_CHESTPLATE, true,
            "Passive: diamond armor becomes netherite, -30% armor wear, smash buff.",
            "Ultimate: smash damage cap and super golden apples."),
    THUNDER("Thunder", "&e", Material.LIGHTNING_ROD, true,
            "Passive: every 4th hit strikes lightning for true damage.",
            "Ultimate: every hit calls lightning, +15% melee damage."),
    BLAST("Blast", "&c", Material.TNT, true,
            "Passive: smash pulls enemies in, shocks and slows them.",
            "Ultimate: smash detonates a no-knockback explosion."),
    VAMPIRE("Vampire", "&4", Material.REDSTONE, true,
            "Passive: every hit heals you, scaled by your Mace tier.",
            "Ultimate: 15s lifesteal burst; overflow healing becomes Absorption."),
    ANCHOR("Anchor", "&3", Material.ANVIL, true,
            "Passive: untrusted players near you cannot be launched upward (wind charges) and get Slowness.",
            "Ultimate: gravity field that pulls enemies to the ground and removes their fall distance."),
    STONEWALL("Stonewall", "&8", Material.DEEPSLATE_BRICKS, true,
            "Passive: smashes on you deal less damage and reset the attacker's fall distance.",
            "Ultimate: stone ring where enemies gain no fall distance and wind charges do nothing."),
    SOVEREIGN("Sovereign", "&f", Material.CLOCK, false,
            "Passive: untrusted players near you are slowed.",
            "Ultimate: freezes untrusted players in place for 7s."),
    CURSED_DOMAIN("Cursed Domain", "&d", Material.WITHER_SKELETON_SKULL, false,
            "Passive: hits stack Curse Marks; 5 marks slow and prime a true-damage burst.",
            "Ultimate: a dome traps untrusted players, silences their ultimates.");

    private final String display;
    private final String color;
    private final Material icon;
    private final boolean obtainable;
    private final String passiveText;
    private final String ultimateText;

    AbilityType(String display, String color, Material icon, boolean obtainable,
                String passiveText, String ultimateText) {
        this.display = display;
        this.color = color;
        this.icon = icon;
        this.obtainable = obtainable;
        this.passiveText = passiveText;
        this.ultimateText = ultimateText;
    }

    public String display() { return display; }
    public String color() { return color; }
    public Material icon() { return icon; }
    /** false = special ability: never given on join, never rolled, admin only. */
    public boolean obtainable() { return obtainable; }
    public String passiveText() { return passiveText; }
    public String ultimateText() { return ultimateText; }
    public String key() { return name().toLowerCase(Locale.ROOT); }

    public static List<AbilityType> obtainableList() {
        List<AbilityType> out = new ArrayList<>();
        for (AbilityType t : values()) {
            if (t.obtainable) out.add(t);
        }
        return out;
    }

    /** Accepts enum names plus the aliases "time" (Sovereign) and "domain" (Cursed Domain). */
    public static AbilityType parse(String s) {
        if (s == null) return null;
        String n = s.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        switch (n) {
            case "TIME" -> n = "SOVEREIGN";
            case "DOMAIN", "CURSEDDOMAIN" -> n = "CURSED_DOMAIN";
            default -> { }
        }
        for (AbilityType t : values()) {
            if (t.name().equals(n)) return t;
        }
        return null;
    }
}
