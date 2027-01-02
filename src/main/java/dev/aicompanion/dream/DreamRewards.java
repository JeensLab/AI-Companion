package dev.aicompanion.dream;

import dev.aicompanion.AICompanionMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** Restore the effects from the journal, never from possession of a display block or a client achievement. */
public final class DreamRewards {
    public static final ResourceLocation HEARTS = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "dream_hearts");

    private DreamRewards() { }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "dreams/" + name);
    }

    /** Equal siblings keep every wish visible from day one. Fit them and the two milestones into the vanilla 234×113 pane. */
    public static void layout(OnDatapackSyncEvent event) {
        var manager = event.getPlayerList().getServer().getAdvancements();
        row(manager, 0, "librarian", "architect", "naturalist", "king");
        row(manager, 2, "heart_1", "heart_3");
        var root = manager.get(id("root"));
        if (root != null) root.value().display().ifPresent(display -> display.setLocation(0, 1));
    }

    private static void row(ServerAdvancementManager manager, float y, String... names) {
        for (int i = 0; i < names.length; i++) {
            var entry = manager.get(id(names[i]));
            float x = 2 + i * 4.8F / (names.length - 1);
            if (entry != null) entry.value().display().ifPresent(display -> display.setLocation(x, y));
        }
    }

    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var journal = Dreams.read(player);
        if (Dreams.enabled(player)) {
            journal.next();
            Dreams.save(player, journal);
        }
        else restoreHealth(player, journal);
    }

    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) restoreHealth(player, Dreams.read(player));
    }

    /** Even after the vanilla owner timeout, only its intended recipient may pick up a pending gift. */
    public static void protectGift(ItemEntityPickupEvent.Pre event) {
        var data = event.getItemEntity().getPersistentData();
        if (data.hasUUID("aicompanion:dream_owner") && event.getPlayer() instanceof ServerPlayer player
                && (!player.getUUID().equals(data.getUUID("aicompanion:dream_owner")) || !Dreams.enabled(player)))
            event.setCanPickup(TriState.FALSE);
    }

    /** Only a complete, player-bound pickup of Oleg's physical gift can close a fulfilled project. */
    public static void pickedUp(ItemEntityPickupEvent.Post event) {
        var drop = event.getItemEntity();
        if (!(event.getPlayer() instanceof ServerPlayer player) || !player.getUUID().equals(drop.getTarget())
                || !drop.getPersistentData().getBoolean(dev.aicompanion.entity.CompanionData.GIFT) || !event.getCurrentStack().isEmpty()
                || !Dreams.enabled(player)) return;
        var journal = Dreams.read(player);
        Dream dream = journal.active();
        if (!journal.fulfilled() || dream == null) return;
        var gift = event.getOriginalStack();
        if (gift.getCount() == 1 && gift.is(DreamArtifacts.item(dream)) && journal.receive(dream, drop.getUUID()))
            Dreams.save(player, journal);
    }

    private static void restoreHealth(ServerPlayer player, DreamJournal journal) {
        var health = player.getAttribute(Attributes.MAX_HEALTH);
        var previous = health.getModifier(HEARTS);
        int bonus = 2 * journal.hearts();
        if (bonus == 0) {
            if (previous != null) health.removeModifier(HEARTS);
        } else if (previous == null || previous.amount() != bonus) {
            health.addOrReplacePermanentModifier(new AttributeModifier(HEARTS, bonus, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    static void sync(ServerPlayer player, DreamJournal journal) {
        restoreHealth(player, journal);
        award(player, "root", "start");
        if (journal.active() != null) {
            award(player, journal.active().id(), "wish");
            if (journal.fulfilled()) award(player, journal.active().id(), "fulfilled");
        }
        var gifts = journal.received();
        for (Dream dream : gifts) {
            if (DreamProject.of(dream) == null) continue;
            award(player, dream.id(), "wish");
            award(player, dream.id(), "fulfilled");
            award(player, dream.id(), "gift");
        }
        for (int milestone : new int[]{1, 3}) {
            for (int i = 1; i <= Math.min(milestone, gifts.size()); i++)
                award(player, "heart_" + milestone, "gift_" + i);
        }
    }

    private static void award(ServerPlayer player, String name, String criterion) {
        var advancement = player.server.getAdvancements().get(id(name));
        if (advancement != null) player.getAdvancements().award(advancement, criterion);
    }
}
