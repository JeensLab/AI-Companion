package dev.aicompanion.entity;

import dev.aicompanion.client.PlannedAction;
import dev.aicompanion.entity.CompanionAgenda.State;
import dev.aicompanion.entity.CompanionAgendaData.Goal;
import dev.aicompanion.entity.CompanionMilestones.Kind;
import dev.aicompanion.entity.CompanionMilestones.Milestone;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.structures.NetherFortressPieces;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The part of the dragon goal he does not make alone: the Nether, the two fortresses, the End and the dragon. The goal does not stop there, it
 * waits ({@link State#TOGETHER}): he follows the player and is free for his orders and his own deeds, and once a second it looks whether the two
 * of them have come to the place. What he can do on the way he does: takes the rods and the pearls of those about him, makes the eyes of what is
 * in his bag. A place come to and the eyes made are kept with the goal; the things still to be got are counted anew each time.
 */
final class CompanionAgendaTogether {
    /**
     * Kept with the goal: what he makes alone was ready, and the two of them have set out. From here he goes back for nothing of it by himself
     * (a meal eaten by the portal would send him off to hunt cows); «продолжай» at home has him look it over again.
     */
    static final String SET_OUT = "set_out";
    /** Kept with the goal: the bow put off is being made after all, though they have set out; nothing else made at home is looked at again. */
    static final String BOW_AGAIN = "bow_again";
    /** Kept with the goal: eyes for every frame have been in the two bags. Once fewer, the spare is what was thrown, and nobody goes back for it. */
    static final String TWELVE = "twelve";
    /** Kept so too: the goal has set about a shield for the Nether, made or not; it does not again. */
    static final String SHIELD_TRIED = "shield_tried";
    private static final String NETHER = "trip:nether", FORTRESS = "trip:fortress", STRONGHOLD = "trip:stronghold", END = "trip:end";
    /** Blocks from a piece of a fortress that count as being at it; ticks he leaves the hunt alone after one that failed or was called off; string of a bow. */
    private static final int NEAR = 16, REST_TICKS = 20 * 60, BOW_STRING = 3;
    /** A fortress floor this far over his feet is one he has to climb to; blocks over the column's own that a bridge to the player takes. */
    private static final int UP = 4, BRIDGE = 8;
    /** What there is to say of blazes over him; a request for blocks not yet answered; blocks to spare that answer it for good. */
    private static final int FOLLOW = 1, ASK = 2, OFF = 4, ASKED = 8, LEAD = 16, MARGIN = 4;
    /** Blocks that go into a column and into a bridge alike: planks make no bridge, andesite or tuff no column. */
    private static final Set<Item> STEPS = Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.DIRT, Items.NETHERRACK, Items.STONE, Items.BLACKSTONE, Items.BASALT);
    private static final String ABOVE = ". Ифриты наверху, в крепости";
    /** Orders by which the player takes him along: on the common road they are the goal's own way and do not hold it. */
    private static final Set<String> ALONG = Set.of("follow", "come", "enter_room", "enter_portal", "walk_heading", "protect", "stop_protect");

    private CompanionAgendaTogether() { }

    /** The goal has set out, is at a step of the common road, or the dragon goal is away from home. */
    static boolean onTheRoad(Goal goal, CompanionEntity c) {
        Milestone at = goal.book().milestone(goal.announced);
        return goal.reached.contains(SET_OUT) || at != null && !at.supported()
                || goal.playbook().equals("defeat_ender_dragon") && c.level().dimension() != Level.OVERWORLD;
    }

    /** The orders of a whole request as one: taking him along if every one of them is that. */
    static String order(List<String> orders) { return ALONG.containsAll(orders) ? orders.getFirst() : "request"; }

    static boolean along(Goal goal, CompanionEntity c, String order) { return ALONG.contains(order) && onTheRoad(goal, c); }

    /** The player leads him on in the middle of a hunt for the eyes or of the bow taken up again: the goal waits, and he does not run back at once. */
    static void led(Goal goal, CompanionEntity c) {
        goal.restUntil = c.level().getGameTime() + REST_TICKS;
        // A try the player cut short failed at nothing: it comes back after the rest.
        if (goal.reached.remove(BOW_AGAIN)) { goal.bowPutOff = true; goal.bowStock = 0; goal.bowPrey = false; }
    }

    /**
     * An unmet milestone the goal goes past: the bow put off till there is something to make it of; and in the dragon goal what is made at
     * home, away from home and once the goal has set out. Down in his mine with the obsidian still to get, food and cobblestone he has the mine's
     * own ration of are topped up when he is above again: a steak eaten after a fight is no reason to climb out and come back.
     */
    static boolean passes(Goal goal, Milestone milestone, CompanionFacts facts) {
        if (!milestone.supported() || !goal.playbook().equals("defeat_ender_dragon")) return false;
        if (!facts.home()) return true;
        if (milestone.rationBelow(facts) && !goal.book().milestone("stock:obsidian").satisfied(facts, goal.fallback, goal.book().milestones())) return true;
        if (milestone.kind() == Kind.BOW) return goal.bowPutOff || goal.reached.contains(SET_OUT) && !goal.reached.contains(BOW_AGAIN);
        return goal.reached.contains(SET_OUT);
    }

    /** An unmet milestone that is no step to take for «продолжай»: the bow put off, or only some of its arrows shot since they set out. */
    static boolean noStepOn(Goal goal, Milestone milestone, CompanionFacts facts) {
        return milestone.kind() == Kind.BOW && (goal.bowPutOff || goal.reached.contains(SET_OUT) && facts.carried(Items.BOW) > 0);
    }

    /** The answer to the goal just taken: the place they are already at counts, and what is made at home is not promised away from it. */
    static String summary(Goal goal, ServerPlayer player, CompanionEntity c) {
        boolean beside = CompanionFacts.beside(player, c);
        if (beside) atPortal(goal, c);
        CompanionFacts facts = CompanionFacts.of(c);
        if (beside && !facts.home()) arrived(goal, c, facts);
        return goal.book().summary(facts, false, milestone -> passes(goal, milestone, facts));
    }

    /** The goal has come to a step he does not make alone: what he can do for it here and now he does, for the rest he waits for the player. */
    static void meet(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, CompanionEntity c, Milestone next, CompanionFacts facts) {
        data.setDirty();
        if (facts.home()) { goal.reached.add(SET_OUT); goal.reached.remove(BOW_AGAIN); }
        // The next second picks the step after it.
        if (arrived(goal, c, facts)) return;
        List<Milestone> all = goal.book().milestones();
        List<PlannedAction> plan = handy(goal, c, next, facts);
        goal.announced = next.key(); goal.reason = "";
        if (!plan.isEmpty()) { CompanionAgenda.start(server, owner, goal, c, next.key(), next.progress(facts, goal.fallback, all), plan); return; }
        goal.state = State.TOGETHER;
        // «Стой здесь» and then «продолжай»: he asks to be led, so he comes along (a guard the player set stays).
        if (!c.isFollowing() && !c.isProtecting()) c.setFollowing(true);
        String words = words(next, facts);
        if (words.contains(ABOVE)) news(goal, c);
        if (!words.equals(goal.said)) c.autonomySay(words);
        goal.said = words;
    }

    /**
     * At the End's portal there is nothing left to get ready (game 02.01: the goal taken in the portal room sent him up from the open portal):
     * a frame in sight, and the portal open or eyes between the two for every empty one. Short of eyes the goal gets ready as ever.
     * Looked for when the goal is taken, at «продолжай» and down in his mine between two steps, not every tick. True when he is at the portal.
     */
    static boolean atPortal(Goal goal, CompanionEntity c) { return atPortal(goal, c, true); }

    private static boolean atPortal(Goal goal, CompanionEntity c, boolean asked) {
        if (!goal.playbook().equals("defeat_ender_dragon")) return false;
        int empty = CompanionEndPortal.emptySeen(c, asked);
        if (empty < 0 || CompanionFacts.of(c).ours(Items.ENDER_EYE) < empty) return false;
        framesCounted(c, empty);
        return true;
    }

    /** {@link #atPortal} between two steps: only while the stronghold is news to the goal, and then the step is picked anew. */
    static boolean foundAtPortal(Goal goal, CompanionEntity c) { return !goal.reached.contains(STRONGHOLD) && atPortal(goal, c, false); }

    /**
     * Before the way to the Nether a shield, once: up between his shots, it spares him a quarter to two fifths of what blazes take of him. One that does not come off
     * stops nothing, the goal goes on without it.
     */
    static boolean shield(MinecraftServer server, UUID owner, Goal goal, CompanionEntity c, Milestone next, CompanionFacts facts) {
        if (next.kind() != Kind.PORTAL && !next.key().equals(NETHER) || !facts.home() || facts.belowMine() || c.ownShieldOff || !c.equipment.ownShieldOn
                || goal.reached.contains(SHIELD_TRIED)
                || goal.book().milestones().stream().noneMatch(step -> CompanionBlazeKit.rods(step) && !step.satisfied(facts, goal.fallback, goal.book().milestones()))) return false;
        List<CompanionMilestones.Step> steps = Milestone.netherShieldSteps(facts);
        if (steps.isEmpty()) return false;
        goal.reached.add(SHIELD_TRIED);
        CompanionAgendaData.get(server).setDirty();
        c.autonomySay("Перед Незером сделаю щит: ифриты жгутся.");
        CompanionAgenda.start(server, owner, goal, c, CompanionAgenda.SHIELD, null, steps.stream().map(step -> new PlannedAction(step.type(), 0, step.count(), step.item(), step.slot())).toList());
        return true;
    }

    /** What he can do for the step where he stands: the rods and pearls of those in his sight, the eyes of his own bag. */
    private static List<PlannedAction> handy(Goal goal, CompanionEntity c, Milestone step, CompanionFacts facts) {
        if (c.level().getGameTime() < goal.restUntil) return List.of();
        List<Milestone> all = goal.book().milestones();
        List<CompanionMilestones.Step> steps = CompanionBlazeKit.rods(step) && CompanionBlazeKit.lack(c) != null ? List.of() : step.method(facts, goal.fallback, all);
        // With no one to hunt the spare from and enough for the frames in the bags, the eyes are made of what there is.
        if (steps.isEmpty() && step.kind() == Kind.PREY && CompanionMilestones.toGet(facts, Items.ENDER_PEARL, CompanionMilestones.FRAMES) == 0
                && CompanionMilestones.toGet(facts, Items.BLAZE_ROD, CompanionMilestones.FRAMES) == 0)
            steps = all.stream().filter(milestone -> milestone.kind() == Kind.EYES).flatMap(eyes -> eyes.method(facts, goal.fallback, all).stream()).toList();
        return steps.stream().map(part -> new PlannedAction(part.type(), 0, part.count(), part.item(), part.slot())).toList();
    }

    /** A second of the wait: true once the goal goes on, with a step made or something to do for the one it waits at. */
    static boolean over(MinecraftServer server, CompanionAgendaData data, UUID owner, Goal goal, ServerPlayer player, CompanionEntity c) {
        // He fell beside the player, not at the goal's work: the goal does not count that death.
        goal.companion = c.getUUID();
        // With the player off to one side nothing is counted anew: his bag would come and go, and the next step with it.
        if (!CompanionFacts.beside(player, c)) return false;
        CompanionFacts facts = CompanionFacts.of(c);
        if (arrived(goal, c, facts) | CompanionAgendaDanger.enoughRods(goal, c, facts)) data.setDirty();
        if (c.goals().outstanding()) return false;
        List<Milestone> all = goal.book().milestones();
        Milestone at = all.stream().filter(milestone -> !milestone.supported() && !milestone.satisfied(facts, goal.fallback, all)).findFirst().orElse(null);
        if (at != null && CompanionBlazeKit.tell(data, goal, c, at)) return false;
        if (!CompanionAgenda.calm(server, owner, c, player)) {
            // Game 31.12: a blaze far over his head that he cannot reach held the pause for minutes, with not a word.
            if (at != null && c.getTarget() instanceof Blaze blaze && blaze.getY() - c.getY() >= UP) tellOfTheBlazes(data, goal, c, at, facts);
            return false;
        }
        // Tried again for something new since it failed, not for what was there then: more string or wood in the bag, or a spider come about.
        // ponytail: a cell freed in a full bag is no news and arrows alone are not watched for, «продолжай» does it; a spider that comes and
        // goes out of sight is new each time, a try a minute at most.
        if (goal.bowPutOff && facts.home() && !goal.reached.contains(NETHER) && !goal.reached.contains(STRONGHOLD) && c.level().getGameTime() >= goal.restUntil && facts.carried(Items.BOW) == 0) {
            boolean prey = facts.prey(Items.STRING);
            int stock = bowStock(facts);
            if (!prey) goal.bowPrey = false;
            if (facts.carried(Items.STRING) >= BOW_STRING && stock > goal.bowStock || prey && !goal.bowPrey) { goal.bowPutOff = false; goal.reached.add(BOW_AGAIN); }
            // Some of it spent on other steps: what comes after counts from what is left.
            goal.bowStock = Math.min(goal.bowStock, stock);
        }
        // Announced already, the step would not be looked at again: home from the Nether with the arrows spent.
        if (at != null) bowOnceMore(goal, at, facts);
        if (at != null && at.key().equals(goal.announced) && (!facts.home() || goal.reached.contains(SET_OUT) && !goal.reached.contains(BOW_AGAIN)) && handy(goal, c, at, facts).isEmpty()) {
            tellOfTheBlazes(data, goal, c, at, facts);
            return false;
        }
        goal.state = State.ACTIVE;
        data.setDirty();
        return true;
    }

    static final String NO_ROOM = "Сумка забита, сам освободить место не могу. Забери что-нибудь или скажи, что выбросить.";

    /**
     * A step that did not come off and is no reason to stop the goal: a hunt for the eyes is left for a minute, the bow is put off till what it
     * lacked is about (no spider for its string by day is the usual case) and the rest goes on without it.
     */
    static boolean rests(Goal goal, Milestone milestone, CompanionEntity c, boolean progressed, String why) {
        int[] counter = goal.counter(milestone.key());
        // There was room since it was said: a full bag is news again.
        if (c.freeCell.free() > 0 && !CompanionAgendaWaits.fullBag(why)) goal.heard.remove(NO_ROOM);
        if (milestone.supported() && milestone.kind() != Kind.BOW || progressed && counter[0] < CompanionAgenda.MAX_ATTEMPTS) return false;
        counter[0] = 0;
        goal.restUntil = c.level().getGameTime() + REST_TICKS;
        if (milestone.kind() != Kind.BOW) {
            // Tried again every minute in silence: a bag he could not make room in is the one reason the player has to hear, once.
            if (CompanionAgendaWaits.fullBag(why)) CompanionAgendaSaid.once(goal, c, NO_ROOM);
            return true;
        }
        goal.bowPutOff = true;
        CompanionFacts facts = CompanionFacts.of(c);
        goal.bowStock = bowStock(facts); goal.bowPrey = facts.prey(Items.STRING);
        // With a bow and some arrows he is not without a bow: only the rest of the arrows waits.
        int arrows = facts.carried(Items.BOW) > 0 ? facts.carried(Items.ARROW) : 0;
        String line = (arrows > 0 ? "Стрел у меня " + arrows + (CompanionAgendaWaits.fullBag(why) ? ", а сумка полна." : ", больше пока не набрать.") : "Лук пока отложу: " + why) + " Займусь остальным.";
        // A try that ends as the one before it is not told again.
        if (!line.equals(goal.bowLine)) c.autonomySay(line);
        goal.bowLine = line;
        goal.said = why;
        // Named as the next step already: a «Дальше: …» in the same second would talk over the line above.
        Milestone next = CompanionAgenda.next(goal, facts);
        if (next != null && next.supported()) goal.announced = next.key();
        return true;
    }

    /**
     * With a bow and some arrows the rest of them never stops the goal, whatever keeps him from them, and neither does a bow or arrows gone for
     * once more: true when they are put off.
     */
    static boolean arrowsWait(Goal goal, Milestone milestone, CompanionEntity c, String why) {
        return milestone.kind() == Kind.BOW && (goal.reached.contains(BOW_AGAIN) || lack(CompanionFacts.of(c)) == null) && rests(goal, milestone, c, false, why);
    }

    /** What a bow is made of and he carries: string and wood. */
    private static int bowStock(CompanionFacts facts) {
        return facts.carried(item -> item == Items.STRING || item == Items.STICK
                || new ItemStack(item).is(ItemTags.PLANKS) || new ItemStack(item).is(ItemTags.LOGS));
    }

    /**
     * Before they set out through the portal the bow put off is tried once more: a full bag or bare ground is often behind him by then. Short
     * of arrows it is tried once more before the portal and once before the way to the stronghold, and only by day, above ground and with the
     * player beside him; otherwise the try is kept. Never from the stronghold itself: there he says what is short and goes for it only at a
     * «продолжай» ({@link #again}). True when the bow is the next step.
     */
    static boolean bowOnceMore(Goal goal, Milestone next, CompanionFacts facts) {
        String at = next.key();
        if (!facts.home() || !at.equals(NETHER) && !at.equals(STRONGHOLD)) return false;
        boolean due = at.equals(NETHER) && goal.bowPutOff || shortOfArrows(goal, facts);
        if (!due || !goal.bowTried.add(at)) return false;
        goal.bowPutOff = false; goal.reached.add(BOW_AGAIN);
        return true;
    }

    /** No bow or few arrows, and here and now is a time to go for them: no climb out of the mine, no wait for the morning, nobody left behind. */
    private static boolean shortOfArrows(Goal goal, CompanionFacts facts) {
        CompanionEntity c = facts.companion();
        return goal.book().milestones().stream().anyMatch(step -> step.kind() == Kind.BOW)
                && (facts.carried(Items.BOW) == 0 || facts.carried(Items.ARROW) < CompanionMilestones.ARROWS_ENOUGH)
                && !facts.belowMine() && !c.level().isNight() && CompanionFacts.beside(c.getOwnerPlayer(), c);
    }

    /** What he has nothing to shoot the End's crystals with: no bow, or not one arrow; null when he can shoot. */
    private static String lack(CompanionFacts facts) {
        return facts.carried(Items.BOW) == 0 ? "лука нет" : facts.carried(Items.ARROW) == 0 ? "стрел нет" : null;
    }

    /** What the fight wants and they are short of, said at the End's door: he does not leave the stronghold for it by himself. */
    private static String shortAtTheEnd(CompanionFacts facts) {
        String lack = lack(facts);
        int arrows = facts.carried(Items.ARROW);
        String ask = !CompanionEndPortal.openAbout(facts.companion()) ? "дай или скажи «продолжай», поищу. "
                : facts.carried(Items.BOW) == 0 ? "дай лук и стрелы. " : "дай стрел. ";
        String shot = lack != null ? "Кристаллы в Краю сбивать нечем, " + lack + ": " + ask
                : arrows < CompanionMilestones.ARROWS_ENOUGH ? "Стрел у меня всего " + arrows + ", дай ещё: сам за ними не пойду. " : "";
        return shot + (CompanionMilestones.portionsShort(null, facts) > 0 ? "Еды мало, дай готовой. " : "");
    }

    /** «Продолжай»: the put off is tried again, and at home what he makes alone is looked over, unless they stand at the End's portal already. */
    static void again(Goal goal, CompanionEntity c) {
        // The words at the End's door offer to go for arrows; after «стой», a failed way up or another step nothing of the kind was offered.
        boolean offered = goal.state == State.TOGETHER && END.equals(goal.announced);
        goal.bowPutOff = false; goal.restUntil = 0; goal.said = ""; goal.bowLine = ""; goal.blazesSaid = 0; goal.bowTried.clear();
        if (c.level().dimension() != Level.OVERWORLD) return;
        atPortal(goal, c);
        // They set out by the player's own word too, with no step of the goal that said so (game 30.12: from the open portal up for cobblestone).
        if (!goal.reached.contains(STRONGHOLD)) { goal.reached.remove(SET_OUT); return; }
        goal.reached.add(SET_OUT);
        goal.reached.remove(BOW_AGAIN);
        // From an open portal no «продолжай» leads up: arrows are asked of the player.
        if (offered && lack(CompanionFacts.of(c)) != null && !CompanionEndPortal.openAbout(c)) goal.reached.add(BOW_AGAIN);
    }

    /** «Дальше к дракону» and «продолжай цель» go on with the road: from the stronghold on they are no leave to go up for arrows. */
    static void onward(ServerPlayer player) {
        Goal goal = CompanionAgendaData.get(player.server).active(player.getUUID());
        if (goal != null && goal.reached.contains(STRONGHOLD)) goal.reached.remove(BOW_AGAIN);
    }

    /** The way up from the stronghold for what he offered to go for is named as he takes it. */
    static void leaving(Goal goal, CompanionEntity c) {
        if (goal.reached.contains(STRONGHOLD) && goal.reached.contains(BOW_AGAIN)) c.autonomySay("Пошёл наверх за стрелами.");
    }

    /** Keeps the places the two of them have come to (he is asked only beside the player) and the eyes once made. True for a new one. */
    private static boolean arrived(Goal goal, CompanionEntity c, CompanionFacts facts) {
        List<Milestone> all = goal.book().milestones();
        boolean came = false, stood = goal.reached.contains(STRONGHOLD);
        if (facts.ours(Items.ENDER_EYE) >= CompanionMilestones.FRAMES) came = goal.reached.add(TWELVE);
        else if (goal.reached.contains(TWELVE)) came = goal.reached.add("eyes");
        for (Milestone milestone : all)
            if (!milestone.done() && (milestone.kind() == Kind.TRIP && here(milestone.key(), c) || milestone.kind() == Kind.EYES && milestone.satisfied(facts, goal.fallback, all)))
                came |= goal.reached.add(milestone.key());
        // Come to the stronghold, he is set out whatever led them there, and a try for the bow begun on the way is over: no climb out by himself.
        if (came && goal.reached.contains(STRONGHOLD) && !stood) { goal.reached.add(SET_OUT); goal.reached.remove(BOW_AGAIN); }
        return came;
    }

    /**
     * The frames still empty as his work at the portal found them (CompanionEndPortal): with eyes for them between the two, the dragon goal is done
     * with the eyes; with fewer it makes that many, though it had made its eyes before.
     */
    static void framesCounted(CompanionEntity c, int counted) {
        int empty = Math.min(counted, CompanionMilestones.FRAMES);
        if (c.getServer() == null) return;
        CompanionAgendaData data = CompanionAgendaData.get(c.getServer());
        Goal goal = data.active(c.getOwnerId());
        if (goal == null || !goal.playbook().equals("defeat_ender_dragon")) return;
        goal.reached.removeIf(key -> key.startsWith(CompanionMilestones.FRAMES_LEFT) || key.equals(TWELVE) || key.equals(BOW_AGAIN));
        // By the ring: the stronghold is found, however they came to it.
        goal.reached.add(STRONGHOLD); goal.reached.add(SET_OUT);
        if (CompanionFacts.of(c).ours(Items.ENDER_EYE) >= empty) goal.reached.add("eyes");
        else { goal.reached.remove("eyes"); goal.reached.add(CompanionMilestones.FRAMES_LEFT + empty); }
        data.setDirty();
    }

    private static boolean here(String trip, CompanionEntity c) {
        if (!(c.level() instanceof ServerLevel level)) return false;
        return switch (trip) {
            case NETHER -> level.dimension() == Level.NETHER;
            // At any height, as the walk to it ends (CompanionSites): its foot is far under its floor.
            case FORTRESS -> level.dimension() == Level.NETHER && pieces(level, c.blockPosition(), BuiltinStructures.FORTRESS)
                    .anyMatch(piece -> over(piece, c.blockPosition()));
            case STRONGHOLD -> level.dimension() == Level.OVERWORLD && near(level, c.blockPosition(), BuiltinStructures.STRONGHOLD);
            case END -> level.dimension() == Level.END;
            default -> false;
        };
    }

    private static boolean near(ServerLevel level, BlockPos at, ResourceKey<Structure> kind) {
        return pieces(level, at, kind).anyMatch(piece -> piece.getBoundingBox().inflatedBy(NEAR).isInside(at));
    }

    /** Within {@link #NEAR} of the piece across the ground, however high it is. */
    private static boolean over(StructurePiece piece, BlockPos at) {
        return piece.getBoundingBox().inflatedBy(NEAR).isInside(at.getX(), piece.getBoundingBox().minY(), at.getZ());
    }

    /**
     * By the structures named by the chunk he stands in and those about it (the walk stops short of the outer piece, in a chunk that may name
     * none): no search, and a chunk that is not loaded is passed by, not waited for.
     */
    private static Stream<StructurePiece> pieces(ServerLevel level, BlockPos at, ResourceKey<Structure> kind) {
        Structure structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(kind);
        if (structure == null) return Stream.empty();
        return ChunkPos.rangeClosed(new ChunkPos(at), 1).filter(chunk -> level.hasChunk(chunk.x, chunk.z))
                .flatMap(chunk -> level.structureManager().startsForStructure(SectionPos.of(chunk, 0), structure).stream())
                .distinct().flatMap(start -> start.getPieces().stream());
    }

    /** Before the list of what he makes alone and has not: gone past on the common road, it is made at a word of the player ({@link #again}). */
    static String before(Goal goal, CompanionFacts facts) {
        return goal.state == State.TOGETHER && facts.home() && !goal.reached.contains(STRONGHOLD) ? " Скажи «продолжай», и сперва добуду: " : " Дальше: ";
    }

    /** The words for the last step of the way: no «я за тобой» from farther off than he walks to a portal from. */
    private static String atTheDoor(CompanionEntity c) {
        var player = c.getOwnerPlayer();
        boolean far = player == null || player.level() != c.level() || player.distanceToSqr(c) > CompanionPortals.WALKS_FROM * CompanionPortals.WALKS_FROM;
        String away = " Я от тебя далеко и могу не дойти: подожди или подойди ко мне.";
        if (CompanionEndPortal.openSeen(c)) return far ? " Портал открыт." + away : " Портал открыт: заходи первым, а я за тобой.";
        return far ? away + " Потом веди к порталу Края и скажи «вставь очи»." : " Отведи меня к порталу Края — иди первым, а я за тобой — и скажи «вставь очи».";
    }

    /** What the two of them do next: said once as the wait begins, and the same in «как там цель», on the screen and to the model. */
    static String words(Milestone next, CompanionFacts facts) {
        return switch (next.kind()) {
            case TRIP -> (next.key().equals(END) ? shortAtTheEnd(facts) : "")
                    + "Дальше вместе: " + next.label(false) + "." + switch (next.key()) {
                case NETHER -> " Как соберёшься, заходи в портал, я следом. Или скажи «веди к порталу» — поведу сам.";
                case FORTRESS -> " Скажи «веди к крепости» — поищу её и поведу сам.";
                // In the Nether «веди к крепости» is the way to the Nether's own fortress, and that is where the last pearl comes from.
                case STRONGHOLD -> (facts.home() ? " Скажи " : " Она в обычном мире: скажи ") + toStronghold(facts) + ", и я брошу око.";
                case END -> atTheDoor(facts.companion());
                default -> "";
            };
            case PREY -> (facts.ours(Items.ENDER_EYE) >= CompanionMilestones.FRAMES ? spare(left(next.item(), next.toGet(facts)), facts)
                    : "На очи Края нужно ещё: " + left(next.item(), next.toGet(facts))
                    + (next.item() == Items.BLAZE_ROD ? blazes(facts.companion()) : ". Увижу рядом эндермена — возьмусь.")) + recount(next);
            case EYES -> {
                int eyes = next.count() - facts.ours(Items.ENDER_EYE), pearls = eyes - facts.carried(Items.ENDER_PEARL);
                int rods = (eyes - facts.carried(Items.BLAZE_POWDER) + 1) / 2 - facts.carried(Items.BLAZE_ROD);
                List<String> lacks = new ArrayList<>();
                if (pearls > 0) lacks.add(left(Items.ENDER_PEARL, pearls));
                if (rods > 0) lacks.add(left(Items.BLAZE_ROD, rods));
                yield lacks.isEmpty() ? "Делаю очи Края."
                        : (facts.ours(Items.ENDER_EYE) >= CompanionMilestones.FRAMES ? spare(String.join(", ", lacks), facts)
                        : "Сделаю очи Края, как только дашь мне: " + String.join(", ", lacks) + ".") + recount(next);
            }
            case DRAGON -> "Остался дракон Края: бьём его вместе.";
            case PIECE, MATERIALS, FOOD, STOCK, BOW, PORTAL, EXPEDITION -> next.label(false);
        };
    }

    /**
     * What he says of the blazes still to be had. At the foot of the fortress none comes down to him (game 30.12: fifteen blocks under it he
     * waited in silence): he says they are up there, and what he can do about it: follow the player up ({@link CompanionRecovery}), or not.
     */
    private static String blazes(CompanionEntity c) {
        return switch (kind(c)) {
            case FOLLOW -> ABOVE + ": залезай, я следом.";
            case ASK -> ABOVE + ", а блоков на такую высоту у меня мало: дай булыжника или незерака, и залезу за тобой.";
            case OFF -> ABOVE + ": строить путь мне выключено, так что следом могу и не залезть.";
            default -> ". Увижу рядом ифрита — возьмусь.";
        };
    }

    /** Which of the lines holds now; 0 when the fortress is not over him. */
    private static int kind(CompanionEntity c) {
        int up = under(c);
        if (up == 0) return 0;
        if (!c.buildWay() || !c.lavaBridgeOn) return OFF;
        return steps(c) >= up + BRIDGE ? FOLLOW : ASK;
    }

    private static int steps(CompanionEntity c) {
        int count = 0;
        for (int slot = -1; slot < c.getContainerSize(); slot++) {
            ItemStack stack = slot < 0 ? c.getMainHandItem() : c.getItem(slot);
            if (STEPS.contains(stack.getItem()) && !c.carriedForPlayer(stack)) count += stack.getCount();
        }
        return count;
    }

    /**
     * True when there is something of the blazes not yet said, and it is remembered as said. Each line once: the height and the count go up and
     * down with every step on uneven ground. «Залезай» is said once more only when a request for blocks was met with some to spare.
     */
    private static boolean news(Goal goal, CompanionEntity c) {
        int kind = kind(c);
        if (kind == 0) return false;
        boolean answered = kind == FOLLOW && (goal.blazesSaid & ASKED) != 0 && steps(c) >= under(c) + BRIDGE + MARGIN;
        if ((goal.blazesSaid & kind) != 0 && !answered) return false;
        goal.blazesSaid |= kind;
        if (kind == ASK) goal.blazesSaid |= ASKED;
        // Answered in full and used up on the climb, the blocks may be asked for again.
        if (kind == FOLLOW) goal.blazesSaid &= answered ? ~(ASKED | ASK) : ~ASKED;
        return true;
    }

    /** How far over his feet the lowest floor of the fortress about him is walked on; 0 with a floor about his height or lower, or none near. */
    private static int under(CompanionEntity c) {
        if (!(c.level() instanceof ServerLevel level) || level.dimension() != Level.NETHER) return 0;
        BlockPos at = c.blockPosition();
        int lowest = pieces(level, at, BuiltinStructures.FORTRESS)
                .filter(piece -> over(piece, at))
                .mapToInt(piece -> piece.getBoundingBox().minY() + floor(piece) - at.getY()).min().orElse(0);
        return lowest >= UP ? lowest : 0;
    }

    /** Cells from the bottom of a piece's box to where one stands on its floor, as the game builds them: the bridges and the two halls have their arches under it. */
    private static int floor(StructurePiece piece) {
        return piece instanceof NetherFortressPieces.BridgeStraight || piece instanceof NetherFortressPieces.BridgeCrossing
                || piece instanceof NetherFortressPieces.BridgeEndFiller || piece instanceof NetherFortressPieces.CastleEntrance
                || piece instanceof NetherFortressPieces.CastleStalkRoom ? 5 : 2;
    }

    /**
     * Walked under the fortress since the goal last spoke of it, or given the blocks he asked for: said then ({@link #news}). Not in the middle of a
     * climb, and not while he stays where he was told to.
     */
    private static void tellOfTheBlazes(CompanionAgendaData data, Goal goal, CompanionEntity c, Milestone at, CompanionFacts facts) {
        if (at.kind() != Kind.PREY || at.item() != Items.BLAZE_ROD || c.level().dimension() != Level.NETHER || c.isSelfRescuing()
                || !c.isFollowing() && !c.isProtecting()) return;
        // His hunt found no floor he can get to under any of them: asked once to be led where there is one.
        if (c.work.drops.floors.beyond() && (goal.blazesSaid & LEAD) == 0) {
            goal.blazesSaid |= LEAD;
            c.work.drops.floors.begin();
            data.setDirty();
            c.autonomySay("Ифриты тут там, куда мне не пройти: стержни с них не подобрать." + CompanionPreyFloors.LEAD);
            return;
        }
        String words = words(at, facts);
        // With eyes enough for the frames the goal speaks of the spare rods and nothing of the blazes.
        if (!words.contains(ABOVE) || !news(goal, c)) return;
        goal.said = words;
        data.setDirty();
        c.autonomySay(words);
    }

    private static String spare(String lack, CompanionFacts facts) { return "На рамки хватает, про запас ещё " + lack + ". Можно идти и так: скажи " + toStronghold(facts) + "."; }

    private static String toStronghold(CompanionFacts facts) { return facts.home() ? "«веди к крепости»" : "«веди к порталу», а дома — «веди к крепости»"; }

    /** Eyes counted for the frames only: the player may have set the rest himself. */
    private static String recount(Milestone next) { return next.count() <= CompanionMilestones.FRAMES ? " Вставил сам — скажи «вставь очи», пересчитаю." : ""; }

    private static String left(Item item, int count) { return (item == Items.BLAZE_ROD ? "огненных стержней — " : "жемчужин Края — ") + count; }

    /** Rods or pearls the player picked up count here as in the step's own count: with enough in the two bags the running hunt is over. */
    static boolean huntedEnough(Goal goal, String milestone, long work, CompanionEntity c) {
        if (c.work.job != CompanionWork.Job.HUNT || c.work.phase != CompanionWork.Phase.DROPS || c.activeWorkId() != work) return false;
        var book = goal.book();
        Milestone step = book.milestone(milestone);
        if (step == null || step.kind() != Kind.PREY) return false;
        if (!step.satisfied(CompanionFacts.of(c), goal.fallback, book.milestones())) return CompanionBlazeKit.ends(step, c);
        c.work.drops.enough();
        return true;
    }
}
