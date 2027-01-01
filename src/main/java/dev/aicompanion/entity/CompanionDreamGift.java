package dev.aicompanion.entity;

import dev.aicompanion.dream.DreamArtifacts;
import dev.aicompanion.dream.DreamJournal;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.Dreams;
import dev.aicompanion.dream.DreamWorkshop;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** One conversation per milestone. Leave the player's orders, combat and navigation alone. */
final class CompanionDreamGift {
    private static final int WISH_AFTER_TICKS = 20 * 60 * 5;

    private CompanionDreamGift() { }

    static void tick(CompanionEntity owner) {
        var player = owner.getOwnerPlayer();
        if (player == null || !Dreams.enabled(player) || !player.isAlive() || player.isSpectator()
                || player.distanceToSqr(owner) > 64 || owner.autonomy().halted() || owner.gazeBusy()
                || owner.isVisiblyBusy() || owner.isPassenger() || owner.isSleeping() || owner.goals().outstanding()
                || CompanionAgenda.suppressesDeeds(owner) || CompanionAgenda.requestRunning(owner)
                || !owner.hasLineOfSight(player)) return;
        var journal = Dreams.read(player);
        var project = DreamProject.of(journal.active());
        if (project == null || journal.gift() != null) return;
        if (!journal.fulfilled()) {
            String hint = Dreams.check(player, journal);
            if (!journal.fulfilled() && owner.autonomy().staysAtWork() && !Dreams.hasSite(player, project.dream)) return;
            if (!journal.fulfilled()) {
                String stage = Dreams.hasSite(player, project.dream) ? "built" : "wish";
                // Game 31.12: the advert of a setting was his first words in a new world. The wish waits till the player has settled in.
                if (stage.equals("wish") && player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) < WISH_AFTER_TICKS) return;
                say(owner, player, journal, stage, "Хочу " + project.dream.wish() + ". " + hint);
                return;
            }
        }
        if (player.distanceToSqr(owner) > 12 || player.getInventory().getFreeSlot() < 0) {
            say(owner, player, journal, "ready", "Мечта сбылась! Подойди ко мне поближе и оставь место в рюкзаке для подарка.");
            return;
        }
        boolean carved = DreamWorkshop.finished(player, project);
        int stone = carved ? CompanionDreamSupplies.log(owner) : ingredient(owner, Items.AMETHYST_SHARD);
        int token = carved ? CompanionDreamSupplies.plank(owner) : ingredient(owner, project.ingredient);
        if (stone < 0 || token < 0) {
            if (carved) return;
            say(owner, player, journal, "materials", "Хочу сделать тебе подарок! Положи мне в рюкзак "
                    + (stone < 0 ? "осколок аметиста" : "") + (stone < 0 && token < 0 ? " и " : "")
                    + (token < 0 ? project.material : "") + ".");
            return;
        }
        // Only he can make a keepsake. Split real ingredients before spawning it, refund both on a cancelled spawn.
        var gem = owner.removeItem(stone, 1);
        var base = owner.removeItem(token, 1);
        var gift = new ItemStack(DreamArtifacts.item(project.dream));
        var level = player.serverLevel();
        var drop = CompanionHandOver.toss(level, owner, player, gift);
        drop.setUnlimitedLifetime();
        drop.setInvulnerable(true);
        drop.getPersistentData().putUUID("aicompanion:dream_owner", player.getUUID());
        if (!level.addFreshEntity(drop)) {
            refund(owner, stone, gem);
            refund(owner, token, base);
            return;
        }
        journal.thrown(drop.getUUID());
        Dreams.save(player, journal);
        owner.swing(InteractionHand.MAIN_HAND);
        owner.animateAction(3, player.blockPosition(), gift);
        level.playSound(null, owner.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1, 1);
        int helped = Dreams.helpCount(player, project.dream);
        if (owner.talksOnOwn()) owner.autonomySay((helped > 0 ? "Помню твою помощь на стройке. Спасибо! " : "")
                + project.thanks, false);
    }

    private static void say(CompanionEntity owner, ServerPlayer player, DreamJournal journal, String stage, String line) {
        if (owner.talksOnOwn() && journal.announce(stage)) {
            owner.autonomySay(line, false);
            Dreams.save(player, journal);
        }
    }

    private static int ingredient(CompanionEntity owner, Item item) {
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        if (owner.carriedCount(id) <= owner.forPlayer.kept(id)) return -1;
        for (int slot = 0; slot < owner.getContainerSize(); slot++) {
            var stack = owner.getItem(slot);
            if (stack.is(item) && stack.getComponentsPatch().isEmpty()) return slot;
        }
        return -1;
    }

    private static void refund(CompanionEntity owner, int slot, ItemStack item) {
        if (owner.getItem(slot).isEmpty()) owner.setItem(slot, item);
        else owner.getItem(slot).grow(1);
        owner.setChanged();
    }
}
