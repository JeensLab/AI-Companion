package dev.aicompanion.client.settings;

import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.stream.Collectors;

/**
 * What else answers to a key of the mod: the game hands one press to every action bound to it (J and B are JourneyMap's too, B and Y are
 * Xaero's Minimap's), and only one of the two windows opens.
 */
final class CompanionKeyClash {
    private CompanionKeyClash() { }

    /** The names of the other actions on the key, or an empty line. */
    static String with(KeyMapping key, KeyMapping[] all) {
        return Arrays.stream(all).filter(other -> other != key && clash(key, other))
                .map(other -> Component.translatable(other.getName()).getString()).collect(Collectors.joining(", "));
    }

    private static boolean clash(KeyMapping key, KeyMapping other) {
        return !key.isUnbound() && key.getKey().equals(other.getKey()) && key.getKeyModifier() == other.getKeyModifier()
                // The game marks its creative toolbars (C, X) as keys of the world, but they answer in the creative inventory alone.
                && !other.getCategory().equals(KeyMapping.CATEGORY_CREATIVE)
                && (key.getKeyConflictContext().conflicts(other.getKeyConflictContext()) || other.getKeyConflictContext().conflicts(key.getKeyConflictContext()));
    }
}
