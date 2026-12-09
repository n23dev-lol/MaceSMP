package com.macesmp.plugin;

import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/**
 * Netherite cap and Tank conversion helpers. Conversion keeps enchantments, trims,
 * name, lore and the durability fraction because the same ItemMeta is carried over.
 */
public final class ArmorUtil {
    private ArmorUtil() {}

    public static boolean isArmorPiece(Material m) {
        if (m == null) return false;
        String n = m.name();
        return n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
    }

    public static boolean isNetheriteArmor(ItemStack i) {
        return i != null && isArmorPiece(i.getType()) && i.getType().name().startsWith("NETHERITE_");
    }

    public static boolean isDiamondArmor(ItemStack i) {
        return i != null && isArmorPiece(i.getType()) && i.getType().name().startsWith("DIAMOND_");
    }

    public static boolean isMarked(MaceSMPPlugin plugin, ItemStack i) {
        if (i == null || !i.hasItemMeta()) return false;
        return i.getItemMeta().getPersistentDataContainer().has(plugin.tankMarkKey(), PersistentDataType.BYTE);
    }

    private static ItemStack convert(MaceSMPPlugin plugin, ItemStack item, Material target, boolean mark) {
        if (item == null || target == null) return item;
        Material old = item.getType();
        ItemStack out = item.clone();
        ItemMeta before = item.hasItemMeta() ? item.getItemMeta() : null;
        double fraction = 0;
        if (before instanceof Damageable dm && old.getMaxDurability() > 0) {
            fraction = (double) dm.getDamage() / old.getMaxDurability();
        }
        out.setType(target);
        ItemMeta meta = out.getItemMeta();
        if (meta != null) {
            if (meta instanceof Damageable dm2 && target.getMaxDurability() > 0) {
                dm2.setDamage((int) Math.round(fraction * target.getMaxDurability()));
            }
            if (mark) {
                meta.getPersistentDataContainer().set(plugin.tankMarkKey(), PersistentDataType.BYTE, (byte) 1);
            } else {
                meta.getPersistentDataContainer().remove(plugin.tankMarkKey());
            }
            out.setItemMeta(meta);
        }
        return out;
    }

    public static ItemStack toNetherite(MaceSMPPlugin plugin, ItemStack diamond) {
        Material target = Material.matchMaterial("NETHERITE_" + diamond.getType().name().substring("DIAMOND_".length()));
        return convert(plugin, diamond, target, true);
    }

    public static ItemStack toDiamond(MaceSMPPlugin plugin, ItemStack netherite) {
        Material target = Material.matchMaterial("DIAMOND_" + netherite.getType().name().substring("NETHERITE_".length()));
        return convert(plugin, netherite, target, false);
    }

    /** Converts a Tank-made (marked) netherite stack back to diamond, otherwise returns it unchanged. */
    public static ItemStack revertIfMarked(MaceSMPPlugin plugin, ItemStack item) {
        if (isNetheriteArmor(item) && isMarked(plugin, item)) return toDiamond(plugin, item);
        return item;
    }

    public static boolean isTank(MaceSMPPlugin plugin, Player p) {
        PlayerData pd = plugin.data().get(p.getUniqueId());
        return pd != null && pd.ability() == AbilityType.TANK;
    }

    /**
     * Applies all armor rules to a player right now:
     * - TANK: diamond armor in armor slots becomes netherite; Tank-made netherite found
     *   anywhere outside the armor slots reverts to diamond.
     * - everyone else: Tank-made netherite reverts to diamond (also while equipped),
     *   real netherite in armor slots is moved to the inventory.
     */
    public static void enforce(MaceSMPPlugin plugin, Player p) {
        PlayerInventory inv = p.getInventory();
        boolean tank = isTank(plugin, p);
        ItemStack[] armor = inv.getArmorContents();
        boolean armorChanged = false;
        for (int i = 0; i < armor.length; i++) {
            ItemStack a = armor[i];
            if (a == null) continue;
            if (tank) {
                if (isDiamondArmor(a)) {
                    armor[i] = toNetherite(plugin, a);
                    armorChanged = true;
                }
            } else if (isNetheriteArmor(a)) {
                if (isMarked(plugin, a)) {
                    armor[i] = toDiamond(plugin, a);
                    armorChanged = true;
                } else {
                    armor[i] = null;
                    armorChanged = true;
                    java.util.Map<Integer, ItemStack> left = inv.addItem(a);
                    for (ItemStack rest : left.values()) {
                        p.getWorld().dropItemNaturally(p.getLocation(), rest);
                    }
                }
            }
        }
        if (armorChanged) inv.setArmorContents(armor);

        // everything that is not an armor slot: revert Tank-made netherite
        ItemStack[] storage = inv.getStorageContents();
        boolean storageChanged = false;
        for (int i = 0; i < storage.length; i++) {
            ItemStack s = storage[i];
            if (isNetheriteArmor(s) && isMarked(plugin, s)) {
                storage[i] = toDiamond(plugin, s);
                storageChanged = true;
            }
        }
        if (storageChanged) inv.setStorageContents(storage);

        ItemStack off = inv.getItemInOffHand();
        if (isNetheriteArmor(off) && isMarked(plugin, off)) inv.setItemInOffHand(toDiamond(plugin, off));
        ItemStack cur = p.getItemOnCursor();
        if (isNetheriteArmor(cur) && isMarked(plugin, cur)) p.setItemOnCursor(toDiamond(plugin, cur));
    }
}
