package com.macesmp.plugin.forge;

import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceRegistry;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.Txt;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.ShulkerBox;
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
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * "Hand" forges: /macesmp forge hand stores the item in the admin's hand (for example a shulker box
 * full of gear) in a single-use forge. The first player to finish the ritual gets exactly that item.
 * Recipe and ritual time come from config forge.hand.*. Admins can place as many as they like.
 */
public class HandForgeManager implements Listener {
    public static final String TAG = "macesmp_handforge";

    private static final class HandForge {
        int id;
        World world;
        int x, y, z;
        ItemStack item;
        final Map<String, String> original = new LinkedHashMap<>();
    }

    private static final class Ritual {
        HandForge forge;
        UUID crafter;
        String name;
        long startMs;
        long endMs;
        Location center;
        Map<Material, Integer> items;
        BossBar bar;
        BukkitTask task;
        long lastEffect;
    }

    private final MaceSMPPlugin plugin;
    private final File file;
    private final Map<Integer, HandForge> forges = new LinkedHashMap<>();
    private final Map<String, Integer> blockIndex = new HashMap<>();
    private final Map<Integer, Ritual> rituals = new HashMap<>();
    private int nextId = 1;

    public HandForgeManager(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "handforges.yml");
    }

    // ---------------- config ----------------

    private int seconds() {
        return Math.max(5, plugin.getConfig().getInt("forge.hand.ritual-seconds", 300));
    }

    private double radius() {
        return Math.max(2.0, plugin.getConfig().getDouble("forge.hand.radius", 20.0));
    }

    public Map<Material, Integer> recipe() {
        Map<Material, Integer> out = new LinkedHashMap<>();
        ConfigurationSection sec = plugin.getConfig().getConfigurationSection("forge.hand.recipe");
        if (sec == null) return out;
        for (String k : sec.getKeys(false)) {
            Material m = Material.matchMaterial(k);
            int n = sec.getInt(k, 0);
            if (m == null || m == Material.AIR || n <= 0) {
                plugin.getLogger().warning("Bad hand forge recipe entry " + k);
                continue;
            }
            out.put(m, n);
        }
        return out;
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
            ConfigurationSection s = sec.getConfigurationSection(name);
            if (s == null) continue;
            World w = Bukkit.getWorld(s.getString("world", ""));
            if (w == null) {
                plugin.getLogger().warning("Hand forge " + name + " is in an unknown world, skipped (its item stays in handforges.yml).");
                continue;
            }
            HandForge f = new HandForge();
            try {
                f.id = Integer.parseInt(name);
                f.item = ItemStack.deserializeBytes(Base64.getDecoder().decode(s.getString("item", "")));
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Hand forge " + name + " has an unreadable item, skipped.");
                continue;
            }
            f.world = w;
            f.x = s.getInt("x");
            f.y = s.getInt("y");
            f.z = s.getInt("z");
            for (String line : s.getStringList("blocks")) {
                String[] parts = line.split("\\|", 2);
                if (parts.length == 2) f.original.put(parts[0], parts[1]);
            }
            forges.put(f.id, f);
            index(f);
            nextId = Math.max(nextId, f.id + 1);
        }
    }

    public void save() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (HandForge f : forges.values()) {
            String b = "forges." + f.id;
            cfg.set(b + ".world", f.world.getName());
            cfg.set(b + ".x", f.x);
            cfg.set(b + ".y", f.y);
            cfg.set(b + ".z", f.z);
            cfg.set(b + ".item", Base64.getEncoder().encodeToString(f.item.serializeAsBytes()));
            List<String> blocks = new ArrayList<>();
            for (Map.Entry<String, String> o : f.original.entrySet()) blocks.add(o.getKey() + "|" + o.getValue());
            cfg.set(b + ".blocks", blocks);
        }
        MaceRegistry.writeAtomic(file, cfg.saveToString());
    }

    private void index(HandForge f) {
        for (String k : f.original.keySet()) blockIndex.put(f.world.getUID() + ":" + k, f.id);
    }

    private void unindex(HandForge f) {
        for (String k : f.original.keySet()) blockIndex.remove(f.world.getUID() + ":" + k);
    }

    private HandForge forgeAt(Block b) {
        Integer id = blockIndex.get(key(b.getWorld(), b.getX(), b.getY(), b.getZ()));
        return id == null ? null : forges.get(id);
    }

    /** True when this block belongs to a hand forge (used so other forges cannot overlap it). */
    public boolean isForgeBlock(Block b) {
        return forgeAt(b) != null;
    }

    // ---------------- structure ----------------

    private Material[][][] layout() {
        Material brick = Material.TUFF_BRICKS;
        Material chiseled = Material.CHISELED_TUFF_BRICKS;
        Material wall = Material.TUFF_BRICK_WALL;
        Material pillar = Material.POLISHED_TUFF;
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

    private boolean containsMace(ItemStack item) {
        if (plugin.items().isSoulbound(item)) return true;
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof ShulkerBox sb) {
            for (ItemStack s : sb.getInventory().getContents()) {
                if (plugin.items().isSoulbound(s)) return true;
            }
        }
        return false;
    }

    /** Stores the item in the admin's main hand in a new forge in front of them. Returns an error or null. */
    public String spawn(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand == null || hand.getType() == Material.AIR) return "Hold the item (for example a shulker box) in your main hand first.";
        if (containsMace(hand)) return "A Mace (or a shulker box containing one) cannot be stored in a forge.";

        Vector dir = p.getLocation().getDirection().setY(0);
        if (dir.lengthSquared() < 0.0001) dir = new Vector(0, 0, 1);
        dir.normalize().multiply(3);
        Location base = p.getLocation().add(dir);
        World w = base.getWorld();
        if (w == null) return "Unknown world.";
        int cx = base.getBlockX();
        int cz = base.getBlockZ();
        int cy = p.getLocation().getBlockY() - 1;

        Material[][][] l = layout();
        for (int dy = 0; dy < 3; dy++) {
            for (int dx = 0; dx < 3; dx++) {
                for (int dz = 0; dz < 3; dz++) {
                    if (l[dy][dx][dz] == null) continue;
                    Block b = w.getBlockAt(cx + dx - 1, cy + dy, cz + dz - 1);
                    if (forgeAt(b) != null || plugin.forges().isForgeBlock(b)) {
                        return "Too close to another forge. Move a few blocks away.";
                    }
                }
            }
        }

        HandForge f = new HandForge();
        f.id = nextId++;
        f.world = w;
        f.x = cx;
        f.y = cy;
        f.z = cz;
        f.item = hand.clone();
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
        forges.put(f.id, f);
        index(f);
        spawnDisplays(f);
        p.getInventory().setItemInMainHand(null); // the item now lives in the forge
        save();
        FxHelper.sound(base, "block.respawn_anchor.charge", 1.0f, 0.9f);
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

    private String fmt(long secs) {
        return String.format("%d:%02d", secs / 60, secs % 60);
    }

    private String itemName(ItemStack it) {
        ItemMeta meta = it.getItemMeta();
        String base = pretty(it.getType());
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            base = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        }
        return it.getAmount() > 1 ? it.getAmount() + "x " + base : base;
    }

    private String hologramText(HandForge f) {
        StringBuilder sb = new StringBuilder();
        sb.append("&6&lForge\n");
        sb.append("&7Reward: &f").append(itemName(f.item)).append('\n');
        sb.append("&7Right-click with the items below\n");
        Map<Material, Integer> r = recipe();
        if (r.isEmpty()) sb.append("&cNo recipe configured");
        for (Map.Entry<Material, Integer> en : r.entrySet()) {
            sb.append("&f").append(en.getValue()).append("x &7").append(pretty(en.getKey())).append('\n');
        }
        sb.append("&8Takes ").append(fmt(seconds())).append(", stay close");
        return sb.toString().stripTrailing();
    }

    private void spawnDisplays(HandForge f) {
        World w = f.world;
        Location itemLoc = new Location(w, f.x + 0.5, f.y + 3.5, f.z + 0.5);
        Location textLoc = new Location(w, f.x + 0.5, f.y + 4.6, f.z + 0.5);
        w.spawn(itemLoc, ItemDisplay.class, d -> {
            ItemStack shown = f.item.clone();
            shown.setAmount(1);
            d.setItemStack(shown);
            d.setBillboard(Display.Billboard.VERTICAL);
            d.addScoreboardTag(TAG);
            d.setPersistent(true);
        });
        w.spawn(textLoc, TextDisplay.class, d -> {
            d.text(Txt.c(hologramText(f)));
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.addScoreboardTag(TAG);
            d.setPersistent(true);
        });
    }

    private void removeDisplays(HandForge f) {
        Location c = new Location(f.world, f.x + 0.5, f.y + 3.5, f.z + 0.5);
        f.world.getChunkAt(c).load();
        for (Entity e : f.world.getNearbyEntities(c, 3, 5, 3)) {
            if (e.getScoreboardTags().contains(TAG)) e.remove();
        }
    }

    private void setHologram(HandForge f, String text) {
        Location c = new Location(f.world, f.x + 0.5, f.y + 4.6, f.z + 0.5);
        if (!f.world.isChunkLoaded(c.getBlockX() >> 4, c.getBlockZ() >> 4)) return;
        for (Entity e : f.world.getNearbyEntities(c, 1, 2, 1)) {
            if (e instanceof TextDisplay td && td.getScoreboardTags().contains(TAG)) td.text(Txt.c(text));
        }
    }

    public void refreshHolograms() {
        for (HandForge f : forges.values()) {
            if (rituals.containsKey(f.id)) continue;
            setHologram(f, hologramText(f));
        }
    }

    /** Removes the forge and restores its blocks. The stored item goes to {@code giveBack} if given. */
    private void removeForge(HandForge f, Player giveBack) {
        Ritual r = rituals.get(f.id);
        if (r != null) endRitual(r, false, "the forge was removed");
        forges.remove(f.id);
        unindex(f);
        removeDisplays(f);
        for (Map.Entry<String, String> en : f.original.entrySet()) {
            String[] c = en.getKey().split(",");
            try {
                Block b = f.world.getBlockAt(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]));
                b.setBlockData(Bukkit.createBlockData(en.getValue()), false);
            } catch (RuntimeException ex) {
                try {
                    f.world.getBlockAt(Integer.parseInt(c[0]), Integer.parseInt(c[1]), Integer.parseInt(c[2]))
                            .setType(Material.AIR, false);
                } catch (RuntimeException ignored) {
                    // ignore
                }
            }
        }
        if (giveBack != null) give(giveBack, f.item.clone());
    }

    private void give(Player p, ItemStack item) {
        for (ItemStack rest : p.getInventory().addItem(item).values()) {
            p.getWorld().dropItemNaturally(p.getLocation(), rest);
        }
    }

    /** Removes the forge closest to the admin (within maxDist) and returns the stored item to them. */
    public boolean removeNearest(Player admin, double maxDist) {
        Location from = admin.getLocation();
        HandForge best = null;
        double bestD = maxDist * maxDist;
        for (HandForge f : forges.values()) {
            if (!f.world.equals(from.getWorld())) continue;
            double d = from.distanceSquared(new Location(f.world, f.x + 0.5, f.y + 1.0, f.z + 0.5));
            if (d <= bestD) {
                bestD = d;
                best = f;
            }
        }
        if (best == null) return false;
        removeForge(best, admin);
        save();
        return true;
    }

    public int removeAll(Player admin) {
        List<HandForge> all = new ArrayList<>(forges.values());
        for (HandForge f : all) removeForge(f, admin);
        save();
        return all.size();
    }

    // ---------------- crafting ----------------

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getClickedBlock() == null) return;
        HandForge f = forgeAt(e.getClickedBlock());
        if (f == null) return;
        e.setUseInteractedBlock(Event.Result.DENY);
        e.setUseItemInHand(Event.Result.DENY);
        e.setCancelled(true);
        if (e.getHand() != EquipmentSlot.HAND) return;
        craft(e.getPlayer(), f);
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
                s.setAmount(s.getAmount() - left);
                left = 0;
            } else {
                left -= s.getAmount();
                c[i] = null;
            }
        }
        inv.setStorageContents(c);
    }

    private void craft(Player p, HandForge f) {
        if (rituals.containsKey(f.id)) {
            plugin.msg(p, "&cA ritual is already in progress here.");
            return;
        }
        for (Ritual r : rituals.values()) {
            if (r.crafter.equals(p.getUniqueId())) {
                plugin.msg(p, "&cYou are already performing a ritual.");
                return;
            }
        }
        Map<Material, Integer> recipe = recipe();
        if (recipe.isEmpty()) {
            plugin.msg(p, "&cNo recipe is configured (forge.hand.recipe).");
            return;
        }
        PlayerInventory inv = p.getInventory();
        List<String> missing = new ArrayList<>();
        for (Map.Entry<Material, Integer> en : recipe.entrySet()) {
            int have = count(inv, en.getKey());
            if (have < en.getValue()) missing.add("&c" + (en.getValue() - have) + "x " + pretty(en.getKey()));
        }
        if (!missing.isEmpty()) {
            plugin.msg(p, "&cYou are missing: " + String.join("&7, ", missing));
            FxHelper.sound(p.getLocation(), "block.note_block.bass", 1.0f, 0.6f);
            return;
        }
        for (Map.Entry<Material, Integer> en : recipe.entrySet()) take(inv, en.getKey(), en.getValue());
        startRitual(p, f, recipe);
    }

    // ---------------- ritual ----------------

    private String coords(Location c) {
        return c.getBlockX() + ", " + c.getBlockY() + ", " + c.getBlockZ() + " (" + c.getWorld().getName() + ")";
    }

    private String barTitle(Ritual r, long secsLeft) {
        boolean reveal = plugin.getConfig().getBoolean("ritual.reveal-coordinates", true);
        return "&6&lFORGE RITUAL &8| &e" + r.name + (reveal ? " &8| &f" + coords(r.center) : "") + " &8| &c" + fmt(secsLeft);
    }

    private void startRitual(Player p, HandForge f, Map<Material, Integer> items) {
        int secs = seconds();
        Ritual r = new Ritual();
        r.forge = f;
        r.crafter = p.getUniqueId();
        r.name = p.getName();
        r.items = new LinkedHashMap<>(items);
        r.center = new Location(f.world, f.x + 0.5, f.y + 3.0, f.z + 0.5);
        r.startMs = System.currentTimeMillis();
        r.endMs = r.startMs + secs * 1000L;
        r.bar = BossBar.bossBar(Txt.c(barTitle(r, secs)), 1.0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);
        for (Player online : Bukkit.getOnlinePlayers()) online.showBossBar(r.bar);
        rituals.put(f.id, r);
        setHologram(f, "&6&lRitual in progress\n&7Defend the crafter, or steal the reward!");
        r.task = Bukkit.getScheduler().runTaskTimer(plugin, () -> ritualTick(r), 20L, 20L);

        boolean reveal = plugin.getConfig().getBoolean("ritual.reveal-coordinates", true);
        Bukkit.broadcast(Txt.c("&6&l\u26a0 FORGE RITUAL &8| &e" + r.name + " &7has begun a ritual"
                + (reveal ? " at &c" + coords(r.center) : "") + "&7. They must hold out for &e" + fmt(secs)
                + "&7. Stop them and take the loot!"));
        plugin.msg(p, "&cStay within &e" + (int) radius() + " &cblocks of the forge for &e" + fmt(secs) + "&c!");
        FxHelper.sound(r.center, "entity.wither.spawn", 1.0f, 0.8f);
        r.center.getWorld().strikeLightningEffect(r.center);
    }

    private void ritualTick(Ritual r) {
        if (rituals.get(r.forge.id) != r) return;
        Player p = Bukkit.getPlayer(r.crafter);
        if (p == null || !p.isOnline()) {
            endRitual(r, false, "the crafter left the server");
            return;
        }
        if (p.isDead()) {
            endRitual(r, false, "the crafter died");
            return;
        }
        double radius = radius();
        if (!p.getWorld().equals(r.center.getWorld()) || p.getLocation().distanceSquared(r.center) > radius * radius) {
            endRitual(r, false, "the crafter left the ritual area");
            return;
        }
        long now = System.currentTimeMillis();
        long left = (r.endMs - now + 999L) / 1000L;
        if (left <= 0) {
            endRitual(r, true, null);
            return;
        }
        r.bar.name(Txt.c(barTitle(r, left)));
        r.bar.progress(Math.max(0f, Math.min(1f, (float) (r.endMs - now) / (float) (r.endMs - r.startMs))));
        double d = p.getLocation().distance(r.center);
        plugin.abilities().actionBar(p, (d > radius * 0.8 ? "&c" : "&a") + "Ritual: stay within " + (int) radius
                + " blocks &8| &e" + fmt(left) + " left");
        if (now - r.lastEffect >= 5000L) {
            r.lastEffect = now;
            r.center.getWorld().spawnParticle(Particle.PORTAL, r.center, 40, 0.8, 1.2, 0.8, 0.3);
            r.center.getWorld().spawnParticle(Particle.FLAME, r.center, 12, 0.5, 0.8, 0.5, 0.02);
            FxHelper.sound(r.center, "block.beacon.ambient", 1.2f, 0.9f);
        }
    }

    private void hideBar(Ritual r) {
        if (r.bar == null) return;
        for (Player online : Bukkit.getOnlinePlayers()) online.hideBossBar(r.bar);
    }

    private void endRitual(Ritual r, boolean success, String reason) {
        if (rituals.get(r.forge.id) != r) return;
        rituals.remove(r.forge.id);
        if (r.task != null) r.task.cancel();
        hideBar(r);
        Player p = Bukkit.getPlayer(r.crafter);

        if (success && p != null && p.isOnline()) {
            ItemStack reward = r.forge.item.clone();
            removeForge(r.forge, null); // single use: the forge is gone, the item goes to the crafter
            give(p, reward);
            save();
            Location at = p.getLocation();
            FxHelper.sound(at, "entity.lightning_bolt.thunder", 1.0f, 1.0f);
            FxHelper.sound(at, "ui.toast.challenge_complete", 1.0f, 1.0f);
            FxHelper.burst(at.clone().add(0, 1, 0), Particle.TOTEM_OF_UNDYING, 60, 0.6, 0.4);
            Bukkit.broadcast(Txt.c("&6&l\u2694 &e" + r.name + " &7survived the ritual and claimed the forge's reward!"));
            return;
        }

        // failed: the ingredients drop at the forge so attackers can loot them
        setHologram(r.forge, hologramText(r.forge));
        World w = r.center.getWorld();
        for (Map.Entry<Material, Integer> en : r.items.entrySet()) {
            int left = en.getValue();
            int max = Math.max(1, en.getKey().getMaxStackSize());
            while (left > 0) {
                int n = Math.min(left, max);
                w.dropItem(r.center, new ItemStack(en.getKey(), n));
                left -= n;
            }
        }
        FxHelper.sound(r.center, "entity.wither.death", 1.0f, 0.8f);
        Bukkit.broadcast(Txt.c("&c&l\u26a0 The forge ritual failed: &7" + (reason == null ? "unknown" : reason)
                + ". The ingredients dropped at the forge."));
    }

    private Ritual ritualOf(UUID id) {
        for (Ritual r : rituals.values()) if (r.crafter.equals(id)) return r;
        return null;
    }

    /** Called on plugin disable: unfinished rituals drop their ingredients instead of eating them. */
    public void shutdown() {
        for (Ritual r : new ArrayList<>(rituals.values())) endRitual(r, false, "the server stopped");
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        for (Ritual r : rituals.values()) e.getPlayer().showBossBar(r.bar);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Ritual r = ritualOf(e.getPlayer().getUniqueId());
        if (r != null) endRitual(r, false, "the crafter left the server");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent e) {
        Ritual r = ritualOf(e.getEntity().getUniqueId());
        if (r != null) endRitual(r, false, "the crafter died");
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

    /** Displays left behind by removed forges are cleaned up when their chunk loads. */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            if (!en.getScoreboardTags().contains(TAG)) continue;
            boolean owned = false;
            for (HandForge f : forges.values()) {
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
