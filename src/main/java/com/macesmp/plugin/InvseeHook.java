package com.macesmp.plugin;

import org.bukkit.Bukkit;
import org.bukkit.event.EventPriority;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Event;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * InvSee++ support. No compile-time dependency: InvSee++ inventories are recognised by class name.
 * When an admin adds or removes a Mace through /invsee, the registry (and so /macesmp status and
 * /macesmp holders) is updated right away, for online and offline targets.
 */
public final class InvseeHook implements Listener {
    private static final String PKG = "com.janboerman.invsee.spigot.api.";
    private static final String SPECTATOR = PKG + "SpectatorInventory";
    private static final String MAIN = PKG + "MainSpectatorInventory";
    private static final String ENDER = PKG + "EnderSpectatorInventory";
    private static final String SAVE_EVENT = PKG + "event.SpectatorInventorySaveEvent";

    private final MaceSMPPlugin plugin;

    public InvseeHook(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    // ---------------- detection ----------------

    private static boolean implementsNamed(Class<?> c, String name) {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            if (k.getName().equals(name)) return true;
            for (Class<?> i : k.getInterfaces()) if (implementsNamed(i, name)) return true;
        }
        return false;
    }

    public static boolean isMain(Inventory inv) {
        return inv != null && implementsNamed(inv.getClass(), MAIN);
    }

    private static boolean isEnder(Inventory inv) {
        return inv != null && implementsNamed(inv.getClass(), ENDER);
    }

    /** An admin may move Maces in and out of another player's main inventory through InvSee++. */
    public static boolean allowsTransfer(Player p, Inventory top) {
        return isMain(top) && p.hasPermission("macesmp.admin");
    }

    private static Object call(Object o, String method) {
        try {
            return o.getClass().getMethod(method).invoke(o);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return null;
        }
    }

    private static UUID spectatedId(Inventory inv) {
        return call(inv, "getSpectatedPlayerId") instanceof UUID u ? u : null;
    }

    private static String spectatedName(Inventory inv) {
        return call(inv, "getSpectatedPlayerName") instanceof String s ? s : "unknown";
    }

    private static void addAll(List<ItemStack> out, Object arr) {
        if (arr instanceof ItemStack[] a) for (ItemStack s : a) if (s != null) out.add(s);
    }

    /** Every stack of a spectator inventory, including armour, off hand and cursor when exposed. */
    private static List<ItemStack> stacks(Inventory inv) {
        List<ItemStack> out = new ArrayList<>();
        addAll(out, inv.getContents());
        addAll(out, call(inv, "getArmourContents"));
        addAll(out, call(inv, "getOffHandContents"));
        if (call(inv, "getCursorContents") instanceof ItemStack c) out.add(c);
        return out;
    }

    // ---------------- registration ----------------

    public void register() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        Plugin invsee = Bukkit.getPluginManager().getPlugin("InvSeePlusPlus");
        if (invsee == null) return;
        try {
            @SuppressWarnings("unchecked")
            Class<? extends Event> ev = (Class<? extends Event>) invsee.getClass().getClassLoader().loadClass(SAVE_EVENT);
            Bukkit.getPluginManager().registerEvent(ev, this, EventPriority.MONITOR,
                    (l, e) -> onSave(e), plugin, true);
            plugin.getLogger().info("InvSee++ found: Mace changes made through /invsee update the registry.");
        } catch (ClassNotFoundException | LinkageError ex) {
            plugin.getLogger().warning("InvSee++ found but its save event is missing; offline edits will be "
                    + "corrected when the player joins instead.");
        }
    }

    // ---------------- online targets ----------------

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        viewChanged(e.getView().getTopInventory(), e.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        viewChanged(e.getView().getTopInventory(), e.getWhoClicked());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent e) {
        viewChanged(e.getView().getTopInventory(), e.getPlayer());
    }

    private void viewChanged(Inventory top, org.bukkit.entity.HumanEntity admin) {
        if (!isMain(top)) return;
        UUID target = spectatedId(top);
        if (target == null) return;
        // one tick later: the click has been applied to the real inventory by then
        plugin.later(() -> reconcileOnline(target, admin));
    }

    private void reconcileOnline(UUID id, org.bukkit.entity.HumanEntity admin) {
        Player t = Bukkit.getPlayer(id);
        if (t == null) return; // offline targets are handled by the save event
        MaceRegistry reg = plugin.maces();
        List<ItemStack> all = new ArrayList<>(List.of(t.getInventory().getContents()));
        all.add(t.getItemOnCursor());
        boolean changed = false;
        for (ItemStack s : all) {
            if (plugin.items().isSoulbound(s)) changed |= reg.adopt(s, id, t.getName());
        }
        AbilityType before = plugin.pd(t).ability();
        AbilityType after = plugin.syncMace(t, true);
        changed |= before != after;
        if (changed && admin instanceof Player a && a.isOnline()) {
            plugin.msg(a, "&7Mace registry updated for &f" + t.getName() + "&7. See &f/macesmp holders&7.");
        }
    }

    // ---------------- offline targets ----------------

    private void onSave(Event event) {
        Object o = call(event, "getInventory");
        if (!(o instanceof Inventory inv)) return;
        UUID id = spectatedId(inv);
        if (id == null) return;
        MaceItems items = plugin.items();

        if (isEnder(inv)) {
            // Maces never belong in an ender chest
            ItemStack[] c = inv.getContents();
            for (int i = 0; i < c.length; i++) if (items.isSoulbound(c[i])) inv.setItem(i, null);
            return;
        }
        if (!isMain(inv)) return;

        MaceRegistry reg = plugin.maces();
        String name = spectatedName(inv);
        Set<AbilityType> found = EnumSet.noneOf(AbilityType.class);
        for (ItemStack s : stacks(inv)) {
            if (!items.isSoulbound(s)) continue;
            if (reg.adopt(s, id, name)) found.add(items.maceAbility(s));
        }
        boolean changed = false;
        for (AbilityType t : AbilityType.values()) {
            MaceRegistry.Rec r = reg.rec(t);
            if (r.state == MaceRegistry.State.HELD && id.equals(r.holder) && !found.contains(t)) {
                reg.release(t, "removed from " + name + " through InvSee++");
                changed = true;
            }
        }
        if (changed) plugin.getLogger().info("Mace registry updated after an InvSee++ edit of " + name + ".");
    }
}
