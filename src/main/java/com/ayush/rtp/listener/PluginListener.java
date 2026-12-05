package com.ayush.rtp.listener;

import com.ayush.rtp.RtpPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class PluginListener implements Listener {

    private final RtpPlugin plugin;

    public PluginListener(RtpPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        String viewTitle = event.getView().getTitle();
        if (viewTitle == null) return;

        String rtpTitle = plugin.color(plugin.getConfig().getString("gui.rtp-title", "&8&lRandom Teleport"));
        String tpaTitle = plugin.color(plugin.getConfig().getString("gui.tpa-settings-title", "&8&lTPA Settings"));

        if (viewTitle.equals(rtpTitle)) {
            event.setCancelled(true);
            if (event.getCurrentItem() == null) return;

            int owSlot = plugin.getConfig().getInt("gui.overworld-slot", 11);
            int neSlot = plugin.getConfig().getInt("gui.nether-slot", 15);

            if (event.getRawSlot() == owSlot) {
                player.closeInventory();
                if (!player.hasPermission("rtp.overworld")) {
                    player.sendMessage(plugin.msg("no-permission"));
                    return;
                }
                plugin.getRtpManager().startRtp(player, false);
            } else if (event.getRawSlot() == neSlot) {
                player.closeInventory();
                if (!player.hasPermission("rtp.nether")) {
                    player.sendMessage(plugin.msg("no-permission"));
                    return;
                }
                plugin.getRtpManager().startRtp(player, true);
            }
            return;
        }

        if (viewTitle.equals(tpaTitle)) {
            event.setCancelled(true);
            if (event.getCurrentItem() == null) return;

            if (event.getRawSlot() == 11) {
                plugin.getTpaManager().cycleMode(player);
            } else if (event.getRawSlot() == 15) {
                plugin.getTpaManager().toggleShow(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }
        plugin.getRegionManager().checkPlayerRegion(event.getPlayer(), event.getTo());
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.getRegionManager().checkPlayerRegion(event.getPlayer(), event.getPlayer().getLocation());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.getRegionManager().removePlayer(event.getPlayer().getUniqueId());
    }
            }
