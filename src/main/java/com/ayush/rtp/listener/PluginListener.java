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
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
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
        InventoryHolder topHolder = event.getView().getTopInventory().getHolder();

        if (topHolder instanceof RtpGuiHolder) {
            event.setCancelled(true);
            if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
                return;
            }
            int topSize = event.getView().getTopInventory().getSize();
            int rawSlot = event.getRawSlot();
            if (rawSlot < 0 || rawSlot >= topSize) return;

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;

            int owSlot = Math.max(0, Math.min(topSize - 1, plugin.getConfig().getInt("gui.overworld-slot", 11)));
            int neSlot = Math.max(0, Math.min(topSize - 1, plugin.getConfig().getInt("gui.nether-slot", 15)));
            if (owSlot == neSlot) {
                neSlot = (owSlot + 4) % topSize;
            }

            if (rawSlot == owSlot && clicked.getType() == Material.GRASS_BLOCK) {
                player.closeInventory();
                if (!player.hasPermission("rtp.overworld")) {
                    player.sendMessage(plugin.msg("no-permission"));
                    return;
                }
                plugin.getRtpManager().startRtp(player, false);
            } else if (rawSlot == neSlot && clicked.getType() == Material.NETHERRACK) {
                player.closeInventory();
                if (!player.hasPermission("rtp.nether")) {
                    player.sendMessage(plugin.msg("no-permission"));
                    return;
                }
                plugin.getRtpManager().startRtp(player, true);
            }
            return;
        }

        if (topHolder instanceof TpaSettingsHolder) {
            event.setCancelled(true);
            if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getView().getTopInventory())) {
                return;
            }
            int topSize = event.getView().getTopInventory().getSize();
            int rawSlot = event.getRawSlot();
            if (rawSlot < 0 || rawSlot >= topSize) return;

            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;

            if (rawSlot == 11) {
                plugin.getTpaManager().cycleMode(player);
            } else if (rawSlot == 15) {
                plugin.getTpaManager().toggleShow(player);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        InventoryHolder topHolder = event.getView().getTopInventory().getHolder();
        if (topHolder instanceof RtpGuiHolder || topHolder instanceof TpaSettingsHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlayerMove(PlayerMoveEvent event) {
        if (event.getTo() == null) return;
        plugin.getRtpManager().onPlayerMove(event.getPlayer());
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
            plugin.getRtpManager().onPlayerDamaged(player);
            plugin.getTpaManager().onPlayerDamaged(player);
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        plugin.getRegionManager().checkPlayerRegion(event.getPlayer(), event.getPlayer().getLocation());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;

            UUID uuid = player.getUniqueId();

            plugin.getRegionManager().removePlayer(uuid);
            plugin.getRegionManager().checkPlayerRegion(
                    player,
                    player.getLocation()
            );
        });
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        plugin.getRegionManager().removePlayer(uuid);
        plugin.getRtpManager().onPlayerQuit(event.getPlayer());
        plugin.getTpaManager().onPlayerQuit(uuid);
    }
                }
                                  
