package com.macesmp.plugin;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

public class PlayerData {
    private final UUID uuid;
    private String name;
    private AbilityType ability;   // transient: set only while the player carries a valid Mace
    private final Set<UUID> trusted = new LinkedHashSet<>();

    // transient state (never saved)
    public long spearWindowStart = 0L;
    public int spearUsed = 0;
    public long spearLastCount = 0L;
    public int thunderHits = 0;

    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
        this.ability = null;
    }

    public UUID uuid() { return uuid; }
    public String name() { return name; }
    public void setName(String name) { this.name = name; }
    public AbilityType ability() { return ability; }
    public void setAbility(AbilityType ability) { this.ability = ability; }
    public Set<UUID> trusted() { return trusted; }

    public void resetCounters() {
        spearWindowStart = 0L;
        spearUsed = 0;
        spearLastCount = 0L;
        thunderHits = 0;
    }
}
