package com.macesmp.plugin.forge;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceRegistry;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.Txt;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPistonExtendEvent;
import org.bukkit.event.block.BlockPistonRetractEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Single-use forges: a small pedestal built from vanilla blocks with a floating Mace and a recipe hologram.
 * One forge per ability. It is protected against everything and vanishes once the Mace is crafted.
 */
public class ForgeManager implements Listener {
    public static final String TAG = "macesmp_forge";

    private static final class Forge {
        World world;
        int x, y, z;                                   // centre block of the base layer
        final Map<String, String> original = new LinkedHashMap<>(); // "x,y,z" -> previous block data
    }

    private final MaceSMPPlugin plugin;
    private final File file;
    private final Map<AbilityType, Forge> forges = new EnumMap<>(AbilityType.class);
    private final Map<String, AbilityType> blockIndex = new HashMap<>();

    public ForgeManager(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "forges.yml");
    }

    // ---------------- persistence ----------------

    private String key(World w, int x, int y, int z) {
        return w.getUID() + ":" + x + "," + y + "," + z;
    }

    public void load() {
        forges.clear();
        blockIndex.clear();
        if (!file.exists()) return;
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = cfg.getConfigurationSection("forges");
        if (sec == null) return;
        for (String name : sec.getKeys(false)) {
            AbilityType t = AbilityType.parse(name);
            ConfigurationSection s = sec.getConfigurationSection(name);
            if (t == null || s == null) continue;
            World w = Bukkit.getWorld(s.getString("world", ""));
            if (w == null) continue;
            Forge f = new Forge();
            f.world = w;
            f.x = s.getInt("x");
            f.y = s.getInt("y");
            f.z = s.getInt("z");
            for (String line : s.getStringList("blocks")) {
                String[] parts = line.split("\\|", 2);
                if (parts.length == 2) f.original.put(parts[0], parts[1]);
            }
            forges.put(t, f);
            index(t, f);
        }
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (Map.Entry<AbilityType, Forge> en : forges.entrySet()) {
            Forge f = en.getValue();
            String b = "forges." + en.getKey().name();
            cfg.set(b + ".world", f.world.getName());
            cfg.set(b + ".x", f.x);
            cfg.set(b + ".y", f.y);
            cfg.set(b + ".z", f.z);
            List<String> blocks = new ArrayList<>();
            for (Map.Entry<String, String> o : f.original.entrySet()) blocks.add(o.getKey() + "|" + o.getValue());
            cfg.set(b + ".blocks", blocks);
        }
        MaceRegistry.writeAtomic(file, cfg.saveToString());
    }

    private void index(AbilityType t, Forge f) {
        for (String k : f.original.keySet()) blockIndex.put(f.world.getUID() + ":" + k, t);
    }

    private void unindex(Forge f) {
        for (String k : f.original.keySet()) blockIndex.remove(f.world.getUID() + ":" + k);
    }

    public boolean hasForge(AbilityType t) {
        return forges.containsKey(t);
    }

    private AbilityType forgeAt(Block b) {
        return blockIndex.get(key(b.getWorld(), b.getX(), b.getY(), b.getZ()));
    }

    // ---------------- structure ----------------

    private Material[][][] layout() {
        // [dy][dx+1][dz+1]
        Material brick = Material.POLISHED_BLACKSTONE_BRICKS;
        Material chiseled = Material.CHISELED_POLISHED_BLACKSTONE;
        Material wall = Material.POLISHED_BLACKSTONE_BRICK_WALL;
        Material pillar = Material.POLISHED_BLACKSTONE;
        Material[][][] l = new Material[3][3][3];
        for (int dx = 0; dx < 3; dx++) {
            for (int dz = 0; dz < 3; dz++) {
                boolean corner = (dx != 1) && (dz != 1);
                l[0][dx][dz] = corner ? chiseled : brick;
                if (corner) l[1][dx][dz] = wall;
            }
        }
        l[1][1][1] = chiseled;
        l[2][1][1] = pillar;
        return l;
    }

    /** Builds a forge about three blocks in front of the player. Returns an error message or null. */
    public String spawn(Player p, AbilityType t) {
        if (plugin.maces().exists(t)) return "A " + t.display() + " Mace already exists, so no forge can be made for it.";
        removeForge(t, false);

        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 0.0001) dir = new Vector(0, 0, 1);
        dir.normalize().multiply(3);
        Location base = p.getLocation().add(dir);
        World w = base.getWorld();
        if (w == null) return "Unknown world.";
        int cx = base.getBlockX();
        int cz = base.getBlockZ();
        int cy = p.getLocation().getBlockY() - 1;

        Forge f = new Forge();
        f.world = w;
        f.x = cx;
        f.y = cy;
        f.z = cz;
        Material[][][] l = layout();
        for (int dy = 0; dy < 3; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    Material m = l[dy][dx][dz];
                    if (m == null) continue;
                    Block b = w.getBlockAt(cx + dx - 1, cy + dy, cz + dz - 1);
                    f.original.put(b.getX() + "," + b.getY() + "," + b.getZ(), b.getBlockData().getAsString());
                    b.setType(m, false);
                }
            }
        }
        forges.put(t, f);
        index(t, f);
        spawnDisplays(t, f);
        save();
        FxHelper.sound(base, "block.respawn_anchor.charge", 1.0f, 0.7f);
        w.spawnParticle(Particle.PORTAL, cx + 0.5, cy + 3.0, cz + 0.5, 60, 0.4, 0.6, 0.4, 0.2);
        return null;
    }

    private String pretty(Material m) {
        StringBuilder sb = new StringBuilder();
        for (String part : m.name().toLowerCase(Locale.ROOT).split("_")) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    /** Material -> amount from config forge.recipes.<ability>. */
    public Map<Material, Integer> recipe(AbilityType t) {
        Map<Material, Integer> out = new LinkedHashMap<>();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("forge.recipes." + t.key());
        if (sec == null) return out;
        for (String k : sec.getKeys(false)) {
            Material m = Material.matchMaterial(k);
            int n = sec.getInt(k, 0);
            if (m == null || m == Material.AIR || n <= 0) {
                plugin.getLogger().warning("Bad forge recipe entry " + t.key() + "." + k);
                continue;
            }
            out.put(m, n);
        }
        return out;
    }

    private String hologramText(AbilityType t) {
        StringBuilder sb = new StringBuilder();
        sb.append(t.color()).append("&l").append(t.display()).append(" Forge\n");
        sb.append("&7Right-click with the items below\n");
        Map<Material, Integer> r = recipe(t);
        if (r.isEmpty()) sb.append("&cNo recipe configured");
        for (Map.Entry<Material, Integer> en : r.entrySet()) {
            sb.append("&f").append(en.getValue()).append("x &7").append(pretty(en.getKey())).append('\n');
        }
        return sb.toString().stripTrailing();
    }

    private void spawnDisplays(AbilityType t, Forge f) {
        World w = f.world;
        Location itemLoc = new Location(w, f.x + 0.5, f.y + 3.5, f.z + 0.5);
        Location textLoc = new Location(w, f.x + 0.5, f.y + 4.6, f.z + 0.5);
        w.spawn(itemLoc, ItemDisplay.class, d -> {
            ItemStack mace = new ItemStack(Material.MACE);
            ItemMeta meta = mace.getItemMeta();
            meta.setEnchantmentGlintOverride(true);
            mace.setItemMeta(meta);
            d.setItemStack(mace);
            d.setBillboard(Display.Billboard.VERTICAL);
            d.addScoreboardTag(TAG);
            d.setPersistent(true);
        });
        w.spawn(textLoc, TextDisplay.class, d -> {
            d.text(Txt.c(hologramText(t)));
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.addScoreboardTag(TAG);
            d.setPersistent(true);
        });
    }

    private void removeDisplays(Forge f) {
        Location c = new Location(f.world, f.x + 0.5, f.y + 3.5, f.z + 0.5);
        f.world.getChunkAt(c).load();
        for (Entity e : f.world.getNearbyEntities(c, 3, 5, 3)) {
            if (e.getScoreboardTags().contains(TAG)) e.remove();
        }
    }

    public void refreshHolograms() {
        for (Map.Entry<AbilityType, Forge> en : forges.entrySet()) {
            Forge f = en.getValue();
            Location c = new Location(f.world, f.x + 0.5, f.y + 4.6, f.z + 0.5);
            if (!f.world.isChunkLoaded(c.getBlockX() >> 4, c.getBlockZ() >> 4)) continue;
            for (Entity e : f.world.getNearbyEntities(c, 1, 2, 1)) {
                if (e instanceof TextDisplay td && td.getScoreboardTags().contains(TAG)) {
                    td.text(Txt.c(hologramText(en.getKey())));
                }
            }
        }
    }

    /** Removes the forge: blocks are restored to what was there before, displays are deleted. */
    public boolean removeForge(AbilityType t, boolean persist) {
        Forge f = forges.remove(t);
        if (f == null) return false;
        unindex(f);
        removeDisplays(f);
        for (Map.Entry<String, String> en : f.original.entrySet()) {
            String[] c = en.getKey().split(",");
            try {
                Block b = f.world.getBlockAt(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
                BlockData bd = Bukkit.createBlockData(en.getValue());
                b.setBlockData(bd, false);
            } catch (RuntimeException ex) {
                // unknown block data: fall back to air
                try {
                    f.world.getBlockAt(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2])).setType(Material.AIR, false);
                } catch (RuntimeException ignored) {
                    // ignore
                }
            }
        }
        if (persist) save();
        return true;
    }

    public java.util.Set<AbilityType> forgeTypes() {
        return forges.keySet();
    }

    // ---------------- crafting ----------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        AbilityType t = forgeAt(e.getClickedBlock());
        if (t == null) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        craft(e.getPlayer(), t);
    }

    private int count(PlayerInventory inv, Material m) {
        int n = 0;
        for (ItemStack s : inv.getStorageContents()) {
            if (s != null && s.getType() == m) n += s.getAmount();
        }
        return n;
    }

    private void take(PlayerInventory inv, Material m, int amount) {
        ItemStack[] c = inv.getStorageContents();
        int left = amount;
        for (int i = 0; i < c.length && left > 0; i++) {
            ItemStack s = c[i];
            if (s == null || s.getType() != m) continue;
            if (s.getAmount() > left) {
                s.setAmount(s.getAmount() - left); // split the stack: only what is needed goes
                left = 0;
            } else {
                left -= s.getAmount();
                c[i] = null;
            }
        }
        inv.setStorageContents(c);
    }

    private void craft(Player p, AbilityType t) {
        if (plugin.maces().exists(t)) {
            plugin.msg(p, "&cThis Mace already exists.");
            return;
        }
        plugin.syncMace(p);
        if (plugin.maces().holdsAny(p)) {
            plugin.msg(p, "&cYou can only carry one Mace.");
            return;
        }
        Map<Material, Integer> recipe = recipe(t);
        if (recipe.isEmpty()) {
            plugin.msg(p, "&cNo recipe is configured for this forge.");
            return;
        }
        PlayerInventory inv = p.getInventory();
        List<String> missing = new ArrayList<>();
        for (Map.Entry<Material, Integer> en : recipe.entrySet()) {
            int have = count(inv, en.getKey());
            if (have < en.getValue()) {
                missing.add("&c" + (en.getValue() - have) + "x " + pretty(en.getKey()));
            }
        }
        if (!missing.isEmpty()) {
            plugin.msg(p, "&cYou are missing: " + String.join("&7, ", missing));
            FxHelper.sound(p.getLocation(), "block.note_block.bass", 1.0f, 0.6f);
            return;
        }
        for (Map.Entry<Material, Integer> en : recipe.entrySet()) take(inv, en.getKey(), en.getValue());

        ItemStack mace = plugin.maces().issue(t, p);
        for (ItemStack left : inv.addItem(mace).values()) {
            plugin.maces().dropAt(left, p.getLocation());
        }
        Location at = p.getLocation();
        removeForge(t, true);
        FxHelper.sound(at, "entity.lightning_bolt.thunder", 1.0f, 1.0f);
        FxHelper.sound(at, "ui.toast.challenge_complete", 1.0f, 1.0f);
        FxHelper.burst(at.add(0, 1, 0), Particle.TOTEM_OF_UNDYING, 60, 0.6, 0.4);
        Bukkit.broadcast(Txt.c("&6&l⚔ &e" + p.getName() + " &7has forged a &c&lpowerful weapon&7!"));
        plugin.later(() -> plugin.syncMace(p));
    }

    // ---------------- protection ----------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBreak(BlockBreakEvent e) {
        if (forgeAt(e.getBlock()) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBurn(BlockBurnEvent e) {
        if (forgeAt(e.getBlock()) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(b -> forgeAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onEntityExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(b -> forgeAt(b) != null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onChange(EntityChangeBlockEvent e) {
        if (forgeAt(e.getBlock()) != null) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPistonExtend(BlockPistonExtendEvent e) {
        for (Block b : e.getBlocks()) {
            if (forgeAt(b) != null) {
                e.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPistonRetract(BlockPistonRetractEvent e) {
        for (Block b : e.getBlocks()) {
            if (forgeAt(b) != null) {
                e.setCancelled(true);
                return;
            }
        }
    }

    /** Forge displays left behind in unloaded chunks are cleaned up when the chunk loads. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            if (!en.getScoreboardTags().contains(TAG)) continue;
            boolean owned = false;
            for (Forge f : forges.values()) {
                if (f.world.equals(en.getWorld())
                        && Math.abs(en.getLocation().getX() - (f.x + 0.5)) < 2
                        && Math.abs(en.getLocation().getZ() - (f.z + 0.5)) < 2
                        && en.getLocation().getY() > f.y && en.getLocation().getY() < f.y + 7) {
                    owned = true;
                    break;
                }
            }
            if (!owned) en.remove();
        }
    }
}
