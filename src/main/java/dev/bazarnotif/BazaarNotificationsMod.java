package dev.bazarnotif;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bazaar Order Notifications — client-side Fabric mod.
 *
 * Watches the Hypixel Skyblock "Your Orders" bazaar screen and fires a native
 * Windows desktop notification whenever an order for a designated item fills.
 *
 * Commands (client-sided, prefix "/bazaarnotify" or alias "/bn"):
 *   /bn add <itemId>     designate an item for notifications
 *   /bn remove <itemId>  stop notifying for an item
 *   /bn list             show the watchlist
 *   /bn clear            empty the watchlist
 *   /bn test             fire a test desktop notification
 */
public class BazaarNotificationsMod implements ClientModInitializer {
    public static final String MOD_ID = "bazaar-notifications";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static BazaarNotificationsMod instance;
    public static BazaarNotificationsMod get() { return instance; }

    private final Watchlist watchlist = new Watchlist();
    /** Remember which orders we've already seen so we only notify on transitions. */
    private final List<String> lastSeenOrderLines = new ArrayList<>();

    // --- Screen-text parsing patterns (Skyblock bazaar "Orders" page) ---------
    // Example lines:
    //   "Enlisted Zombie Seller!" / item display names appear as their own line.
    //   "128x ENCHANTED_ROTTEN_FLESH" style is not guaranteed; we match robustly:
    private static final Pattern ORDER_LINE = Pattern.compile(
            "(?i)^\\s*(?<qty>[0-9.,]+)\\s*x?\\s*(?<item>[A-Za-z0-9_ ]+)\\s*(?<status>Selling|Buying|Filled|Sold|Complete)",
            Pattern.MULTILINE);
    private static final Pattern STATUS_ORDER = Pattern.compile(
            "(?i)(?<name>[A-Za-z][A-Za-z0-9_' -]{2,60}?)\\s+\\((?<id>[A-Z0-9_]{3,})\\)");

    @Override
    public void onInitializeClient() {
        instance = this;
        loadWatchlist();

        FabricClientCommandRegistry.register();

        // Poll the current screen every second while in-game.
        schedulePoller();

        LOGGER.info("[BazaarNotifications] initialized. Watchlist size: {}", watchlist.copy().size());
    }

    private void schedulePoller() {
        Thread t = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(1000L);
                    MinecraftClient client = MinecraftClient.getInstance();
                    if (client == null || client.player == null) continue;
                    client.execute(this::tickOnClient);
                } catch (InterruptedException e) {
                    return;
                } catch (Throwable ignored) {
                }
            }
        }, "BazaarNotify-Poller");
        t.setDaemon(true);
        t.start();
    }

    /** Runs on the client thread once per second. */
    private void tickOnClient() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen == null) return;

        String screenTitle = client.currentScreen.getTitle().getStringContent();
        if (!isOrdersScreen(screenTitle)) return;

        // Collect all text visible on the screen via widget traversal.
        List<String> lines = ScreenTextCollector.collect(client.currentScreen);
        if (lines.isEmpty()) return;

        detectFilledOrders(lines);
    }

    private boolean isOrdersScreen(String title) {
        String t = title.toLowerCase(Locale.ROOT);
        return t.contains("order") || t.contains("bazaar");
    }

    private void detectFilledOrders(List<String> lines) {
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) continue;

            String lower = line.toLowerCase(Locale.ROOT);
            boolean filled = lower.contains("filled") || lower.contains("complete")
                    || lower.contains("sold out") || lower.contains("your order has been");

            // Extract candidate item id from the line or nearby context.
            String itemId = extractItemId(line);

            if (filled && itemId != null && watchlist.contains(itemId)) {
                String key = itemId + "|" + line;
                if (!lastSeenOrderLines.contains(key)) {
                    lastSeenOrderLines.add(key);
                    fireNotification(itemId, line);
                }
            }
        }
        // Keep memory bounded.
        if (lastSeenOrderLines.size() > 500) {
            lastSeenOrderLines.subList(0, lastSeenOrderLines.size() - 250).clear();
        }
    }

    private String extractItemId(String line) {
        Matcher m = STATUS_ORDER.matcher(line);
        if (m.find()) return Watchlist.normalize(m.group("id"));

        Matcher o = ORDER_LINE.matcher(line);
        if (o.find()) {
            String guess = Watchlist.normalize(o.group("item"));
            if (guess.matches("[A-Z0-9_]{3,}")) return guess;
        }
        // Last resort: any all-caps token that looks like a Skyblock item id.
        Matcher caps = Pattern.compile("\\b([A-Z][A-Z0-9]*(?:_[A-Z0-9]+)+)\\b").matcher(line);
        if (caps.find()) return caps.group(1);
        return null;
    }

    private void fireNotification(String itemId, String detail) {
        String title = "Bazaar Order Filled!";
        String msg = itemId.replace('_', ' ') + " — " + stripCodes(detail);
        WindowsNotifier.notify(title, msg);
        chat(Text.literal("§a[BazaarNotify] §eDesktop notification sent for §b" + itemId));
        LOGGER.info("[Desktop] {}", msg);
    }

    private static String stripCodes(String s) {
        return s.replaceAll("(?i)§[0-9A-FK-OR]", "");
    }

    // ---- Chat feedback helpers ------------------------------------------------
    public void chat(Text text) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.inGameHud != null) {
            client.inGameHud.getChatHud().addMessage(text);
        }
    }

    public Watchlist watchlist() { return watchlist; }

    // ---- Persistence ----------------------------------------------------------
    // Watchlist is stored in the SHARED config at %APPDATA%/BazaarNotify/config.properties
    // so the standalone API watcher (runs without Minecraft) sees the same designated items.
    private Path legacyFile() {
        return Path.of(System.getProperty("user.home"), ".bazaar-notifications.txt");
    }

    private Path sharedConfigFile() {
        String appdata = System.getenv("APPDATA");
        java.nio.file.Path base = appdata != null
                ? java.nio.file.Path.of(appdata)
                : Path.of(System.getProperty("user.home"), ".config");
        return base.resolve("BazaarNotify").resolve("config.properties");
    }

    public void saveWatchlist() {
        Path shared = sharedConfigFile();
        try {
            Files.createDirectories(shared.getParent());
            java.util.Properties props = new java.util.Properties();
            if (Files.exists(shared)) {
                try (var in = Files.newInputStream(shared)) { props.load(in); }
            }
            // Rewrite only our item.* keys; leave username/api_key/poll_seconds intact.
            new ArrayList<>(props.stringPropertyNames()).stream()
                    .filter(k -> k.startsWith("item."))
                    .forEach(props::remove);
            for (String id : watchlist.copy()) props.setProperty("item." + id, "true");
            try (var out = Files.newOutputStream(shared)) {
                props.store(out, "BazaarNotify shared config (edited from in-game mod)");
            }
        } catch (IOException e) {
            LOGGER.warn("Could not save shared watchlist", e);
        }
        // Legacy per-file copy kept for backwards compatibility.
        try {
            Files.write(legacyFile(), watchlist.copy(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Could not save watchlist", e);
        }
    }

    private void loadWatchlist() {
        // Prefer the shared config; fall back to / merge with the legacy file.
        Path shared = sharedConfigFile();
        if (Files.exists(shared)) {
            java.util.Properties props = new java.util.Properties();
            try (var in = Files.newInputStream(shared)) {
                props.load(in);
                for (String key : props.stringPropertyNames()) {
                    if (key.startsWith("item.") && Boolean.parseBoolean(props.getProperty(key))) {
                        watchlist.add(key.substring("item.".length()));
                    }
                }
            } catch (IOException e) {
                LOGGER.warn("Could not load shared config", e);
            }
        }
        Path p = legacyFile();
        if (!Files.exists(p)) return;
        try {
            for (String line : Files.readAllLines(p, StandardCharsets.UTF_8)) {
                if (!line.isBlank()) watchlist.add(line);
            }
        } catch (IOException e) {
            LOGGER.warn("Could not load watchlist", e);
        }
    }

    // ---- Command registration -------------------------------------------------
    private static final class FabricClientCommandRegistry {
        static void register() {
            net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
                    .EVENT.register((dispatcher, registryAccess) -> {
                        var root = ClientCommandManager.literal("bazaarnotify")
                                .executes(ctx -> list(ctx.getSource()))
                                .then(ClientCommandManager.literal("add")
                                        .then(ClientCommandManager.argument("itemId",
                                                com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .executes(ctx -> add(ctx.getSource(),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "itemId")))))
                                .then(ClientCommandManager.literal("remove")
                                        .then(ClientCommandManager.argument("itemId",
                                                com.mojang.brigadier.arguments.StringArgumentType.word())
                                                .executes(ctx -> remove(ctx.getSource(),
                                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "itemId")))))
                                .then(ClientCommandManager.literal("list")
                                        .executes(ctx -> list(ctx.getSource())))
                                .then(ClientCommandManager.literal("clear")
                                        .executes(ctx -> clear(ctx.getSource())))
                                .then(ClientCommandManager.literal("test")
                                        .executes(ctx -> test(ctx.getSource())));
                        dispatcher.register(root);
                        dispatcher.register(ClientCommandManager.literal("bn")
                                .redirect(root).build());
                    });
        }

        private static int add(FabricClientCommandSource src, String itemId) {
            boolean added = get().watchlist.add(itemId);
            get().saveWatchlist();
            src.sendFeedback(Text.literal(added
                    ? "§aNow watching: " + Watchlist.normalize(itemId)
                    : "§7Already watching: " + Watchlist.normalize(itemId)));
            return 1;
        }

        private static int remove(FabricClientCommandSource src, String itemId) {
            boolean removed = get().watchlist.remove(itemId);
            get().saveWatchlist();
            src.sendFeedback(Text.literal(removed
                    ? "§cStopped watching: " + Watchlist.normalize(itemId)
                    : "§7Wasn't watching: " + Watchlist.normalize(itemId)));
            return 1;
        }

        private static int list(FabricClientCommandSource src) {
            var items = get().watchlist.copy();
            if (items.isEmpty()) {
                src.sendFeedback(Text.literal("§7Watchlist is empty. Use §f/bn add <itemId>"));
            } else {
                src.sendFeedback(Text.literal("§eWatching " + items.size() + " item(s): §f"
                        + String.join(", ", items)));
            }
            return items.size();
        }

        private static int clear(FabricClientCommandSource src) {
            int n = get().watchlist.copy().size();
            get().watchlist.copy().forEach(get().watchlist::remove);
            get().saveWatchlist();
            src.sendFeedback(Text.literal("§7Cleared " + n + " item(s)."));
            return n;
        }

        private static int test(FabricClientCommandSource src) {
            WindowsNotifier.notify("Bazaar Notify Test",
                    "If you can see this toast, desktop notifications work!");
            src.sendFeedback(Text.literal("§aSent a test desktop notification."));
            return 1;
        }
    }
}
