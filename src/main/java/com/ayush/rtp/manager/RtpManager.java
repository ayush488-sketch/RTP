package com.ayush.rtp.manager;

import com.ayush.rtp.RtpPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class RtpManager {

    public static class RtpGuiHolder implements InventoryHolder {
        private Inventory inventory;

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private final RtpPlugin plugin;
    private final Map<UUID, BukkitTask> activeCountdowns = new ConcurrentHashMap<>();
    private final Map<UUID, Location> countdownStartLoc = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();
    private final Set<UUID> rtpBlindnessPlayers = ConcurrentHashMap.newKeySet();

    public RtpManager(RtpPlugin plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        for (BukkitTask task : activeCountdowns.values()) {
            if (task != null) task.cancel();
        }
        activeCountdowns.clear();
        countdownStartLoc.clear();
        cooldowns.clear();
        rtpBlindnessPlayers.clear();
    }

    public void onPlayerQuit(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        BukkitTask task = activeCountdowns.remove(uuid);
        countdownStartLoc.remove(uuid);
        if (task != null) {
            task.cancel();
        }
        if (rtpBlindnessPlayers.remove(uuid)) {
            player.removePotionEffect(PotionEffectType.BLINDNESS);
        }
    }

    public void onPlayerMove(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        BukkitTask task = activeCountdowns.get(uuid);
        Location start = countdownStartLoc.get(uuid);
        if (task != null && start != null) {
            if (start.getWorld() == null || player.getWorld() == null || !player.getWorld().equals(start.getWorld())) {
                cancelCountdown(uuid, player, "&c&lRTP cancelled because you changed worlds!");
                return;
            }
            if (player.getLocation().distanceSquared(start) > 0.25D) {
                cancelCountdown(uuid, player, "&c&lRTP cancelled because you moved!");
            }
        }
    }

    public void onPlayerDamaged(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        if (activeCountdowns.containsKey(uuid)) {
            cancelCountdown(uuid, player, "&c&lRTP cancelled because you took damage!");
        }
    }

    private void cancelCountdown(UUID uuid, Player player, String reason) {
        BukkitTask task = activeCountdowns.remove(uuid);
        countdownStartLoc.remove(uuid);
        if (task != null) task.cancel();
        clearOwnedBlindness(uuid);
        if (player != null && player.isOnline()) {
            player.sendMessage(plugin.color(reason));
        }
    }

    public void openRtpGui(Player player) {
        if (player == null || !player.isOnline()) return;

        RtpGuiHolder holder = new RtpGuiHolder();
        String title = plugin.color(plugin.getConfig().getString("gui.rtp-title", "&8&lRandom Teleport"));
        Inventory inv = Bukkit.createInventory(holder, 27, title);
        holder.setInventory(inv);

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

        int owSlot = Math.max(0, Math.min(26, plugin.getConfig().getInt("gui.overworld-slot", 11)));
        int neSlot = Math.max(0, Math.min(26, plugin.getConfig().getInt("gui.nether-slot", 15)));
        if (owSlot == neSlot) {
            neSlot = (owSlot + 4) % 27;
        }

        ItemStack overworldItem = new ItemStack(Material.GRASS_BLOCK);
        ItemMeta owMeta = overworldItem.getItemMeta();
        if (owMeta != null) {
            owMeta.setDisplayName(plugin.msg("rtp.gui-overworld-name"));
            owMeta.setLore(plugin.msgList("rtp.gui-overworld-lore"));
            overworldItem.setItemMeta(owMeta);
        }
        inv.setItem(owSlot, overworldItem);

        ItemStack netherItem = new ItemStack(Material.NETHERRACK);
        ItemMeta neMeta = netherItem.getItemMeta();
        if (neMeta != null) {
            neMeta.setDisplayName(plugin.msg("rtp.gui-nether-name"));
            neMeta.setLore(plugin.msgList("rtp.gui-nether-lore"));
            netherItem.setItemMeta(neMeta);
        }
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
        if (!player.hasPotionEffect(PotionEffectType.BLINDNESS)) {
            player.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, blindTicks, 1, false, false, false));
            rtpBlindnessPlayers.add(uuid);
        }
        countdownStartLoc.put(uuid, player.getLocation().clone());

        final World finalWorld = targetWorld;
        int startCount = Math.max(1, plugin.getConfig().getInt("rtp.countdown-seconds", 5));

        BukkitTask task = new BukkitRunnable() {
            int secondsLeft = startCount;

            @Override
            public void run() {
                if (!player.isOnline()) {
                    activeCountdowns.remove(uuid);
                    countdownStartLoc.remove(uuid);
                    rtpBlindnessPlayers.remove(uuid);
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
                    countdownStartLoc.remove(uuid);
                    cancel();
                    player.sendMessage(plugin.msg("rtp.searching"));
                    findSafeAndTeleport(player, finalWorld, isNether, 1);
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);

        activeCountdowns.put(uuid, task);
    }

    private void clearOwnedBlindness(UUID uuid) {
        if (uuid == null) return;
        boolean owned = rtpBlindnessPlayers.remove(uuid);
        if (!owned) return;

        Bukkit.getScheduler().runTask(plugin, () -> {
            Player online = Bukkit.getPlayer(uuid);
            if (online != null && online.isOnline()) {
                online.removePotionEffect(PotionEffectType.BLINDNESS);
            }
        });
    }

    private void findSafeAndTeleport(Player player, World world, boolean isNether, int attempt) {
        if (player == null || !player.isOnline() || world == null) {
            if (player != null) clearOwnedBlindness(player.getUniqueId());
            return;
        }

        UUID uuid = player.getUniqueId();
        int maxAttempts = Math.max(5, plugin.getConfig().getInt("rtp.max-safe-attempts", 15));
        if (attempt > maxAttempts) {
            clearOwnedBlindness(uuid);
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

        CompletableFuture<Chunk> chunkFuture;
        try {
            chunkFuture = world.getChunkAtAsync(chunkX, chunkZ, true);
        } catch (Exception ex) {
            plugin.getLogger().warning("Sync error on getChunkAtAsync: " + ex.getMessage());
            Bukkit.getScheduler().runTask(plugin, () -> findSafeAndTeleport(player, world, isNether, attempt + 1));
            return;
        }

        chunkFuture.whenComplete((chunk, throwable) -> {
            if (throwable != null || chunk == null) {
                Bukkit.getScheduler().runTask(plugin, () -> findSafeAndTeleport(player, world, isNether, attempt + 1));
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!player.isOnline()) {
                    clearOwnedBlindness(uuid);
                    return;
                }

                Location safeLoc = findSafeYInChunk(chunk, world, rx, rz, isNether);
                if (safeLoc != null
                        && world.getWorldBorder().isInside(safeLoc)
                        && !plugin.getRegionManager().isInsideAnyRegion(safeLoc)) {
                    CompletableFuture<Boolean> tpFuture;
                    try {
                        tpFuture = player.teleportAsync(safeLoc);
                    } catch (Exception ex) {
                        clearOwnedBlindness(uuid);
                        plugin.getLogger().warning("Sync error on teleportAsync: " + ex.getMessage());
                        if (player.isOnline()) {
                            player.sendMessage(plugin.msg("rtp.failed-safe"));
                        }
                        return;
                    }

                    tpFuture.whenComplete((success, tpErr) -> {
                        clearOwnedBlindness(uuid);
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
                                cooldowns.put(uuid, System.currentTimeMillis());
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
        for (int i = 0; i < 12; i++) {
            int x = rng.nextInt(-maxDist, maxDist + 1);
            int z = rng.nextInt(-maxDist, maxDist + 1);
            double dist = Math.hypot(x, z);
            if (dist >= minDist && dist <= maxDist) {
                return new int[]{x, z};
            }
        }
        for (int i = 0; i < 12; i++) {
            double angle = rng.nextDouble(0.0D, Math.PI * 2.0D);
            double radius = rng.nextDouble(minDist, maxDist);
            int x = (int) Math.floor(Math.cos(angle) * radius);
            int z = (int) Math.floor(Math.sin(angle) * radius);
            double dist = Math.hypot(x, z);
            if (dist >= minDist && dist <= maxDist) {
                return new int[]{x, z};
            }
        }
        return new int[]{minDist, 0};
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
        if (Tag.LEAVES.isTagged(mat)) return false;
        return mat != Material.LAVA
                && mat != Material.MAGMA_BLOCK
                && mat != Material.CACTUS
                && mat != Material.FIRE
                && mat != Material.SOUL_FIRE
                && mat != Material.CAMPFIRE
                && mat != Material.SOUL_CAMPFIRE
                && mat != Material.POWDER_SNOW
                && mat != Material.SWEET_BERRY_BUSH
                && mat != Material.POINTED_DRIPSTONE
                && mat != Material.HONEY_BLOCK
                && mat != Material.SLIME_BLOCK
                && mat != Material.COBWEB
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
    
