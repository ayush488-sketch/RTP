package com.ayush.rtp.manager;

import com.ayush.rtp.RtpPlugin;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TpaManager {

    public enum RequestMode {
        ENABLED,
        DISABLED,
        TPAUTO
    }

    public static class TpaRequest {
        public final UUID senderId;
        public final UUID targetId;
        public final boolean tpaHere;
        public final long expiresAt;
        public final BukkitTask expiryTask;

        public TpaRequest(UUID senderId, UUID targetId, boolean tpaHere, long expiresAt, BukkitTask expiryTask) {
            this.senderId = senderId;
            this.targetId = targetId;
            this.tpaHere = tpaHere;
            this.expiresAt = expiresAt;
            this.expiryTask = expiryTask;
        }
    }

    private final RtpPlugin plugin;
    // Key = sender UUID (prevents sending another request until current expires or resolves)
    private final Map<UUID, TpaRequest> outgoingBySender = new ConcurrentHashMap<>();
    // Key = target UUID (latest incoming request)
    private final Map<UUID, TpaRequest> incomingByTarget = new ConcurrentHashMap<>();

    private final Map<UUID, RequestMode> playerModes = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> showRequests = new ConcurrentHashMap<>();

    public TpaManager(RtpPlugin plugin) {
        this.plugin = plugin;
    }

    public void shutdown() {
        for (TpaRequest req : outgoingBySender.values()) {
            if (req != null && req.expiryTask != null) {
                req.expiryTask.cancel();
            }
        }
        outgoingBySender.clear();
        incomingByTarget.clear();
    }

    public RequestMode getMode(UUID uuid) {
        return playerModes.getOrDefault(uuid, RequestMode.ENABLED);
    }

    public boolean isShowRequests(UUID uuid) {
        return showRequests.getOrDefault(uuid, true);
    }

    public void toggleTpAuto(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        RequestMode current = getMode(uuid);
        if (current == RequestMode.TPAUTO) {
            playerModes.put(uuid, RequestMode.ENABLED);
            player.sendMessage(plugin.msg("tpa.tpauto-disabled"));
        } else {
            playerModes.put(uuid, RequestMode.TPAUTO);
            player.sendMessage(plugin.msg("tpa.tpauto-enabled"));
        }
    }

    public void cycleMode(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        RequestMode next = switch (getMode(uuid)) {
            case ENABLED -> RequestMode.DISABLED;
            case DISABLED -> RequestMode.TPAUTO;
            case TPAUTO -> RequestMode.ENABLED;
        };
        playerModes.put(uuid, next);
        openSettingsGui(player);
    }

    public void toggleShow(Player player) {
        if (player == null) return;
        UUID uuid = player.getUniqueId();
        showRequests.put(uuid, !isShowRequests(uuid));
        openSettingsGui(player);
    }

    public void openSettingsGui(Player player) {
        if (player == null || !player.isOnline()) return;

        String title = plugin.color(plugin.getConfig().getString("gui.tpa-settings-title", "&8&lTPA Settings"));
        Inventory inv = Bukkit.createInventory(null, 27, title);

        ItemStack filler = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta fMeta = filler.getItemMeta();
        if (fMeta != null) {
            fMeta.setDisplayName(" ");
            filler.setItemMeta(fMeta);
        }
        for (int i = 0; i < 27; i++) inv.setItem(i, filler);

        RequestMode mode = getMode(player.getUniqueId());
        Material modeMat = switch (mode) {
            case ENABLED -> Material.LIME_CONCRETE;
            case DISABLED -> Material.RED_CONCRETE;
            case TPAUTO -> Material.GOLD_BLOCK;
        };
        String modeLabel = switch (mode) {
            case ENABLED -> "&a&lENABLED";
            case DISABLED -> "&c&lDISABLED";
            case TPAUTO -> "&e&lTPAUTO";
        };

        ItemStack modeItem = new ItemStack(modeMat);
        ItemMeta mMeta = modeItem.getItemMeta();
        if (mMeta != null) {
            mMeta.setDisplayName(plugin.color("&6&lTeleport Request: " + modeLabel));
            mMeta.setLore(List.of(
                    plugin.color("&7Current: " + modeLabel),
                    plugin.color("&7Click to switch between:"),
                    plugin.color("&aENABLED &7/ &cDISABLED &7/ &eTPAUTO")
            ));
            modeItem.setItemMeta(mMeta);
        }
        inv.setItem(11, modeItem);

        boolean shown = isShowRequests(player.getUniqueId());
        ItemStack showItem = new ItemStack(shown ? Material.ENDER_EYE : Material.ENDER_PEARL);
        ItemMeta sMeta = showItem.getItemMeta();
        if (sMeta != null) {
            sMeta.setDisplayName(plugin.color("&b&lTPA Request Visibility: " + (shown ? "&a&lSHOW" : "&c&lHIDDEN")));
            sMeta.setLore(List.of(
                    plugin.color("&7Current: " + (shown ? "&aSHOW" : "&cHIDDEN")),
                    plugin.color("&7Click to toggle chat display of incoming requests.")
            ));
            showItem.setItemMeta(sMeta);
        }
        inv.setItem(15, showItem);

        player.openInventory(inv);
    }

    public void sendRequest(Player sender, Player target, boolean tpaHere) {
        if (sender == null || target == null || !sender.isOnline() || !target.isOnline()) return;

        if (sender.getUniqueId().equals(target.getUniqueId())) {
            sender.sendMessage(plugin.msg("tpa.cannot-self"));
            return;
        }

        RequestMode targetMode = getMode(target.getUniqueId());
        if (targetMode == RequestMode.DISABLED) {
            sender.sendMessage(plugin.msg("tpa.target-disabled").replace("%player%", target.getName()));
            return;
        }

        // Instant unlimited auto-accept ONLY when target has TPAUTO ON and sender uses /tpahere
        if (tpaHere && targetMode == RequestMode.TPAUTO) {
            sender.sendMessage(plugin.msg("tpa.sent-tpahere").replace("%player%", target.getName()));
            target.sendMessage(plugin.msg("tpa.accepted-tpa").replace("%player%", sender.getName()));
            startTpaHereTeleport(target, sender);
            return;
        }

        TpaRequest existing = outgoingBySender.get(sender.getUniqueId());
        if (existing != null && System.currentTimeMillis() < existing.expiresAt) {
            sender.sendMessage(plugin.msg("tpa.already-sent"));
            return;
        }

        if (tpaHere) {
            sender.sendMessage(plugin.msg("tpa.sent-tpahere").replace("%player%", target.getName()));
        } else {
            sender.sendMessage(plugin.msg("tpa.sent-tpa").replace("%player%", target.getName()));
        }

        long expireSec = Math.max(10L, plugin.getConfig().getLong("tpa.expire-seconds", 120L));
        long expiresAt = System.currentTimeMillis() + (expireSec * 1000L);

        BukkitTask expiryTask = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            TpaRequest removed = outgoingBySender.remove(sender.getUniqueId());
            if (removed != null) {
                incomingByTarget.remove(target.getUniqueId(), removed);
                if (sender.isOnline()) {
                    sender.sendMessage(plugin.msg("tpa.expired").replace("%player%", target.getName()));
                }
            }
        }, expireSec * 20L);

        TpaRequest request = new TpaRequest(sender.getUniqueId(), target.getUniqueId(), tpaHere, expiresAt, expiryTask);
        outgoingBySender.put(sender.getUniqueId(), request);
        incomingByTarget.put(target.getUniqueId(), request);

        if (isShowRequests(target.getUniqueId())) {
            sendClickableBox(target, sender.getName(), tpaHere);
        }
    }

    private void sendClickableBox(Player target, String senderName, boolean tpaHere) {
        String border = plugin.msg("tpa.request-box-border");
        String header = tpaHere
                ? plugin.msg("tpa.request-tpahere-text").replace("%player%", senderName)
                : plugin.msg("tpa.request-tpa-text").replace("%player%", senderName);

        TextComponent sidePrefix = new TextComponent(plugin.color("&2&l| "));

        TextComponent acceptBtn = new TextComponent(plugin.msg("tpa.btn-accept"));
        acceptBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tpaccept"));
        acceptBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(plugin.color("&aClick to accept")).create()));

        TextComponent denyBtn = new TextComponent(plugin.msg("tpa.btn-deny"));
        denyBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tpadeny"));
        denyBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(plugin.color("&cClick to deny")).create()));

        TextComponent ignoreBtn = new TextComponent(plugin.msg("tpa.btn-ignore"));
        ignoreBtn.setClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tpaignore"));
        ignoreBtn.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(plugin.color("&eClick to ignore")).create()));

        TextComponent buttonsLine = new TextComponent("");
        buttonsLine.addExtra(sidePrefix);
        buttonsLine.addExtra(acceptBtn);
        buttonsLine.addExtra(new TextComponent("     "));
        buttonsLine.addExtra(denyBtn);
        buttonsLine.addExtra(new TextComponent("     "));
        buttonsLine.addExtra(ignoreBtn);

        target.sendMessage(border);
        target.sendMessage(plugin.color("&2&l| ") + header);
        target.sendMessage(plugin.color("&2&l|"));
        target.spigot().sendMessage(buttonsLine);
        target.sendMessage(border);
    }

    public void acceptRequest(Player target) {
        if (target == null) return;
        TpaRequest req = incomingByTarget.remove(target.getUniqueId());
        if (req == null || System.currentTimeMillis() >= req.expiresAt) {
            target.sendMessage(plugin.msg("tpa.no-pending"));
            return;
        }
        outgoingBySender.remove(req.senderId);
        if (req.expiryTask != null) req.expiryTask.cancel();

        Player sender = Bukkit.getPlayer(req.senderId);
        if (sender == null || !sender.isOnline()) {
            target.sendMessage(plugin.msg("player-not-found"));
            return;
        }

        target.sendMessage(plugin.msg("tpa.accepted-tpa").replace("%player%", sender.getName()));

        if (req.tpaHere) {
            // Target teleports to sender with 5..4..3..2..1 action bar countdown
            startTpaHereTeleport(target, sender);
        } else {
            // Normal /tpa: sender teleports to target
            sender.teleportAsync(target.getLocation());
        }
    }

    public void denyRequest(Player target) {
        if (target == null) return;
        TpaRequest req = incomingByTarget.remove(target.getUniqueId());
        if (req == null || System.currentTimeMillis() >= req.expiresAt) {
            target.sendMessage(plugin.msg("tpa.no-pending"));
            return;
        }
        outgoingBySender.remove(req.senderId);
        if (req.expiryTask != null) req.expiryTask.cancel();

        Player sender = Bukkit.getPlayer(req.senderId);
        String senderName = sender != null ? sender.getName() : "Player";
        target.sendMessage(plugin.msg("tpa.denied").replace("%player%", senderName));
    }

    public void ignoreRequest(Player target) {
        if (target == null) return;
        TpaRequest req = incomingByTarget.remove(target.getUniqueId());
        if (req == null || System.currentTimeMillis() >= req.expiresAt) {
            target.sendMessage(plugin.msg("tpa.no-pending"));
            return;
        }
        outgoingBySender.remove(req.senderId);
        if (req.expiryTask != null) req.expiryTask.cancel();

        Player sender = Bukkit.getPlayer(req.senderId);
        String senderName = sender != null ? sender.getName() : "Player";
        target.sendMessage(plugin.msg("tpa.ignored").replace("%player%", senderName));
    }

    private void startTpaHereTeleport(Player mover, Player destinationPlayer) {
        if (mover == null || destinationPlayer == null) return;
        int start = Math.max(1, plugin.getConfig().getInt("tpa.tpahere-countdown-seconds", 5));

        new BukkitRunnable() {
            int sec = start;

            @Override
            public void run() {
                if (!mover.isOnline() || !destinationPlayer.isOnline()) {
                    cancel();
                    return;
                }
                if (sec > 0) {
                    String bar = plugin.msg("tpa.tpahere-countdown-actionbar").replace("%seconds%", String.valueOf(sec));
                    mover.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(bar));
                    sec--;
                } else {
                    cancel();
                    mover.teleportAsync(destinationPlayer.getLocation()).thenAccept(ok -> {
                        if (ok && mover.isOnline()) {
                            String done = plugin.msg("tpa.tpahere-teleported-actionbar");
                            mover.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(done));
                        }
                    });
                }
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }
  }
