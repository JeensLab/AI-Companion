package dev.aicompanion.client;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.dream.DreamRewards;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/** Colour only the extra health slots. Keep the game's own warning, absorption and status-effect graphics. */
final class CompanionDreamHearts {
    private static final ResourceLocation FULL = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "dreams/full");
    private static final ResourceLocation HALF = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "dreams/half");

    private CompanionDreamHearts() { }

    static void render(RenderGuiLayerEvent.Post event) {
        if (!event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH)) return;
        var client = Minecraft.getInstance();
        if (!(client.getCameraEntity() instanceof Player player) || !client.gameMode.canHurtPlayer()) return;
        var bonus = player.getAttribute(Attributes.MAX_HEALTH).getModifier(DreamRewards.HEARTS);
        if (bonus == null || player.hasEffect(MobEffects.POISON) || player.hasEffect(MobEffects.WITHER)
                || player.isFullyFrozen() || player.getHealth() <= 4) return;
        var graphics = event.getGuiGraphics();
        int health = Mth.ceil(player.getHealth());
        float maximum = player.getMaxHealth();
        int slots = Mth.ceil(maximum / 2);
        int rows = Mth.ceil((maximum + Mth.ceil(player.getAbsorptionAmount())) / 20);
        int spacing = Math.max(12 - rows, 3);
        int regen = player.hasEffect(MobEffects.REGENERATION) ? client.gui.getGuiTicks() % Mth.ceil(maximum + 5) : -1;
        // The vanilla layer has already charged the row heights to leftHeight.
        int top = graphics.guiHeight() - client.gui.leftHeight + 10;
        for (int slot = Math.max(0, slots - (int)bonus.amount() / 2); slot < slots && slot * 2 < health; slot++) {
            int x = graphics.guiWidth() / 2 - 91 + slot % 10 * 8;
            int y = top + (rows - 1 - slot / 10) * spacing - (slot == regen ? 2 : 0);
            graphics.blitSprite(health == slot * 2 + 1 ? HALF : FULL, x, y, 9, 9);
        }
    }
}
