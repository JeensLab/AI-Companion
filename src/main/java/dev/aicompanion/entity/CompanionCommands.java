package dev.aicompanion.entity;

import static dev.aicompanion.entity.CompanionOrderCommands.*;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.Set;

/** The {@code /companion} command tree and its direct orders; the event bus registers it (CompanionEvents). */
final class CompanionCommands {
    private CompanionCommands() { }

    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("summon").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    CompanionEntity companion = CompanionEvents.resolveCanonical(player, true);
                    if (companion != null) companion.breathBet().playerOrder();
                    Vec3 at = companion == null ? null : CompanionArrival.beside(player);
                    boolean apart = companion != null && companion.level() != player.level();
                    if (at != null) {
                        // A call is an order, «ко мне»: a dig of this world is put aside, and whatever else he is at stops as on
                        // «иди за мной», or he appears and walks straight back to it (a chest, a furnace, a step of a goal).
                        if (!apart) companion.parkWork();
                        companion.gestures.end();
                        companion.goals().playerOrder("follow"); companion.autonomy().playerOrder("follow");
                        CompanionAgenda.playerOrder(player, companion, "follow"); companion.setFollowing(true);
                    }
                    if (at != null && apart) {
                        // Game 29.10: from the Nether he went to the same numbers in his own world and fell into a forest. He comes over
                        // as with a vanilla /tp.
                        companion.teleportTo(player.serverLevel(), at.x, at.y, at.z, Set.of(), companion.getYRot(), companion.getXRot());
                    } else if (at != null) {
                        companion.portals.stop(); companion.firstThrough.stop(); companion.teleportTo(at.x, at.y, at.z);
                        // Issue #257: from beyond the player's view the game shows him again where it last sent him (the add packet
                        // takes that place), in a chunk the client does not tick, so he never walks the teleport and stays unseen
                        // until a rejoin. Tracked anew, he is sent from where he stands now.
                        retrack(player, companion);
                    }
                    context.getSource().sendSuccess(() -> Component.literal(companion == null
                            ? CompanionMemorial.get(player.getServer()).whyAway(player, "Компаньон сейчас выгружен из мира; он не создан повторно.")
                            : at == null ? "Рядом с тобой ему негде встать: нужен твёрдый пол без воды, лавы, огня, магмы и колючек." : apart ? "Компаньон перенёсся к тебе из другого измерения." : "Компаньон перенёсся к тебе."), false);
                    return at == null ? 0 : 1;
                }))
                .then(Commands.literal("follow").executes(context -> setFollowing(context.getSource().getPlayerOrException(), true)))
                .then(Commands.literal("roam").executes(context -> {
                    var result = CompanionEvents.executeAction(context.getSource().getPlayerOrException(), "wander", "", 1);
                    context.getSource().sendSuccess(() -> Component.literal(result.message()), false);
                    return result.success() ? 1 : 0;
                }))
                .then(Commands.literal("stay").executes(context -> setFollowing(context.getSource().getPlayerOrException(), false)))
                .then(Commands.literal("guard").executes(context -> setProtecting(context.getSource().getPlayerOrException(), true)))
                .then(Commands.literal("unguard").executes(context -> setProtecting(context.getSource().getPlayerOrException(), false)))
                .then(Commands.literal("gatherwood").then(Commands.argument("count", IntegerArgumentType.integer(1, 16))
                        .executes(context -> gatherWood(context.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(context, "count")))))
                .then(Commands.literal("gatherdirt").then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                        .executes(context -> gatherDirt(context.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(context, "count")))))
                .then(Commands.literal("craft").then(Commands.argument("item_and_count", StringArgumentType.greedyString())
                        .executes(context -> craft(context.getSource().getPlayerOrException(),
                                StringArgumentType.getString(context, "item_and_count")))))
                .then(Commands.literal("place").then(Commands.argument("block", StringArgumentType.greedyString())
                        .executes(context -> place(context.getSource().getPlayerOrException(),
                                StringArgumentType.getString(context, "block")))))
                .then(Commands.literal("equip").then(Commands.argument("equipment", StringArgumentType.greedyString())
                        .executes(context -> equip(context.getSource().getPlayerOrException(), StringArgumentType.getString(context, "equipment")))))
                .then(Commands.literal("unequip").then(Commands.argument("slot", StringArgumentType.word())
                        .executes(context -> unequip(context.getSource().getPlayerOrException(), StringArgumentType.getString(context, "slot")))))
                .then(Commands.literal("givewood").executes(context -> giveWood(context.getSource().getPlayerOrException())))
                .then(Commands.literal("stop").executes(context -> stopGathering(context.getSource().getPlayerOrException()))));
    }

    /**
     * Tells the client of this player about the companion anew, from the place he stands now: after a teleport within the
     * world the add packet otherwise still carries the old place (issue #257).
     */
    public static void retrack(ServerPlayer player, CompanionEntity companion) {
        var chunks = player.serverLevel().getChunkSource();
        chunks.removeEntity(companion);
        chunks.addEntity(companion);
    }

    private static int setFollowing(ServerPlayer player, boolean following) {
        CompanionEntity companion = CompanionEvents.resolveCanonical(player, true);
        if (companion != null) {
            CompanionAgenda.playerOrder(player, companion, following ? "follow" : "wait");
            if (!following) companion.parkWork();
            companion.newYear.playerOrder(following ? "follow" : "wait");
            companion.goals().playerOrder(following ? "follow" : "wait"); companion.autonomy().playerOrder(following ? "follow" : "wait");
            companion.archery.distance.halt(); companion.combat.post.order(following ? "follow" : "wait"); companion.setFollowing(following); companion.breathBet().playerOrder();
        }
        player.sendSystemMessage(Component.literal(companion == null ? "Компаньон пока не загружен в мир."
                : following ? "Компаньон следует за тобой." : "Компаньон ждёт здесь."));
        return companion == null ? 0 : 1;
    }

    private static int setProtecting(ServerPlayer player, boolean protecting) {
        CompanionEntity companion = CompanionEvents.resolveCanonical(player, true);
        if (companion != null) {
            CompanionAgenda.playerOrder(player, companion, protecting ? "protect" : "stop_protect");
            if (protecting) companion.parkWork();
            companion.newYear.playerOrder(protecting ? "protect" : "stop_protect");
            companion.goals().playerOrder(protecting ? "protect" : "stop_protect"); companion.autonomy().playerOrder(protecting ? "protect" : "stop_protect");
            companion.archery.distance.ordered(protecting ? "protect" : "stop_protect"); companion.combat.post.order("protect"); companion.setProtecting(protecting); companion.breathBet().playerOrder();
        }
        player.sendSystemMessage(Component.literal(companion == null ? "Компаньон пока не загружен в мир."
                : protecting ? "Компаньон будет защищать тебя от монстров."
                : "Компаньон прекращает защиту и снова следует за тобой."));
        return companion == null ? 0 : 1;
    }

    private static int stopGathering(ServerPlayer player) {
        CompanionEntity companion = CompanionEvents.resolveCanonical(player, false);
        if (companion != null) {
            companion.goals().playerOrder("stop"); companion.autonomy().playerOrder("stop"); companion.breathBet().playerOrder();
            CompanionAgenda.playerOrder(player, companion, "stop"); companion.work.course.water.order("stop"); companion.stopGatheringForPlayer();
        }
        player.sendSystemMessage(Component.literal(companion == null ? "Компаньон сейчас не загружен в мир."
                : "Компаньон остановил текущую задачу."));
        return companion == null ? 0 : 1;
    }
}
