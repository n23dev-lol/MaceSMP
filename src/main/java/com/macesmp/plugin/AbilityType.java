package com.macesmp.plugin;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public enum AbilityType {
    SPEAR("Spear", "&b", Material.TRIDENT, true,
            "3 spear lunges per 30s window (others get 1).",
            "15s of infinite lunges and full hunger."),
    TELEPORT("Teleport", "&5", Material.ENDER_PEARL, true,
            "Blink behind attackers who smash you.",
            "Teleport above a player, again after each landing; target gets Slowness."),
    SHIELDBREAKER("Shieldbreaker", "&9", Material.SHIELD, true,
            "Shields you break stay down longer; yours recovers faster.",
            "Shockwave that disables shields and slows/weakens enemies."),
    TOMAHAWK("Tomahawk", "&6", Material.IRON_AXE, true,
            "3 regenerating throws of a spinning Mace.",
            "Homing Mace: huge damage, Slowness and Glowing."),
    TANK("Tank", "&7", Material.NETHERITE_CHESTPLATE, true,
            "Diamond armor becomes netherite, less armor wear, smash buff.",
            "Smash damage cap, Absorption and Regeneration."),
    THUNDER("Thunder", "&e", Material.LIGHTNING_ROD, true,
            "Every 4th fully charged hit strikes lightning for true damage.",
            "Every fully charged hit calls lightning, +15% melee damage."),
    BLAST("Blast", "&c", Material.TNT, true,
            "Smash pulls enemies in, shocks and slows them.",
            "Smash detonates a no-knockback explosion."),
    VAMPIRE("Vampire", "&4", Material.REDSTONE, true,
            "Every hit heals you, a fixed amount.",
            "15s lifesteal burst; overflow becomes Absorption."),
    ANCHOR("Anchor", "&3", Material.ANVIL, true,
            "Enemy wind charges fail near you; launches are cancelled and enemies slowed.",
            "Gravity field that pulls enemies down and removes fall distance."),
    STONEWALL("Stonewall", "&8", Material.DEEPSLATE_BRICKS, true,
            "Smashes on you deal less damage and reset the attacker's fall distance.",
            "Stone ring: no fall distance for enemies, wind charges do nothing."),
    SOVEREIGN("Sovereign", "&f", Material.CLOCK, false,
            "Untrusted players near you are slowed.",
            "Freezes untrusted players for 7s, then slows them."),
    CURSED_DOMAIN("Cursed Domain", "&d", Material.WITHER_SKELETON_SKULL, false,
            "Hits stack Curse Marks; 5 marks trigger a true-damage burst.",
            "Red dome traps enemies: no damage, Slowness III, Nausea, Curse Marks.");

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
