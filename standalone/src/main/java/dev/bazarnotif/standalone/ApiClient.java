package dev.bazarnotif.standalone;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

/** Tiny dependency-free JSON scanner + Hypixel/Mojang API helpers. */
public final class ApiClient {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public static final String BAZAAR_URL = "https://api.hypixel.net/skyblock/bazaar";
    public static final String SKYBLOCK_PROFILES_URL = "https://skyblock.net/api/profiles/minecraft/"; // no key needed
    public static final String MOJANG_UUID_URL = "https://api.mojang.com/users/profiles/minecraft/";
    public static final String HYPIXEL_PROFILES_URL = "https://api.hypixel.net/v2/resources/skyblock/profiles?uuid=";
    public static final String USER_AGENT = "BazaarOrderNotifications/2.0 (desktop notifier; contact: local user)";

    /** Fetch a URL as a string, or throw IOException on any failure. */
    public static String get(String url) throws IOException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(15))
                .GET().build();
        try {
            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() / 100 != 2) {
                throw new IOException("HTTP " + resp.statusCode() + " from " + url
                        + ": " + truncate(resp.body(), 200));
            }
            return resp.body();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted fetching " + url, e);
        }
    }

    // ------------------------------------------------------------------
    // Minimal JSON navigation (no external libraries)
    // ------------------------------------------------------------------

    /** Return the raw JSON text of object member {@code key} inside {@code json}, or null. */
    public static String member(String json, String key) {
        return member(json, key, false);
    }

    /** Same as {@link #member} but compares keys case-insensitively (for product IDs). */
    public static String memberIgnoreCase(String json, String key) {
        return member(json, key, true);
    }

    private static String member(String json, String key, boolean ignoreCase) {
        JsonCursor c = new JsonCursor(json);
        c.skipWs();
        if (!c.expect('{')) return null;
        while (true) {
            c.skipWs();
            if (c.eof()) return null;
            if (c.peek() == '}') return null;
            int nameStart = c.pos;
            String rawName = c.readString();
            if (rawName == null) return null;
            c.skipWs();
            if (!c.expect(':')) return null;
            c.skipWs();
            int start = c.pos;
            c.skipValue();
            // readString returns the quoted token including quotes; compare both raw and unquoted.
            boolean match = key.equals(rawName) || key.equals(unquote(rawName))
                    || (ignoreCase && unquote(rawName).equalsIgnoreCase(key));
            if (match) return json.substring(start, c.pos).trim();
            c.skipWs();
            if (c.peek() == ',') { c.pos++; continue; }
            return null;
        }
    }

    /** Find every object in array {@code arrJson} that contains "id":"{@code id}" and return its text. */
    public static String findObjectWithId(String arrJson, String id) {
        if (arrJson == null) return null;
        JsonCursor c = new JsonCursor(arrJson);
        c.skipWs();
        if (!c.expect('[')) return null;
        while (true) {
            c.skipWs();
            if (c.eof() || c.peek() == ']') return null;
            int start = c.pos;
            c.skipValue();
            String obj = arrJson.substring(start, c.pos);
            String objId = unquote(member(obj, "id"));
            if (objId != null && objId.equalsIgnoreCase(id)) return obj;
            c.skipWs();
            if (c.peek() == ',') { c.pos++; continue; }
            return null;
        }
    }

    /** All top-level product keys of "products":{...}. */
    public static List_<String> productKeys(String bazaarJson) {
        List_<String> out = new List_<>();
        String products = member(bazaarJson, "products");
        if (products == null) return out;
        JsonCursor c = new JsonCursor(products);
        c.skipWs();
        if (!c.expect('{')) return out;
        while (true) {
            c.skipWs();
            if (c.eof() || c.peek() == '}') break;
            String name = c.readString();
            if (name == null) break;
            c.skipWs();
            if (!c.expect(':')) break;
            c.skipWs();
            c.skipValue();
            out.add(name);
            c.skipWs();
            if (c.peek() == ',') { c.pos++; continue; }
            break;
        }
        return out;
    }

    /** Extract quick_status numbers for one product id from the bazaar payload. */
    public static double[] quickStatus(String bazaarJson, String productId) {
        String products = member(bazaarJson, "products");
        if (products == null) return null;
        String prod = memberIgnoreCase(products, productId.toUpperCase(Locale.ROOT));
        if (prod == null) return null;
        String qs = member(prod, "quick_status");
        if (qs == null) return null;
        double sellPrice = parseNum(member(qs, "sellPrice"), -1);
        double buyPrice  = parseNum(member(qs, "buyPrice"), -1);
        long   sellVol   = (long) parseNum(member(qs, "sellVolume"), -1);
        long   buyVol    = (long) parseNum(member(qs, "buyVolume"), -1);
        return new double[]{sellPrice, buyPrice, sellVol, buyVol};
    }

    public static double parseNum(String raw, double fallback) {
        if (raw == null) return fallback;
        try { return Double.parseDouble(raw.trim()); } catch (NumberFormatException e) { return fallback; }
    }

    public static String unquote(String raw) {
        if (raw == null) return null;
        raw = raw.trim();
        if (raw.length() >= 2 && raw.charAt(0) == '"' && raw.charAt(raw.length() - 1) == '"') {
            return unescape(raw.substring(1, raw.length() - 1));
        }
        return raw;
    }

    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 < s.length()) {
                            sb.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                            i += 4;
                        }
                    }
                    default -> sb.append(n);
                }
            } else sb.append(ch);
        }
        return sb.toString();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    /** Resolve SkyBlock (mojang-stripped) UUID for a username. Tries skyblock.net first (keyless). */
    public static String resolveSkyblockUuid(String username, String apiKey) throws IOException {
        // 1) Keyless endpoint used by hypixel skyblock tools
        try {
            String body = get(SKYBLOCK_PROFILES_URL + username);
            String uuid = unquote(member(body, "uuid"));
            if (uuid != null && !uuid.isBlank()) return uuid.replace("-", "");
        } catch (IOException ignored) {}

        // 2) Legacy path: Mojang UUID -> Hypixel profiles -> current/candy profile (needs API key)
        if (apiKey != null && !apiKey.isBlank()) {
            String mojang = get(MOJANG_UUID_URL + username);
            String mcUuid = unquote(member(mojang, "id"));
            if (mcUuid == null) throw new IOException("Username not found on Mojang API: " + username);
            String prof = get(HYPIXEL_PROFILES_URL + mcUuid);
            // pick last indexed/current profile's members entry for this uuid
            String best = null;
            int cursor = 0;
            while ((cursor = prof.indexOf("\"profile_id\"", cursor)) >= 0) {
                int colon = prof.indexOf(':', cursor);
                int q1 = prof.indexOf('"', colon + 1);
                int q2 = prof.indexOf('"', q1 + 1);
                if (q1 < 0 || q2 < 0) break;
                best = prof.substring(q1 + 1, q2);
                cursor = q2;
            }
            if (best != null) return best;
        }
        throw new IOException("Could not resolve SkyBlock UUID for '" + username
                + "'. Set skyblock_uuid manually in config.properties (find it on your skyblock profile page).");
    }

    // ------------------------------------------------------------------
    // Streaming JSON tokenizer internals
    // ------------------------------------------------------------------

    static final class JsonCursor {
        final String s;
        int pos;
        JsonCursor(String s) { this.s = s; }
        boolean eof() { return pos >= s.length(); }
        char peek() { return s.charAt(pos); }
        boolean expect(char c) { skipWs(); if (!eof() && s.charAt(pos) == c) { pos++; return true; } return false; }
        void skipWs() { while (!eof() && Character.isWhitespace(s.charAt(pos))) pos++; }

        String readString() {
            skipWs();
            if (eof() || s.charAt(pos) != '"') return null;
            int start = pos++;
            while (!eof()) {
                char c = s.charAt(pos++);
                if (c == '\\') { pos++; continue; }
                if (c == '"') return s.substring(start, pos);
            }
            return null;
        }

        void skipValue() {
            skipWs();
            if (eof()) return;
            char c = s.charAt(pos);
            if (c == '{' || c == '[') {
                char close = c == '{' ? '}' : ']';
                int depth = 0;
                boolean inStr = false;
                for (; pos < s.length(); pos++) {
                    char d = s.charAt(pos);
                    if (inStr) {
                        if (d == '\\') pos++;
                        else if (d == '"') inStr = false;
                    } else if (d == '"') inStr = true;
                    else if (d == '{' || d == '[') depth++;
                    else if (d == '}' || d == ']') {
                        depth--;
                        if (depth == 0 && d == close) { pos++; return; }
                    }
                }
            } else if (c == '"') {
                readString();
            } else {
                while (!eof() && ",}] \n\r\t".indexOf(s.charAt(pos)) < 0) pos++;
            }
        }
    }

    /** Tiny list wrapper to avoid importing java.util.List generics noise above. */
    public static final class List_<T> implements Iterable<T> {
        private final java.util.ArrayList<T> inner = new java.util.ArrayList<>();
        public void add(T t) { inner.add(t); }
        public int size() { return inner.size(); }
        public T get(int i) { return inner.get(i); }
        @Override public java.util.Iterator<T> iterator() { return inner.iterator(); }
    }
}
