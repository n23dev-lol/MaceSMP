package com.macesmp.plugin.gui;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.MaceRegistry;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.Txt;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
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

/** /macesmp holders : admin overview of the 12 Maces. */
public class MaceGui implements Listener {
    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23};

    private static final class Holder implements InventoryHolder {
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final MaceSMPPlugin plugin;

    public MaceGui(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    public static String ago(long ms) {
        long mins = Math.max(0, ms / 60000L);
        long days = mins / 1440;
        long hours = (mins % 1440) / 60;
        long m = mins % 60;
        if (days > 0) return days + "d " + hours + "h ago";
        if (hours > 0) return hours + "h " + m + "m ago";
        return m + "m ago";
    }

    /** Lore lines describing the state of one Mace (shared by the GUI and /macesmp status). */
    public List<String> describe(AbilityType t) {
        MaceRegistry.Rec r = plugin.maces().rec(t);
        List<String> out = new ArrayList<>();
        switch (r.state) {
            case HELD -> {
                out.add("&7State: &aHeld in an inventory");
                OfflinePlayer op = r.holder == null ? null : Bukkit.getOfflinePlayer(r.holder);
                String name = r.holderName == null || r.holderName.isEmpty() ? "unknown" : r.holderName;
                out.add("&7Holder: &f" + name);
                if (op != null && op.isOnline()) {
                    out.add("&7Last online: &aonline now");
                } else if (op != null && op.getLastPlayed() > 0) {
                    out.add("&7Last online: &e" + ago(System.currentTimeMillis() - op.getLastPlayed()));
                } else {
                    out.add("&7Last online: &8unknown");
                }
                PlayerData pd = r.holder == null ? null : plugin.data().get(r.holder);
                if (pd != null) out.add("&7Bloodlust: &4T" + pd.tier());
            }
            case DROPPED -> {
                long left = Math.max(0, (r.dropEnd - System.currentTimeMillis() + 999) / 1000);
                out.add("&7State: &6On the ground");
                out.add("&7Decays in: &c" + left + "s");
                if (r.holderName != null && !r.holderName.isEmpty()) out.add("&7Last holder: &f" + r.holderName);
            }
            case DECAYED -> out.add("&7State: &cDecayed (unclaimed)");
            default -> out.add("&7State: &8Not crafted yet");
        }
        out.add(plugin.forges().hasForge(t) ? "&7Forge: &aplaced" : "&7Forge: &8none");
        return out;
    }

    public void open(Player p) {
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 36, Txt.c("&8Mace Holders"));
        h.inventory = inv;
        AbilityType[] types = AbilityType.values();
        for (int i = 0; i < types.length && i < SLOTS.length; i++) {
            AbilityType t = types[i];
            ItemStack it = new ItemStack(t.icon());
            ItemMeta meta = it.getItemMeta();
            meta.displayName(Txt.item(t.color() + "&l" + t.display() + " Mace"));
            meta.lore(Txt.lore(describe(t)));
            it.setItemMeta(meta);
            inv.setItem(SLOTS[i], it);
        }
        int existing = plugin.maces().countExisting();
        ItemStack info = new ItemStack(org.bukkit.Material.PAPER);
        ItemMeta im = info.getItemMeta();
        im.displayName(Txt.item("&6Maces in the world: &e" + existing + "&6/" + types.length));
        info.setItemMeta(im);
        inv.setItem(31, info);
        p.openInventory(inv);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

}
