package dev.bazarnotif;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Holds the set of item IDs (e.g. "ENCHANTED_ROTTEN_FLESH") the user has
 * designated for desktop notifications, plus simple persistence helpers.
 */
public final class Watchlist {
    private final Set<String> items = new LinkedHashSet<>();

    public synchronized boolean add(String itemId) {
        return items.add(normalize(itemId));
    }

    public synchronized boolean remove(String itemId) {
        return items.remove(normalize(itemId));
    }

    public synchronized boolean contains(String itemId) {
        return itemId != null && items.contains(normalize(itemId));
    }

    public synchronized boolean isEmpty() {
        return items.isEmpty();
    }

    public synchronized Set<String> copy() {
        return new LinkedHashSet<>(items);
    }

    public static String normalize(String itemId) {
        return itemId == null ? "" : itemId.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
    }
}
