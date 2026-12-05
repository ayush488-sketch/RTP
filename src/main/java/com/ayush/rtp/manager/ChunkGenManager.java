package com.ayush.rtp.manager;

import com.ayush.rtp.RtpPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.scheduler.BukkitTask;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public class ChunkGenManager {

    private final RtpPlugin plugin;
    private final Set<CompletableFuture<Chunk>> inFlight = ConcurrentHashMap.newKeySet();
    private final AtomicInteger generatedCount = new AtomicInteger(0);
    private final AtomicLong runIdCounter = new AtomicLong(0L);

    private long activeRunId = 0L;
    private BukkitTask genTask;
    private boolean running = false;

    private int curX = 0;
    private int curZ = 0;
    private int dx = 0;
    private int dz = -1;

    public ChunkGenManager(RtpPlugin plugin) {
        this.plugin = plugin;
    }

    public void startGeneration(CommandSender sender) {
        if (running) {
            if (sender != null) sender.sendMessage(plugin.msg("chunk.already-running"));
            return;
        }

        String worldName = plugin.getConfig().getString("chunk-loader.center-world", "world");
        World world = worldName != null ? Bukkit.getWorld(worldName) : null;
        if (world == null && !Bukkit.getWorlds().isEmpty()) {
            world = Bukkit.getWorlds().get(0);
        }
        if (world == null) return;

        int radiusBlocks = Math.max(256, plugin.getConfig().getInt("chunk-loader.radius-blocks", 2500));
        int maxChunkRadius = radiusBlocks >> 4;
        int chunksPerTick = Math.max(1, Math.min(16, plugin.getConfig().getInt("chunk-loader.chunks-per-tick", 4)));
        int maxInFlight = chunksPerTick * 4;
        double minTps = plugin.getConfig().getDouble("chunk-loader.min-tps-to-run", 18.5D);

        activeRunId = runIdCounter.incrementAndGet();
        final long currentRun = activeRunId;

        curX = 0;
        curZ = 0;
        dx = 0;
        dz = -1;
        generatedCount.set(0);
        inFlight.clear();
        running = true;

        final World targetWorld = world;
        if (sender != null) {
            sender.sendMessage(plugin.msg("chunk.started").replace("%radius%", String.valueOf(radiusBlocks)));
        }

        genTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!running || currentRun != activeRunId) return;

            double[] tps = Bukkit.getTPS();
            if (tps.length > 0 && tps[0] < minTps) {
                return;
            }

            for (int i = 0; i < chunksPerTick; i++) {
                if (inFlight.size() >= maxInFlight) {
                    break;
                }

                if (Math.abs(curX) > maxChunkRadius && Math.abs(curZ) > maxChunkRadius) {
                    if (inFlight.isEmpty()) {
                        int total = generatedCount.get();
                        stopGeneration(null, true);
                        Bukkit.broadcast(plugin.msg("chunk.completed").replace("%count%", String.valueOf(total)), "rtp.chunk.admin");
                    }
                    return;
                }

                int targetX = curX;
                int targetZ = curZ;

                try {
                    CompletableFuture<Chunk> future = targetWorld.getChunkAtAsync(targetX, targetZ, true);
                    inFlight.add(future);

                    future.whenComplete((chunk, throwable) -> {
                        inFlight.remove(future);
                        if (!running || currentRun != activeRunId) {
                            return;
                        }
                        if (throwable != null) {
                            plugin.getLogger().warning("Chunk gen failed at (" + targetX + ", " + targetZ + "): " + throwable.getMessage());
                            return;
                        }
                        if (chunk != null) {
                            generatedCount.incrementAndGet();
                        }
                    });
                } catch (Throwable ex) {
                    plugin.getLogger().warning("Sync error requesting chunk (" + targetX + ", " + targetZ + "): " + ex.getMessage());
                }

                if (curX == curZ || (curX < 0 && curX == -curZ) || (curX > 0 && curX == 1 - curZ)) {
                    int temp = dx;
                    dx = -dz;
                    dz = temp;
                }
                curX += dx;
                curZ += dz;
            }
        }, 1L, 1L);
    }

    public void stopGeneration(CommandSender sender, boolean silent) {
        if (!running) {
            if (!silent && sender != null) sender.sendMessage(plugin.msg("chunk.not-running"));
            return;
        }
        running = false;
        activeRunId++;
        if (genTask != null) {
            genTask.cancel();
            genTask = null;
        }
        inFlight.clear();
        if (!silent && sender != null) {
            sender.sendMessage(plugin.msg("chunk.stopped"));
        }
    }
                                                 }
                    
