package dev.bazarnotif.standalone;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Polls the public Hypixel SkyBlock Bazaar API and fires a Windows desktop
 * notification whenever one of your DESIGNATED orders appears to have filled.
 *
 * Runs completely outside Minecraft — start it, forget it, get toasts.
 *
 * How fill detection works (the public bazaar endpoint exposes market-wide
 * data only, never your personal order list):
 *   - For each designated product you can record an "order snapshot": the
 *     current sellVolume/buyVolume plus the price you expect to cross.
 *       watcher: watch ENCHANTED_ROTTEN_FLESH sell 450      -> buy-order style:
 *         notify when market sellPrice >= 450 OR cumulative sell volume grew
 *         past the amount you ordered since the snapshot.
 *       watcher: watch HYPERION buy 1200000                 -> sell-order style:
 *         notify when market buyPrice <= 1200000 OR cumulative buy volume grew
 *         past the amount you ordered since the snapshot.
 *   - Snapshots persist in state.properties next to the config so restarts
 *     don't double-count volume.
 *
 * CLI:
 *   java -jar bazaar-watcher.jar                       run the watcher loop
 *   java -jar bazaar-watcher.jar add <ITEM_ID>         designate an item
 *   java -jar bazaar-watcher.jar remove <ITEM_ID>      un-designate
 *   java -jar bazaar-watcher.jar list                  show watchlist + snapshots
 *   java -jar bazaar-watcher.jar username <name>       set MC username
 *   java -jar bazaar-watcherapikey ... (see help)
 *   java -jar bazaar-watcher.jar watch <ITEM_ID> sell|buy <price> [amount]
 *                                                        arm a target-price/volume snapshot
 *   java -jar bazaar-watcher.jar unwatch <ITEM_ID>     clear the snapshot
 *   java -jar bazaar-watcher.jar test                  fire a test toast
 */
public final class BazaarWatcher {

    private final Config config;
    private final Path stateFile;
    private final Map<String, String> state = new LinkedHashMap<>();

    public BazaarWatcher(Config config) throws IOException {
        this.config = config;
        this.stateFile = config.file.getParent().resolve("state.properties");
        if (Files.exists(stateFile)) {
            var p = new java.util.Properties();
            try (var in = Files.newInputStream(stateFile)) { p.load(in); }
            for (String k : p.stringPropertyNames()) state.put(k, p.getProperty(k));
        }
    }

    private void saveState() throws IOException {
        var p = new java.util.Properties();
        p.putAll(state);
        Files.createDirectories(stateFile.getParent());
        try (var out = Files.newOutputStream(stateFile)) {
            p.store(out, "BazaarNotify standalone watcher state (do not edit by hand)");
        }
    }

    // ------------------------------------------------------------------

    public static void main(String[] args) {
        try {
            Config cfg = new Config(Config.defaultLocation());
            BazaarWatcher w = new BazaarWatcher(cfg);

            if (args.length == 0) { w.runLoop(); return; }

            switch (args[0].toLowerCase()) {
                case "add" -> {
                    require(args, 2);
                    System.out.println(cfg.add(args[1]) ? "Added " + Config.normalize(args[1])
                            : "Already watching " + Config.normalize(args[1]));
                    cfg.save();
                }
                case "remove" -> {
                    require(args, 2);
                    System.out.println(cfg.remove(args[1]) ? "Removed " + Config.normalize(args[1])
                            : "Not in list: " + Config.normalize(args[1]));
                    cfg.save();
                }
                case "list" -> {
                    System.out.println("Username : " + (cfg.minecraftUsername.isBlank() ? "(not set)" : cfg.minecraftUsername));
                    System.out.println("Polling  : every " + cfg.pollSeconds + "s");
                    System.out.println("Designated items:");
                    if (cfg.watchlist.isEmpty()) System.out.println("  (empty — use: add <ITEM_ID>)");
                    for (String id : cfg.watchlist) {
                        String snap = w.state.get("snapshot." + id);
                        System.out.println("  " + id + (snap != null ? "   [armed: " + snap + "]" : ""));
                    }
                }
                case "username" -> {
                    require(args, 2);
                    cfg.minecraftUsername = args[1];
                    cfg.skyblockUuid = ""; // force re-resolve
                    cfg.save();
                    System.out.println("Username set to " + args[1]);
                }
                case "apikey" -> {
                    require(args, 2);
                    cfg.apiKey = args[1];
                    cfg.save();
                    System.out.println("Hypixel API key saved (optional).");
                }
                case "poll" -> {
                    require(args, 2);
                    cfg.pollSeconds = Math.max(3, Integer.parseInt(args[1]));
                    cfg.save();
                    System.out.println("Poll interval: " + cfg.pollSeconds + "s");
                }
                case "watch" -> {
                    require(args, 4);
                    String id = Config.normalize(args[1]);
                    String side = args[2].toLowerCase();
                    double price = Double.parseDouble(args[3]);
                    long amount = args.length > 4 ? Long.parseLong(args[4]) : 0;
                    if (!side.equals("sell") && !side.equals("buy")) {
                        System.out.println("Side must be 'sell' or 'buy'."); return;
                    }
                    cfg.add(id);
                    w.armSnapshot(cfg, id, side, price, amount);
                    cfg.save();
                }
                case "unwatch" -> {
                    require(args, 2);
                    String id = Config.normalize(args[1]);
                    w.state.remove("snapshot." + id);
                    w.saveState();
                    System.out.println("Cleared armed snapshot for " + id + " (item stays on list).");
                }
                case "test" -> {
                    ToastNotifier.notify("Bazaar Watcher", "Test notification — desktop toasts work!");
                    System.out.println("Toast sent (check Action Center if no banner appeared).");
                }
                case "help", "--help", "-h" -> printHelp();
                default -> printHelp();
            }
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        }
    }

    private static void require(String[] args, int n) {
        if (args.length < n) throw new IllegalArgumentException("Missing argument (see 'help').");
    }

    private static void printHelp() {
        System.out.println("""
                Bazaar Order Watcher (standalone, runs without Minecraft)
                  (no args)                     run the background polling loop
                  add <ITEM_ID>                 designate an item for notifications
                  remove <ITEM_ID>              stop notifying for an item
                  list                          show config + watchlist
                  username <name>               set your Minecraft username
                  apikey <key>                  optional Hypixel API key (legacy UUID lookup)
                  poll <seconds>                set poll interval (min 3)
                  watch <ID> sell <price> [qty] arm: notify when sell price >= target
                                              or when >= qty units traded since arming
                  watch <ID> buy  <price> [qty] arm: notify when buy price <= target
                                              or when >= qty units bought since arming
                  unwatch <ID>                  clear an armed snapshot
                  test                          fire a test desktop notification""");
    }

    // ------------------------------------------------------------------
    // Main loop
    // ------------------------------------------------------------------

    private void runLoop() throws Exception {
        System.out.println("Bazaar Order Watcher started.");
        System.out.println("Config : " + config.file);
        System.out.println("Items  : " + (config.watchlist.isEmpty()
                ? "(none yet — run: add <ITEM_ID>, then leave this window open)"
                : config.watchlist));
        if (config.minecraftUsername.isBlank()) {
            System.out.println("NOTE: username not set. Price/volume alerts work anyway;");
            System.out.println("      set it with: username <YourName> for future profile features.");
        }
        ToastNotifier.notify("Bazaar Watcher", "Watching " + config.watchlist.size() + " item(s). Alerts will appear here.");

        while (true) {
            try {
                tick();
            } catch (Exception e) {
                System.err.println(java.time.LocalTime.now() + " poll failed: " + e.getMessage());
            }
            // Reload config each cycle so changes made from the game mod apply live.
            Config fresh = new Config(config.file);
            config.watchlist.clear();
            config.watchlist.addAll(fresh.watchlist);
            config.pollSeconds = fresh.pollSeconds;
            Thread.sleep(config.pollSeconds * 1000L);
        }
    }

    private void tick() throws IOException {
        if (config.watchlist.isEmpty()) return;

        String json = ApiClient.get(ApiClient.BAZAAR_URL);
        if (!json.contains("\"success\":true")) {
            System.err.println("API returned failure: " + json.substring(0, Math.min(120, json.length())));
            return;
        }
        long lastUpdated = (long) ApiClient.parseNum(ApiClient.member(json, "lastUpdated"), 0);

        for (String id : config.watchlist) {
            double[] qs = ApiClient.quickStatus(json, id);
            if (qs == null) continue; // product gone / typo'd id
            double sellPrice = qs[0], buyPrice = qs[1];
            long sellVol = (long) qs[2], buyVol = (long) qs[3];

            String snap = state.get("snapshot." + id);
            if (snap == null) {
                // Passive mode: just log current prices occasionally? Keep quiet;
                // user should 'watch' an item to arm precise fill detection.
                continue;
            }
            checkArmed(id, snap, sellPrice, buyPrice, sellVol, buyVol, lastUpdated);
        }
    }

    /** snapshot format: side|targetPrice|baseVolume|orderedAmount|armedEpochMs */
    private void armSnapshot(Config cfg, String id, String side, double price, long amount)
            throws IOException {
        String json = ApiClient.get(ApiClient.BAZAAR_URL);
        double[] qs = ApiClient.quickStatus(json, id);
        if (qs == null) { System.out.println("Unknown bazaar product id: " + id); return; }
        long baseVol = side.equals("sell") ? (long) qs[2] : (long) qs[3];
        state.put("snapshot." + id,
                side + "|" + price + "|" + baseVol + "|" + amount + "|" + System.currentTimeMillis());
        saveState();
        System.out.printf("Armed %s (%s, target %.2f, base volume %d%s). Watching...%n",
                id, side, price, baseVol, amount > 0 ? ", qty " + amount : "");
    }

    private void checkArmed(String id, String snap,
                            double sellPrice, double buyPrice,
                            long sellVol, long buyVol, long lastUpdated) throws IOException {
        String[] parts = snap.split("\\|");
        if (parts.length < 5) return;
        String side = parts[0];
        double target = Double.parseDouble(parts[1]);
        long baseVol = Long.parseLong(parts[2]);
        long amount = Long.parseLong(parts[3]);

        boolean priceHit = side.equals("sell") ? sellPrice >= target : buyPrice <= target && target > 0;
        long nowVol = side.equals("sell") ? sellVol : buyVol;
        boolean volumeHit = amount > 0 && (nowVol - baseVol) >= amount;

        if (priceHit || volumeHit) {
            String priceMsg = String.format("%s price hit %.2f (target %.2f)",
                    side, side.equals("sell") ? sellPrice : buyPrice, target);
            String volMsg = String.format("%,d units traded since you armed the order", nowVol - baseVol);
            ToastNotifier.notify("Bazaar Order Filled! — " + id,
                    priceHit ? priceMsg : volMsg);
            System.out.println(java.time.LocalTime.now() + " FIRED: " + id + " — "
                    + priceMsg + (volumeHit ? " | " + volMsg : ""));
            // Re-arm automatically from current volume so repeat fills still alert.
            state.put("snapshot." + id, side + "|" + target + "|" + nowVol + "|" + amount + "|" + System.currentTimeMillis());
            saveState();
        } else {
            // keep base volume fresh against API resyncs (volumes are per-day and reset at skyblock new day)
            if (nowVol < baseVol) {
                state.put("snapshot." + id, side + "|" + target + "|" + nowVol + "|" + amount + "|" + System.currentTimeMillis());
                saveState();
            }
        }
    }
}
