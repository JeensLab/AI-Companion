package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionLocalCommands;
import dev.aicompanion.client.CompanionPlanCodec;
import dev.aicompanion.dream.Dream;
import dev.aicompanion.dream.DreamJournal;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import dev.aicompanion.entity.CompanionBuildPlacement;
import dev.aicompanion.entity.CompanionBuildPlans;
import dev.aicompanion.entity.CompanionEvents;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamTests {
    private static final String DREAMS_NBT = "aicompanion:dreams";
    private static final String ENABLED_NBT = "aicompanion:dreams_enabled";
    private static final String JOURNALS_ANSWER = "Все четыре мечты сбылись! Спасибо, что прошёл этот путь со мной.";

    private record ExpectedDream(Dream dream, String wish, String help) { }

    private record Question(String text, String command) { }

    private static boolean awarded(ServerPlayer player, String path) {
        var id = ResourceLocation.fromNamespaceAndPath(AICompanionMod.MOD_ID, "dreams/" + path);
        var holder = player.server.getAdvancements().get(id);
        if (holder == null) throw new AssertionError("Missing advancement " + id);
        return player.getAdvancements().getOrStartProgress(holder).isDone();
    }

    @GameTest(template = "tall_tree", timeoutTicks = 400)
    public static void completingTheLibraryThroughTheConstructionBoardUpdatesItsOwner(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockServerPlayerInLevel();
        var companion = dev.aicompanion.entity.CompanionEvents.getOwnedCompanion(player);
        if (companion == null) {
            companion = h.spawn(AICompanionMod.COMPANION.get(), 8, 2, 3);
            companion.setOwnerId(player.getUUID());
            player.getPersistentData().putUUID("aicompanion:canonical_companion", companion.getUUID());
        }
        var at = h.absolutePos(new BlockPos(8, 2, 3));
        player.teleportTo(at.getX(), at.getY(), at.getZ());
        companion.moveTo(at.getX() + 2, at.getY(), at.getZ());
        // The mock recipient stands still. Keep the giver in range until his next gift check.
        companion.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0);
        Dreams.configure(player, true);
        for (var pos : BlockPos.betweenClosed(1, 0, 1, 28, 14, 26)) {
            h.setBlock(pos, pos.getY() < 2 ? Blocks.DIRT : Blocks.AIR);
        }
        var corner = h.absolutePos(new BlockPos(5, 1, 7));
        var site = new CompanionBuildPlacement.Site("библиотека", corner, 0);
        var result = CompanionBuildPlacement.settle(player, site.name(), site.rotation(), site.corner());
        h.assertTrue(result.why() == null, "Refused library site: " + result.why());
        h.assertTrue(!Dreams.read(player).fulfilled(), "A ghost is not a completed library");
        var preview = CompanionBuildPlacement.preview(level, site.name(), site.rotation());
        for (var block : preview.blocks()) {
            var pos = corner.offset(block.rel());
            var before = net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
            level.setBlock(pos, block.state(), 2);
            CompanionBuildPlans.onBlockPlaced(new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(
                    before, Blocks.AIR.defaultBlockState(), player));
        }
        var boards = CompanionBuildPlans.read(player, Set.of(site));
        h.assertTrue(boards.isEmpty() && Dreams.read(player).fulfilled(), "Finished library did not reach the journal");
        // Both halves of a door or bed are one construction step.
        long steps = preview.blocks().stream().map(CompanionBuildPlacement.Block::state)
                .filter(state -> !(state.getBlock() instanceof DoorBlock)
                        || state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER)
                .filter(state -> !(state.getBlock() instanceof BedBlock)
                        || state.getValue(BedBlock.PART) == BedPart.FOOT)
                .count();
        h.assertTrue(steps > 0 && Dreams.helpCount(player, Dream.LIBRARIAN) == steps, "Wrong number of player placements");
        h.assertTrue(!awarded(player, Dream.LIBRARIAN.id()), "The gift still needs to be delivered");
        companion.setItem(0, new ItemStack(Items.AMETHYST_SHARD));
        companion.setItem(1, new ItemStack(Items.BOOK));
        h.succeedWhen(() -> {
            var gift = Dreams.read(player).gift();
            if (gift != null && level.getEntity(gift) instanceof ItemEntity drop && drop.distanceToSqr(player) < 5)
                drop.playerTouch(player);
            h.assertTrue(awarded(player, "librarian") && player.getMaxHealth() == 22
                    && Dreams.read(player).active() == Dream.ARCHITECT, "No delivery after board completion");
        });
    }

    @GameTest(template = "tall_tree")
    public static void dreamLibraryRequiresTheRealShelvesAndLectern(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockServerPlayerInLevel();
        Dreams.configure(player, true);
        var corner = h.absolutePos(new BlockPos(4, 2, 4));
        for (int turn = 0; turn < 4; turn++) {
            var view = CompanionBuildPlacement.preview(level, "библиотека", turn);
            h.assertTrue(view.sizeX() == (turn % 2 == 0 ? 15 : 13) && view.sizeZ() == (turn % 2 == 0 ? 13 : 15)
                    && view.sizeY() == 12, "Rotated library " + turn);
            h.assertTrue(view.blocks().stream().filter(b -> b.state().is(Blocks.BOOKSHELF)).count() == 66, "Missing books");
        }
        var view = CompanionBuildPlacement.preview(level, "библиотека", 1);
        var site = new CompanionBuildPlacement.Site(view.name(), corner, 1);
        for (var block : view.blocks()) level.setBlock(corner.offset(block.rel()), block.state(), 2);
        var shelf = corner.offset(view.blocks().stream().filter(b -> b.state().is(Blocks.BOOKSHELF)).findFirst().orElseThrow().rel());
        var desk = corner.offset(view.blocks().stream().filter(b -> b.state().is(Blocks.LECTERN)).findFirst().orElseThrow().rel());
        level.setBlock(shelf, Blocks.DIRT.defaultBlockState(), 2);
        Dreams.built(player, site, 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "A substitute block counted as books");
        level.setBlock(shelf, Blocks.BOOKSHELF.defaultBlockState(), 2);
        level.setBlock(desk, Blocks.AIR.defaultBlockState(), 2);
        Dreams.built(player, site, 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "Missing desk");
        level.setBlock(desk, Blocks.LECTERN.defaultBlockState(), 2);
        Dreams.configure(player, false);
        Dreams.built(player, site, 0);
        h.assertTrue(!Dreams.read(player).fulfilled(), "Disabled dream progressed");
        Dreams.configure(player, true);
        Dreams.check(player, Dreams.read(player));
        h.assertTrue(Dreams.read(player).fulfilled() && Dreams.answer(player, Dreams.QUESTION).contains(corner.toShortString()),
                "The finished library and its location were not remembered");
        h.assertTrue(Dreams.read(player).hearts() == 0, "The gift is still pending");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void dreamQuestionsAndSwitchRespectTheServerJournal(GameTestHelper h) {
        var player = h.makeMockServerPlayerInLevel();
        var question = CompanionLocalCommands.route("Олег, о чём ты мечтаешь?", "Олег");
        h.assertTrue(Dreams.QUESTION.equals(question) && !CompanionPlanCodec.ACTIONS.contains(question), "Local question only");
        h.assertTrue(Dreams.QUESTION.equals(CompanionLocalCommands.route("О чём ты мечтаешь, Миша?", "Миша")), "Trailing address");
        h.assertTrue(!Dreams.QUESTION.equals(CompanionLocalCommands.route("О чём ты мечтаешь и построй дом", "Олег")),
                "Keep compound requests intact");
        Dreams.configure(player, false);
        h.assertTrue(Dreams.answer(player, question).contains("выключены") && Dreams.read(player).active() == null, "Off at entry");
        Dreams.configure(player, true);
        h.assertTrue(Dreams.answer(player, question).contains("библиотеку"), "Oleg remembers his first project");
        var help = CompanionLocalCommands.route("Что нужно для твоей мечты?", "Олег");
        var hint = Dreams.answer(player, help);
        h.assertTrue((Dreams.QUESTION + " help").equals(help) && hint.contains("Будь самостоятельным"), "Missing reading room advice: " + hint);
        boolean joint = dev.aicompanion.entity.CompanionVillageBuildings.find("библиотека") != null;
        h.assertTrue(hint.contains("Построй библиотеку") == joint && hint.contains("66 книжных полок") == joint,
                "Only advertise a joint project in the catalogue: " + hint);
        Dreams.configure(player, false);
        h.assertTrue(!Dreams.enabled(player), "No progress while disabled");
        Dreams.configure(player, true);
        h.assertTrue(Dreams.read(player).active() == Dream.LIBRARIAN, "Keep the active project");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void aPausedDreamSurvivesRespawnAndStaysWithItsOwner(GameTestHelper h) {
        var original = h.makeMockServerPlayerInLevel();
        Dreams.configure(original, true);
        original.getPersistentData().getCompound("aicompanion:dreams").putString("active", Dream.ARCHITECT.id());
        Dreams.configure(original, false);
        var clone = h.makeMockServerPlayerInLevel();
        CompanionEvents.onClone(new PlayerEvent.Clone(clone, original, true));
        h.assertTrue(!Dreams.enabled(clone) && Dreams.read(clone).active() == Dream.ARCHITECT, "Lost the paused dream on respawn");
        Dreams.configure(clone, true);
        h.assertTrue(Dreams.answer(clone, Dreams.QUESTION).contains("над облаками"), "Resuming restarted the journal");
        if (DreamWorkshop.plan(DreamProject.CITY).pieces().isEmpty())
            h.assertTrue(!Dreams.answer(clone, Dreams.QUESTION).contains("Будь самостоятельным"), "Promised an unavailable project");
        h.assertTrue(!Dreams.enabled(original), "Resuming modified the original player");
        var other = h.makeMockServerPlayerInLevel();
        Dreams.configure(other, true);
        h.assertTrue(Dreams.read(other).active() == Dream.LIBRARIAN, "Another player inherited the dream");
        h.succeed();
    }

    /** Every project keeps its dream, wish, help text and journal round trip, and every dream names a project or none. */
    @GameTest(template = "empty")
    public static void everyDreamProjectKeepsItsTextsAndJournal(GameTestHelper h) {
        var expected = Map.of(
                DreamProject.LIBRARY, new ExpectedDream(Dream.LIBRARIAN, "построить огромную библиотеку",
                        "Для большой библиотеки нужны 66 книжных полок, кафедра, стекло и дерево."),
                DreamProject.CITY, new ExpectedDream(Dream.ARCHITECT, "построить город над облаками",
                        "Выбери площадку в обычном мире на Y от 200. После стройки убери опору под островами и мостами."),
                DreamProject.RESERVE, new ExpectedDream(Dream.NATURALIST, "создать заповедник с двумя просторными лугами",
                        "На каждом лугу оставь траву и мелкий пруд. Приведи по паре коров, овец, свиней и кур. Закрой калитки."),
                DreamProject.KINGDOM, new ExpectedDream(Dream.KING, "основать собственное королевство",
                        "В крепости есть две кровати. Помоги двум взрослым жителям поселиться внутри стен."));
        h.assertTrue(DreamProject.of(null) == null, "An absent dream got a project");
        h.assertTrue(expected.size() == DreamProject.values().length, "A project is missing from the expectations");
        var player = h.makeMockServerPlayerInLevel();
        Dreams.configure(player, true);
        for (DreamProject project : DreamProject.values()) {
            var facts = expected.get(project);
            h.assertTrue(facts != null && project.dream == facts.dream(), "The project is bound to the wrong dream: " + project);
            h.assertTrue(DreamProject.of(project.dream) == project, "The dream does not lead back to its project: " + project);
            h.assertTrue(facts.wish().equals(project.dream.wish()), "The wish text changed for " + project + ": " + project.dream.wish());
            h.assertTrue(facts.help().equals(project.help), "The help text changed for " + project + ": " + project.help);
            var active = new CompoundTag();
            active.putString("active", project.dream.id());
            var journal = DreamJournal.read(active);
            h.assertTrue(journal.active() == project.dream && DreamJournal.read(journal.save()).active() == project.dream,
                    "The journal lost " + project.dream.id());
            player.getPersistentData().getCompound(DREAMS_NBT).putString("active", project.dream.id());
            h.assertTrue(Dreams.read(player).active() == project.dream, "The player journal did not keep " + project.dream.id());
            h.assertTrue(Dreams.answer(player, Dreams.QUESTION).contains(facts.wish()), "The answer lost the wish of " + project);
            h.assertTrue(Dreams.answer(player, Dreams.QUESTION + " help").contains(facts.help()), "The answer lost the help of " + project);
        }
        for (Dream dream : Dream.values()) {
            h.assertTrue(dream.id().equals(dream.name().toLowerCase(java.util.Locale.ROOT)), "The dream id is not its name: " + dream);
            h.assertTrue(dream.wish() != null && !dream.wish().isBlank(), "A dream has no wish: " + dream);
            boolean listed = expected.values().stream().anyMatch(facts -> facts.dream() == dream);
            h.assertTrue(listed == (DreamProject.of(dream) != null), "A dream and its project disagree: " + dream);
        }
        h.succeed();
    }

    /** All nine dream questions survive punctuation, spaces, an address and stay whole in a compound request. */
    @GameTest(template = "empty")
    public static void everyDreamQuestionHandlesPunctuationAddressAndNegatives(GameTestHelper h) {
        var questions = List.of(
                new Question("о чём ты мечтаешь", Dreams.QUESTION),
                new Question("о чем мечтаешь", Dreams.QUESTION),
                new Question("какая у тебя мечта", Dreams.QUESTION),
                new Question("расскажи о своей мечте", Dreams.QUESTION),
                new Question("как продвигается твоя мечта", Dreams.QUESTION),
                new Question("как там твоя мечта", Dreams.QUESTION),
                new Question("чем помочь с мечтой", Dreams.QUESTION + " help"),
                new Question("как помочь с твоей мечтой", Dreams.QUESTION + " help"),
                new Question("что нужно для твоей мечты", Dreams.QUESTION + " help"));
        for (var question : questions) {
            for (String suffix : List.of("", "?", "!", ".", "…", "?!", " ?! ", "?!...")) {
                String said = question.text() + suffix;
                h.assertTrue(question.command().equals(route(said)), "«" + said + "» went to " + route(said));
                h.assertTrue(question.command().equals(route("  " + said + "  ")), "Spaces changed «" + said + "»: " + route(said));
                h.assertTrue(question.command().equals(route("Олег, " + said, "Олег")), "Leading address changed «" + said + "»: " + route(said));
                h.assertTrue(question.command().equals(route(said.strip() + ", Миша", "Миша")), "Trailing address changed «" + said + "»: " + route(said));
            }
            String compound = route(question.text() + " и построй дом");
            h.assertTrue(compound == null || !compound.startsWith(Dreams.QUESTION), "A compound request was swallowed: " + compound);
        }
        for (String neighbour : List.of("я мечтаю о доме", "какая у тебя мечта о путешествии", "помоги с мечтой друга",
                "расскажи сказку о мечте", "как там твоя собака", "что нужно для супа")) {
            String command = route(neighbour);
            h.assertTrue(command == null || !command.startsWith(Dreams.QUESTION), "A neighbour was swallowed: " + neighbour + " -> " + command);
        }
        h.succeed();
    }

    /** Missing, empty and unknown journals read as no dream, and configure repairs only the missing one. */
    @GameTest(template = "empty")
    public static void journalBoundariesAndTheRecoveryPolicyAreStable(GameTestHelper h) {
        var empty = new CompoundTag();
        var emptyJournal = DreamJournal.read(empty);
        h.assertTrue(emptyJournal.active() == null && !emptyJournal.save().contains("active"), "An empty journal kept an active dream");
        h.assertTrue(DreamJournal.read(emptyJournal.save()).active() == null, "An empty journal read back with a dream");

        var player = h.makeMockServerPlayerInLevel();
        player.getPersistentData().putBoolean(ENABLED_NBT, true);
        h.assertTrue(Dreams.enabled(player) && Dreams.read(player).active() == null, "An enabled owner without a journal got a dream");
        h.assertTrue(JOURNALS_ANSWER.equals(Dreams.answer(player, Dreams.QUESTION)), "A dream without a project answered differently: " + Dreams.answer(player, Dreams.QUESTION));
        Dreams.configure(player, true);
        h.assertTrue(Dreams.read(player).active() == Dream.LIBRARIAN, "An enabled owner without a journal was not repaired to the first project");

        var unknown = new CompoundTag();
        unknown.putString("active", "unknown");
        player.getPersistentData().put(DREAMS_NBT, unknown.copy());
        h.assertTrue(Dreams.read(player).active() == null, "An unknown active dream was accepted");
        h.assertTrue(JOURNALS_ANSWER.equals(Dreams.answer(player, Dreams.QUESTION)), "An unknown dream answered as a project");
        Dreams.configure(player, true);
        h.assertTrue(Dreams.read(player).active() == null, "The recovery policy rewrote an existing broken journal");

        var blank = new CompoundTag();
        blank.putString("active", " ");
        h.assertTrue(DreamJournal.read(blank).active() == null, "A blank active dream was accepted");

        player.getPersistentData().putBoolean(ENABLED_NBT, false);
        player.getPersistentData().remove(DREAMS_NBT);
        h.assertTrue(!Dreams.enabled(player) && Dreams.read(player).active() == null, "A disabled owner with no journal got a dream");
        h.assertTrue(Dreams.answer(player, Dreams.QUESTION).contains("выключены"), "A disabled owner answered as enabled");
        Dreams.configure(player, false);
        h.assertTrue(!Dreams.enabled(player) && Dreams.read(player).active() == null, "A disabled configure created a dream");
        h.succeed();
    }

    private static String route(String phrase) { return route(phrase, "Олег"); }

    private static String route(String phrase, String name) { return CompanionLocalCommands.route(phrase, name); }
}
