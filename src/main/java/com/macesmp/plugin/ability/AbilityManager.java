package com.macesmp.plugin.ability;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.ArmorUtil;
import com.macesmp.plugin.FxHelper;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.Txt;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class AbilityManager {
    private final MaceSMPPlugin plugin;
    private final Map<AbilityType, MaceAbility> abilities = new EnumMap<>(AbilityType.class);
    private final Map<UUID, Long> ultCooldownEnd = new ConcurrentHashMap<>();
    private final Map<UUID, Long> passiveCooldownEnd = new ConcurrentHashMap<>();
    private final Map<UUID, Long> ultActiveEnd = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> markedTarget = new ConcurrentHashMap<>();
    private final Map<UUID, Long> markedAt = new ConcurrentHashMap<>();
    private BukkitTask task;
    private int tickCounter = 0;

    public AbilityManager(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        abilities.put(AbilityType.SPEAR, new SpearAbility(plugin));
        abilities.put(AbilityType.TELEPORT, new TeleportAbility(plugin));
        ShieldBreakerAbility shieldBreaker = new ShieldBreakerAbility(plugin);
        abilities.put(AbilityType.SHIELDBREAKER, shieldBreaker);
        Bukkit.getPluginManager().registerEvents(shieldBreaker, plugin);
        abilities.put(AbilityType.TOMAHAWK, new TomahawkAbility(plugin));
        abilities.put(AbilityType.TANK, new TankAbility(plugin));
        abilities.put(AbilityType.THUNDER, new ThunderAbility(plugin));
        abilities.put(AbilityType.BLAST, new BlastAbility(plugin));
        abilities.put(AbilityType.VAMPIRE, new VampireAbility(plugin));
        this.anchor = new AnchorAbility(plugin);
        this.stonewall = new StonewallAbility(plugin);
        abilities.put(AbilityType.ANCHOR, anchor);
        abilities.put(AbilityType.STONEWALL, stonewall);
        Bukkit.getPluginManager().registerEvents(anchor, plugin);
        Bukkit.getPluginManager().registerEvents(stonewall, plugin);
        this.sovereign = new SovereignAbility(plugin);
        this.domain = new CursedDomainAbility(plugin);
        abilities.put(AbilityType.SOVEREIGN, sovereign);
        abilities.put(AbilityType.CURSED_DOMAIN, domain);
        Bukkit.getPluginManager().registerEvents(sovereign, plugin);
        Bukkit.getPluginManager().registerEvents(domain, plugin);
    }

    private final AnchorAbility anchor;
    private final StonewallAbility stonewall;
    private final SovereignAbility sovereign;
    private final CursedDomainAbility domain;

    public SovereignAbility sovereign() { return sovereign; }

    /** Inside an Anchor gravity field or a Stonewall ring: no fall distance, so no mace smash. */
    public boolean fallLocked(Player p) {
        return anchor.inField(p) || stonewall.inRing(p);
    }
    public CursedDomainAbility domain() { return domain; }

    /** Trapped inside a Cursed Domain: ultimates and active triggers are sealed. */
    public boolean isSilenced(Player p) {
        return domain.isTrapped(p);
    }

    /** Frozen by Time Stop or trapped by a Cursed Domain: no teleporting. */
    public boolean isTeleportLocked(Player p) {
        return sovereign.isFrozen(p) || domain.isTrapped(p);
    }

    public MaceAbility get(AbilityType t) { return abilities.get(t); }

    /** Ability of a player or null when the player has no data yet. */
    public MaceAbility of(Player p) {
        PlayerData pd = plugin.data().get(p.getUniqueId());
        return pd == null ? null : abilities.get(pd.ability());
    }

    public void start() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 2L, 2L);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (MaceAbility a : abilities.values()) a.shutdown();
    }

    // ---------------- cooldowns ----------------

    public long ultRemainingMs(Player p) {
        return Math.max(0L, ultCooldownEnd.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis());
    }

    public long ultActiveRemainingMs(Player p) {
        return Math.max(0L, ultActiveEnd.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis());
    }

    public boolean isUltActive(Player p) {
        return ultActiveRemainingMs(p) > 0L && !isSilenced(p);
    }

    public long passiveRemainingMs(Player p) {
        return Math.max(0L, passiveCooldownEnd.getOrDefault(p.getUniqueId(), 0L) - System.currentTimeMillis());
    }

    public void setPassiveCooldown(Player p, double seconds) {
        passiveCooldownEnd.put(p.getUniqueId(), System.currentTimeMillis() + (long) (seconds * 1000.0));
    }

    public void resetCooldowns(Player p) {
        ultCooldownEnd.remove(p.getUniqueId());
        passiveCooldownEnd.remove(p.getUniqueId());
    }

    // ---------------- target marking ----------------

    public void markTarget(Player attacker, LivingEntity victim) {
        markedTarget.put(attacker.getUniqueId(), victim.getUniqueId());
        markedAt.put(attacker.getUniqueId(), System.currentTimeMillis());
    }

    public LivingEntity markedTarget(Player attacker) {
        UUID target = markedTarget.get(attacker.getUniqueId());
        Long at = markedAt.get(attacker.getUniqueId());
        if (target == null || at == null || System.currentTimeMillis() - at > 30_000L) return null;
        Entity e = Bukkit.getEntity(target);
        return e instanceof LivingEntity le ? le : null;
    }

    // ---------------- ultimate ----------------

    /** Shift + Right-Click entry point. Tier and cooldown rules are enforced here. */
    public boolean tryActivateUltimate(Player p) {
        PlayerData pd = plugin.pd(p);
        MaceAbility ability = abilities.get(pd.ability());
        if (ability == null) return false; // no valid Mace in the inventory
        if (isSilenced(p)) {
            actionBar(p, "&5Your ultimate is sealed by a Cursed Domain!");
            return false;
        }
        if (isUltActive(p)) {
            actionBar(p, "&eUltimate already active");
            return false;
        }
        long rem = ultRemainingMs(p);
        if (rem > 0) {
            actionBar(p, "&cUltimate cooldown: " + (rem + 999) / 1000 + "s");
            return false;
        }
        if (!ability.activateUltimate(p)) return false;
        long now = System.currentTimeMillis();
        ultCooldownEnd.put(p.getUniqueId(), now + ability.ultCooldownSeconds() * 1000L);
        int dur = ability.ultDurationSeconds();
        if (dur > 0) ultActiveEnd.put(p.getUniqueId(), now + dur * 1000L);
        FxHelper.ultimateActivate(pd.ability(), p);
        actionBar(p, pd.ability().color() + "&l" + pd.ability().display().toUpperCase() + " ULTIMATE!");
        return true;
    }

    public void endUltimate(Player p, boolean notify) {
        if (ultActiveEnd.remove(p.getUniqueId()) == null) return;
        MaceAbility ability = of(p);
        if (ability != null) ability.onUltimateEnd(p);
        if (notify) {
            FxHelper.ultimateEnd(p);
            actionBar(p, "&7Ultimate ended");
        }
    }

    public void onAbilityRemoved(Player p, AbilityType old) {
        endUltimate(p, false);
        MaceAbility a = abilities.get(old);
        if (a != null) a.onRemoved(p);
    }

    public void onAbilityAssigned(Player p, AbilityType type) {
        passiveCooldownEnd.remove(p.getUniqueId());
        abilities.get(type).onAssigned(p);
    }

    public void onQuit(Player p) {
        UUID id = p.getUniqueId();
        endUltimate(p, false);
        ultActiveEnd.remove(id);
        passiveCooldownEnd.remove(id);
        markedTarget.remove(id);
        markedAt.remove(id);
        // ultimate cooldown intentionally survives a relog while the server runs
    }

    // ---------------- ticking ----------------

    private void tick() {
        tickCounter++;
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.isDead()) continue;
            PlayerData pd = plugin.data().get(p.getUniqueId());
            if (pd == null) continue;

            if (tickCounter % 5 == 0) {
                plugin.syncMace(p);   // validates the Mace against the registry, sets/clears the ability
                ArmorUtil.enforce(plugin, p);
            }
            MaceAbility ability = abilities.get(pd.ability());
            if (ability == null) {
                // no valid Mace in the inventory: nothing is active
                if (ultActiveEnd.containsKey(p.getUniqueId())) endUltimate(p, false);
                continue;
            }

            boolean active = ultActiveEnd.containsKey(p.getUniqueId()) && !isSilenced(p);
            if (ultActiveEnd.getOrDefault(p.getUniqueId(), Long.MAX_VALUE) <= now) {
                endUltimate(p, true);
                active = false;
            }
            try {
                ability.onTick(p, active);
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Ability tick error (" + pd.ability() + "): " + ex);
            }
            if (tickCounter % 5 == 0) sendStatus(p, pd, ability);
        }
    }

    private void sendStatus(Player p, PlayerData pd, MaceAbility ability) {
        // only show while the player holds the mace to keep the action bar free otherwise
        if (!plugin.items().isSoulbound(p.getInventory().getItemInMainHand())) return;
        StringBuilder sb = new StringBuilder();
        sb.append(pd.ability().color()).append("&l").append(pd.ability().display())
                .append(" &8[&4T").append(pd.tier()).append("&8] &8| ");
        if (isUltActive(p)) {
            sb.append("&aULT ACTIVE &f").append((ultActiveRemainingMs(p) + 999) / 1000).append("s");
        } else if (ultRemainingMs(p) > 0) {
            sb.append("&7Ult: &c").append((ultRemainingMs(p) + 999) / 1000).append("s");
        } else {
            sb.append("&7Ult: &aREADY &8(&7Shift+Right-Click&8)");
        }
        String extra = ability.statusText(p);
        if (extra != null) sb.append(" &8| ").append(extra);
        actionBar(p, sb.toString());
    }

    public void actionBar(Player p, String text) {
        p.sendActionBar(Txt.c(text));
    }
}
