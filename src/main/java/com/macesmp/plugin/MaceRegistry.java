package com.macesmp.plugin;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * Source of truth for the 12 Maces: which ones exist, who holds them, which lie on the ground.
 * Every Mace item carries an id. An item is only valid while its id matches the registry entry
 * AND its location matches the recorded state. Anything else (restored backups, duplicates,
 * decayed or already claimed maces) is removed, which makes rollback plugins harmless.
 */
public class MaceRegistry {
    public enum State { NONE, HELD, DROPPED, DECAYED }

    public static final class Rec {
        public UUID id;
        public State state = State.NONE;
        public UUID holder;
        public String holderName = "";
        public long dropEnd;
        public UUID dropEntity;
        // transient
        public Location lastSafe;
        public int missing;
    }

    private final MaceSMPPlugin plugin;
    private final File file;
    private final Map<AbilityType, Rec> recs = new EnumMap<>(AbilityType.class);

    public MaceRegistry(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "maces.yml");
        for (AbilityType t : AbilityType.values()) recs.put(t, new Rec());
    }

    public Rec rec(AbilityType t) {
        return recs.get(t);
    }

    /** True when a Mace of this type currently exists in the world (held or on the ground). */
    public boolean exists(AbilityType t) {
        State s = recs.get(t).state;
        return s == State.HELD || s == State.DROPPED;
    }

    // ---------------- persistence ----------------

    public void load() {
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = cfg.getConfigurationSection("maces");
        if (sec == null) return;
        for (AbilityType t : AbilityType.values()) {
            ConfigurationSection s = sec.getConfigurationSection(t.name());
            if (s == null) continue;
            Rec r = recs.get(t);
            try {
                String id = s.getString("id");
                r.id = id == null || id.isEmpty() ? null : UUID.fromString(id);
                r.state = State.valueOf(s.getString("state", "NONE"));
                String h = s.getString("holder");
                r.holder = h == null || h.isEmpty() ? null : UUID.fromString(h);
                r.holderName = s.getString("holder-name", "");
                r.dropEnd = s.getLong("drop-end", 0L);
                String de = s.getString("drop-entity");
                r.dropEntity = de == null || de.isEmpty() ? null : UUID.fromString(de);
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Bad entry for " + t + " in maces.yml, resetting it.");
                recs.put(t, new Rec());
            }
        }
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (AbilityType t : AbilityType.values()) {
            Rec r = recs.get(t);
            String b = "maces." + t.name();
            cfg.set(b + ".id", r.id == null ? "" : r.id.toString());
            cfg.set(b + ".state", r.state.name());
            cfg.set(b + ".holder", r.holder == null ? "" : r.holder.toString());
            cfg.set(b + ".holder-name", r.holderName);
            cfg.set(b + ".drop-end", r.dropEnd);
            cfg.set(b + ".drop-entity", r.dropEntity == null ? "" : r.dropEntity.toString());
        }
        writeAtomic(file, cfg.saveToString());
    }

    /** Crash safe write: temp file then atomic move. */
    public static void writeAtomic(File target, String content) {
        try {
            File dir = target.getParentFile();
            if (dir != null && !dir.exists()) dir.mkdirs();
            File tmp = new File(dir, target.getName() + ".tmp");
            Files.writeString(tmp.toPath(), content, StandardCharsets.UTF_8);
            try {
                Files.move(tmp.toPath(), target.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFail) {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Bukkit.getLogger().severe("[MaceSMP] Failed to save " + target.getName() + ": " + e.getMessage());
        }
    }

    // ---------------- lifecycle ----------------

    /** Creates a brand new Mace (new id) and marks the player as its holder. */
    public ItemStack issue(AbilityType t, Player holder) {
        Rec r = recs.get(t);
        r.id = UUID.randomUUID();
        r.state = State.HELD;
        r.holder = holder.getUniqueId();
        r.holderName = holder.getName();
        r.dropEnd = 0L;
        r.dropEntity = null;
        r.missing = 0;
        save();
        return plugin.items().createMace(t, r.id);
    }

    /** Mace is gone (lost / removed). Its id is revoked so no copy can ever come back. */
    public void release(AbilityType t, String why) {
        Rec r = recs.get(t);
        plugin.getLogger().info("Mace " + t + " released (" + why + ").");
        r.id = null;
        r.state = State.NONE;
        r.holder = null;
        r.dropEnd = 0L;
        r.dropEntity = null;
        r.missing = 0;
        save();
    }

    private void decay(AbilityType t) {
        Rec r = recs.get(t);
        r.id = null;
        r.state = State.DECAYED;
        r.holder = null;
        r.dropEnd = 0L;
        r.dropEntity = null;
        save();
        Bukkit.broadcast(Txt.c("&c&lA Mace has decayed after being left unclaimed!"));
    }

    /** True if this stack is the registered Mace and {@code holder} is its registered holder. */
    public boolean validFor(ItemStack item, UUID holder) {
        AbilityType t = plugin.items().maceAbility(item);
        UUID id = plugin.items().maceId(item);
        if (t == null || id == null) return false;
        Rec r = recs.get(t);
        return r.state == State.HELD && id.equals(r.id) && holder.equals(r.holder);
    }

    /** True if this stack is the registered Mace and is registered as lying on the ground. */
    public boolean validDropped(ItemStack item) {
        AbilityType t = plugin.items().maceAbility(item);
        UUID id = plugin.items().maceId(item);
        if (t == null || id == null) return false;
        Rec r = recs.get(t);
        return r.state == State.DROPPED && id.equals(r.id);
    }

    // ---------------- ground handling ----------------

    /** Registers an item entity as the dropped Mace: invulnerable, 60s decay timer, countdown above it. */
    public void markDropped(Item entity) {
        ItemStack st = entity.getItemStack();
        AbilityType t = plugin.items().maceAbility(st);
        if (t == null) return;
        Rec r = recs.get(t);
        if (r.id == null || !r.id.equals(plugin.items().maceId(st))) {
            entity.remove(); // not the registered mace
            return;
        }
        r.state = State.DROPPED;
        r.holder = null;
        r.dropEntity = entity.getUniqueId();
        long secs = Math.max(5, plugin.getConfig().getInt("mace.decay-seconds", 60));
        r.dropEnd = System.currentTimeMillis() + secs * 1000L;
        r.lastSafe = entity.getLocation().clone();
        entity.setInvulnerable(true);
        entity.setUnlimitedLifetime(true);
        entity.setCustomNameVisible(true);
        entity.setGlowing(true);
        updateLabel(entity, t, secs);
        save();
    }

    /** Spawns the Mace on the ground and starts its decay timer. */
    public void dropAt(ItemStack mace, Location loc) {
        if (loc.getWorld() == null) return;
        Item it = loc.getWorld().dropItem(loc, mace);
        markDropped(it);
    }

    /**
     * An admin edited {@code owner}'s inventory (InvSee++). If the stack is the registered, held Mace,
     * {@code owner} becomes its holder. Returns true when the stack is a valid registered Mace.
     */
    public boolean adopt(ItemStack item, UUID owner, String ownerName) {
        AbilityType t = plugin.items().maceAbility(item);
        UUID id = plugin.items().maceId(item);
        if (t == null || id == null) return false;
        Rec r = recs.get(t);
        if (r.state != State.HELD || !id.equals(r.id)) return false;
        r.missing = 0;
        if (!owner.equals(r.holder)) {
            plugin.getLogger().info("Mace " + t + " moved to " + ownerName + " by an admin (InvSee++).");
            r.holder = owner;
            r.holderName = ownerName;
            save();
        }
        return true;
    }

    /** A player picked the dropped Mace up. */
    public void claim(Player p, Item entity) {
        ItemStack st = entity.getItemStack();
        AbilityType t = plugin.items().maceAbility(st);
        if (t == null) return;
        Rec r = recs.get(t);
        if (r.state != State.DROPPED || !r.id.equals(plugin.items().maceId(st))) return;
        r.state = State.HELD;
        r.holder = p.getUniqueId();
        r.holderName = p.getName();
        r.dropEnd = 0L;
        r.dropEntity = null;
        r.missing = 0;
        save();
    }

    private void updateLabel(Item entity, AbilityType t, long secs) {
        entity.customName(Txt.c(t.color() + "&l" + t.display() + " Mace &8| &e" + Math.max(0, secs) + "s"));
    }

    /** Runs every 10 ticks: countdown labels, decay and void rescue. */
    public void tick() {
        long now = System.currentTimeMillis();
        boolean dirty = false;
        for (AbilityType t : AbilityType.values()) {
            Rec r = recs.get(t);
            if (r.state != State.DROPPED) continue;
            Entity ent = r.dropEntity == null ? null : Bukkit.getEntity(r.dropEntity);
            long remainingMs = r.dropEnd - now;
            if (remainingMs <= 0L) {
                if (ent != null) ent.remove();
                decay(t);
                dirty = true;
                continue;
            }
            if (ent instanceof Item it && it.isValid()) {
                updateLabel(it, t, (remainingMs + 999L) / 1000L);
                Location l = it.getLocation();
                if (l.getWorld() != null && l.getY() < l.getWorld().getMinHeight() + 3 && r.lastSafe != null
                        && r.lastSafe.getWorld() != null) {
                    it.teleport(r.lastSafe);
                    it.setVelocity(new org.bukkit.util.Vector(0, 0.2, 0));
                } else if (it.isOnGround()) {
                    r.lastSafe = l.clone();
                }
            }
        }
        if (dirty) save();
    }

    // ---------------- inventory enforcement ----------------

    public boolean holdsAny(Player p) {
        for (ItemStack s : p.getInventory().getContents()) {
            if (plugin.items().isSoulbound(s)) return true;
        }
        return plugin.items().isSoulbound(p.getItemOnCursor());
    }

    /**
     * Scans a player's inventory, cursor and ender chest. Valid Mace stays (max 1), everything
     * else is removed. Returns the ability of the Mace the player legitimately holds, or null.
     */
    public AbilityType sync(Player p) {
        return sync(p, false);
    }

    /** {@code force} skips the grace period before a missing Mace is released (admin edits). */
    public AbilityType sync(Player p, boolean force) {
        UUID pid = p.getUniqueId();
        MaceItems items = plugin.items();
        PlayerInventory inv = p.getInventory();
        AbilityType held = null;

        ItemStack[] contents = inv.getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (!items.isSoulbound(s)) continue;
            AbilityType t = items.maceAbility(s);
            if (t == null || !validFor(s, pid)) {
                inv.setItem(i, null);
                plugin.getLogger().warning("Removed an invalid Mace from " + p.getName() + " (restored, duplicate or revoked).");
                continue;
            }
            if (held != null) {
                // second valid Mace: keep the limit, put it on the ground with its decay timer
                inv.setItem(i, null);
                dropAt(s, p.getLocation());
                plugin.msg(p, "&cYou can only carry one Mace.");
                continue;
            }
            held = t;
            if (items.needsFix(s)) {
                items.applyMeta(s, t);
                inv.setItem(i, s);
            }
        }

        ItemStack cur = p.getItemOnCursor();
        if (items.isSoulbound(cur)) {
            AbilityType t = items.maceAbility(cur);
            if (t != null && held == null && validFor(cur, pid)) {
                held = t;
            } else {
                p.setItemOnCursor(null);
                plugin.getLogger().warning("Removed an invalid Mace from " + p.getName() + "'s cursor.");
            }
        }

        Inventory ender = p.getEnderChest();
        ItemStack[] ec = ender.getContents();
        for (int i = 0; i < ec.length; i++) {
            ItemStack s = ec[i];
            if (!items.isSoulbound(s)) continue;
            AbilityType t = items.maceAbility(s);
            ender.setItem(i, null);
            if (t != null && held == null && validFor(s, pid)) {
                inv.addItem(s); // legit mace that ended up in the ender chest: give it back
                held = t;
            }
        }

        // a registered holder who no longer carries it (e.g. rolled back to an older backup)
        for (AbilityType t : AbilityType.values()) {
            Rec r = recs.get(t);
            if (r.state == State.HELD && pid.equals(r.holder)) {
                r.holderName = p.getName();
                if (t == held) {
                    r.missing = 0;
                } else if (force || ++r.missing >= 6) {
                    release(t, p.getName() + " no longer carries it");
                }
            }
        }
        return held;
    }

    /** Removes stale Mace item entities (chunk loads): anything not matching the registry. */
    public void purgeStaleEntity(Item it) {
        ItemStack st = it.getItemStack();
        if (!plugin.items().isSoulbound(st)) return;
        AbilityType t = plugin.items().maceAbility(st);
        UUID id = plugin.items().maceId(st);
        Rec r = t == null ? null : recs.get(t);
        boolean ok = r != null && r.state == State.DROPPED && id != null && id.equals(r.id)
                && it.getUniqueId().equals(r.dropEntity);
        if (!ok) it.remove();
    }

    public int countExisting() {
        int n = 0;
        for (AbilityType t : AbilityType.values()) if (exists(t)) n++;
        return n;
    }

    public Material icon(AbilityType t) {
        return t.icon();
    }
}
