package dev.bazarnotif;

import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/**
 * Extracts human-readable text lines from the currently open screen so we can
 * pattern-match bazaar order rows ("X Filled", item names, item IDs).
 *
 * Uses only stable public APIs (titles, slot stacks and their names/lores) so
 * it survives Minecraft version updates better than reflection into widgets.
 */
public final class ScreenTextCollector {
    private ScreenTextCollector() {}

    public static List<String> collect(Screen screen) {
        List<String> lines = new ArrayList<>();

        // 1) Screen title itself.
        addText(lines, screen.getTitle());

        // 2) If it's an inventory-style screen (bazaar orders are chest GUIs),
        //    read every slot's stack name + lore. This is where "Order Filled"
        //    style info lives on Hypixel.
        if (screen instanceof HandledScreen<?> hs) {
            for (Slot slot : hs.getHandler().getSlots()) {
                ItemStack stack = slot.getStack();
                if (stack.isEmpty()) continue;
                addText(lines, stack.getName());
                for (var line : stack.getLore()) {
                    addText(lines, line);
                }
            }
        }
        return lines;
    }

    private static void addText(List<String> out, Text text) {
        if (text == null) return;
        String full = text.getStringContent();
        if (!full.isBlank()) out.add(full);
    }
}
