package dev.aicompanion.entity;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.aicompanion.AICompanionMod;
import dev.aicompanion.terrain.LandmarkMemory;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class CompanionEvents {
    private static final String CANONICAL_COMPANION = "aicompanion:canonical_companion";

    private CompanionEvents() { }

    /**
     * The tables of what blocks and monsters give, built as the server starts, before its first tick: built at the first order
     * they held that tick 100-250 ms and 100 ms, a stall of the whole world at «make a bed».
     */
    public static void onServerStarted(net.neoforged.neoforge.event.server.ServerStartedEvent event) {
        ServerLevel level = event.getServer().overworld();
        // A modded monster that cannot be made without a spawn must not keep the world shut: then the first order builds them, as before.
        try {
            CompanionPickable.sources(level, net.minecraft.world.item.Items.AIR);
            CompanionMobDrops.sources(level, net.minecraft.world.item.Items.AIR);
        } catch (RuntimeException e) {
            AICompanionMod.LOGGER.warn("Tables of what blocks and monsters give were not built at start", e);
        }
    }

    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) { CompanionLost.find(player); resolveCanonical(player, true); }
    }

    /** A respawned player is a new object that keeps none of these: without them the next order made a second, empty companion. */
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag old = event.getOriginal().getPersistentData(), data = event.getEntity().getPersistentData();
        // All of the mod's own: the registration, and what the player switched off.
        for (String key : old.getAllKeys()) if (key.startsWith("aicompanion:")) data.put(key, old.get(key).copy());
    }

    public static void onEntityJoin(EntityJoinLevelEvent event) {
        CompanionPetBonds.joined(event);
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof net.minecraft.world.entity.animal.horse.Horse horse)
            CompanionHorseBonds.observe(level, horse);
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof net.minecraft.world.entity.monster.Creeper creeper)
            CompanionHostiles.join(creeper);
        if (!(event.getEntity() instanceof CompanionEntity companion) || companion.getOwnerId() == null) return;
        MinecraftServer server = event.getLevel().getServer();
        if (server == null) return;
        ServerPlayer owner = server.getPlayerList().getPlayer(companion.getOwnerId());
        if (owner == null) return;
        var data = owner.getPersistentData();
        if (CompanionLost.found(owner, companion) || !data.hasUUID(CANONICAL_COMPANION)) {
            data.putUUID(CANONICAL_COMPANION, companion.getUUID());
        } else if (!data.getUUID(CANONICAL_COMPANION).equals(companion.getUUID())) {
            UUID canonicalId = data.getUUID(CANONICAL_COMPANION);
            for (ServerLevel level : server.getAllLevels()) {
                if (level.getEntity(canonicalId) instanceof CompanionEntity canonical && canonical.isAlive() && companion.getOwnerId().equals(canonical.getOwnerId())) { // else CompanionOtherAccount
                    canonical.mergeStoredItemsFrom(companion);
                    // Not added at all, instead of removing it in the middle of being added (review 22.10, М4).
                    event.setCanceled(true);
                    return;
                }
            }
        }
    }

    public static void onPetDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (event.isCanceled()) return;
        CompanionPetBonds.died(event);
        if (event.getEntity() instanceof net.minecraft.world.entity.animal.horse.Horse horse && horse.level() instanceof ServerLevel level)
            CompanionHorseBonds.died(level, horse);
    }

    public static void onEntityLeave(net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof net.minecraft.world.entity.animal.horse.Horse horse)
            CompanionHorseBonds.observe(level, horse);
    }

    static CompanionEntity loadedCompanion(ServerLevel level, UUID owner, UUID previous) {
        var player = level.getServer().getPlayerList().getPlayer(owner);
        UUID id = player != null && player.getPersistentData().hasUUID(CANONICAL_COMPANION)
                ? player.getPersistentData().getUUID(CANONICAL_COMPANION) : previous;
        return id != null && level.getEntity(id) instanceof CompanionEntity companion
                && companion.isAlive() && owner.equals(companion.getOwnerId()) ? companion : null;
    }

    public static boolean answerSampleCraft(ServerPlayer player, UUID companionId, long workId, boolean craft) {
        var companion = loadedCompanion(player.serverLevel(), player.getUUID(), companionId);
        return companion != null && companion.getUUID().equals(companionId) && companion.work.sample != null
                && companion.work.sample.answerCraft(workId, craft);
    }

    public static void answerPetQuestion(ServerPlayer player, UUID companionId, CompanionPet kind, long workId, String answer) {
        var companion = loadedCompanion(player.serverLevel(), player.getUUID(), companionId);
        if (companion == null || !companion.getUUID().equals(companionId)) return;
        var pet = companion.work.activePet;
        if (pet == null || pet.kind != kind) return;
        if (workId == 0 && "cancel".equals(answer)) {
            companion.stopGatheringForPlayer();
            companion.petSay(pet.cancelLine());
        } else pet.answer(workId, answer);
    }

    public static void switchPetQuestion(ServerPlayer player, CompanionPet requested) {
        var companion = getOwnedCompanion(player);
        if (companion == null || companion.level() != player.level()) return;
        var pet = companion.work.activePet;
        if (pet != null && pet.kind != requested) pet.dismissQuestion();
    }

    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("summon").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    CompanionEntity companion = resolveCanonical(player, true);
                    if (companion != null) companion.breathBet().playerOrder();
                    Vec3 at = companion == null ? null : CompanionArrival.beside(player);
                    if (at != null && companion.level() != player.level()) {
                        // Game 29.10: from the Nether he went to the same numbers in his own world and fell into a forest. He comes over
                        // as with a vanilla /tp; the work of the world he leaves stops there, as on «иди за мной».
                        companion.goals().playerOrder("follow"); companion.autonomy().playerOrder("follow");
                        CompanionAgenda.playerOrder(player, companion, "follow"); companion.setFollowing(true);
                        companion.teleportTo(player.serverLevel(), at.x, at.y, at.z, Set.of(), companion.getYRot(), companion.getXRot());
                    } else if (at != null) {
                        companion.parkWork(); companion.portals.stop(); companion.firstThrough.stop(); companion.teleportTo(at.x, at.y, at.z);
                        // Issue #257: from beyond the player's view the game shows him again where it last sent him (the add packet
                        // takes that place), in a chunk the client does not tick, so he never walks the teleport and stays unseen
                        // until a rejoin. Tracked anew, he is sent from where he stands now.
                        var chunks = player.serverLevel().getChunkSource(); chunks.removeEntity(companion); chunks.addEntity(companion);
                    }
                    context.getSource().sendSuccess(() -> Component.literal(companion == null
                            ? CompanionMemorial.get(player.getServer()).whyAway(player, "Компаньон сейчас выгружен из мира; он не создан повторно.")
                            : at == null ? "Рядом с тобой ему негде встать: нужен твёрдый пол без воды, лавы, огня, магмы и колючек." : "Компаньон рядом."), false);
                    return at == null ? 0 : 1;
                }))
                .then(Commands.literal("follow").executes(context -> setFollowing(context.getSource().getPlayerOrException(), true)))
                .then(Commands.literal("roam").executes(context -> {
                    var result = executeAction(context.getSource().getPlayerOrException(), "wander", "", 1);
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

    private static int setFollowing(ServerPlayer player, boolean following) {
        CompanionEntity companion = resolveCanonical(player, true);
        if (companion != null) {
            CompanionAgenda.playerOrder(player, companion, following ? "follow" : "wait");
            if (!following) companion.parkWork();
            companion.newYear.playerOrder(following ? "follow" : "wait"); companion.lift.playerOrder(following ? "follow" : "wait");
            companion.goals().playerOrder(following ? "follow" : "wait"); companion.autonomy().playerOrder(following ? "follow" : "wait");
            companion.archery.distance.halt(); companion.setFollowing(following); companion.breathBet().playerOrder();
        }
        player.sendSystemMessage(Component.literal(companion == null ? "Компаньон пока не загружен в мир."
                : following ? "Компаньон следует за тобой." : "Компаньон ждёт здесь."));
        return companion == null ? 0 : 1;
    }

    private static int setProtecting(ServerPlayer player, boolean protecting) {
        CompanionEntity companion = resolveCanonical(player, true);
        if (companion != null) {
            CompanionAgenda.playerOrder(player, companion, protecting ? "protect" : "stop_protect");
            if (protecting) companion.parkWork();
            companion.newYear.playerOrder(protecting ? "protect" : "stop_protect"); companion.lift.playerOrder(protecting ? "protect" : "stop_protect");
            companion.goals().playerOrder(protecting ? "protect" : "stop_protect"); companion.autonomy().playerOrder(protecting ? "protect" : "stop_protect");
            companion.archery.distance.ordered(protecting ? "protect" : "stop_protect"); companion.setProtecting(protecting); companion.breathBet().playerOrder();
        }
        player.sendSystemMessage(Component.literal(companion == null ? "Компаньон пока не загружен в мир."
                : protecting ? "Компаньон будет защищать тебя от монстров."
                : "Компаньон прекращает защиту и снова следует за тобой."));
        return companion == null ? 0 : 1;
    }

    private static int gatherWood(ServerPlayer player, int count) {
        CompanionEntity companion = resolveCanonical(player, true);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон пока не загружен в мир."));
            return 0;
        }
        if (companion.isGatheringLogs()) {
            player.sendSystemMessage(Component.literal("Компаньон уже выполняет сбор: " + companion.getLastTaskResult()));
            return 1;
        }
        companion.startGatheringLogs(count);
        player.sendSystemMessage(Component.literal("Компаньон ищет дерево, цель — " + count + " брёвен."));
        return 1;
    }

    private static int gatherDirt(ServerPlayer player, int count) {
        CompanionEntity companion = resolveCanonical(player, true);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон пока не загружен в мир."));
            return 0;
        }
        if (companion.isGatheringTask()) {
            player.sendSystemMessage(Component.literal("Компаньон уже выполняет задачу: " + companion.getLastTaskResult()));
            return 1;
        }
        companion.startWork("gather_dirt", "", count);
        player.sendSystemMessage(Component.literal("Компаньон ищет открытый участок земли, цель — " + count + " блоков."));
        return 1;
    }

    private static int craft(ServerPlayer player, String itemAndCount) {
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
        CompanionEntity companion = resolveCanonical(player, false);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон сейчас не загружен в мир."));
            return 0;
        }
        CompanionActionResult result = executeAction(player, "craft_item", item, count);
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    private static int place(ServerPlayer player, String block) {
        CompanionEntity companion = resolveCanonical(player, false);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон сейчас не загружен в мир."));
            return 0;
        }
        CompanionActionResult result = executeAction(player, "place_block", block, 1);
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    private static int giveWood(ServerPlayer player) {
        CompanionEntity companion = resolveCanonical(player, true);
        if (companion == null) {
            player.sendSystemMessage(Component.literal("Компаньон пока не загружен в мир."));
            return 0;
        }
        CompanionActionResult result = executeAction(player, "give_wood", "logs", 64);
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    private static int equip(ServerPlayer player, String arguments) {
        String[] parts = arguments.trim().split("\\s+");
        if (parts.length < 1 || parts.length > 2) return 0;
        CompanionActionResult result = executeAction(player, "equip_item", parts[0], 1, parts.length == 2 ? parts[1] : "auto");
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    private static int unequip(ServerPlayer player, String slot) {
        CompanionActionResult result = executeAction(player, "unequip_item", "", 1, slot);
        player.sendSystemMessage(Component.literal(result.message()));
        return result.success() ? 1 : 0;
    }

    private static int stopGathering(ServerPlayer player) {
        CompanionEntity companion = resolveCanonical(player, false);
        if (companion != null) {
            companion.goals().playerOrder("stop"); companion.autonomy().playerOrder("stop"); companion.breathBet().playerOrder();
            CompanionAgenda.playerOrder(player, companion, "stop"); companion.work.course.water.order("stop"); companion.stopGatheringForPlayer();
        }
        player.sendSystemMessage(Component.literal(companion == null ? "Компаньон сейчас не загружен в мир."
                : "Компаньон остановил текущую задачу."));
        return companion == null ? 0 : 1;
    }

    /** An order that cannot wait puts the rest of the dig aside before the order stops it; he digs it once he is free (CompanionParkedOrder). */
    private static void parkForUrgentOrder(CompanionEntity companion, String action) {
        if (action.equals("come") || action.equals("enter_room") || action.equals("wait") || action.equals("protect") || action.equals(CompanionLift.ACTION)) companion.parkWork();
    }

    /** «Продолжай»: a long goal first (after the dig put aside, if it cannot go on and was not {@code named}), then the pickaxe order, then the dig. */
    private static CompanionActionResult resumeGoalOrParked(ServerPlayer player, CompanionEntity companion, boolean named) {
        // The staircase put aside by the last «стоп» is what «продолжай» means.
        CompanionActionResult stairs = null;
        if (!named && companion.lift.active()) {
            stairs = companion.lift.resume(player);
            if (companion.lift.active()) return stairs;
        }
        // Stairs no longer wanted do not swallow the word: what else waits goes on, and their line is said only where nothing did.
        CompanionActionResult resumed = !named && companion.parked.hasDig() && CompanionAgenda.stuck(player, companion) ? null : CompanionAgenda.resume(player, companion);
        if (resumed != null) return resumed;
        CompanionActionResult back = named || companion.goals().outstanding() ? null : companion.parked.resumeOrWalk();
        CompanionActionResult result = back != null ? back : companion.goals().resume();
        return stairs != null && !result.success() ? stairs : result;
    }

    /** Called on the integrated server thread; the returned result reflects completed mutations. */
    public static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count) {
        return executeAction(player, action, item, count, "auto");
    }

    public static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count, String slot) {
        return executeAction(player, action, item, count, slot, dev.aicompanion.CompanionDiagnostics.newTrace());
    }

    public static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count, String slot, String trace) {
        return executeAction(player, action, item, count, slot, trace, "near_player");
    }

    public static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count, String slot, String trace, String location) {
        dev.aicompanion.CompanionDiagnostics.event(trace, "server_dispatch", "action", action, "item", item, "count", count, "slot", slot);
        if ("pet_location".equals(action)) return CompanionPetBonds.where(player, item, count);
        // «Куда идёшь?» only reads his walk and does not create or revive him: before every order-handling step, it changes nothing.
        if (CompanionWhereGoing.ACTION.equals(action)) return CompanionWhereGoing.reply(resolveCanonical(player, false), player, item);
        if ("recall_death".equals(action)) return CompanionPlayerDeaths.recallOrder(player, count, item, slot, location);
        net.minecraft.core.GlobalPos deathPlace = null;
        if ("guide_death".equals(action) || "offer_death_guide".equals(action)) {
            if (!"auto".equals(slot) || !"near_player".equals(location))
                return CompanionActionResult.failed("Не понял просьбу проводить к месту смерти.");
            var offer = CompanionPlayerDeaths.offerGuide(player, count, item);
            deathPlace = offer.destination();
            if (deathPlace == null || "offer_death_guide".equals(action)) return offer.answer();
        }
        if (CompanionBoatCrossing.TURN.equals(action)) return CompanionBoatCrossing.turn(player, item, count, slot, location);
        CompanionEntity companion = resolveCanonical(player, true);
        // Said from another world than his: only what needs no player near him is done.
        CompanionActionResult away = CompanionAway.refusal(companion, player, action, trace);
        if (away != null) return away;
        // An order to attack in a danger he weighs too great is held once with his line (CompanionDanger). A plan's first step was weighed before it took the place of the long goal (CompanionServerPlanPort.begin). The client has already cancelled or parked his queue for it (priorityOrder, cancelsPlans): only the order's effects on the server stop here.
        if (!autonomousDispatch && !goalDispatch) { CompanionActionResult held = companion.combat.danger.holds(action, item, count); if (held != null) return held; companion.archery.distance.ordered(action); }
        if (CompanionSleep.ACTION.equals(action) && (count != 1 || !item.isEmpty() || !"auto".equals(slot) || !"near_player".equals(location)))
            return CompanionActionResult.failed("Не понял, как выполнить просьбу о сне.");
        if (CompanionSleep.ACTION.equals(action) && companion.isSleeping()) return CompanionActionResult.ok("Уже сплю.");
        if (dev.aicompanion.client.CompanionBlockOrder.ACTION.equals(action)
                && (count != 1 || !player.level().dimension().location().toString().equals(location)))
            return CompanionActionResult.failed("Указанный блок в этом мире уже недоступен.");
        if (!companion.places.landscapeUnderstanding()
                && ("survey_terrain".equals(action) || "recall_landmark".equals(action) || "guide_landmark".equals(action)))
            return CompanionActionResult.blocked(CompanionPlaces.LANDSCAPE_DISABLED);
        if ("survey_terrain".equals(action)) {
            if (count != 1 || !"near_player".equals(location) || !dev.aicompanion.terrain.TerrainSurvey.TOPICS.contains(item))
                return CompanionActionResult.failed("Не понял, что осмотреть.");
            return companion.work.surveyTerrain(item);
        }
        if ("enter_room".equals(action)) {
            if (count != 1 || !"".equals(item) || !"auto".equals(slot) || !"near_player".equals(location))
                return CompanionActionResult.failed("Не понял просьбу зайти в помещение.");
            if (!companion.roomShelter.enabled) return CompanionActionResult.blocked("Понимание помещений выключено в настройках.");
        }
        if ("find_cave_exit".equals(action)) {
            if (count != 1 || !"".equals(item) || !"auto".equals(slot) || !"near_player".equals(location))
                return CompanionActionResult.failed("Не понял просьбу о выходе из пещеры.");
            if (!companion.places.caveTrail.enabled()) return CompanionActionResult.blocked("Поиск выхода из пещеры выключен в настройках.");
        }
        LandmarkMemory.Entry landmark = null;
        if ("recall_landmark".equals(action) || "guide_landmark".equals(action)) {
            if (count != 1 || !"auto".equals(slot) || !"near_player".equals(location) || !LandmarkMemory.validQuery(item))
                return CompanionActionResult.failed("Не понял, какую находку ты имеешь в виду.");
            landmark = companion.landmarks().recall(companion.level().dimension().location().toString(), item);
            if ("recall_landmark".equals(action))
                return CompanionActionResult.ok(landmark == null ? LandmarkMemory.missingHint(item) : landmark.descriptionFrom(companion.blockPosition()));
            if (landmark == null) return CompanionActionResult.blocked(LandmarkMemory.missingHint(item));
        }
        var asked = CompanionPet.ofStatusAction(action);
        if (asked != null) return companion.work.pet(asked).status(player.serverLevel());
        if ("walk_heading".equals(action) && companion.work.activePet != null && companion.work.activePet.waitingForHabitat())
            return CompanionActionResult.failed("Сначала ответь, идём ли искать " + companion.work.activePet.destination() + ".");
        // A meal is a side act, like auto-eating: it is no order, so no goal, deed, hold, guitar, walk back or dig hears it as one.
        boolean meal = "eat_food".equals(action) || CompanionThrowOut.ACTION.equals(action);
        // An order of the player comes before the walk back for his own things too: the walk gives way and waits (CompanionDeathTrip).
        // An order of his own (a goal step, a deed), naming the home and asking about a goal are not orders.
        meal |= "drink_potion".equals(action);
        if (!autonomousDispatch && !goalDispatch && !meal && !action.equals("set_home") && !action.equals("remember_place") && !action.equals("goal_status")
                && !action.equals("goal_cancel") && !action.equals("goal_defer") && companion.deathTrip.active()) {
            companion.deathTrip.giveWay();
            dev.aicompanion.CompanionDiagnostics.event(trace, "death_recovery_gave_way", "action", action);
        }
        // An order of the player comes first: a deed of his own ends here, before the order is taken (CompanionAutonomy).
        // Naming the home is a word, not an order: whatever he is busy with goes on.
        if (!autonomousDispatch && !goalDispatch && !meal && !action.equals("set_home") && !action.equals("remember_place")) {
            // The player's request comes before a long goal, the collection of his parked smelt too (the goal resumes by itself).
            CompanionAgenda.playerOrder(player, companion, action);
            // Told what the order is, his road over the water sees by what it does whether it is off (CompanionWaterAnswer).
            companion.work.course.water.order(action);
            // The dig is put aside before the goal hears the order and ends it; neither the agenda's, the goal's nor a deed's dig is parked.
            parkForUrgentOrder(companion, action);
            // The collection of a parked smelt continues his own work: it ends a deed of his, but neither pauses a goal nor undoes a «стой».
            if (action.equals("collect_smelt")) companion.autonomy().dropDeed(action);
            else {
                // A long goal asked for while the pickaxe order runs is refused below; the asking must not pause that order. Nor does switching autonomy on: «будь самостоятельным» is a switch, not an order.
                if (!action.equals("pursue_goal") && !(action.equals("autonomy") && "on".equals(item))) companion.goals().playerOrder(action);
                // Asking about, cancelling or deferring a goal leaves the player's earlier «стой здесь» / «следуй» in force.
                if (!action.equals("goal_status") && !action.equals("goal_cancel") && !action.equals("goal_defer")) companion.autonomy().playerOrder(action);
            }
        }
        // Asleep he would not even finish the first bite (the sleep ends his tick early): a meal wakes him, as any order does.
        if (meal) companion.sleep.giveWayToOrder();
        // The guitar goes away for an order of the player; naming the home or a place, asking about a goal or the bag, or asking for the music again leave it.
        boolean wasPlaying = !autonomousDispatch && !goalDispatch && !java.util.Set.of("set_home", "remember_place", "goal_status", "verify_item", "campfire_song", "eat_food", CompanionThrowOut.ACTION).contains(action)
                && companion.campfire().playerOrder(action);
        if (!autonomousDispatch && !goalDispatch && !java.util.Set.of("set_home", "remember_place", "goal_status", "verify_item", "eat_food").contains(action))
            companion.newYear.playerOrder(action);
        if (!autonomousDispatch && !goalDispatch && !java.util.Set.of("set_home", "remember_place", "goal_status", "verify_item", "eat_food", "drink_potion", CompanionThrowOut.ACTION).contains(action))
            companion.lift.playerOrder(action);
        // Any order takes the underwater bet off; a word about a place, a goal or a meal does not.
        if (!autonomousDispatch && !goalDispatch && !java.util.Set.of("set_home", "remember_place", "goal_status", "verify_item", "eat_food").contains(action))
            companion.breathBet().playerOrder();
        // Another order over the guitar is said, not silent (#264): «стоп» says it in its own reply.
        if (wasPlaying && !action.equals("stop")) companion.autonomySay("Ладно, гитару потом.", false);
        String previousTrace = companion.diagnosticTrace();
        boolean wasWorking = companion.isGatheringTask();
        // A meal is no task of its own: the work he is on keeps its journal trace.
        if (!meal) companion.diagnosticBind(trace);
        companion.diagnosticSnapshot("action_before"); companion.portals.leg.ask(slot);
        CompanionActionResult dispatchResult = switch (action) {
            case "pursue_goal" -> CompanionAgenda.accept(player, companion, item, count);
            case "goal_pickaxes" -> CompanionAgenda.working(player)
                    ? CompanionActionResult.blocked("Сначала закончу долгую цель. Скажи «отмени цель», если кирки важнее.")
                    : companion.goals().accept(player);
            case "goal_resume" -> {
                CompanionActionResult on = resumeGoalOrParked(player, companion, item.equals("long"));
                // Said beside another order with nothing to go on: that order must not be skipped for it.
                yield !on.success() && dev.aicompanion.client.PlannedAction.BESIDE.equals(slot) && !companion.goals().outstanding() && !companion.parked.hasRest()
                        ? CompanionActionResult.ok("Прерванного дела не было.") : on;
            }
            case "goal_cancel" -> {
                CompanionActionResult cancelled = CompanionAgenda.cancel(player, companion);
                if (cancelled != null) yield cancelled;
                if (!companion.goals().outstanding()) yield CompanionActionResult.failed("Нет цели, которую можно отменить.");
                companion.goals().cancel();
                yield CompanionActionResult.ok("Отменил заказ на кирки.");
            }
            case "goal_defer" -> CompanionAgenda.defer(player, companion);
            case "goal_status" -> {
                CompanionActionResult status = CompanionAgenda.status(player, companion);
                // Nothing saved at all: asked about a goal, pickaxes alone would be a strange answer.
                yield status != null ? status : CompanionActionResult.ok(companion.goals().state() == null ? "Долгой цели нет, и заказа на кирки тоже." : companion.goals().status());
            }
            case "craft_item" -> {
                boolean anew = dev.aicompanion.client.PlannedAction.FOR_PLAYER.equals(slot), more = dev.aicompanion.client.PlannedAction.FOR_PLAYER_MORE.equals(slot);
                // For the player, only what was made for them and still not given counts; for himself, a second single thing right after the first.
                if (anew && companion.owed(item) >= count) yield companion.recordActionResult(CompanionActionResult.ok("«" + CompanionWork.itemName(item) + "» для тебя уже сделал, лежит у меня."));
                CompanionActionResult repeat = count == 1 && !goalDispatch && !anew && !more ? companion.alreadyMade(item) : null;
                if (repeat != null) yield repeat;
                companion.forPlayer.order(anew || more ? item : null, anew);
                companion.freeCell.forOrder(item, count, companion.hasCraftingTableNearby() || companion.hasKnownCraftingTableWithin(CompanionWork.BENCH_TRIP));
                if (CompanionCraftCosts.supportsCraft(item, count)) yield companion.startWork("prepare_craft", item, count);
                if (companion.cutterWalk(item, Math.max(1, count)) != null) yield companion.startWork("cutter_craft", item, count);
                CompanionActionResult made = count == 0 ? null : companion.placement.craftUnlessBenchWalk(item, count); // 0: «всё», stack by stack
                if (made != null) companion.forPlayer.orderOver();
                yield made != null ? made : companion.startWork("bench_craft", item, count);
            }
            case dev.aicompanion.client.CompanionFoundationOrder.ACTION -> dev.aicompanion.client.CompanionFoundationOrder.start(player, count, item, slot, location);
            case "place_block" -> companion.startWork("place_block", item, count, location);
            case "store_items", "take_items" -> companion.startWork(action, item, count, location, slot);
            case CompanionSleep.ACTION, "gather_stone", "gather_dirt", "gather_loose", "sort_chests", "build_house", "build_pen", "breed_animals", "scout_traders", "trade_items", "fill_bucket", "mine_obsidian", "gather_block", "hunt_drop", "compost_meal", "build_portal", "build_cobble_gen", "build_golem", "compost_items", CompanionBrewing.ACTION,
                 "shear_sheep", "milk_animal", "collect_eggs", "strip_log", "harvest_hive", "scoop_mob", "scoop_block", "nether_go", "nether_back", "fish" -> companion.startWork(action, item, count, location);
            // The slot carries what a model's plan left unsaid (CompanionGrinding).
            case "disenchant_item" -> companion.startWork(action, item, count, location, slot);
            case CompanionHorse.TAME, CompanionHorse.RIDE -> companion.startWork(action, item, count, location);
            case CompanionHorse.DISMOUNT -> {
                if (count != 1 || item != null && !item.isEmpty() && !item.equals("resources"))
                    yield CompanionActionResult.failed("Не понял поручение о лошади.");
                if (!companion.horse.dismount()) yield CompanionActionResult.failed("Я сейчас пешком.");
                if (companion.work.job == CompanionWork.Job.HORSE) companion.stopGatheringForPlayer();
                yield CompanionActionResult.ok("Слез с лошади.");
            }
            case "tame_cat", "find_cat", "sit_cat", "follow_cat", "tame_dog", "find_dog", "sit_dog", "follow_dog",
                 "tame_parrot", "find_parrot", "sit_parrot", "follow_parrot" ->
                    companion.startWork(action, item, count, location);
            case "hunt_mobs" -> {
                companion.setFollowing(false);
                yield companion.startWork(action, item, count);
            }
            case "equip_item" -> {
                if (companion.hasActiveWorkOrder()) companion.setFollowing(false);
                yield companion.equipItem(item, slot);
            }
            // «Поешь»: from his own bag, for real (CompanionEating.order); the queue waits for the meal to end (CompanionServerPlanPort).
            case "eat_food", "drink_potion" -> companion.meals.order(action, item);
            case "unequip_item" -> {
                if (companion.hasActiveWorkOrder()) companion.setFollowing(false);
                yield companion.unequipItem(slot);
            }
            case "set_home" -> {
                var said = CompanionAskedPoint.parse(slot); // the spot he stood on when he said it (CompanionServerPlanPort.askedAt)
                var feet = net.minecraft.core.GlobalPos.of(player.level().dimension(), player.blockPosition());
                var home = said != null ? said.place() : feet;
                companion.places.nameHome(home);
                companion.refreshPlaces();
                // «Здесь» only while he stands there: else where it is, as a marker's answer says.
                yield CompanionActionResult.ok(home.equals(feet) ? "Запомнил: наш дом здесь."
                        : "Запомнил: наш дом — " + home.pos().toShortString() + " в " + CompanionMarkers.worldName(home.dimension()) + ".");
            }
            // «Запомни это место, дача»: a named marker of this player, at the spot he stood on when he said it.
            case "remember_place" -> companion.rememberPlace(item, CompanionAskedPoint.parse(slot));
            // «Иди к колодцу»: a real walk to the named marker by the normal path, or the honest reason it cannot happen.
            case "go_to_place" -> CompanionSites.goToPlace(companion, item, dev.aicompanion.client.PlannedAction.LEAD.equals(slot));
            case "follow" -> { companion.setFollowing(true); yield CompanionActionResult.ok("Следую за тобой."); }
            case "guide_landmark" -> companion.work.guideLandmark(landmark);
            case "guide_death" -> companion.work.guideDeath(deathPlace);
            case "find_cave_exit" -> companion.startWork(action, item, count, location);
            case CompanionBoatCrossing.ACTION -> companion.work.course.memory.boatOrSwim(item, count, location, slot);
            case CompanionLift.ACTION -> companion.lift.request(player);
            case "wait" -> { companion.setFollowing(false); yield CompanionActionResult.ok("Остановился и жду."); }
            case "wander" -> { companion.startRoaming(); yield CompanionActionResult.ok("Немного прогуляюсь."); }
            case "open_end_portal" -> companion.startWork(action, item, count, location);
            case "enter_portal" -> companion.portals.enter((ServerLevel) companion.level(), player, item);
            case "stop" -> { companion.stopGatheringForPlayer(); yield CompanionActionResult.ok(wasPlaying ? "Ладно, убираю гитару." : "Ладно, остановился."); }
            // By a lit fire near the player, or by his own one set down from the bag: he sits down and plays (CompanionCampfire).
            case "campfire_song" -> companion.campfire().request(player, item);
            case "come", "enter_room" -> {
                companion.setFollowing(false);
                yield companion.startWork(action, "", 1);
            }
            case "walk_heading" -> {
                companion.setFollowing(false);
                yield companion.startWork("walk_heading", item, count);
            }
            case "protect", "stop_protect" -> {
                companion.setProtecting("protect".equals(action));
                if ("protect".equals(action)) companion.selectWeaponForCombat();
                yield CompanionBodyguard.SHIELD.equals(item) && "protect".equals(action) ? companion.bodyguard.order() : CompanionActionResult.ok("protect".equals(action) ? "Защищаю тебя." : "Закончил охрану.");
            }
            case "gather_wood" -> {
                yield companion.startWork("gather_wood", item, count);
            }
            // Handed over physically: walked to the player and tossed at their feet, never put into their inventory.
            case "give_wood" -> companion.startWork("give_items", "logs", 64);
            case "give_items", dev.aicompanion.client.CompanionSampleOrder.ACTION -> {
                // Of a craft by name only what the order brought goes, however many were said: his own named one does not make up for a burnt one.
                int most = dev.aicompanion.client.PlannedAction.FOR_PLAYER.equals(slot) ? companion.forPlayer.ofNamed(item, count) : count;
                yield most <= 0 && count > 0 ? CompanionActionResult.failed(dev.aicompanion.client.PlannedAction.noneLeft(CompanionWork.itemName(item))) : companion.startWork(action, CompanionBeds.forBag(companion, item, count), most);
            }
            case "smelt_items" -> companion.startWork("smelt_items", item, count);
            // No batch number: the player's «забери своё железо», his own orphan here of the product named (none: any).
            case "collect_smelt" -> item.matches("\\d+") ? companion.startWork("collect_smelt", item, 1)
                    : java.util.Objects.requireNonNullElse(companion.parked.collectOrphan(false, item.trim()), CompanionActionResult.failed("В печах нет моей плавки."));
            case "mine_ore" -> companion.startWork("mine_ore", item, count);
            case "hunt_animals" -> companion.startWork("hunt_animals", item, count);
            case "dig_for_diamonds" -> companion.startWork(action, item, count);
            // «Подбери»: what lies on the ground, taken by walking to it; nothing near falls back to the usual work.
            case "pick_up" -> CompanionPickUp.start(companion, item, count);
            case "farm_crops", "harvest_crops", "use_bone_meal" -> companion.startWork(action, item, count);
            case "verify_item" -> companion.carriedCheck(item, count);
            // «Сломай печку [и отдай мне]»: the block standing nearest to the player; the slot says whether it is then given (CompanionBreakBlock).
            case "break_block" -> companion.startWork("give".equals(slot) ? "break_give" : "break_block", item, 1);
            case dev.aicompanion.client.CompanionBlockOrder.ACTION -> companion.startWork(action, item, count, "near_player", slot);
            // «Почини кирку»: two alike folded where he stands, as in the crafting grid; no walk, so no work.
            case "repair_item" -> CompanionGrinding.repair(companion, item);
            case CompanionThrowOut.ACTION -> CompanionThrowOut.order(companion, item, count, CompanionThrowOut.CONFIRMED.equals(slot));
            // «Будь самостоятельным» / «хватит, просто будь рядом»: a local command of the player, never a step of the model's plan.
            case "autonomy" -> companion.autonomy().setEnabled("on".equals(item));
            default -> CompanionActionResult.failed("Неподдерживаемое действие: " + action);
        };
        if (!autonomousDispatch) companion.freeCell.dispatched(goalDispatch, action, item, dispatchResult.success());
        // What he carries of a sorting this order has just ended is said once, in the answer of the order: the work's own cancel answer is read by nobody.
        // A named place is no task either: it takes no note of a sorting, and the trace goes back to the work below.
        boolean word = action.equals("set_home") || action.equals("remember_place");
        String carriedNote = autonomousDispatch || goalDispatch || meal || word ? "" : companion.takeSortNote();
        if (!carriedNote.isEmpty()) dispatchResult = new CompanionActionResult(dispatchResult.success(), dispatchResult.message() + carriedNote, dispatchResult.status(), dispatchResult.evidence());
        dev.aicompanion.CompanionDiagnostics.event(trace, "server_acknowledgement", "action", action,
                "success", dispatchResult.success(), "status", dispatchResult.status(), "message", dispatchResult.message(), "workStillActive", companion.isGatheringTask(),
                "workId", companion.activeWorkId());
        companion.diagnosticSnapshot("action_after");
        // Equipment queries, questions about a goal and rejected requests do not take ownership of an older running job.
        if (word || action.equals("goal_status") || wasWorking && companion.hasActiveWorkOrder() && (!dispatchResult.success() || action.equals("equip_item") || action.equals("unequip_item")))
            companion.diagnosticBind(previousTrace);
        return dispatchResult;
    }

    /** True while a deed of his own is being given (not an order of the player: it does not end itself). Server thread only. */
    private static boolean autonomousDispatch;
    private static boolean goalDispatch;
    /** A long goal's own step is being given (CompanionWaterFill tells its journal a goal's water from an order's). */
    static boolean goalDispatching() { return goalDispatch; }
    static CompanionActionResult executeGoal(ServerPlayer player, String action, String item, int count) {
        return executeGoal(player, action, item, count, "auto", dev.aicompanion.CompanionDiagnostics.newTrace(), "near_player");
    }
    /** A step of a goal of his (not an order of the player), with the slot, trace and place of the plan step it runs. */
    public static CompanionActionResult executeGoal(ServerPlayer player, String action, String item, int count, String slot, String trace, String location) {
        boolean outer = goalDispatch;
        goalDispatch = true;
        try { return executeAction(player, action, item, count, slot, trace, location); }
        finally { goalDispatch = outer; }
    }
    /** A deed of his own (CompanionAutonomy), given the same way as the player's order, with its own trace and workId. */
    static CompanionActionResult executeAutonomous(ServerPlayer player, String action, String item, int count) {
        autonomousDispatch = true;
        try {
            return executeAction(player, action, item, count, "auto", dev.aicompanion.CompanionDiagnostics.newTrace(), "near_player");
        } finally { autonomousDispatch = false; }
    }
    /** What dies by Oleg's hand drops for him to pick up (the hunt's meat, leather, wool, feathers). */
    public static void onLivingDrops(net.neoforged.neoforge.event.entity.living.LivingDropsEvent event) {
        if (event.getEntity().level().isClientSide) return;
        // What falls out of a dead player stays his, even when his own arrow killed him: it is not Oleg's harvest.
        if (event.getEntity() instanceof ServerPlayer) {
            for (net.minecraft.world.entity.item.ItemEntity drop : event.getDrops()) drop.getPersistentData().putBoolean(CompanionPlayersThings.MARK, true);
            return;
        }
        if (event.getSource().getEntity() instanceof CompanionEntity companion) companion.claimDrops(event.getDrops());
    }

    /** A farmer does not trample his own field: a step down or a jump onto farmland never turns it to dirt under him. */
    public static void onFarmlandTrample(net.neoforged.neoforge.event.level.BlockEvent.FarmlandTrampleEvent event) {
        if (event.getEntity() instanceof CompanionEntity) event.setCanceled(true);
    }

    public static void onBlockBroken(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getPlayer() instanceof ServerPlayer player)
                || player instanceof net.neoforged.neoforge.common.util.FakePlayer || !(event.getLevel() instanceof ServerLevel level)) return;
        var owner = loadedCompanion(level, player.getUUID(), null);
        var house = owner == null ? null : owner.work.activeHouse();
        if (house != null) house.beforePlayerBreak(level, event.getPos());
    }

    /** What the player builds tells where he lives (Oleg's own blocks are set directly and never come here). */
    public static void onBlockPlaced(net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof net.neoforged.neoforge.common.util.FakePlayer) && event.getLevel() instanceof ServerLevel level) {
            CompanionPlayerBuilds.get(level.getServer()).record(player.getUUID(), level, event.getPos(), event.getPlacedBlock());
            CompanionEntity owner = loadedCompanion(level, player.getUUID(), null);
            if (owner != null) owner.temporaryPillar.playerPlaced(event.getPos());
        }
    }

    public static void setLandscapeUnderstanding(CompanionEntity companion, boolean enabled) {
        companion.places.setLandscapeUnderstanding(enabled);
    }

    /** The player's switch «Понимание помещений»: «заходи» leads him in through the door, and he waits inside. */
    public static void setRoomEntry(CompanionEntity companion, boolean enabled) {
        companion.roomShelter.enabled = enabled;
    }

    public static void setSleep(CompanionEntity companion, boolean enabled, boolean sleepWithPlayer) {
        companion.sleep.configure(enabled, sleepWithPlayer);
    }

    /** The player's switch: the trail keeps its own pace (a point a second) and length (1024 points). */
    public static void setCaveExit(CompanionEntity companion, boolean enabled) {
        setCaveExitPreferences(companion, enabled, net.minecraft.SharedConstants.TICKS_PER_SECOND, CompanionCaveTrail.DEFAULT_POINTS);
    }

    /** With the pace and the length of the trail too: for GameTests, which walk a cave faster and trim a short trail. */
    public static void setCaveExitPreferences(CompanionEntity companion, boolean enabled, int sampleTicks, int maxPoints) {
        companion.places.caveTrail.preferences(enabled, sampleTicks, maxPoints);
        if (!enabled && companion.work.job == CompanionWork.Job.CAVE_EXIT)
            companion.work.finish(CompanionActionResult.cancelled("Поиск выхода выключен. Я остановился."));
    }

    public static CompanionEntity getOwnedCompanion(ServerPlayer player) {
        return resolveCanonical(player, false);
    }

    public static boolean guideBusy(CompanionEntity companion) {
        return companion.hasActiveWorkOrder() || companion.fighting() || companion.isSelfRescuing() || companion.hasPendingLoot();
    }

    /** The full sweep for duplicates runs at least this often per player; between sweeps he is found by UUID. */
    private static final int SWEEP_TICKS = 100;
    private record Sweep(UUID canonical, long tick) { }
    /** The last full sweep per player and the companion it confirmed as the only one. */
    private static final java.util.Map<UUID, Sweep> LAST_SWEEP = new java.util.concurrent.ConcurrentHashMap<>();

    /** After death the companion comes back to the player this long later, like a player respawning. */
    public static final int RETURN_TICKS = 20 * 20;

    /**
     * Called as the companion dies: its UUID is never waited for again (review 22.10: a dead Oleg blocked a new one forever),
     * its memory is kept for the one who comes back, and the owner hears where the belongings lie.
     */
    static void companionDied(CompanionEntity companion, CompoundTag memory, String where, boolean dropped) {
        UUID ownerId = companion.getOwnerId();
        MinecraftServer server = companion.level().getServer();
        if (ownerId == null || server == null) return;
        CompanionMemorial.get(server).died(ownerId, companion.getUUID(), memory, server.overworld().getGameTime() + RETURN_TICKS);
        CompanionMemorial.get(server).fell(ownerId, net.minecraft.core.GlobalPos.of(companion.level().dimension(), companion.blockPosition()), server.overworld().getGameTime());
        if (dropped) CompanionAgenda.died(server, ownerId, companion.level().dimension(), companion.blockPosition());
        ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
        if (owner == null) return;
        var data = owner.getPersistentData();
        if (data.hasUUID(CANONICAL_COMPANION) && data.getUUID(CANONICAL_COMPANION).equals(companion.getUUID())) data.remove(CANONICAL_COMPANION);
        owner.sendSystemMessage(Component.literal(companion.getName().getString() + " погиб на " + where
                + CompanionDeathTrip.fellNote(companion.level(), companion.blockPosition(), dropped)
                + " Через " + RETURN_TICKS / 20 + " секунд он вернётся к тебе."));
    }

    /** Brings a fallen companion back to an online owner once the wait is over. */
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % 20 != 0) return;
        var memorial = CompanionMemorial.get(server);
        for (UUID ownerId : memorial.waitingOwners()) {
            ServerPlayer owner = server.getPlayerList().getPlayer(ownerId);
            // No safe place, no search: the sweep of all entities is not run every second while he waits.
            if (owner != null && !memorial.holds(owner) && memorial.mayReturn(ownerId, server.overworld().getGameTime()) && CompanionArrival.back(owner) != null) resolveCanonical(owner, true);
        }
    }

    /** The player's persistent UUID prevents replacements when the companion's chunk is unloaded. */
    static CompanionEntity resolveCanonical(ServerPlayer player, boolean spawnIfUnregistered) {
        var data = player.getPersistentData();
        var memorial = CompanionMemorial.get(player.getServer());
        if (data.hasUUID(CANONICAL_COMPANION) && memorial.isDead(data.getUUID(CANONICAL_COMPANION))) data.remove(CANONICAL_COMPANION);
        UUID canonicalId = data.hasUUID(CANONICAL_COMPANION) ? data.getUUID(CANONICAL_COMPANION) : null;
        // Polling (every second while a plan runs) finds him by UUID; the full sweep with duplicate merging is kept for
        // orders, commands and login (review 22.10, М7: all entities of all worlds were walked every second).
        if (canonicalId == null && memorial.notToBeFound(player.getUUID(), spawnIfUnregistered && !autonomousDispatch && !goalDispatch)) return null;
        long now = player.getServer().getTickCount();
        Sweep swept = LAST_SWEEP.get(player.getUUID());
        if (canonicalId != null && !spawnIfUnregistered && swept != null && canonicalId.equals(swept.canonical()) && now - swept.tick() < SWEEP_TICKS && now >= swept.tick())
            for (ServerLevel level : player.getServer().getAllLevels())
                if (level.getEntity(canonicalId) instanceof CompanionEntity found && found.isAlive() && player.getUUID().equals(found.getOwnerId())) return found;
        List<CompanionEntity> owned = new ArrayList<>();
        for (ServerLevel level : player.getServer().getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof CompanionEntity companion && companion.isAlive() && !memorial.isDead(companion.getUUID())
                        && player.getUUID().equals(companion.getOwnerId())) owned.add(companion);
            }
        }

        UUID registeredId = canonicalId;
        CompanionEntity canonical = registeredId == null ? null : owned.stream()
                .filter(entity -> registeredId.equals(entity.getUUID())).findFirst().orElse(null);
        if (canonicalId == null && !owned.isEmpty()) {
            canonical = owned.stream().min(Comparator
                    .comparing(CompanionEntity::isGatheringLogs).reversed()
                    .thenComparing(entity -> entity.level() != player.level())
                    .thenComparingDouble(player::distanceToSqr)).orElse(owned.getFirst());
            canonicalId = canonical.getUUID();
            data.putUUID(CANONICAL_COMPANION, canonicalId);
        }
        if (canonical != null) {
            for (CompanionEntity duplicate : owned) {
                if (duplicate == canonical) continue;
                duplicate.work.cancel(); canonical.mergeStoredItemsFrom(duplicate); // what the work has out of the bag comes back first
                duplicate.discard();
            }
            LAST_SWEEP.put(player.getUUID(), new Sweep(canonical.getUUID(), now));
            return canonical;
        }
        // The registered companion may be in an unloaded chunk; never create a replacement.
        if (canonicalId != null || !spawnIfUnregistered) return null;
        // A fallen companion comes back only after the wait, with his memory.
        if (memorial.awaitsReturn(player.getUUID()) && !memorial.mayReturn(player.getUUID(), player.getServer().overworld().getGameTime())) return null;
        boolean returning = memorial.awaitsReturn(player.getUUID());
        // Asked here too, not only in tick(): an order after the wait comes to the same spawn. The first one, at login, is as it was.
        Vec3 at = returning ? CompanionArrival.back(player) : player.position().add(1.0D, 0, 1.0D);
        CompanionEntity companion = at == null ? null : spawnFor(player, player.serverLevel(), at);
        if (companion != null && returning) {
            companion.inheritMemory(memorial.returned(player.getUUID()));
            player.sendSystemMessage(Component.literal(companion.getName().getString() + " снова с тобой."));
        }
        return companion;
    }
    private static CompanionEntity spawnFor(ServerPlayer player, ServerLevel level, Vec3 at) {
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(level);
        if (companion == null) return null;
        companion.setOwnerId(player.getUUID());
        companion.setPos(at);
        player.getPersistentData().putUUID(CANONICAL_COMPANION, companion.getUUID());
        if (level.addFreshEntity(companion)) return companion;
        player.getPersistentData().remove(CANONICAL_COMPANION);
        return null;
    }
}
