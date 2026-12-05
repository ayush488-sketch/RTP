package com.ayush.rtp;

import com.ayush.rtp.listener.PluginListener;
import com.ayush.rtp.manager.ChunkGenManager;
import com.ayush.rtp.manager.RegionManager;
import com.ayush.rtp.manager.RtpManager;
import com.ayush.rtp.manager.TpaManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class RtpPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {

    private File messagesFile;
    private FileConfiguration messagesConfig;

    private File regionsFile;
    private FileConfiguration regionsConfig;

    private RtpManager rtpManager;
    private TpaManager tpaManager;
    private ChunkGenManager chunkGenManager;
    private RegionManager regionManager;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadCustomFiles();

        this.rtpManager = new RtpManager(this);
        this.tpaManager = new TpaManager(this);
        this.chunkGenManager = new ChunkGenManager(this);
        this.regionManager = new RegionManager(this);

        Bukkit.getPluginManager().registerEvents(new PluginListener(this), this);

        registerCommand("rtp");
        registerCommand("tpa");
        registerCommand("tpahere");
        registerCommand("tpaccept");
        registerCommand("tpadeny");
        registerCommand("tpaignore");
        registerCommand("tpauto");
        registerCommand("chunk");

        getLogger().info("RTP plugin enabled cleanly on Java 25 + Paper 1.21.11!");
    }

    @Override
    public void onDisable() {
        if (regionManager != null) {
            regionManager.shutdown();
        }
        if (chunkGenManager != null) {
            chunkGenManager.stopGeneration(null, true);
        }
        if (rtpManager != null) {
            rtpManager.shutdown();
        }
        if (tpaManager != null) {
            tpaManager.shutdown();
        }
        getLogger().info("RTP plugin disabled safely.");
    }

    private void registerCommand(String name) {
        if (getCommand(name) != null) {
            getCommand(name).setExecutor(this);
            getCommand(name).setTabCompleter(this);
        }
    }

    public void loadCustomFiles() {
        reloadConfig();

        messagesFile = new File(getDataFolder(), "messages.yml");
        if (!messagesFile.exists()) {
            saveResource("messages.yml", false);
        }
        messagesConfig = YamlConfiguration.loadConfiguration(messagesFile);

        regionsFile = new File(getDataFolder(), "regions.yml");
        if (!regionsFile.exists()) {
            saveResource("regions.yml", false);
        }
        regionsConfig = YamlConfiguration.loadConfiguration(regionsFile);
    }

    public FileConfiguration getMessages() {
        if (messagesConfig == null) {
            loadCustomFiles();
        }
        return messagesConfig;
    }

    public FileConfiguration getRegionsConfig() {
        if (regionsConfig == null) {
            loadCustomFiles();
        }
        return regionsConfig;
    }

    public String color(String text) {
        if (text == null) return "";
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    public String msg(String path) {
        String raw = getMessages().getString(path, "&cMissing message: " + path);
        String prefix = getMessages().getString("prefix", "");
        return color((prefix != null ? prefix : "") + raw);
    }

    public List<String> msgList(String path) {
        List<String> list = getMessages().getStringList(path);
        List<String> colored = new ArrayList<>();
        for (String line : list) {
            colored.add(color(line));
        }
        return colored;
    }

    public RtpManager getRtpManager() {
        return rtpManager;
    }

    public TpaManager getTpaManager() {
        return tpaManager;
    }

    public ChunkGenManager getChunkGenManager() {
        return chunkGenManager;
    }

    public RegionManager getRegionManager() {
        return regionManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase();

        switch (cmd) {
            case "rtp" -> handleRtpCommand(sender, args);
            case "tpa" -> handleTpaCommand(sender, args);
            case "tpahere" -> handleTpaHereCommand(sender, args);
            case "tpaccept" -> handleTpaAction(sender, "accept");
            case "tpadeny" -> handleTpaAction(sender, "deny");
            case "tpaignore" -> handleTpaAction(sender, "ignore");
            case "tpauto" -> handleTpAutoCommand(sender);
            case "chunk" -> handleChunkCommand(sender, args);
            default -> {
            }
        }
        return true;
    }

    private void handleRtpCommand(CommandSender sender, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.isOp() && !sender.hasPermission("rtp.reload")) {
                sender.sendMessage(msg("no-permission"));
                return;
            }
            loadCustomFiles();
            if (regionManager != null) regionManager.reloadHook();
            sender.sendMessage(msg("reloaded"));
            return;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("help")) {
            if (!sender.hasPermission("rtp.help")) {
                sender.sendMessage(msg("no-permission"));
                return;
            }
            for (String line : msgList("rtp.help")) {
                sender.sendMessage(line);
            }
            return;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("player-only"));
            return;
        }

        if (!player.hasPermission("rtp.use")) {
            player.sendMessage(msg("no-permission"));
            return;
        }

        if (args.length == 0) {
            rtpManager.openRtpGui(player);
            return;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "overworld" -> {
                if (!player.hasPermission("rtp.overworld")) {
                    player.sendMessage(msg("no-permission"));
                    return;
                }
                rtpManager.startRtp(player, false);
            }
            case "nether" -> {
                if (!player.hasPermission("rtp.nether")) {
                    player.sendMessage(msg("no-permission"));
                    return;
                }
                rtpManager.startRtp(player, true);
            }
            case "end" -> player.sendMessage(msg("rtp.end-disabled"));
            default -> {
                for (String line : msgList("rtp.help")) {
                    player.sendMessage(line);
                }
            }
        }
    }

    private void handleTpaCommand(CommandSender sender, String[] args) {
        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.isOp() && !sender.hasPermission("rtp.tpa.reload")) {
                sender.sendMessage(msg("no-permission"));
                return;
            }
            loadCustomFiles();
            sender.sendMessage(msg("reloaded"));
            return;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("help")) {
            if (!sender.hasPermission("rtp.tpa.help")) {
                sender.sendMessage(msg("no-permission"));
                return;
            }
            for (String line : msgList("tpa.help")) {
                sender.sendMessage(line);
            }
            return;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("player-only"));
            return;
        }

        if (!player.hasPermission("rtp.tpa")) {
            player.sendMessage(msg("no-permission"));
            return;
        }

        if (args.length == 0) {
            tpaManager.openSettingsGui(player);
            return;
        }

        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || !target.isOnline()) {
            player.sendMessage(msg("player-not-found"));
            return;
        }

        tpaManager.sendRequest(player, target, false);
    }

    private void handleTpaHereCommand(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("player-only"));
            return;
        }
        if (!player.hasPermission("rtp.tpahere")) {
            player.sendMessage(msg("no-permission"));
            return;
        }
        if (args.length == 0) {
            player.sendMessage(color("&cUsage: /tpahere <player>"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null || !target.isOnline()) {
            player.sendMessage(msg("player-not-found"));
            return;
        }
        tpaManager.sendRequest(player, target, true);
    }

    private void handleTpaAction(CommandSender sender, String action) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("player-only"));
            return;
        }
        String perm = switch (action) {
            case "accept" -> "rtp.tpaccept";
            case "deny" -> "rtp.tpadeny";
            default -> "rtp.tpaignore";
        };
        if (!player.hasPermission(perm)) {
            player.sendMessage(msg("no-permission"));
            return;
        }
        switch (action) {
            case "accept" -> tpaManager.acceptRequest(player);
            case "deny" -> tpaManager.denyRequest(player);
            case "ignore" -> tpaManager.ignoreRequest(player);
        }
    }

    private void handleTpAutoCommand(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(msg("player-only"));
            return;
        }
        if (!player.hasPermission("rtp.tpauto")) {
            player.sendMessage(msg("no-permission"));
            return;
        }
        tpaManager.toggleTpAuto(player);
    }

    private void handleChunkCommand(CommandSender sender, String[] args) {
        if (!sender.isOp() && !sender.hasPermission("rtp.chunk.admin")) {
            sender.sendMessage(msg("no-permission"));
            return;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            for (String line : msgList("chunk.help")) {
                sender.sendMessage(line);
            }
            return;
        }
        switch (args[0].toLowerCase()) {
            case "start" -> chunkGenManager.startGeneration(sender);
            case "stop" -> chunkGenManager.stopGeneration(sender, false);
            case "reload" -> {
                loadCustomFiles();
                sender.sendMessage(msg("reloaded"));
            }
            default -> {
                for (String line : msgList("chunk.help")) {
                    sender.sendMessage(line);
                }
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase();
        if (args.length == 1) {
            String prefix = args[0].toLowerCase();
            List<String> options = new ArrayList<>();
            switch (cmd) {
                case "rtp" -> {
                    options.addAll(List.of("overworld", "nether", "help"));
                    if (sender.isOp() || sender.hasPermission("rtp.reload")) options.add("reload");
                }
                case "tpa" -> {
                    options.add("help");
                    if (sender.isOp() || sender.hasPermission("rtp.tpa.reload")) options.add("reload");
                    for (Player p : Bukkit.getOnlinePlayers()) options.add(p.getName());
                }
                case "tpahere" -> {
                    for (Player p : Bukkit.getOnlinePlayers()) options.add(p.getName());
                }
                case "chunk" -> {
                    if (sender.isOp() || sender.hasPermission("rtp.chunk.admin")) {
                        options.addAll(List.of("start", "stop", "reload", "help"));
                    }
                }
                default -> {
                }
            }
            List<String> filtered = new ArrayList<>();
            for (String opt : options) {
                if (opt.toLowerCase().startsWith(prefix)) {
                    filtered.add(opt);
                }
            }
            return filtered;
        }
        return List.of();
    }
    }
                
