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
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RegionManager {

    private final RtpPlugin plugin;
    private final Map<UUID, String> currentRegionState = new ConcurrentHashMap<>();
    private volatile boolean worldGuardReady = false;
    private BukkitTask syncTask;

    public RegionManager(RtpPlugin plugin) {
        this.plugin = plugin;
        reloadHook();
        startPeriodicSync();
    }

    private void startPeriodicSync() {
        if (syncTask != null) {
            syncTask.cancel();
        }
        syncTask = Bukkit.getScheduler().runTaskTimer(plugin, this::syncWorldGuardRegionsToConfig, 200L, 200L);
    }

    public void shutdown() {
        if (syncTask != null) {
            syncTask.cancel();
            syncTask = null;
        }
        currentRegionState.clear();
    }

    public void reloadHook() {
        try {
            worldGuardReady = Bukkit.getPluginManager().isPluginEnabled("WorldGuard")
                    && WorldGuard.getInstance() != null
                    && WorldGuard.getInstance().getPlatform() != null
                    && WorldGuard.getInstance().getPlatform().getRegionContainer() != null;
            if (worldGuardReady) {
                syncWorldGuardRegionsToConfig();
            }
        } catch (Throwable t) {
            worldGuardReady = false;
            plugin.getLogger().warning("WorldGuard hook unavailable: " + t.getMessage());
        }
    }

    public void syncWorldGuardRegionsToConfig() {
        if (!worldGuardReady) return;

        try {
            RegionContainer container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            FileConfiguration regConfig = plugin.getRegionsConfig();
            ConfigurationSection regionsSec = regConfig.getConfigurationSection("regions");
            if (regionsSec == null) {
                regionsSec = regConfig.createSection("regions");
            }

            boolean changed = false;
            for (World world : Bukkit.getWorlds()) {
                com.sk89q.worldguard.protection.managers.RegionManager wgManager =
                        container.get(BukkitAdapter.adapt(world));
                if (wgManager == null) continue;

                Map<String, ProtectedRegion> wgRegions = wgManager.getRegions();
                if (wgRegions == null || wgRegions.isEmpty()) continue;

                for (String rawId : wgRegions.keySet()) {
                    if (rawId == null || rawId.isBlank() || "__global__".equalsIgnoreCase(rawId)) {
                        continue;
                    }
                    String id = rawId.toLowerCase();
                    if (!regionsSec.contains(id)) {
                        ConfigurationSection entry = regionsSec.createSection(id);
                        entry.set("title", "&e&l" + rawId.toUpperCase());
                        entry.set("subtitle", "&7Region");
                        entry.set("actionbar", "");
                        entry.set("fade-in", 10);
                        entry.set("stay", 45);
                        entry.set("fade-out", 10);
                        changed = true;
                    }
                }
            }

            if (changed) {
                File outFile = new File(plugin.getDataFolder(), "regions.yml");
                regConfig.save(outFile);
                plugin.loadCustomFiles();
            }
        } catch (IOException ioEx) {
            plugin.getLogger().warning("Failed saving regions.yml: " + ioEx.getMessage());
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed syncing WorldGuard regions: " + t.getMessage());
        }
    }

    private void ensureRegionConfigEntry(String rawId) {
        if (!worldGuardReady || rawId == null || rawId.isBlank() || "__global__".equalsIgnoreCase(rawId)) {
            return;
        }
        String id = rawId.toLowerCase();
        try {
            FileConfiguration regConfig = plugin.getRegionsConfig();
            ConfigurationSection regionsSec = regConfig.getConfigurationSection("regions");
            if (regionsSec == null) {
                regionsSec = regConfig.createSection("regions");
            }
            if (!regionsSec.contains(id)) {
                ConfigurationSection entry = regionsSec.createSection(id);
                entry.set("title", "&e&l" + rawId.toUpperCase());
                entry.set("subtitle", "&7Region");
                entry.set("actionbar", "");
                entry.set("fade-in", 10);
                entry.set("stay", 45);
                entry.set("fade-out", 10);

                File outFile = new File(plugin.getDataFolder(), "regions.yml");
                regConfig.save(outFile);
                plugin.loadCustomFiles();
            }
        } catch (IOException ioEx) {
            plugin.getLogger().warning("Failed saving regions.yml: " + ioEx.getMessage());
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed creating region config entry: " + t.getMessage());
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

            String rawId = topRegion.get().getId();
            ensureRegionConfigEntry(rawId);
            String id = rawId.toLowerCase();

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
        
