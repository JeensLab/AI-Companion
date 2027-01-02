package dev.aicompanion.entity;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/** What the orders among the {@code /companion} commands do: gather, craft, place, hand over, wear (CompanionEvents registers them). */
final class CompanionOrderCommands {
    private CompanionOrderCommands() {
    }

    static int gatherWood(ServerPlayer player, int count) {
        return gather(player, count, CompanionEntity::isGatheringLogs, companion -> companion.startGatheringLogs(count),
                "Компаньон уже выполняет сбор: ", wanted -> "Компаньон ищет дерево, цель — " + wanted + " брёвен.");
    }

    static int gatherDirt(ServerPlayer player, int count) {
        return gather(player, count, CompanionEntity::isGatheringTask, companion -> companion.startWork("gather_dirt", "", count),
                "Компаньон уже выполняет задачу: ", wanted -> "Компаньон ищет открытый участок земли, цель — " + wanted + " блоков.");
    }

    /** The common reply of a gather order: the companion loaded, not busy, started and told the goal. */
    private static int gather(ServerPlayer player, int count, Predicate<CompanionEntity> busy, Consumer<CompanionEntity> starter,
                             String busyText, IntFunction<String> status) {
        CompanionEntity companion = CompanionEvents.resolveCanonical(player, true);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон пока не загружен в мир."));
            return 0;
        }
        if (busy.test(companion)) {
            player.sendSystemMessage(Component.literal(busyText + companion.getLastTaskResult()));
            return 1;
        }
        starter.accept(companion);
        player.sendSystemMessage(Component.literal(status.apply(count)));
        return 1;
    }

    static int craft(ServerPlayer player, String itemAndCount) {
        int separator = itemAndCount.lastIndexOf(' ');
        if (separator <= 0 || separator == itemAndCount.length() - 1) {
            player.sendSystemMessage(Component.literal("Формат крафта: /companion craft <ID предмета> <количество>"));
            return 0;
        }
        String item = itemAndCount.substring(0, separator).trim();
        int count;
        try {
            count = Integer.parseInt(itemAndCount.substring(separator + 1).trim());
        } catch (NumberFormatException exception) {
            player.sendSystemMessage(Component.literal("Количество для крафта должно быть числом от 1 до 64."));
            return 0;
        }
        if (count < 1 || count > 64) {
            player.sendSystemMessage(Component.literal("Количество для крафта должно быть от 1 до 64."));
            return 0;
        }
        CompanionEntity companion = CompanionEvents.resolveCanonical(player, false);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон сейчас не загружен в мир."));
            return 0;
        }
        CompanionActionResult result = CompanionEvents.executeAction(player, "craft_item", item, count);
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    static int place(ServerPlayer player, String block) {
        CompanionEntity companion = CompanionEvents.resolveCanonical(player, false);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон сейчас не загружен в мир."));
            return 0;
        }
        CompanionActionResult result = CompanionEvents.executeAction(player, "place_block", block, 1);
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    static int giveWood(ServerPlayer player) {
        CompanionEntity companion = CompanionEvents.resolveCanonical(player, true);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон пока не загружен в мир."));
            return 0;
        }
        CompanionActionResult result = CompanionEvents.executeAction(player, "give_wood", "logs", 64);
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    static int equip(ServerPlayer player, String arguments) {
        String[] parts = arguments.trim().split("\\s+");
        if (parts.length < 1 || parts.length > 2) return 0;
        CompanionActionResult result = CompanionEvents.executeAction(player, "equip_item", parts[0], 1, parts.length == 2 ? parts[1] : "auto");
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    static int unequip(ServerPlayer player, String slot) {
        CompanionActionResult result = CompanionEvents.executeAction(player, "unequip_item", "", 1, slot);
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }
}
