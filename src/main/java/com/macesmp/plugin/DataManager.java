package com.macesmp.plugin;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Stores players.yml. Serialisation happens on the main thread (consistent snapshot),
 * the disk write happens on a single ordered writer thread under a file lock, using an
 * atomic temp-file + move so a crash can never leave a half written file.
 */
public class DataManager {
    private final MaceSMPPlugin plugin;
    private final File file;
    private final Map<UUID, PlayerData> players = new ConcurrentHashMap<>();
    private final ReentrantLock fileLock = new ReentrantLock();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "MaceSMP-Writer");
        t.setDaemon(false);
        return t;
    });

    public DataManager(MaceSMPPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "players.yml");
    }

    public PlayerData get(UUID id) {
        return players.get(id);
    }

    public PlayerData getOrNull(UUID id) {
        return players.get(id);
    }

    public void put(PlayerData pd) {
        players.put(pd.uuid(), pd);
    }

    public Iterable<PlayerData> all() {
        return players.values();
    }

    public void load() {
        players.clear();
        fileLock.lock();
        try {
            if (!file.exists()) return;
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(file);
            ConfigurationSection sec = cfg.getConfigurationSection("players");
            if (sec == null) return;
            for (String key : sec.getKeys(false)) {
                UUID id;
                try {
                    id = UUID.fromString(key);
                } catch (IllegalArgumentException ex) {
                    continue;
                }
                ConfigurationSection p = sec.getConfigurationSection(key);
                if (p == null) continue;
                AbilityType type = AbilityType.parse(p.getString("ability"));
                if (type == null) type = AbilityType.values()[0];
                int min = plugin.minTier();
                int max = plugin.maxTier();
                int tier = Math.max(min, Math.min(max, p.getInt("tier", plugin.startTier())));
                PlayerData pd = new PlayerData(id, p.getString("name", "unknown"), type, tier);
                for (String t : p.getStringList("trusted")) {
                    try {
                        pd.trusted().add(UUID.fromString(t));
                    } catch (IllegalArgumentException ignored) {
                        // skip corrupt entry
                    }
                }
                players.put(id, pd);
            }
        } finally {
            fileLock.unlock();
        }
    }

    private String serialize() {
        YamlConfiguration cfg = new YamlConfiguration();
        for (PlayerData pd : players.values()) {
            String base = "players." + pd.uuid();
            cfg.set(base + ".name", pd.name());
            cfg.set(base + ".ability", pd.ability().name());
            cfg.set(base + ".tier", pd.tier());
            java.util.List<String> trusted = new java.util.ArrayList<>();
            for (UUID u : pd.trusted()) trusted.add(u.toString());
            cfg.set(base + ".trusted", trusted);
        }
        return cfg.saveToString();
    }

    /** Immediate, ordered, off-thread save (call from the main thread). */
    public void save() {
        final String data = serialize();
        try {
            writer.execute(() -> write(data));
        } catch (java.util.concurrent.RejectedExecutionException ex) {
            write(data);
        }
    }

    /** Blocking save for onDisable. */
    public void saveBlocking() {
        final String data = serialize();
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                plugin.getLogger().warning("Writer thread did not finish in time.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        write(data);
    }

    private void write(String data) {
        fileLock.lock();
        try {
            File dir = file.getParentFile();
            if (dir != null && !dir.exists() && !dir.mkdirs()) {
                plugin.getLogger().warning("Could not create plugin data folder.");
            }
            File tmp = new File(dir, "players.yml.tmp");
            Files.writeString(tmp.toPath(), data, StandardCharsets.UTF_8);
            try {
                Files.move(tmp.toPath(), file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicFail) {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            plugin.getLogger().severe("Failed to save players.yml: " + e.getMessage());
        } finally {
            fileLock.unlock();
        }
    }
}
