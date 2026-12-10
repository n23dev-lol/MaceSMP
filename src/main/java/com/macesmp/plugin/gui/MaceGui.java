package com.macesmp.plugin.gui;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.Txt;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** /macesmp gui : overview, abilities, recipes and an admin panel. */
public class MaceGui implements Listener {
    public enum View { MAIN, ABILITIES, RECIPES, ADMIN }

    private static final class Holder implements InventoryHolder {
        final View view;
        Inventory inventory;

        Holder(View view) {
            this.view = view;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final int[] ABILITY_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 30, 32};
    private static final int[] ADMIN_ABILITY_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23};

    private final MaceSMPPlugin plugin;

    public MaceGui(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player p) {
        open(p, View.MAIN);
    }

    public void open(Player p, View view) {
        Holder holder = new Holder(view);
        String title = switch (view) {
            case MAIN -> "&6&lMaceSMP";
            case ABILITIES -> "&6&lAbilities";
            case RECIPES -> "&6&lRecipes";
            case ADMIN -> "&c&lAdmin Panel";
        };
        Inventory inv = Bukkit.createInventory(holder, 54, Txt.c(title));
        holder.inventory = inv;
        ItemStack filler = icon(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, filler);
        switch (view) {
            case MAIN -> fillMain(inv, p);
            case ABILITIES -> fillAbilities(inv);
            case RECIPES -> fillRecipes(inv);
            case ADMIN -> fillAdmin(inv, p);
        }
        p.openInventory(inv);
    }

    // ---------------- helpers ----------------

    private ItemStack icon(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Txt.item(name));
        if (lore.length > 0) meta.lore(Txt.lore(lore));
        it.setItemMeta(meta);
        return it;
    }

    private ItemStack icon(Material m, String name, List<String> lore) {
        return icon(m, name, lore.toArray(new String[0]));
    }

    private void back(Inventory inv) {
        inv.setItem(49, icon(Material.ARROW, "&eBack", "&7Return to the main menu"));
    }

    // ---------------- views ----------------

    private void fillMain(Inventory inv, Player p) {
        PlayerData pd = plugin.pd(p);
        AbilityType a = pd.ability();
        List<String> lore = new ArrayList<>();
        lore.add("&7Tier: &e+" + pd.tier() + " &8/ &e+" + plugin.maxTier());
        lore.add("");
        lore.add("&6Passive: &7" + a.passiveText());
        lore.add("&dUltimate: &7" + a.ultimateText());
        lore.add("");
        if (pd.tier() < plugin.maxTier()) {
            lore.add("&cUltimate unlocks at +" + plugin.maxTier());
        } else if (plugin.abilities().isUltActive(p)) {
            lore.add("&aUltimate ACTIVE");
        } else if (plugin.abilities().ultRemainingMs(p) > 0) {
            lore.add("&cUltimate cooldown: " + (plugin.abilities().ultRemainingMs(p) + 999) / 1000 + "s");
        } else {
            lore.add("&aUltimate ready - Shift + Right-Click");
        }
        inv.setItem(13, icon(a.icon(), a.color() + "&l" + a.display(), lore));
        inv.setItem(20, icon(Material.BOOK, "&eAbilities", "&7Browse all 7 abilities"));
        inv.setItem(22, icon(Material.CRAFTING_TABLE, "&eRecipes", "&7Ability Reroll and Mace Upgrade"));

        List<String> trusted = new ArrayList<>();
        trusted.add("&7Use &e/trust add <player>&7 to add.");
        trusted.add("");
        if (pd.trusted().isEmpty()) {
            trusted.add("&8Nobody trusted yet");
        }
        for (UUID u : pd.trusted()) {
            PlayerData td = plugin.data().get(u);
            String n = td != null ? td.name() : Bukkit.getOfflinePlayer(u).getName();
            trusted.add("&a- &f" + (n == null ? u.toString() : n));
        }
        inv.setItem(24, icon(Material.PLAYER_HEAD, "&eTrusted players", trusted));
        inv.setItem(31, icon(Material.CLOCK, "&eCooldowns", "&7Use &e/cooldown&7 for details"));
        if (p.hasPermission("macesmp.admin")) {
            inv.setItem(40, icon(Material.COMMAND_BLOCK, "&cAdmin panel", "&7Set ability / tier, give items"));
        }
        inv.setItem(49, icon(Material.BARRIER, "&cClose"));
    }

    private void fillAbilities(Inventory inv) {
        AbilityType[] all = AbilityType.values();
        for (int i = 0; i < all.length; i++) {
            AbilityType t = all[i];
            inv.setItem(ABILITY_SLOTS[i], icon(t.icon(), t.color() + "&l" + t.display(),
                    t.obtainable() ? "&aObtainable" : "&6\u2605 SPECIAL - unobtainable (admin only)",
                    "&6Passive: &7" + t.passiveText(),
                    "&dUltimate (+" + plugin.maxTier() + "): &7" + t.ultimateText(),
                    "",
                    "&8Cooldown: &7" + plugin.getConfig().getInt("abilities." + t.key() + ".ult-cooldown", 0) + "s"));
        }
        back(inv);
    }

    private void drawGrid(Inventory inv, String path, int colOffset, Material fallback) {
        Material[] grid = plugin.items().recipeGrid(path);
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) {
                Material m = grid[r * 3 + c];
                int slot = (1 + r) * 9 + colOffset + c;
                inv.setItem(slot, m == null ? icon(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&8Empty")
                        : icon(m, "&f" + pretty(m)));
            }
        }
    }

    private String pretty(Material m) {
        String[] parts = m.name().toLowerCase().split("_");
        StringBuilder sb = new StringBuilder();
        for (String s : parts) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(s.charAt(0))).append(s.substring(1));
        }
        return sb.toString();
    }

    private void fillRecipes(Inventory inv) {
        drawGrid(inv, "items.reroll.recipe", 1, Material.AIR);
        drawGrid(inv, "items.upgrade.recipe", 5, Material.AIR);
        inv.setItem(38, plugin.items().createReroll(1));
        inv.setItem(42, plugin.items().createUpgrade(1));
        inv.setItem(4, icon(Material.PAPER, "&7Crafting table recipes"));
        back(inv);
    }

    private void fillAdmin(Inventory inv, Player p) {
        PlayerData pd = plugin.pd(p);
        AbilityType[] all = AbilityType.values();
        for (int i = 0; i < all.length; i++) {
            AbilityType t = all[i];
            boolean current = pd.ability() == t;
            inv.setItem(ADMIN_ABILITY_SLOTS[i], icon(t.icon(), t.color() + "&l" + t.display(),
                    current ? "&aCurrent ability" : "&7Click to set as your ability",
                    t.obtainable() ? "&8Obtainable" : "&6\u2605 Special (admin only)"));
        }
        inv.setItem(28, icon(Material.RED_CONCRETE, "&c-1 tier", "&7Lower your tier"));
        inv.setItem(29, icon(Material.EXPERIENCE_BOTTLE, "&eTier +" + pd.tier()));
        inv.setItem(30, icon(Material.LIME_CONCRETE, "&a+1 tier", "&7Raise your tier"));
        inv.setItem(32, icon(Material.MACE, "&6Give Soulbound Mace", "&7Only if you have none"));
        inv.setItem(33, icon(Material.ECHO_SHARD, "&dGive Ability Reroll"));
        inv.setItem(34, icon(Material.AMETHYST_SHARD, "&6Give Mace Upgrade"));
        inv.setItem(35, icon(Material.CLOCK, "&bReset my cooldowns"));
        back(inv);
    }

    // ---------------- clicks ----------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        if (raw < 0 || raw >= holder.inventory.getSize()) return;

        switch (holder.view) {
            case MAIN -> {
                switch (raw) {
                    case 20 -> open(p, View.ABILITIES);
                    case 22 -> open(p, View.RECIPES);
                    case 40 -> {
                        if (p.hasPermission("macesmp.admin")) open(p, View.ADMIN);
                    }
                    case 49 -> p.closeInventory();
                    default -> { }
                }
            }
            case ABILITIES, RECIPES -> {
                if (raw == 49) open(p, View.MAIN);
            }
            case ADMIN -> clickAdmin(p, raw);
        }
    }

    private void clickAdmin(Player p, int raw) {
        if (raw == 49) {
            open(p, View.MAIN);
            return;
        }
        if (!p.hasPermission("macesmp.admin")) {
            p.closeInventory();
            return;
        }
        PlayerData pd = plugin.pd(p);
        AbilityType[] all = AbilityType.values();
        for (int i = 0; i < all.length; i++) {
            if (raw == ADMIN_ABILITY_SLOTS[i]) {
                plugin.setAbility(p, all[i]);
                open(p, View.ADMIN);
                return;
            }
        }
        switch (raw) {
            case 28 -> {
                plugin.setTier(p, pd.tier() - 1);
                open(p, View.ADMIN);
            }
            case 30 -> {
                plugin.setTier(p, pd.tier() + 1);
                open(p, View.ADMIN);
            }
            case 32 -> {
                if (plugin.items().ensureMace(p, pd)) {
                    plugin.msg(p, "Soulbound Mace given.");
                } else {
                    plugin.msg(p, "&cYou already have a Soulbound Mace.");
                }
            }
            case 33 -> giveStack(p, plugin.items().createReroll(1));
            case 34 -> giveStack(p, plugin.items().createUpgrade(1));
            case 35 -> {
                plugin.abilities().resetCooldowns(p);
                plugin.msg(p, "Cooldowns reset.");
            }
            default -> { }
        }
    }

    private void giveStack(Player p, ItemStack item) {
        for (ItemStack rest : p.getInventory().addItem(item).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), rest);
        }
    }
}
