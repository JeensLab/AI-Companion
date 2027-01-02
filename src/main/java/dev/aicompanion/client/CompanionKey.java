package dev.aicompanion.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.settings.KeyConflictContext;

/**
 * A key of the mod, named by what is printed on an English keyboard. The game asks the system, which names it by the layout
 * that is on: with a Russian one Y was shown as «Н», and the player pressed H.
 */
final class CompanionKey extends KeyMapping {
    CompanionKey(String name, int code) {
        super(name, KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, code, AICompanionClient.KEY_CATEGORY);
    }

    @Override public Component getTranslatedKeyMessage() {
        int code = getKey().getValue();
        // The printable keys of GLFW have the codes of their English characters; the space keeps its name.
        if (getKey().getType() != InputConstants.Type.KEYSYM || code <= ' ' || code >= 127) return super.getTranslatedKeyMessage();
        return getKeyModifier().getCombinedName(getKey(), () -> Component.literal(Character.toString(code)));
    }
}
