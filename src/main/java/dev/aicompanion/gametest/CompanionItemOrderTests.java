package dev.aicompanion.gametest;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.CompanionClientNames;
import dev.aicompanion.client.CompanionNumbers;
import dev.aicompanion.entity.CompanionItemLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * An order for a thing by name is resolved by the game's own registry, never by a list of names here (owner, 24.11: «добудь
 * тыкву» was answered «имени нет в игре»). The names are the game's own Russian lang files, read from real packs exactly as the
 * client's packs are, and a word of the player's own language names the thing whose whole name it is — never a longer name that
 * only starts with it. A bare kind («забор») is the game's own tag, whatever shapes its members' names take.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionItemOrderTests {
    /**
     * The names the router answers by are read from the game's own packs, never injected here: three folder packs — the
     * game's namespace, a mod's own and a second game pack — are served by the real resource manager, exactly as the
     * client's packs are, and every name is the one its own lang/ru_ru.json gives. «Тыкву» and «блок тыквы» are the
     * gourd, «забора» the fences the game's own tag holds, «калитку» the gates. A reader that looks the file up by its
     * bare name finds nothing in these packs, and every Russian word falls back to the en_us name the client shows.
     */
    @GameTest(template = "empty")
    public static void theRussianNamesAreReadFromTheGamesOwnPacks(GameTestHelper h) throws Exception {
        var root = java.nio.file.Files.createTempDirectory("aicompanion-ru");
        try {
            try (MultiPackResourceManager resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                    List.of(ruPack(root, "game", "minecraft", GAME_RU), ruPack(root, "mod", "aicompanion", MOD_RU),
                            ruPack(root, "second", "minecraft", SECOND_RU)))) {
                // Both namespaces and both game packs are read: the file is lang/ru_ru.json of each namespace, and a pack
                // beside the game's own adds its names instead of hiding them.
                var read = CompanionClientNames.russianNames(resources);
                for (String key : List.of("block.minecraft.pumpkin", "entity.aicompanion.companion", "block.minecraft.jungle_fence"))
                    h.assertTrue(read.containsKey(key), "The names of the packs lack " + key + ": " + read.keySet().size() + " read");

                var names = CompanionClientNames.namesFrom(resources);
                h.assertTrue("minecraft:pumpkin".equals(CompanionItemLookup.itemFor("тыкву", names)),
                        "«тыкву» is not the gourd by the packs' own names: " + CompanionItemLookup.itemFor("тыкву", names));
                h.assertTrue(CompanionItemLookup.blockFor("тыквы", names) == null
                                && "minecraft:pumpkin".equals(CompanionItemLookup.itemFor("тыквы", names)),
                        "«блок тыквы» is not the pumpkin: block " + CompanionItemLookup.blockFor("тыквы", names)
                                + ", item " + CompanionItemLookup.itemFor("тыквы", names));
                h.assertTrue("#minecraft:fences".equals(CompanionItemLookup.groupFor("забора", names)),
                        "«забора» is not the fences the game's tag holds: " + CompanionItemLookup.groupFor("забора", names));
                h.assertTrue("#minecraft:fence_gates".equals(CompanionItemLookup.groupFor("калитку", names)),
                        "«калитку» is not the game's fence gates: " + CompanionItemLookup.groupFor("калитку", names));
            }
        } finally {
            deleteTree(root);
        }
        h.succeed();
    }

    /**
     * An ask made before the packs carry ru_ru is answered with the name the game shows, and that answer is not kept: the
     * next ask, once a pack that carries the names is there, reads them. A memo that keeps the empty read pins en_us for
     * the rest of the session, and a chat made during a pack reload is exactly that first ask.
     */
    @GameTest(template = "empty")
    public static void anEmptyReadOfTheNamesIsNotKept(GameTestHelper h) throws Exception {
        var root = java.nio.file.Files.createTempDirectory("aicompanion-ru-late");
        try {
            var memo = new CompanionClientNames.Names();
            try (MultiPackResourceManager bare = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                    List.of(ruPack(root, "bare", "minecraft", "{}")))) {
                // The first ask: the pack carries no name yet, so the read gives no reader and the name the game shows answers.
                String first = memo.ask(() -> CompanionClientNames.readerOrNull(CompanionClientNames.russianNames(bare)))
                        .apply(Items.PUMPKIN);
                h.assertTrue("Pumpkin".equals(first), "The empty read did not answer with the name the game shows: " + first);
            }
            try (MultiPackResourceManager late = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                    List.of(ruPack(root, "late", "minecraft", GAME_RU)))) {
                // The second ask, after the pack that carries the names: the same memo reads them.
                String second = memo.ask(() -> CompanionClientNames.readerOrNull(CompanionClientNames.russianNames(late)))
                        .apply(Items.PUMPKIN);
                h.assertTrue("Тыква".equals(second), "The empty read was kept: the next ask still answers «" + second + "»");
                // And the reader is kept once it answers: an ask that gives nothing new still answers by it.
                h.assertTrue("Тыква".equals(memo.ask(() -> null).apply(Items.PUMPKIN)), "The reader of the names was not kept");
            }
        } finally {
            deleteTree(root);
        }
        h.succeed();
    }

    /**
     * The forms a Russian word takes name the same thing: «тыкву», «тыквы», «тыквой» are the gourd, never its seeds — the
     * whole name said is the thing said, so «Семена тыквы» is named only when the seeds are asked for. «Забора» is the
     * fence and «калитку» the game's gate.
     */
    @GameTest(template = "empty")
    public static void everyFormOfTheWordNamesTheThing(GameTestHelper h) {
        for (String phrase : List.of("тыкву", "тыквы", "тыквой"))
            h.assertTrue("minecraft:pumpkin".equals(CompanionItemLookup.itemFor(phrase, RU)),
                    "«" + phrase + "» is not the gourd: " + CompanionItemLookup.itemFor(phrase, RU));
        h.assertTrue("minecraft:pumpkin_seeds".equals(CompanionItemLookup.itemFor("семена тыквы", RU)),
                "The seeds are not named by their own whole name: " + CompanionItemLookup.itemFor("семена тыквы", RU));
        h.assertTrue("minecraft:carved_pumpkin".equals(CompanionItemLookup.itemFor("вырезанную тыкву", RU)),
                "The carved pumpkin is not named by its own whole name: " + CompanionItemLookup.itemFor("вырезанную тыкву", RU));
        h.assertTrue("#minecraft:fences".equals(CompanionItemLookup.groupFor("забора", RU)),
                "«забора» is not the fences: " + CompanionItemLookup.groupFor("забора", RU));
        h.succeed();
    }

    /**
     * A bare kind is the game's own group, whatever shapes its names take («Дубовый забор» beside «Забор из тёмного дуба»),
     * so any member of the kind answers — the fence and the gate alike, and «калитка» for the gate the game calls «ворота».
     * A species said by name stays that species.
     */
    @GameTest(template = "empty")
    public static void aBareKindIsTheGamesOwnGroup(GameTestHelper h) {
        for (String phrase : List.of("забор", "заборы"))
            h.assertTrue("#minecraft:fences".equals(CompanionItemLookup.groupFor(phrase, RU)),
                    "«" + phrase + "» is not the fences: " + CompanionItemLookup.groupFor(phrase, RU));
        for (String phrase : List.of("калитку", "ворота"))
            h.assertTrue("#minecraft:fence_gates".equals(CompanionItemLookup.groupFor(phrase, RU)),
                    "«" + phrase + "» is not the game's fence gates: " + CompanionItemLookup.groupFor(phrase, RU));
        h.assertTrue("#minecraft:planks".equals(CompanionItemLookup.groupFor("доски", RU)),
                "«доски» are not the planks: " + CompanionItemLookup.groupFor("доски", RU));
        // A species said by name is that species, not its kind.
        h.assertTrue("minecraft:cherry_fence".equals(CompanionItemLookup.itemFor("вишнёвый забор", RU)),
                "«вишнёвый забор» is not the cherry fence: " + CompanionItemLookup.itemFor("вишнёвый забор", RU));
        h.assertTrue("minecraft:oak_fence_gate".equals(CompanionItemLookup.memberFor("дубовую калитку", RU)),
                "«дубовую калитку» is not the oak gate: " + CompanionItemLookup.memberFor("дубовую калитку", RU));
        h.succeed();
    }

    /**
     * «Стак» is a word of its own: «два стака» is 128, «три стопки» 192, and «4 верстака» is four tables, not 256 — the
     * «стак» inside «верстак» is no stack (the owner's live order, 02.12).
     */
    @GameTest(template = "empty")
    public static void theStackWordIsAWordOfItsOwn(GameTestHelper h) {
        h.assertTrue(CompanionNumbers.parse("два стака").count() == 128,
                "«два стака» is not 128: " + CompanionNumbers.parse("два стака").count());
        h.assertTrue(CompanionNumbers.parse("полтора стака").count() == 96,
                "«полтора стака» is not 96: " + CompanionNumbers.parse("полтора стака").count());
        h.assertTrue(CompanionNumbers.parse("три стопки").count() == 192,
                "«три стопки» is not 192: " + CompanionNumbers.parse("три стопки").count());
        var tables = CompanionNumbers.parse("добудь 4 верстака");
        h.assertTrue(tables.count() == 4 && tables.rest().equals("добудь верстака"),
                "«добудь 4 верстака» is not four tables: " + tables.count() + ", «" + tables.rest() + "»");
        h.succeed();
    }

    /** The game's own ru_ru keys of the things named here, as the game's own lang file gives them. */
    private static final String GAME_RU = """
            {"block.minecraft.pumpkin":"Тыква",
             "block.minecraft.carved_pumpkin":"Вырезанная тыква",
             "item.minecraft.pumpkin_seeds":"Семена тыквы",
             "item.minecraft.pumpkin_pie":"Тыквенный пирог",
             "block.minecraft.oak_fence":"Дубовый забор",
             "block.minecraft.spruce_fence":"Еловый забор",
             "block.minecraft.dark_oak_fence":"Забор из тёмного дуба",
             "block.minecraft.cherry_fence":"Вишнёвый забор",
             "block.minecraft.bamboo_fence":"Бамбуковый забор",
             "block.minecraft.oak_fence_gate":"Дубовые ворота",
             "block.minecraft.spruce_fence_gate":"Еловые ворота",
             "block.minecraft.dark_oak_fence_gate":"Ворота из тёмного дуба"}""";

    /** A mod's own namespace: its names stand beside the game's, as the mod's own lang file gives them. */
    private static final String MOD_RU = """
            {"entity.aicompanion.companion":"Компаньон",
             "item.aicompanion.guitar":"Гитара Олега"}""";

    /** A second game pack beside the game's own: its fence is a member of the same kind, and its name must not be lost. */
    private static final String SECOND_RU = """
            {"block.minecraft.jungle_fence":"Забор из тропического дерева"}""";

    /** A real folder pack holding one namespace's lang/ru_ru.json, as the game's own packs hold it. */
    private static PackResources ruPack(java.nio.file.Path root, String id, String namespace, String json) throws java.io.IOException {
        var pack = root.resolve(id);
        var lang = pack.resolve("assets").resolve(namespace).resolve("lang").resolve("ru_ru.json");
        java.nio.file.Files.createDirectories(lang.getParent());
        java.nio.file.Files.writeString(lang, json, java.nio.charset.StandardCharsets.UTF_8);
        java.nio.file.Files.writeString(pack.resolve("pack.mcmeta"),
                "{\"pack\":{\"pack_format\":15,\"description\":\"" + id + "\"}}", java.nio.charset.StandardCharsets.UTF_8);
        return new PathPackResources(new PackLocationInfo(id, Component.literal(id), PackSource.BUILT_IN, java.util.Optional.empty()), pack);
    }

    /** Removes the packs a row wrote, so a run leaves nothing behind. */
    private static void deleteTree(java.nio.file.Path root) {
        try (var walk = java.nio.file.Files.walk(root)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try { java.nio.file.Files.deleteIfExists(path); } catch (java.io.IOException ignored) { }
            });
        } catch (java.io.IOException ignored) { }
    }

    /**
     * The names a Russian client shows, hand-picked here because the GameTest server runs en_us. They stand in for the
     * player's language: the resolver is the same one the client runs, only the names come from here. A kind is listed by
     * the shapes the game's own ru_ru gives it («Дубовый забор» beside «Забор из тёмного дуба»), so the group rule is
     * tried on the real thing, and «Семена тыквы» is here so the gourd's own forms cannot be read as its seeds.
     */
    private static final Map<String, String> RU_NAMES = Map.ofEntries(
            Map.entry("pumpkin", "Тыква"),
            Map.entry("carved_pumpkin", "Вырезанная тыква"),
            Map.entry("pumpkin_seeds", "Семена тыквы"),
            Map.entry("pumpkin_pie", "Тыквенный пирог"),
            Map.entry("lapis_block", "Лазуритовый блок"),
            Map.entry("lapis_lazuli", "Лазурит"),
            Map.entry("gold_block", "Золотой блок"),
            Map.entry("cobblestone", "Булыжник"),
            Map.entry("glass", "Стекло"),
            Map.entry("white_wool", "Белая шерсть"),
            Map.entry("poppy", "Мак"),
            Map.entry("barrel", "Бочка"),
            Map.entry("oak_planks", "Дубовые доски"),
            Map.entry("spruce_planks", "Еловые доски"),
            Map.entry("birch_planks", "Берёзовые доски"),
            Map.entry("oak_fence", "Дубовый забор"),
            Map.entry("spruce_fence", "Еловый забор"),
            Map.entry("cherry_fence", "Вишнёвый забор"),
            Map.entry("dark_oak_fence", "Забор из тёмного дуба"),
            Map.entry("bamboo_fence", "Бамбуковый забор"),
            Map.entry("oak_fence_gate", "Дубовые ворота"),
            Map.entry("spruce_fence_gate", "Еловые ворота"),
            Map.entry("cherry_fence_gate", "Вишнёвые ворота"),
            Map.entry("dark_oak_fence_gate", "Ворота из тёмного дуба"),
            Map.entry("porkchop", "Свинина"),
            Map.entry("obsidian", "Обсидиан"),
            Map.entry("iron_ore", "Железная руда"),
            Map.entry("water_bucket", "Ведро воды"));

    private static final Function<Item, String> RU = CompanionItemOrderTests::russianName;

    private static String russianName(Item item) {
        String name = RU_NAMES.get(BuiltInRegistries.ITEM.getKey(item).getPath());
        return name != null ? name : new ItemStack(item).getHoverName().getString();
    }
}
