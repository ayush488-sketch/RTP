package com.ayush.rtp.manager;

import com.ayush.rtp.RtpPlugin;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RegionManager {

    private final RtpPlugin plugin;
    private boolean worldGuardAvailable = false;
    private final Map<UUID, String> lastRegionKey = new ConcurrentHashMap<>();

    public RegionManager(RtpPlugin plugin) {
        this.plugin = plugin;
        reloadHook();
    }

    public void reloadHook() {
        this.worldGuardAvailable = Bukkit.getPluginManager().isPluginEnabled("WorldGuard");
        lastRegionKey.clear();
    }

    public void removePlayer(UUID uuid) {
        if (uuid != null) {
            lastRegionKey.remove(uuid);
        }
    }

    public boolean isInsideAnyRegion(Location loc) {
        if (!worldGuardAvailable || loc == null || loc.getWorld() == null) {
            return false;
        }
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            if (container == null) return true;
            RegionQuery query = container.createQuery();
            ApplicableRegionSet set = query.getApplicableRegions(BukkitAdapter.adapt(loc));
            for (ProtectedRegion region : set) {
                if (!"__global__".equalsIgnoreCase(region.getId())) {
                    return true;
                }
            }
            return false;
        } catch (Exception ex) {
            plugin.getLogger().warning("WorldGuard region check error (failing safe): " + ex.getMessage());
            return true;
        }
    }

    public void checkPlayerRegion(Player player, Location to) {
        if (player == null || to == null || !player.isOnline()) return;

        String currentId = resolveRegionId(to);
        UUID uuid = player.getUniqueId();
        String previousId = lastRegionKey.get(uuid);

        if (currentId.equalsIgnoreCase(previousId)) {
            return;
        }
        lastRegionKey.put(uuid, currentId);

        if ("wilderness".equalsIgnoreCase(currentId)) {
            String title = plugin.color(plugin.getRegionsConfig().getString("wilderness.title", "&a&lWILDERNESS"));
            String sub = plugin.color(plugin.getRegionsConfig().getString("wilderness.subtitle", "&2&lFeel the wild"));
            String actionBar = plugin.color(plugin.getRegionsConfig().getString("wilderness.actionbar", "&cYou're in danger zone!"));
            int fi = plugin.getRegionsConfig().getInt("wilderness.fade-in", 10);
            int st = plugin.getRegionsConfig().getInt("wilderness.stay", 45);
            int fo = plugin.getRegionsConfig().getInt("wilderness.fade-out", 10);

            player.sendTitle(title, sub, fi, st, fo);
            if (!actionBar.isEmpty()) {
                player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(actionBar));
            }
        } else {
            ConfigurationSection sec = plugin.getRegionsConfig().getConfigurationSection("regions." + currentId.toLowerCase());
            if (sec != null) {
                String title = plugin.color(sec.getString("title", "&6&l" + currentId.toUpperCase()));
                String sub = plugin.color(sec.getString("subtitle", ""));
                String actionBar = plugin.color(sec.getString("actionbar", ""));
                int fi = sec.getInt("fade-in", 10);
                int st = sec.getInt("stay", 45);
                int fo = sec.getInt("fade-out", 10);

                player.sendTitle(title, sub, fi, st, fo);
                if (!actionBar.isEmpty()) {
                    player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(actionBar));
                }
            } else {
                player.sendTitle(plugin.color("&e&l" + currentId.toUpperCase()), "", 10, 40, 10);
            }
        }
    }

    private String resolveRegionId(Location loc) {
        if (!worldGuardAvailable || loc == null || loc.getWorld() == null) {
            return "wilderness";
        }
        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            if (container == null) return "wilderness";
            RegionQuery query = container.createQuery();
            ApplicableRegionSet set = query.getApplicableRegions(BukkitAdapter.adapt(loc));

            ProtectedRegion highest = null;
            for (ProtectedRegion region : set) {
                if ("__global__".equalsIgnoreCase(region.getId())) continue;
                if (highest == null
                        || region.getPriority() > highest.getPriority()
                        || (region.getPriority() == highest.getPriority()
                        && region.getId().compareToIgnoreCase(highest.getId()) < 0)) {
                    highest = region;
                }
            }
            return highest != null ? highest.getId() : "wilderness";
        } catch (Exception ex) {
            plugin.getLogger().warning("WorldGuard region lookup failed: " + ex.getMessage());
            return "wilderness";
        }
    }
                                      }
                
