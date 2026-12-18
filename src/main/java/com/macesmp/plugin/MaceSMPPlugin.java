package com.macesmp.plugin;

import com.macesmp.plugin.ability.AbilityManager;
import com.macesmp.plugin.command.CooldownCommand;
import com.macesmp.plugin.command.MaceCommand;
import com.macesmp.plugin.command.TrustCommand;
import com.macesmp.plugin.gui.MaceGui;
import com.macesmp.plugin.listener.ArmorListener;
import com.macesmp.plugin.listener.CombatListener;
import com.macesmp.plugin.listener.CoreListener;
import com.macesmp.plugin.listener.ItemListener;
import com.macesmp.plugin.listener.SpearListener;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.UUID;

public class MaceSMPPlugin extends JavaPlugin {
    private DataManager data;
    private MaceItems items;
    private MaceRegistry registry;
    private com.macesmp.plugin.forge.ForgeManager forges;
    private com.macesmp.plugin.forge.HandForgeManager handForges;
    private AbilityManager abilities;
    private SpearListener spearListener;
    private NamespacedKey tankMarkKey;
    private BukkitTask autosaveTask;
    private int internalDepth = 0;
    private UUID blastOwner = null;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        tankMarkKey = new NamespacedKey(this, "tank_netherite");
        data = new DataManager(this);
        data.load();
        items = new MaceItems(this);
        registry = new MaceRegistry(this);
        registry.load();
        abilities = new AbilityManager(this);
        forges = new com.macesmp.plugin.forge.ForgeManager(this);
        forges.load();
        handForges = new com.macesmp.plugin.forge.HandForgeManager(this);
        handForges.load();

        spearListener = new SpearListener(this);
        Bukkit.getPluginManager().registerEvents(new CoreListener(this), this);
        Bukkit.getPluginManager().registerEvents(new ArmorListener(this), this);
        Bukkit.getPluginManager().registerEvents(spearListener, this);
        Bukkit.getPluginManager().registerEvents(new CombatListener(this), this);
        Bukkit.getPluginManager().registerEvents(new ItemListener(this), this);
        Bukkit.getPluginManager().registerEvents(new com.macesmp.plugin.listener.RulesListener(this), this);
        Bukkit.getPluginManager().registerEvents(forges, this);
        Bukkit.getPluginManager().registerEvents(handForges, this);
        new InvseeHook(this).register();
        Bukkit.getPluginManager().registerEvents(new com.macesmp.plugin.listener.PackListener(this), this);
        Bukkit.getScheduler().runTaskTimer(this, registry::tick, 20L, 10L);
        MaceGui gui = new MaceGui(this);
        Bukkit.getPluginManager().registerEvents(gui, this);

        bind("macesmp", new MaceCommand(this, gui));
        TrustCommand trust = new TrustCommand(this);
        bind("trust", trust);
        bind("untrust", trust);
        bind("cooldown", new CooldownCommand(this));

        long period = Math.max(100L, getConfig().getLong("autosave-ticks", 1200L));
        autosaveTask = Bukkit.getScheduler().runTaskTimer(this, () -> data.save(), period, period);
        abilities.start();

        for (Player p : Bukkit.getOnlinePlayers()) {
            ensureData(p);
        }
        if (!spearListener.usingLungeCooldownPlugin()) {
            getLogger().warning("LungeCooldown plugin not found: using the built-in spear limiter, which is less reliable. Install LungeCooldown 3.2+ for proper lunge blocking.");
        }
        getLogger().info("MaceSMP " + getPluginMeta().getVersion() + " enabled.");
    }

    @Override
    public void onDisable() {
        if (autosaveTask != null) autosaveTask.cancel();
        if (abilities != null) abilities.shutdown();
        if (forges != null) forges.shutdown();
        if (handForges != null) handForges.shutdown();
        if (registry != null) registry.save();
        if (forges != null) forges.save();
        if (handForges != null) handForges.save();
        if (data != null) data.saveBlocking();
    }

    private void bind(String name, Object executor) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) return;
        cmd.setExecutor((org.bukkit.command.CommandExecutor) executor);
        if (executor instanceof org.bukkit.command.TabCompleter tc) cmd.setTabCompleter(tc);
    }

    public void reload() {
        reloadConfig();
        if (forges != null) forges.refreshHolograms();
        if (handForges != null) handForges.refreshHolograms();
    }

    // ---------------- accessors ----------------

    public DataManager data() { return data; }
    public MaceItems items() { return items; }
    public MaceRegistry maces() { return registry; }
    public com.macesmp.plugin.forge.ForgeManager forges() { return forges; }
    public com.macesmp.plugin.forge.HandForgeManager handForges() { return handForges; }
    public AbilityManager abilities() { return abilities; }
    public SpearListener spear() { return spearListener; }
    public NamespacedKey tankMarkKey() { return tankMarkKey; }

    public String prefix() { return getConfig().getString("messages.prefix", "&8[&6MaceSMP&8] &7"); }

    public void msg(CommandSender to, String text) {
        to.sendMessage(Txt.c(prefix() + text));
    }

    /** Sends the MaceSMP resource pack (config resource-pack.*) to a player. */
    public void sendPack(Player p) {
        if (!getConfig().getBoolean("resource-pack.send-on-join", true)) return;
        String url = getConfig().getString("resource-pack.url", "");
        if (url == null || url.isBlank()) return;
        byte[] hash = null;
        String sha = getConfig().getString("resource-pack.sha1", "");
        if (sha != null && sha.trim().length() == 40) {
            try {
                String h = sha.trim();
                hash = new byte[20];
                for (int i = 0; i < 20; i++) hash[i] = (byte) Integer.parseInt(h.substring(i * 2, i * 2 + 2), 16);
            } catch (NumberFormatException ex) {
                hash = null;
            }
        }
        String prompt = getConfig().getString("resource-pack.prompt", "");
        p.setResourcePack(url, hash, prompt == null || prompt.isEmpty() ? null : Txt.c(prompt),
                getConfig().getBoolean("resource-pack.force", false));
    }

    public void later(Runnable r) {
        Bukkit.getScheduler().runTask(this, r);
    }

    // ---------------- player data ----------------

    public PlayerData ensureData(Player p) {
        PlayerData pd = data.get(p.getUniqueId());
        if (pd == null) {
            pd = new PlayerData(p.getUniqueId(), p.getName());
            data.put(pd);
            data.save();
        } else if (!pd.name().equals(p.getName())) {
            pd.setName(p.getName());
        }
        return pd;
    }

    public PlayerData pd(Player p) {
        return ensureData(p);
    }

    /** Re-checks the player's inventory against the registry and updates their active ability. */
    public AbilityType syncMace(Player p) {
        return syncMace(p, false);
    }

    public AbilityType syncMace(Player p, boolean force) {
        AbilityType t = registry.sync(p, force);
        applyHolderAbility(p, t);
        return t;
    }

    /** Sets (or clears, with null) the ability that comes from the Mace the player carries. */
    public void applyHolderAbility(Player p, AbilityType type) {
        PlayerData pd = pd(p);
        AbilityType old = pd.ability();
        if (old == type) return;
        if (old != null) abilities.onAbilityRemoved(p, old);
        pd.setAbility(type);
        pd.resetCounters();
        if (spearListener != null) spearListener.clearExternal(p);
        if (type != null) abilities.onAbilityAssigned(p, type);
        ArmorUtil.enforce(this, p);
    }

    // ---------------- trust ----------------

    /** True when {@code other} is the owner or on the owner's trusted list. */
    public boolean isTrusted(UUID owner, Entity other) {
        if (other == null) return false;
        if (other.getUniqueId().equals(owner)) return true;
        if (!(other instanceof Player)) return false;
        PlayerData pd = data.get(owner);
        return pd != null && pd.trusted().contains(other.getUniqueId());
    }

    /** Valid ability target for {@code owner}: living, untrusted, not a spectator/creative player. */
    public boolean validTarget(Player owner, Entity e) {
        if (!(e instanceof LivingEntity le)) return false;
        if (le.isDead() || !le.isValid()) return false;
        if (e instanceof org.bukkit.entity.ArmorStand) return false;
        if (isTrusted(owner.getUniqueId(), e)) return false;
        if (e instanceof Player pl) {
            GameMode gm = pl.getGameMode();
            if (gm == GameMode.SPECTATOR || gm == GameMode.CREATIVE) return false;
        }
        if (e instanceof org.bukkit.entity.Tameable t && t.getOwnerUniqueId() != null
                && t.getOwnerUniqueId().equals(owner.getUniqueId())) return false;
        return true;
    }

    // ---------------- damage helpers (recursion safe) ----------------

    public boolean isInternalDamage() { return internalDepth > 0; }

    /** Normal damage attributed to {@code source}; our own listeners ignore it. */
    public void internalDamage(LivingEntity target, double amount, Entity source) {
        if (target.isDead() || amount <= 0) return;
        internalDepth++;
        try {
            if (source instanceof LivingEntity) {
                target.damage(amount, source);
            } else {
                target.damage(amount);
            }
        } finally {
            internalDepth--;
        }
    }

    /** Armor-ignoring damage that still credits the attacker on a lethal hit. */
    public void trueDamage(LivingEntity target, double amount, Entity attacker) {
        if (target.isDead() || amount <= 0) return;
        if (target instanceof Player pl) {
            GameMode gm = pl.getGameMode();
            if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) return;
        }
        double hp = target.getHealth();
        if (hp > amount) {
            target.setHealth(hp - amount);
        } else {
            internalDamage(target, hp + 1000.0, attacker);
        }
    }

    public UUID blastOwner() { return blastOwner; }
    public void setBlastOwner(UUID id) { this.blastOwner = id; }
}
