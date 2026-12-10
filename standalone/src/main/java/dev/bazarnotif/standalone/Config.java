package dev.bazarnotif.standalone;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

/**
 * Shared config for the standalone watcher AND the Minecraft mod.
 * Lives at %APPDATA%/BazaarNotify/config.properties so both programs read and
 * write the same watchlist.
 *
 * Keys:
 *   minecraft_username = your MC username (used to resolve the Hypixel/SkyBlock UUID)
 *   skyblock_uuid      = optional cached SkyBlock profile UUID (hyphenless)
 *   api_key            = optional Hypixel API key (only needed for legacy profile lookup)
 *   poll_seconds       = bazaar poll interval (default 10, min 3)
 *   item.&lt;PRODUCT_ID&gt; = true   = designated order entries you want notified about
 */
public final class Config {
    public final Path file;
    private final Properties props = new Properties();

    public String minecraftUsername = "";
    public String skyblockUuid = "";
    public String apiKey = "";
    public int pollSeconds = 10;
    public final Set<String> watchlist = new LinkedHashSet<>();

    public Config(Path file) throws IOException {
        this.file = file;
        if (Files.exists(file)) {
            try (var in = Files.newInputStream(file)) {
                props.load(in);
            }
        }
        minecraftUsername = props.getProperty("minecraft_username", "").trim();
        skyblockUuid      = props.getProperty("skyblock_uuid", "").trim();
        apiKey            = props.getProperty("api_key", "").trim();
        try {
            pollSeconds = Math.max(3, Integer.parseInt(props.getProperty("poll_seconds", "10").trim()));
        } catch (NumberFormatException ignored) {}
        for (String key : props.stringPropertyNames()) {
            if (key.startsWith("item.") && Boolean.parseBoolean(props.getProperty(key))) {
                watchlist.add(normalize(key.substring("item.".length())));
            }
        }
    }

    public void save() throws IOException {
        Files.createDirectories(file.getParent());
        StringBuilder sb = new StringBuilder();
        sb.append("# Bazaar Order Notifications - shared config (mod + standalone watcher)\n");
        sb.append("# Generated ").append(java.time.Instant.now()).append('\n');
        sb.append("minecraft_username=").append(minecraftUsername).append('\n');
        sb.append("skyblock_uuid=").append(skyblockUuid).append('\n');
        sb.append("api_key=").append(apiKey).append('\n');
        sb.append("poll_seconds=").append(pollSeconds).append('\n');
        List<String> items = new ArrayList<>(watchlist);
        Collections.sort(items);
        for (String id : items) sb.append("item.").append(id).append("=true\n");
        Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
    }

    public boolean add(String itemId)      { return watchlist.add(normalize(itemId)); }
    public boolean remove(String itemId)   { return watchlist.remove(normalize(itemId)); }
    public boolean contains(String itemId) { return watchlist.contains(normalize(itemId)); }

    public static String normalize(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
    }

    /** Shared location used by both the mod and the standalone watcher. */
    public static Path defaultLocation() {
        String appdata = System.getenv("APPDATA");
        Path base = appdata != null
                ? Path.of(appdata)
                : Path.of(System.getProperty("user.home"), ".config");
        return base.resolve("BazaarNotify").resolve("config.properties");
    }
}
