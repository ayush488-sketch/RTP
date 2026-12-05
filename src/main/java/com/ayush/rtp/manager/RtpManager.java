package com.ayush.rtp.manager;

import com.ayush.rtp.RtpPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class RtpManager {

    public static class RtpGuiHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final RtpPlugin plugin;
    private final Map<UUID, BukkitTask> activeCountdowns = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public RtpManager(RtpPlugin plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        for (BukkitTask task : activeCountdowns.values()) {
            if (task != null) task.cancel();
        }
        activeCountdowns.clear();
        cooldowns.clear();
    }

    public void onPlayerQuit(UUID uuid) {
        if (uuid == null) return;
        BukkitTask task = activeCountdowns.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    public void openRtpGui(Player player) {
        if (player == null || !player.isOnline()) return;

        String title = plugin.color(plugin.getConfig().getString("gui.rtp-title", "&8&lRandom Teleport"));
        Inventory inv = Bukkit.createInventory(new RtpGuiHolder(), 27, title);

        Material fillerMat = Material.matchMaterial(plugin.getConfig().getString("gui.filler-material", "GRAY_STAINED_GLASS_PANE"));
        if (fillerMat == null) fillerMat = Material.GRAY_STAINED_GLASS_PANE;

        ItemStack filler = new ItemStack(fillerMat);
        ItemMeta fillerMeta = filler.getItemMeta();
        if (fillerMeta != null) {
            fillerMeta.setDisplayName(" ");
            filler.setItemMeta(fillerMeta);
        }
        for (int i = 0; i < 27; i++) {
            inv.setItem(i, filler);
        }

        ItemStack overworldItem = new ItemStack(Material.GRASS_BLOCK);
        ItemMeta owMeta = overworldItem.getItemMeta();
        if (owMeta != null) {
            owMeta.setDisplayName(plugin.msg("rtp.gui-overworld-name"));
            owMeta.setLore(plugin.msgList("rtp.gui-overworld-lore"));
            overworldItem.setItemMeta(owMeta);
        }
        int owSlot = Math.max(0, Math.min(26, plugin.getConfig().getInt("gui.overworld-slot", 11)));
        inv.setItem(owSlot, overworldItem);

        ItemStack netherItem = new ItemStack(Material.NETHERRACK);
        ItemMeta neMeta = netherItem.getItemMeta();
        if (neMeta != null) {
            neMeta.setDisplayName(plugin.msg("rtp.gui-nether-name"));
            neMeta.setLore(plugin.msgList("rtp.gui-nether-lore"));
            netherItem.setItemMeta(neMeta);
        }
        int neSlot = Math.max(0, Math.min(26, plugin.getConfig().getInt("gui.nether-slot", 15)));
        inv.setItem(neSlot, netherItem);

        player.openInventory(inv);
    }

    public void startRtp(Player player, boolean isNether) {
        if (player == null || !player.isOnline()) return;
        UUID uuid = player.getUniqueId();

        if (activeCountdowns.containsKey(uuid)) {
            player.sendMessage(plugin.msg("rtp.already-teleporting"));
            return;
        }

        if (!player.isOp() && !player.hasPermission("rtp.bypass.cooldown")) {
            long cdMillis = Math.max(0L, plugin.getConfig().getLong("rtp.cooldown-seconds", 15L)) * 1000L;
            Long lastUsed = cooldowns.get(uuid);
            if (lastUsed != null && (System.currentTimeMillis() - lastUsed) < cdMillis) {
                long left = ((cdMillis - (System.currentTimeMillis() - lastUsed)) / 1000L) + 1L;
                player.sendMessage(plugin.msg("rtp.cooldown").replace("%seconds%", String.valueOf(left)));
                return;
            }
        }

        String worldName = isNether
                ? plugin.getConfig().getString("rtp.nether-world", "world_nether")
                : plugin.getConfig().getString("rtp.overworld-world", "world");

        World targetWorld = worldName != null ? Bukkit.getWorld(worldName) : null;
        if (targetWorld == null) {
            for (World w : Bukkit.getWorlds()) {
                if (isNether && w.getEnvironment() == World.Environment.NETHER) {
                    targetWorld = w;
                    break;
                } else if (!isNether && w.getEnvironment() == World.Environment.NORMAL) {
                    targetWorld = w;
                    break;
                }
            }
        }

        if (targetWorld == null) {
            player.sendMessage(plugin.msg("rtp.failed-safe"));
            return;
        }

        int blindTicks = Math.max(40, plugin.getConfig().getInt("rtp.blindness-duration-ticks", 140));
        player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, blindTicks, 1, false, false, false));

        final World finalWorld = targetWorld;
        int startCount = Math.max(1, plugin.getConfig().getInt("rtp.countdown-seconds", 5));

        BukkitTask task = new BukkitRunnable() {
            int secondsLeft = startCount;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    activeCountdowns.remove(uuid);
                    cancel();
                    return;
                }

                if (secondsLeft > 0) {
                    String title = plugin.msg("rtp.countdown-title").replace("%seconds%", String.valueOf(secondsLeft));
                    String sub = plugin.msg("rtp.countdown-subtitle");
                    player.sendTitle(title, sub, 0, 22, 5);
                    player.sendMessage(plugin.color("&e&l" + secondsLeft + (secondsLeft == 1 ? "..." : "")));
                    secondsLeft--;
                } else {
                    activeCountdowns.remove(uuid);
                    cancel();
                    player.sendMessage(plugin.msg("rtp.searching"));
                    findSafeAndTeleport(player, finalWorld, isNether, 1);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);

        activeCountdowns.put(uuid, task);
    }

    private void clearBlindnessSafe(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                online.removePotionEffect(PotionEffectType.BLINDNESS);
            }
        });
    }

    private void findSafeAndTeleport(Player player, World world, boolean isNether, int attempt) {
        if (player == null || !player.isOnline() || world == null) {
            clearBlindnessSafe(player);
            return;
        }

        int maxAttempts = Math.max(5, plugin.getConfig().getInt("rtp.max-safe-attempts", 15));
        if (attempt > maxAttempts) {
            clearBlindnessSafe(player);
            player.sendMessage(plugin.msg("rtp.failed-safe"));
            return;
        }

        int minDist = Math.max(50, plugin.getConfig().getInt("rtp.min-distance", 500));
        int maxDist = Math.max(minDist + 100, plugin.getConfig().getInt("rtp.max-distance", 2000));

        int[] coords = randomCircularCoords(minDist, maxDist);
        int rx = coords[0];
        int rz = coords[1];

        int chunkX = rx >> 4;
        int chunkZ = rz >> 4;

        world.getChunkAtAsync(chunkX, chunkZ, true).whenComplete((chunk, throwable) -> {
            if (throwable != null || chunk == null) {
                Bukkit.getScheduler().runTask(plugin, () -> findSafeAndTeleport(player, world, isNether, attempt + 1));
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    clearBlindnessSafe(player);
                    return;
                }

                Location safeLoc = findSafeYInChunk(chunk, world, rx, rz, isNether);
                if (safeLoc != null
                        && world.getWorldBorder().isInside(safeLoc)
                        && !plugin.getRegionManager().isInsideAnyRegion(safeLoc)) {
                    player.teleportAsync(safeLoc).whenComplete((success, tpErr) -> {
                        clearBlindnessSafe(player);
                        if (tpErr != null || !Boolean.TRUE.equals(success)) {
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                if (player.isOnline()) {
                                    player.sendMessage(plugin.msg("rtp.failed-safe"));
                                }
                            });
                            return;
                        }
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (player.isOnline()) {
                                cooldowns.put(player.getUniqueId(), System.currentTimeMillis());
                                String msg = plugin.msg("rtp.teleported")
                                        .replace("%x%", String.valueOf(safeLoc.getBlockX()))
                                        .replace("%y%", String.valueOf(safeLoc.getBlockY()))
                                        .replace("%z%", String.valueOf(safeLoc.getBlockZ()));
                                player.sendMessage(msg);
                            }
                        });
                    });
                } else {
                    findSafeAndTeleport(player, world, isNether, attempt + 1);
                }
            });
        });
    }

    private int[] randomCircularCoords(int minDist, int maxDist) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < 8; i++) {
            int x = rng.nextInt(-maxDist, maxDist + 1);
            int z = rng.nextInt(-maxDist, maxDist + 1);
            double dist = Math.hypot(x, z);
            if (dist >= minDist && dist <= maxDist) {
                return new int[]{x, z};
            }
        }
        double angle = rng.nextDouble(0.0D, Math.PI * 2.0D);
        double radius = rng.nextDouble(minDist, maxDist);
        int x = (int) Math.floor(Math.cos(angle) * radius);
        int z = (int) Math.floor(Math.sin(angle) * radius);
        return new int[]{x, z};
    }

    private Location findSafeYInChunk(Chunk chunk, World world, int x, int z, boolean isNether) {
        if (chunk == null || world == null) return null;

        if (isNether) {
            for (int y = 115; y >= 32; y--) {
                Block ground = world.getBlockAt(x, y, z);
                Block feet = world.getBlockAt(x, y + 1, z);
                Block head = world.getBlockAt(x, y + 2, z);
                if (isSolidSafeGround(ground.getType()) && isPassableSafe(feet.getType()) && isPassableSafe(head.getType())) {
                    return new Location(world, x + 0.5D, y + 1.0D, z + 0.5D);
                }
            }
            return null;
        } else {
            int highestY = world.getHighestBlockYAt(x, z);
            if (highestY <= world.getMinHeight() + 1) return null;
            Block ground = world.getBlockAt(x, highestY, z);
            Block feet = world.getBlockAt(x, highestY + 1, z);
            Block head = world.getBlockAt(x, highestY + 2, z);

            if (isSolidSafeGround(ground.getType()) && isPassableSafe(feet.getType()) && isPassableSafe(head.getType())) {
                return new Location(world, x + 0.5D, highestY + 1.0D, z + 0.5D);
            }
            return null;
        }
    }

    private boolean isSolidSafeGround(Material mat) {
        if (mat == null || !mat.isSolid()) return false;
        return mat != Material.LAVA
                && mat != Material.MAGMA_BLOCK
                && mat != Material.CACTUS
                && mat != Material.FIRE
                && mat != Material.SOUL_FIRE
                && mat != Material.CAMPFIRE
                && mat != Material.SOUL_CAMPFIRE
                && mat != Material.POWDER_SNOW
                && mat != Material.SWEET_BERRY_BUSH
                && mat != Material.BEDROCK;
    }

    private boolean isPassableSafe(Material mat) {
        if (mat == null) return false;
        return mat.isAir()
                || mat == Material.SHORT_GRASS
                || mat == Material.TALL_GRASS
                || mat == Material.SNOW
                || mat == Material.FERN;
    }
                    }
                        
