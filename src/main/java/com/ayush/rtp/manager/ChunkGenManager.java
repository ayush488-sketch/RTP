package com.ayush.rtp.manager;

import com.ayush.rtp.RtpPlugin;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.scheduler.BukkitTask;

public class ChunkGenManager {

    private final RtpPlugin plugin;
    private BukkitTask genTask;
    private boolean running = false;

    private int curX = 0;
    private int curZ = 0;
    private int dx = 0;
    private int dz = -1;
    private int generatedCount = 0;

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
        double minTps = plugin.getConfig().getDouble("chunk-loader.min-tps-to-run", 18.5D);

        curX = 0;
        curZ = 0;
        dx = 0;
        dz = -1;
        generatedCount = 0;
        running = true;

        final World targetWorld = world;
        if (sender != null) {
            sender.sendMessage(plugin.msg("chunk.started").replace("%radius%", String.valueOf(radiusBlocks)));
        }

        genTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!running) return;

            double[] tps = Bukkit.getTPS();
            if (tps.length > 0 && tps[0] < minTps) {
                // Pause automatically if TPS dips so server never lags
                return;
            }

            for (int i = 0; i < chunksPerTick; i++) {
                if (Math.abs(curX) > maxChunkRadius && Math.abs(curZ) > maxChunkRadius) {
                    int total = generatedCount;
                    stopGeneration(null, true);
                    Bukkit.broadcast(plugin.msg("chunk.completed").replace("%count%", String.valueOf(total)), "rtp.chunk.admin");
                    return;
                }

                targetWorld.getChunkAtAsync(curX, curZ, true);
                generatedCount++;

                // Spiral step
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
        if (genTask != null) {
            genTask.cancel();
            genTask = null;
        }
        if (!silent && sender != null) {
            sender.sendMessage(plugin.msg("chunk.stopped"));
        }
    }
          }
                
