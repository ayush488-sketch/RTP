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

import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RegionManager {

    private final RtpPlugin plugin;
    private final Map<UUID, String> currentRegionState = new ConcurrentHashMap<>();
    private volatile boolean worldGuardReady = false;

    public RegionManager(RtpPlugin plugin) {
        this.plugin = plugin;
        reloadHook();
    }

    public void reloadHook() {
        try {
            worldGuardReady = Bukkit.getPluginManager().isPluginEnabled("WorldGuard")
                    && WorldGuard.getInstance() != null
                    && WorldGuard.getInstance().getPlatform() != null
                    && WorldGuard.getInstance().getPlatform().getRegionContainer() != null;
        } catch (Throwable t) {
            worldGuardReady = false;
            plugin.getLogger().warning("WorldGuard hook unavailable: " + t.getMessage());
        }
    }

    public void removePlayer(UUID uuid) {
        if (uuid != null) {
            currentRegionState.remove(uuid);
        }
    }

    public boolean isInsideAnyRegion(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        if (!worldGuardReady) return false;

        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionQuery query = container.createQuery();
            ApplicableRegionSet set = query.getApplicableRegions(BukkitAdapter.adapt(loc));
            if (set == null) return false;

            for (ProtectedRegion region : set) {
                if (region != null && region.getId() != null && !"__global__".equalsIgnoreCase(region.getId())) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed WorldGuard region query at location: " + t.getMessage());
            return false;
        }
    }

    public void checkPlayerRegion(Player player, Location loc) {
        if (player == null || !player.isOnline() || loc == null || loc.getWorld() == null) return;

        String resolvedId = resolveRegionId(loc);
        UUID uuid = player.getUniqueId();
        String previousId = currentRegionState.get(uuid);

        if (resolvedId.equals(previousId)) {
            return;
        }
        currentRegionState.put(uuid, resolvedId);
        sendRegionDisplay(player, resolvedId);
    }

    private String resolveRegionId(Location loc) {
        if (!worldGuardReady) return "wilderness";

        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            RegionQuery query = container.createQuery();
            ApplicableRegionSet set = query.getApplicableRegions(BukkitAdapter.adapt(loc));
            if (set == null || set.size() == 0) {
                return "wilderness";
            }

            Optional<ProtectedRegion> topRegion = set.getRegions().stream()
                    .filter(r -> r != null && r.getId() != null && !"__global__".equalsIgnoreCase(r.getId()))
                    .max(Comparator.comparingInt(ProtectedRegion::getPriority)
                            .thenComparing(ProtectedRegion::getId));

            if (topRegion.isEmpty()) {
                return "wilderness";
            }

            String id = topRegion.get().getId().toLowerCase();
            ConfigurationSection regionsSec = plugin.getRegionsConfig().getConfigurationSection("regions");
            if (regionsSec != null && regionsSec.contains(id)) {
                return id;
            }
            return "wilderness";
        } catch (Throwable t) {
            return "wilderness";
        }
    }

    private void sendRegionDisplay(Player player, String regionId) {
        ConfigurationSection section;
        if ("wilderness".equalsIgnoreCase(regionId)) {
            section = plugin.getRegionsConfig().getConfigurationSection("wilderness");
        } else {
            section = plugin.getRegionsConfig().getConfigurationSection("regions." + regionId);
            if (section == null) {
                section = plugin.getRegionsConfig().getConfigurationSection("wilderness");
            }
        }

        String title = "";
        String subtitle = "";
        String actionbar = "";
        int fadeIn = 10;
        int stay = 45;
        int fadeOut = 10;

        if (section != null) {
            title = plugin.color(section.getString("title", ""));
            subtitle = plugin.color(section.getString("subtitle", ""));
            actionbar = plugin.color(section.getString("actionbar", ""));
            fadeIn = Math.max(0, section.getInt("fade-in", 10));
            stay = Math.max(1, section.getInt("stay", 45));
            fadeOut = Math.max(0, section.getInt("fade-out", 10));
        }

        if (!title.isEmpty() || !subtitle.isEmpty()) {
            player.sendTitle(title, subtitle, fadeIn, stay, fadeOut);
        }
        if (!actionbar.isEmpty()) {
            player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(actionbar));
        }
    }
    }
            
