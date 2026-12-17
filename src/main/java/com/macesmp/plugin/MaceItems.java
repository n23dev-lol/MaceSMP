package com.macesmp.plugin;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Creates and identifies the 12 unique Maces. Every Mace carries an id that the registry validates. */
public class MaceItems {
    private final MaceSMPPlugin plugin;
    public final NamespacedKey soulboundKey;
    public final NamespacedKey idKey;
    public final NamespacedKey abilityKey;

    public MaceItems(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        this.soulboundKey = new NamespacedKey(plugin, "soulbound_mace");
        this.idKey = new NamespacedKey(plugin, "mace_id");
        this.abilityKey = new NamespacedKey(plugin, "mace_ability");
    }

    // ---------------- identification ----------------

    public boolean isSoulbound(ItemStack item) {
        if (item == null || item.getType() != Material.MACE || !item.hasItemMeta()) return false;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(soulboundKey, PersistentDataType.BYTE);
    }

    public UUID maceId(ItemStack item) {
        if (!isSoulbound(item)) return null;
        String s = item.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        if (s == null) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public AbilityType maceAbility(ItemStack item) {
        if (!isSoulbound(item)) return null;
        String s = item.getItemMeta().getPersistentDataContainer().get(abilityKey, PersistentDataType.STRING);
        return AbilityType.parse(s);
    }

    // ---------------- creation ----------------

    public ItemStack createMace(AbilityType type, UUID id) {
        ItemStack it = new ItemStack(Material.MACE);
        ItemMeta meta = it.getItemMeta();
        meta.getPersistentDataContainer().set(soulboundKey, PersistentDataType.BYTE, (byte) 1);
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, id.toString());
        meta.getPersistentDataContainer().set(abilityKey, PersistentDataType.STRING, type.name());
        it.setItemMeta(meta);
        applyMeta(it, type);
        return it;
    }

    private boolean customModels() {
        return plugin.getConfig().getBoolean("resource-pack.custom-models", true);
    }

    /** Null when Density is turned off in the config, so it is neither added nor expected. */
    private Enchantment density() {
        if (!plugin.getConfig().getBoolean("mace.density-enabled", true)) return null;
        return Registry.ENCHANTMENT.get(NamespacedKey.minecraft("density"));
    }

    /** Null when Wind Burst is turned off in the config, so it is neither added nor expected. */
    private Enchantment windBurst() {
        if (!plugin.getConfig().getBoolean("mace.wind-burst-enabled", true)) return null;
        return Registry.ENCHANTMENT.get(NamespacedKey.minecraft("wind_burst"));
    }

    private int densityLevel() {
        return Math.max(1, plugin.getConfig().getInt("mace.density-level", 2));
    }

    private int windBurstLevel() {
        return Math.max(1, plugin.getConfig().getInt("mace.wind-burst-level", 1));
    }

    /** Name, lore, unbreakable flag and the fixed enchants (Density, plus Wind Burst if enabled). */
    public void applyMeta(ItemStack it, AbilityType a) {
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return;
        meta.displayName(Txt.item(a.color() + "&l" + a.display() + " Mace"));
        List<String> lore = new ArrayList<>();
        lore.add("&8Unique Mace &7- only 12 exist");
        if (!a.obtainable()) lore.add("&6★ SPECIAL ABILITY");
        lore.add("&7Ability: " + a.color() + a.display());
        lore.add("");
        lore.add("&6Passive: &7" + a.passiveText());
        lore.add("&dUltimate: &7" + a.ultimateText());
        lore.add("&aUltimate: &fShift + Right-Click");
        lore.add("");
        lore.add("&cDrops on death. Decays 60s after it hits the ground.");
        meta.lore(Txt.lore(lore));
        meta.setUnbreakable(true);
        // custom texture from the MaceSMP resource pack: macesmp:<ability>
        meta.setItemModel(customModels() ? new NamespacedKey("macesmp", a.key()) : null);
        for (Enchantment en : new ArrayList<>(meta.getEnchants().keySet())) meta.removeEnchant(en);
        Enchantment d = density();
        Enchantment w = windBurst();
        if (d != null) meta.addEnchant(d, densityLevel(), true);
        if (w != null) meta.addEnchant(w, windBurstLevel(), true);
        it.setItemMeta(meta);
    }

    /** True when the enchants / unbreakable flag were tampered with and need re-applying. */
    public boolean needsFix(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return false;
        if (!meta.isUnbreakable()) return true;
        AbilityType a = maceAbility(it);
        if (a != null) {
            NamespacedKey have = meta.hasItemModel() ? meta.getItemModel() : null;
            NamespacedKey want = customModels() ? new NamespacedKey("macesmp", a.key()) : null;
            if (!java.util.Objects.equals(have, want)) return true;
        }
        Map<Enchantment, Integer> have = meta.getEnchants();
        Enchantment d = density();
        Enchantment w = windBurst();
        int expected = (d != null ? 1 : 0) + (w != null ? 1 : 0);
        if (have.size() != expected) return true;
        if (d != null && have.getOrDefault(d, 0) != densityLevel()) return true;
        if (w != null && have.getOrDefault(w, 0) != windBurstLevel()) return true;
        return false;
    }
}
