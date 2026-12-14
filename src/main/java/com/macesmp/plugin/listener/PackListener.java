package com.macesmp.plugin.listener;

import com.macesmp.plugin.MaceSMPPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/** Tells the player (and the console) why the resource pack did not load. */
public class PackListener implements Listener {
    private final MaceSMPPlugin plugin;

    public PackListener(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        Player p = e.getPlayer();
        String status = e.getStatus().name();
        switch (status) {
            case "SUCCESSFULLY_LOADED" -> plugin.getLogger().info(p.getName() + " loaded the resource pack.");
            case "DECLINED" -> {
                plugin.getLogger().warning(p.getName() + " declined the resource pack (maces will look like missing textures).");
                plugin.msg(p, "&cYou declined the texture pack, so Maces will look broken. Accept it in the server list settings.");
            }
            case "FAILED_DOWNLOAD", "INVALID_URL", "FAILED_RELOAD" -> {
                plugin.getLogger().warning("Resource pack problem for " + p.getName() + ": " + status
                        + " (url: " + plugin.getConfig().getString("resource-pack.url") + ")");
                plugin.msg(p, "&cThe texture pack failed to load (" + status + "). Tell an admin.");
            }
            default -> {
                // ACCEPTED / DOWNLOADED / DISCARDED: nothing to report
            }
        }
    }
}
