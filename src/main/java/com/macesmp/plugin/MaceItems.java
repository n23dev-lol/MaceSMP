package com.macesmp.plugin;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public class MaceItems {
    private final MaceSMPPlugin plugin;
    public final NamespacedKey soulboundKey;
    public final NamespacedKey rerollKey;
    public final NamespacedKey upgradeKey;
    private final NamespacedKey rerollRecipeKey;
    private final NamespacedKey upgradeRecipeKey;

    public MaceItems(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        this.soulboundKey = new NamespacedKey(plugin, "soulbound_mace");
        this.rerollKey = new NamespacedKey(plugin, "ability_reroll");
        this.upgradeKey = new NamespacedKey(plugin, "mace_upgrade");
        this.rerollRecipeKey = new NamespacedKey(plugin, "recipe_reroll");
        this.upgradeRecipeKey = new NamespacedKey(plugin, "recipe_upgrade");
    }

    // ---------------- identification ----------------

    private boolean has(ItemStack item, NamespacedKey key) {
        if (item == null || item.getType() == Material.AIR || !item.hasItemMeta()) return false;
        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        return pdc.has(key, PersistentDataType.BYTE);
    }

    public boolean isSoulbound(ItemStack item) {
        return item != null && item.getType() == Material.MACE && has(item, soulboundKey);
    }

    public boolean isReroll(ItemStack item) { return has(item, rerollKey); }

    public boolean isUpgrade(ItemStack item) { return has(item, upgradeKey); }

    // ---------------- mace ----------------

    public ItemStack createMace(PlayerData pd) {
        ItemStack it = new ItemStack(Material.MACE);
        applyMaceMeta(it, pd);
        return it;
    }

    public void applyMaceMeta(ItemStack it, PlayerData pd) {
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return;
        AbilityType a = pd.ability();
        meta.displayName(Txt.item(a.color() + "&l" + a.display() + " Mace &8[&e+" + pd.tier() + "&8]"));
        double bonus = plugin.getConfig().getDouble("damage-bonus-per-tier", 0.05) * (pd.tier() - 1) * 100.0;
        List<String> lore = new ArrayList<>();
        lore.add("&8Soulbound");
        if (!a.obtainable()) lore.add("&6\u2605 SPECIAL ABILITY &8(unobtainable)");
        lore.add("&7Ability: " + a.color() + a.display());
        lore.add("&7Tier: &e+" + pd.tier() + " &8(&7+" + String.format("%.0f", bonus) + "% damage&8)");
        lore.add("");
        lore.add("&6Passive: &7" + a.passiveText());
        lore.add("&dUltimate: &7" + a.ultimateText());
        lore.add(pd.tier() >= plugin.maxTier()
                ? "&aUltimate unlocked: &fShift + Right-Click"
                : "&cUltimate unlocks at +" + plugin.maxTier());
        meta.lore(Txt.lore(lore));
        meta.setUnbreakable(true);
        meta.getPersistentDataContainer().set(soulboundKey, PersistentDataType.BYTE, (byte) 1);
        if (plugin.getConfig().getBoolean("mace-enchants-blocked", true)) {
            for (org.bukkit.enchantments.Enchantment en : new ArrayList<>(meta.getEnchants().keySet())) {
                meta.removeEnchant(en);
            }
            org.bukkit.enchantments.Enchantment wb = windBurst();
            if (wb != null && pd.tier() >= plugin.getConfig().getInt("wind-burst-min-tier", 4)) {
                meta.addEnchant(wb, Math.max(1, plugin.getConfig().getInt("wind-burst-level", 1)), true);
            }
        }
        it.setItemMeta(meta);
    }

    private org.bukkit.enchantments.Enchantment windBurst() {
        return org.bukkit.Registry.ENCHANTMENT.get(NamespacedKey.minecraft("wind_burst"));
    }

    /** True when the item carries enchants other than the allowed Wind Burst. */
    private boolean enchantsWrong(ItemStack it, PlayerData pd) {
        ItemMeta meta = it.getItemMeta();
        if (meta == null) return false;
        org.bukkit.enchantments.Enchantment wb = windBurst();
        boolean wantWb = wb != null && pd.tier() >= plugin.getConfig().getInt("wind-burst-min-tier", 4);
        int level = Math.max(1, plugin.getConfig().getInt("wind-burst-level", 1));
        java.util.Map<org.bukkit.enchantments.Enchantment, Integer> have = meta.getEnchants();
        if (wantWb) return have.size() != 1 || have.getOrDefault(wb, 0) != level;
        return !have.isEmpty();
    }

    /** Strips illegal enchants / grants Wind Burst on every soulbound mace the player carries. */
    public void sanitizeMaces(Player p, PlayerData pd) {
        if (!plugin.getConfig().getBoolean("mace-enchants-blocked", true)) return;
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack st = contents[i];
            if (isSoulbound(st) && enchantsWrong(st, pd)) {
                applyMaceMeta(st, pd);
                p.getInventory().setItem(i, st);
            }
        }
    }

    public boolean hasMace(Player p) {
        for (ItemStack s : p.getInventory().getContents()) {
            if (isSoulbound(s)) return true;
        }
        return isSoulbound(p.getItemOnCursor());
    }

    /** Re-applies name/lore to every Soulbound Mace the player carries. */
    public void updateMaces(Player p, PlayerData pd) {
        ItemStack[] contents = p.getInventory().getContents();
        for (int i = 0; i < contents.length; i++) {
            ItemStack s = contents[i];
            if (isSoulbound(s)) {
                applyMaceMeta(s, pd);
                p.getInventory().setItem(i, s);
            }
        }
        ItemStack cur = p.getItemOnCursor();
        if (isSoulbound(cur)) {
            applyMaceMeta(cur, pd);
            p.setItemOnCursor(cur);
        }
    }

    /** Gives a mace if missing. Returns true when one was given. */
    public boolean ensureMace(Player p, PlayerData pd) {
        if (hasMace(p)) return false;
        ItemStack mace = createMace(pd);
        java.util.Map<Integer, ItemStack> left = p.getInventory().addItem(mace);
        if (!left.isEmpty()) {
            // inventory full: replace offhand-less fallback, drop nothing (soulbound), put in slot 8
            ItemStack old = p.getInventory().getItem(8);
            p.getInventory().setItem(8, mace);
            if (old != null && old.getType() != Material.AIR) {
                p.getWorld().dropItemNaturally(p.getLocation(), old);
            }
        }
        return true;
    }

    // ---------------- reroll / upgrade ----------------

    private Material material(String path, Material def) {
        String s = plugin.getConfig().getString(path, def.name());
        Material m = Material.matchMaterial(s == null ? def.name() : s);
        return m == null ? def : m;
    }

    public ItemStack createReroll(int amount) {
        ItemStack it = new ItemStack(material("items.reroll.material", Material.ECHO_SHARD), Math.max(1, amount));
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Txt.item(plugin.getConfig().getString("items.reroll.name", "&d&lAbility Reroll")));
        meta.lore(Txt.lore("&7Right-click to switch to a",
                "&7different random ability.", "", "&8Consumed on use"));
        meta.getPersistentDataContainer().set(rerollKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    public ItemStack createUpgrade(int amount) {
        ItemStack it = new ItemStack(material("items.upgrade.material", Material.AMETHYST_SHARD), Math.max(1, amount));
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Txt.item(plugin.getConfig().getString("items.upgrade.name", "&6&lMace Upgrade")));
        meta.lore(Txt.lore("&7Right-click to raise your", "&7Mace tier by &e+1&7.", "", "&8Consumed on use"));
        meta.getPersistentDataContainer().set(upgradeKey, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(meta);
        return it;
    }

    // ---------------- recipes ----------------

    public void registerRecipes() {
        Bukkit.removeRecipe(rerollRecipeKey);
        Bukkit.removeRecipe(upgradeRecipeKey);
        register("items.reroll.recipe", rerollRecipeKey, createReroll(1));
        register("items.upgrade.recipe", upgradeRecipeKey, createUpgrade(1));
    }

    public void unregisterRecipes() {
        Bukkit.removeRecipe(rerollRecipeKey);
        Bukkit.removeRecipe(upgradeRecipeKey);
    }

    private void register(String path, NamespacedKey key, ItemStack result) {
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection(path);
        if (sec == null) return;
        try {
            List<String> shape = sec.getStringList("shape");
            if (shape.isEmpty() || shape.size() > 3) throw new IllegalArgumentException("shape must have 1-3 rows");
            ShapedRecipe recipe = new ShapedRecipe(key, result);
            recipe.shape(shape.toArray(new String[0]));
            ConfigurationSection ing = sec.getConfigurationSection("ingredients");
            if (ing == null) throw new IllegalArgumentException("missing ingredients");
            for (String k : ing.getKeys(false)) {
                Material m = Material.matchMaterial(ing.getString(k, ""));
                if (m == null || k.length() != 1) throw new IllegalArgumentException("bad ingredient " + k);
                recipe.setIngredient(k.charAt(0), m);
            }
            Bukkit.addRecipe(recipe);
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().warning("Invalid recipe at " + path + ": " + ex.getMessage());
        }
    }

    /** Human readable recipe grid for the GUI: 9 materials (null = empty). */
    public Material[] recipeGrid(String path) {
        Material[] grid = new Material[9];
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection(path);
        if (sec == null) return grid;
        List<String> shape = sec.getStringList("shape");
        ConfigurationSection ing = sec.getConfigurationSection("ingredients");
        if (ing == null) return grid;
        for (int r = 0; r < shape.size() && r < 3; r++) {
            String row = shape.get(r);
            for (int c = 0; c < row.length() && c < 3; c++) {
                char ch = row.charAt(c);
                if (ch == ' ') continue;
                Material m = Material.matchMaterial(ing.getString(String.valueOf(ch), ""));
                grid[r * 3 + c] = m;
            }
        }
        return grid;
    }

    public Component nameOf(AbilityType t) {
        return Txt.item(t.color() + "&l" + t.display());
    }
}
