package dev.aicompanion.entity;

import dev.aicompanion.terrain.LandmarkMemory;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * The one entry of the companion's actions: the player's order, a step of a long goal and a deed of his own autonomy all
 * resolve the companion, check what the order means, tell his goals and habits and run one of the actions.
 */
final class CompanionActionDispatcher {
    /** True while a plan step whose ore counts only what it brings (a chain step, the rest of a split order) is handed in. Server thread only. */
    private static boolean planOreGain;
    /** What the earlier steps of one split ore order already asked for: -1 for any step that is no part of a split order. Server thread only. */
    private static int planOreSplit = -1;

    private CompanionActionDispatcher() { }

    /** An order that cannot wait puts the rest of the dig aside before the order stops it; he digs it once he is free (CompanionParkedOrder). */
    private static void parkForUrgentOrder(CompanionEntity companion, String action) {
        if (action.equals("come") || action.equals("enter_room") || action.equals("wait") || action.equals("protect")) companion.parkWork();
    }

    /** «Продолжай»: a long goal first (after the dig put aside, if it cannot go on and was not {@code named}), then the pickaxe order, then the dig. */
    private static CompanionActionResult resumeGoalOrParked(ServerPlayer player, CompanionEntity companion, boolean named) {
        if (named) companion.combat.post.forget();
        CompanionActionResult posted = companion.combat.post.resume(false);
        if (posted != null) return posted;
        CompanionActionResult resumed = !named && companion.parked.hasDig() && CompanionAgenda.stuck(player, companion) ? null : CompanionAgenda.resume(player, companion);
        if (resumed != null) return resumed;
        posted = companion.combat.post.resume(true);
        if (posted != null) return posted;
        CompanionActionResult back = named || companion.goals().outstanding() ? null : companion.parked.resumeOrWalk();
        return back != null ? back : named || companion.goals().outstanding() ? companion.goals().resume() : companion.parked.resumeDropped();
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
        return executeAction(player, action, item, count, slot, trace, location, CompanionDispatch.current());
    }

    private static CompanionActionResult executeAction(ServerPlayer player, String action, String item, int count, String slot, String trace, String location, CompanionDispatch origin) {
        dev.aicompanion.CompanionDiagnostics.event(trace, "server_dispatch", "action", action, "item", item, "count", count, "slot", slot);
        Opening opening = openingReply(player, action, item, count, slot, location);
        if (opening.result() != null) return opening.result();
        net.minecraft.core.GlobalPos deathPlace = opening.deathPlace();
        String deathNote = opening.deathNote();
        CompanionEntity companion = CompanionEvents.resolveCanonical(player, true);
        // Said from another world than his: only what needs no player near him is done.
        CompanionActionResult away = CompanionAway.refusal(companion, player, action, trace);
        if (away != null) return away;
        // An order to attack in a danger he weighs too great is held once with his line (CompanionDanger). A plan's first step was weighed before it took the place of the long goal (CompanionServerPlanPort.begin). The client has already cancelled or parked his queue for it (priorityOrder, cancelsPlans): only the order's effects on the server stop here.
        if (origin.playerOrder()) { CompanionActionResult held = companion.combat.danger.holds(action, item, count); if (held != null) return held; companion.archery.distance.ordered(action); }
        Guard guard = validateAction(player, companion, action, item, count, slot, location);
        if (guard.result() != null) return guard.result();
        LandmarkMemory.Entry landmark = guard.landmark();
        // A meal is a side act, like auto-eating: it is no order, so no goal, deed, hold, guitar, walk back or dig hears it as one.
        boolean meal = "eat_food".equals(action) || CompanionThrowOut.ACTION.equals(action);
        // An order of the player comes before the walk back for his own things too: the walk gives way and waits (CompanionDeathTrip).
        // An order of his own (a goal step, a deed), naming the home and asking about a goal are not orders.
        meal |= "drink_potion".equals(action);
        if (origin.playerOrder() && !meal && !action.equals("set_home") && !action.equals("remember_place") && !action.equals("goal_status")
                && !action.equals("goal_cancel") && !action.equals("goal_defer") && !CompanionPickUp.OWN_THINGS.equals(item) && companion.deathTrip.active()) {
            companion.deathTrip.giveWay();
            dev.aicompanion.CompanionDiagnostics.event(trace, "death_recovery_gave_way", "action", action);
        }
        boolean wasPlaying = notifyOrder(player, companion, action, item, meal, origin);
        String previousTrace = companion.diagnosticTrace();
        boolean wasWorking = companion.isGatheringTask();
        // A meal is no task of its own: the work he is on keeps its journal trace.
        if (!meal) companion.diagnosticBind(trace);
        companion.diagnosticSnapshot("action_before"); companion.portals.leg.ask(slot);
        DispatchOutcome outcome = dispatchAction(player, companion, action, item, count, slot, location, deathPlace, deathNote, landmark, wasPlaying, origin);
        return finishDispatch(companion, action, outcome.item(), meal, wasWorking, previousTrace, trace, outcome.result(), origin);
    }

    /** The answers that come before the companion is resolved at all: a question of where he goes, a recall or a guide to a death. */
    private static Opening openingReply(ServerPlayer player, String action, String item, int count, String slot, String location) {
        if ("pet_location".equals(action)) return new Opening(CompanionPetBonds.where(player, item, count), null, "");
        // «Куда идёшь?» only reads his walk and does not create or revive him: before every order-handling step, it changes nothing.
        if (CompanionWhereGoing.ACTION.equals(action)) return new Opening(CompanionWhereGoing.reply(CompanionEvents.resolveCanonical(player, false), player, item), null, "");
        if ("recall_death".equals(action)) return new Opening(CompanionPlayerDeaths.recallOrder(player, count, item, slot, location), null, "");
        net.minecraft.core.GlobalPos deathPlace = null;
        String deathNote = "";
        if ("guide_death".equals(action) || "offer_death_guide".equals(action)) {
            if (!"auto".equals(slot) || !"near_player".equals(location))
                return new Opening(CompanionActionResult.failed("Не понял просьбу проводить к месту смерти."), null, "");
            var offer = CompanionPlayerDeaths.offerGuide(player, count, item);
            deathPlace = offer.destination();
            deathNote = offer.note();
            if (deathPlace == null || "offer_death_guide".equals(action)) return new Opening(offer.answer(), null, "");
        }
        if (CompanionBoatCrossing.TURN.equals(action)) return new Opening(CompanionBoatCrossing.turn(player, item, count, slot, location), null, "");
        return new Opening(null, deathPlace, deathNote);
    }

    /** The checks of what the order says before anything of his is changed; a failed check is its answer. */
    private static Guard validateAction(ServerPlayer player, CompanionEntity companion, String action, String item, int count, String slot, String location) {
        if (CompanionSleep.ACTION.equals(action) && (count != 1 || !item.isEmpty() || !"auto".equals(slot) || !"near_player".equals(location)))
            return new Guard(CompanionActionResult.failed("Не понял, как выполнить просьбу о сне."), null);
        if (CompanionSleep.ACTION.equals(action) && companion.isSleeping()) return new Guard(CompanionActionResult.ok("Уже сплю."), null);
        if (dev.aicompanion.client.CompanionBlockOrder.ACTION.equals(action)
                && (count != 1 || !player.level().dimension().location().toString().equals(location)))
            return new Guard(CompanionActionResult.failed("Указанный блок в этом мире уже недоступен."), null);
        if (!companion.places.landscapeUnderstanding()
                && ("survey_terrain".equals(action) || "recall_landmark".equals(action) || "guide_landmark".equals(action)))
            return new Guard(CompanionActionResult.blocked(CompanionPlaces.LANDSCAPE_DISABLED), null);
        if ("survey_terrain".equals(action)) {
            if (count != 1 || !"near_player".equals(location) || !dev.aicompanion.terrain.TerrainSurvey.TOPICS.contains(item))
                return new Guard(CompanionActionResult.failed("Не понял, что осмотреть."), null);
            return new Guard(companion.work.surveyTerrain(item), null);
        }
        if ("enter_room".equals(action)) {
            if (count != 1 || !"".equals(item) || !"auto".equals(slot) || !"near_player".equals(location))
                return new Guard(CompanionActionResult.failed("Не понял просьбу зайти в помещение."), null);
            if (!companion.roomShelter.enabled) return new Guard(CompanionActionResult.blocked("Понимание помещений выключено в настройках."), null);
        }
        if ("find_cave_exit".equals(action)) {
            if (count != 1 || !"".equals(item) || !"auto".equals(slot) || !"near_player".equals(location))
                return new Guard(CompanionActionResult.failed("Не понял просьбу о выходе из пещеры."), null);
            if (!companion.places.caveTrail.enabled()) return new Guard(CompanionActionResult.blocked("Поиск выхода из пещеры выключен в настройках."), null);
        }
        LandmarkMemory.Entry landmark = null;
        if ("recall_landmark".equals(action) || "guide_landmark".equals(action)) {
            if (count != 1 || !"auto".equals(slot) || !"near_player".equals(location) || !LandmarkMemory.validQuery(item))
                return new Guard(CompanionActionResult.failed("Не понял, какую находку ты имеешь в виду."), null);
            landmark = companion.landmarks().recall(companion.level().dimension().location().toString(), item);
            if ("recall_landmark".equals(action))
                return new Guard(CompanionActionResult.ok(landmark == null ? LandmarkMemory.missingHint(item) : landmark.descriptionFrom(companion.blockPosition())), null);
            if (landmark == null) return new Guard(CompanionActionResult.blocked(LandmarkMemory.missingHint(item)), null);
        }
        var asked = CompanionPet.ofStatusAction(action);
        if (asked != null) return new Guard(companion.work.pet(asked).status(player.serverLevel()), null);
        if ("walk_heading".equals(action) && companion.work.activePet != null && companion.work.activePet.waitingForHabitat())
            return new Guard(CompanionActionResult.failed("Сначала ответь, идём ли искать " + companion.work.activePet.destination() + "."), null);
        return new Guard(null, landmark);
    }

    /**
     * Tells his goals, deeds, post, sword, guitar, New Year and breath bet that an order of the player came, and wakes him for
     * a meal; returns whether he was playing the guitar when the order came.
     */
    private static boolean notifyOrder(ServerPlayer player, CompanionEntity companion, String action, String item, boolean meal, CompanionDispatch origin) {
        // An order of the player comes first: a deed of his own ends here, before the order is taken (CompanionAutonomy).
        // Naming the home is a word, not an order: whatever he is busy with goes on.
        if (origin.playerOrder() && !meal && !action.equals("set_home") && !action.equals("remember_place")) {
            // A post is no guard of the player: to a long goal and his own deeds it is «стой», or the goal would call him along.
            String heard = CompanionPost.type(action, item);
            if (!CompanionPost.is(item)) companion.combat.post.order(action); // a new post replaces the old one only when it is taken
            // The player's request comes before a long goal, the collection of his parked smelt too (the goal resumes by itself).
            CompanionAgenda.playerOrder(player, companion, heard);
            // Told what the order is, his road over the water sees by what it does whether it is off (CompanionWaterAnswer).
            companion.work.course.water.order(action);
            // The dig is put aside before the goal hears the order and ends it; neither the agenda's, the goal's nor a deed's dig is parked.
            parkForUrgentOrder(companion, action);
            // The collection of a parked smelt continues his own work: it ends a deed of his, but neither pauses a goal nor undoes a «стой».
            if (action.equals("collect_smelt")) companion.autonomy().dropDeed(action);
            else {
                // A long goal asked for while the pickaxe order runs is refused below; the asking must not pause that order. Nor does switching autonomy on: «будь самостоятельным» is a switch, not an order.
                if (!action.equals("pursue_goal") && !(action.equals("autonomy") && "on".equals(item))) companion.goals().playerOrder(heard);
                // Asking about, cancelling or deferring a goal leaves the player's earlier «стой здесь» / «следуй» in force.
                if (!action.equals("goal_status") && !action.equals("goal_cancel") && !action.equals("goal_defer")) companion.autonomy().playerOrder(heard);
            }
        }
        // Asleep he would not even finish the first bite (the sleep ends his tick early): a meal wakes him, as any order does.
        if (meal) companion.sleep.giveWayToOrder();
        // The guitar goes away for an order of the player; naming the home or a place, asking about a goal or the bag, or asking for the music again leave it.
        boolean wasPlaying = origin.playerOrder() && !java.util.Set.of("set_home", "remember_place", "goal_status", "verify_item", "campfire_song", "eat_food", CompanionThrowOut.ACTION).contains(action)
                && companion.campfire().playerOrder(action);
        if (origin.playerOrder() && !java.util.Set.of("set_home", "remember_place", "goal_status", "verify_item", "eat_food").contains(action))
            companion.newYear.playerOrder(action);
        // Any order takes the underwater bet off; a word about a place, a goal or a meal does not.
        if (origin.playerOrder() && !java.util.Set.of("set_home", "remember_place", "goal_status", "verify_item", "eat_food").contains(action))
            companion.breathBet().playerOrder();
        // Another order over the guitar is said, not silent (#264): «стоп» says it in its own reply.
        if (wasPlaying && !action.equals("stop")) companion.autonomySay("Ладно, гитару потом.", false);
        return wasPlaying;
    }

    /** Runs the action itself; the returned item is the one the action ended with (a craft by kind names its member). */
    private static DispatchOutcome dispatchAction(ServerPlayer player, CompanionEntity companion, String action, String item, int count, String slot, String location,
                                                  net.minecraft.core.GlobalPos deathPlace, String deathNote, LandmarkMemory.Entry landmark, boolean wasPlaying, CompanionDispatch origin) {
        CompanionActionResult dispatchResult = switch (action) {
            case "pursue_goal" -> CompanionAgenda.accept(player, companion, item, count);
            case "goal_pickaxes" -> CompanionAgenda.working(player)
                    ? CompanionActionResult.blocked("Сначала закончу долгую цель. Скажи «отмени цель», если кирки важнее.")
                    : companion.goals().accept(player);
            case "goal_resume" -> {
                // The walk just broken off first; beside another order the goal is that pair's.
                CompanionActionResult on = item.equals("long") || dev.aicompanion.client.PlannedAction.BESIDE.equals(slot) || companion.goals().outstanding() ? null : companion.work.course.memory.resumeLatest();
                if (on == null) on = resumeGoalOrParked(player, companion, item.equals("long"));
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
                // «Сделай забор»: a bare kind is made as the member of it the chain can make of what he carries.
                if (item.startsWith("#")) {
                    String member = CompanionItemLookup.craftableMember(companion, item, count);
                    if (member == null) yield CompanionActionResult.failed("Не понял, какой предмет нужен.");
                    item = member;
                }
                boolean anew = dev.aicompanion.client.PlannedAction.FOR_PLAYER.equals(slot), more = dev.aicompanion.client.PlannedAction.FOR_PLAYER_MORE.equals(slot);
                // For the player, only what was made for them and still not given counts; for himself, a second single thing right after the first.
                if (anew && companion.owed(item) >= count) yield companion.recordActionResult(CompanionActionResult.ok("«" + CompanionWork.itemName(item) + "» для тебя уже сделал, лежит у меня."));
                CompanionActionResult repeat = count == 1 && !origin.goal() && !anew && !more ? companion.alreadyMade(item) : null;
                if (repeat != null) yield repeat;
                companion.forPlayer.order(anew || more ? item : null, anew);
                companion.freeCell.forOrder(item, count, companion.hasCraftingTableNearby() || companion.hasKnownCraftingTableWithin(CompanionWork.BENCH_TRIP));
                if (CompanionSmithing.makes(companion, item)) yield companion.startWork(CompanionSmithing.CRAFT, item, Math.max(1, count));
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
            case "disenchant_item", CompanionSmithing.ACTION -> companion.startWork(action, item, count, location, slot);
            case CompanionHorse.TAME, CompanionHorse.RIDE -> companion.startWork(action, item, count, location);
            case CompanionHorse.DISMOUNT -> {
                if (count != 1 || item != null && !item.isEmpty() && !item.equals("resources"))
                    yield CompanionActionResult.failed("Не понял поручение о лошади.");
                String done = companion.horse.dismountLine();
                if (!companion.horse.dismount()) yield CompanionActionResult.failed("Я сейчас пешком.");
                if (companion.work.job == CompanionWork.Job.HORSE) companion.stopGatheringForPlayer();
                yield CompanionActionResult.ok(done);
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
                        : "Запомнил: наш дом — " + home.pos().toShortString() + " в " + CompanionWorldNames.worldName(home.dimension()) + ".");
            }
            // «Запомни это место, дача»: a named marker of this player, at the spot he stood on when he said it.
            case "remember_place" -> companion.rememberPlace(item, CompanionAskedPoint.parse(slot));
            // «Иди к колодцу»: a real walk to the named marker by the normal path, or the honest reason it cannot happen.
            case "go_to_place" -> CompanionSites.goToPlace(companion, item, dev.aicompanion.client.PlannedAction.LEAD.equals(slot));
            case "follow" -> { companion.setFollowing(true); yield CompanionActionResult.ok("Следую за тобой."); }
            case "guide_landmark" -> companion.work.guideLandmark(landmark);
            case "guide_death" -> CompanionPlayerDeaths.noted(companion, companion.work.guideDeath(deathPlace), deathNote);
            case "find_cave_exit" -> companion.startWork(action, item, count, location);
            case CompanionBoatCrossing.ACTION -> companion.work.course.memory.boatOrSwim(item, count, location, slot);
            case "wait" -> {
                companion.setFollowing(false);
                // «Стой, не бей!» in a fight: he stands, but whoever is on them is still struck, so he says it (game 29.12: «жду здесь» and three more blows).
                if (companion.level() instanceof ServerLevel level && companion.work.hunting.pressed(level) && !companion.combat.danger.holdsOff()) companion.autonomySay("Стою. Но кто полезет, получит.");
                yield CompanionActionResult.ok("Остановился и жду.");
            }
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
                if (CompanionPost.is(item)) yield companion.combat.post.take(item);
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
        return new DispatchOutcome(dispatchResult, item);
    }

    /** What is done after an action: the free cell, the sorting note, the journal and the trace of the work it touched. */
    private static CompanionActionResult finishDispatch(CompanionEntity companion, String action, String item, boolean meal, boolean wasWorking,
                                                        String previousTrace, String trace, CompanionActionResult dispatchResult, CompanionDispatch origin) {
        if (!origin.autonomous()) companion.freeCell.dispatched(origin.goal(), action, item, dispatchResult.success());
        // What he carries of a sorting this order has just ended is said once, in the answer of the order: the work's own cancel answer is read by nobody.
        // A named place is no task either: it takes no note of a sorting, and the trace goes back to the work below.
        boolean word = action.equals("set_home") || action.equals("remember_place");
        String carriedNote = !origin.playerOrder() || meal || word ? "" : companion.takeSortNote();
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

    /** True while a step of a long goal is being given (not an order of the player: it does not end itself). Server thread only. */
    static boolean goalDispatching() { return CompanionDispatch.current().goal(); }

    /** Whether the order being handed in now is a deed of his own (a batch, not the player's total). */
    static boolean autonomousDispatch() { return CompanionDispatch.current().autonomous(); }
    /** A plan step counts its ore by what it brings, not by the stock already in the bag (CompanionServerPlanPort). */
    public static void planOreGain(boolean on) { planOreGain = on; }
    static boolean planOreGaining() { return planOreGain; }
    /** The counts already asked for by the earlier steps of one split ore order; -1 when this step is no continuation. */
    public static void planOreSplit(int before) { planOreSplit = before; }
    static int planOreSplitBefore() { return planOreSplit; }

    static CompanionActionResult executeGoal(ServerPlayer player, String action, String item, int count) {
        return executeGoal(player, action, item, count, "auto", dev.aicompanion.CompanionDiagnostics.newTrace(), "near_player");
    }

    /** A step of a goal of his (not an order of the player), with the slot, trace and place of the plan step it runs. */
    public static CompanionActionResult executeGoal(ServerPlayer player, String action, String item, int count, String slot, String trace, String location) {
        CompanionDispatch previous = CompanionDispatch.current(), origin = previous.goalStep();
        CompanionDispatch.enter(origin);
        try { return executeAction(player, action, item, count, slot, trace, location, origin); }
        finally { CompanionDispatch.enter(previous); }
    }

    /** A deed of his own (CompanionAutonomy), given the same way as the player's order, with its own trace and workId. */
    static CompanionActionResult executeAutonomous(ServerPlayer player, String action, String item, int count) {
        CompanionDispatch previous = CompanionDispatch.current(), origin = previous.autonomousDeed();
        CompanionDispatch.enter(origin);
        try {
            return executeAction(player, action, item, count, "auto", dev.aicompanion.CompanionDiagnostics.newTrace(), "near_player", origin);
        } finally { CompanionDispatch.enter(previous); }
    }

    private record Opening(CompanionActionResult result, net.minecraft.core.GlobalPos deathPlace, String deathNote) { }
    private record Guard(CompanionActionResult result, LandmarkMemory.Entry landmark) { }
    private record DispatchOutcome(CompanionActionResult result, String item) { }
}
