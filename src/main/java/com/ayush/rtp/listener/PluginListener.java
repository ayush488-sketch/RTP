package com.ayush.rtp.listener;

import com.ayush.rtp.RtpPlugin;
import com.ayush.rtp.manager.RtpManager.RtpGuiHolder;
import com.ayush.rtp.manager.TpaManager.TpaSettingsHolder;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class PluginListener implements Listener {

    private final RtpPlugin plugin;

    public PluginListener(RtpPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        InventoryHolder holder = event.getInventory().getHolder();

        if (holder instanceof RtpGuiHolder) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;

            int owSlot = plugin.getConfig().getInt("gui.overworld-slot", 11);
            int neSlot = plugin.getConfig().getInt("gui.nether-slot", 15);

            if (event.getRawSlot() == owSlot && clicked.getType() == Material.GRASS_BLOCK) {
                player.closeInventory();
                if (!player.hasPermission("rtp.overworld")) {
                    player.sendMessage(plugin.msg("no-permission"));
                    return;
                }
                plugin.getRtpManager().startRtp(player, false);
            } else if (event.getRawSlot() == neSlot && clicked.getType() == Material.NETHERRACK) {
                player.closeInventory();
                if (!player.hasPermission("rtp.nether")) {
                    player.sendMessage(plugin.msg("no-permission"));
                    return;
                }
                plugin.getRtpManager().startRtp(player, true);
            }
            return;
        }

        if (holder instanceof TpaSettingsHolder) {
            event.setCancelled(true);
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;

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
        plugin.getTpaManager().onPlayerMoveOrDamage(event.getPlayer());

        if (event.getFrom().getBlockX() == event.getTo().getBlockX()
                && event.getFrom().getBlockY() == event.getTo().getBlockY()
                && event.getFrom().getBlockZ() == event.getTo().getBlockZ()) {
            return;
        }
        plugin.getRegionManager().checkPlayerRegion(event.getPlayer(), event.getTo());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player player) {
            plugin.getTpaManager().onPlayerDamaged(player);
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.getRegionManager().checkPlayerRegion(event.getPlayer(), event.getPlayer().getLocation());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        plugin.getRegionManager().removePlayer(uuid);
        plugin.getRtpManager().onPlayerQuit(uuid);
        plugin.getTpaManager().onPlayerQuit(uuid);
    }
                }
                                          
