package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

/**
 * What lies on the ground near the companion, by the thing the player named: an item of the game's own registry, a group
 * of it (any log, any plank, any bucket, any wool) or every drop at once («всё»). Nothing here is a list of items: a
 * group is the item's own tag, so a log or a bucket of a mod is that group too. A named drop is called by its id and
 * the client says the name the game shows for it in the player's language, so a modded thing is named by its own lang
 * file as well. A meaning also names the work to fall back on when nothing of it lies around; where the registry gives
 * no work to fall back on, the honest answer is all there is.
 *
 * The lines the player reads are Russian; the item names inside them come from the game, not from a table here.
 */
public final class CompanionPickUp {
    private CompanionPickUp() { }

    /** «всё»: any drop lying around, taken by «подбери всё» or a bare «подбери». */
    public static final String ANY_ITEM = "minecraft:any";
    /** «Забери свои вещи»: what fell where he died, and with nothing left there whatever lies around. */
    public static final String OWN_THINGS = "minecraft:own";
    /** «всё, кроме …»: {@link #ANY_ITEM}, this mark and the ids of what is left lying, with commas between them. */
    public static final String EXCEPT = "!";
    /** On a drop such an order named: it is left lying when he passes too, until an order takes it. */
    static final String LEFT = "aicompanion:left_lying";
    /** When a drop he could not reach was given up (game time): the planner does not count it again for a while. */
    private static final String UNREACHED = "aicompanion:unreached";
    private static final int UNREACHED_TICKS = 20 * 120;
    /** The planner's «пустое ведро»: exactly an empty bucket, never the full one of the player's that «ведро» also means. */
    public static final String EMPTY_BUCKET = "aicompanion:empty_bucket";
    private static final Meaning EMPTY = new Meaning("пустое ведро", "пустое ведро", "пустого ведра", stack -> stack.is(Items.BUCKET), null, null, 0, "");

    /**
     * A named meaning: what counts as it, how to call it in the three cases the lines need («предмет «…» лежит»,
     * «подобрал предмет «…»», «нет предмета «…»»), and the work that gets it when nothing of it lies near.
     */
    public record Meaning(String name, String accusative, String genitive, Predicate<ItemStack> matches,
                   String fallbackAction, String fallbackItem, int fallbackCount, String fallbackNote, boolean leaving) {
        Meaning(String name, String accusative, String genitive, Predicate<ItemStack> matches,
                String fallbackAction, String fallbackItem, int fallbackCount, String fallbackNote) {
            this(name, accusative, genitive, matches, fallbackAction, fallbackItem, fallbackCount, fallbackNote, false);
        }
        public boolean is(ItemStack stack) { return !stack.isEmpty() && matches.test(stack); }
    }

    /** A drop lying here, as the model's list: its id, the name the game shows for it and how many lie there. */
    public record Drop(String id, String name, int count) { }

    /** How long the order walks to a drop before it says so; the pickup chase gives up on its own sooner. */
    static final int ORDER_TICKS = 20 * 60;
    /** How far around him the ground is scanned, as the setting allows it. */
    static final int MIN_RADIUS = 4;
    static final int MAX_RADIUS = 32;
    /** The count the phrase route gives when the player named no number: the fallback then asks for its own amount. */
    static final int ALL_AT_ONCE = 64;
    /** What a fallback gather asks for when the player named no number. */
    private static final int GATHER_COUNT = 8;
    private static final int WOOD_COUNT = 16;
    private static final int FLINT_COUNT = 2;

    /** «Всё, что лежит»: every drop, in one order. */
    private static final Meaning ANY = new Meaning("вещи", "вещи", "вещей", stack -> true, null, null, 0, "");
    private static final Meaning OWN = new Meaning("свои вещи", "свои вещи", "моих вещей", stack -> true, null, null, 0, "");

    /** «Стрелы»: every kind of arrow, lying as an item or stuck in a block (CompanionStuckArrows). */
    private static final Meaning ARROWS = new Meaning("стрелы", "стрелы", "стрел", stack -> stack.is(ItemTags.ARROWS), null, null, 0, "");

    /**
     * A group of the registry's own tags: what the player means by «брёвна», «доски», «шерсть», «камень», «земля»,
     * «песок» or «ведро». The tag is the whole meaning, so the same word takes a modded log or bucket as well.
     */
    private record Group(TagKey<Item> tag, Item base, String name, String accusative, String genitive,
                         String action, String item, int count, String note) { }

    private static final List<Group> GROUPS = List.of(
            new Group(ItemTags.LOGS, null, "брёвна", "брёвна", "брёвен", "gather_wood", "", WOOD_COUNT, "Пойду за деревом."),
            new Group(ItemTags.PLANKS, null, "доски", "доски", "досок", "gather_wood", "", WOOD_COUNT, "Пойду за деревом."),
            new Group(ItemTags.WOOL, null, "шерсть", "шерсть", "шерсти", "hunt_animals", "minecraft:sheep", 1, "Иду охотиться."),
            // «Камень» is the stone block itself and what a stone tool is made of; both are one meaning to a player.
            new Group(ItemTags.STONE_TOOL_MATERIALS, Items.STONE, "камень", "камень", "камня", "gather_stone", "", GATHER_COUNT, "Пойду за камнем."),
            new Group(ItemTags.DIRT, null, "земля", "землю", "земли", "gather_dirt", "", GATHER_COUNT, "Накопаю земли."),
            new Group(ItemTags.SAND, null, "песок", "песок", "песка", "gather_loose", "minecraft:sand", GATHER_COUNT, "Возьму лопату."),
            new Group(Tags.Items.BUCKETS, null, "ведро", "ведро", "ведра", null, null, 0, ""));

    /** The meaning of a named item, or null for a name that is no item at all. */
    public static Meaning of(String item) {
        if (item == null) return null;
        String id = item.trim().toLowerCase(Locale.ROOT);
        if (id.isEmpty()) return null;
        if (ANY_ITEM.equals(id) || "any".equals(id) || "all".equals(id) || "minecraft:all".equals(id)) return ANY;
        if (OWN_THINGS.equals(id)) return OWN;
        if (id.startsWith(ANY_ITEM + EXCEPT)) return allBut(id.substring(ANY_ITEM.length() + EXCEPT.length()));
        if (CompanionGame.ANY_MEAT.equals(id)) {
            return new Meaning("мясо", "мясо", "мяса", CompanionPickUp::anyMeat, "hunt_animals", "food", 1, "Иду охотиться.");
        }
        if (EMPTY_BUCKET.equals(id)) return EMPTY;
        Item named = itemObject(id);
        if (named == null) return null;
        if (named == Items.ARROW) return ARROWS;
        Meaning meat = meat(named);
        if (meat != null) return meat;
        Meaning group = group(named);
        if (group != null) return group;
        return single(named);
    }

    /** How many of the things left lying a line names before «и ещё N». */
    private static final int NAMED = 3;

    /** Every drop but the named meanings; null when one of them is no item, so nothing is taken on a guess. */
    private static Meaning allBut(String ids) {
        List<Meaning> left = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        for (String id : ids.split(",")) {
            Meaning meaning = id.contains(EXCEPT) ? null : of(id);
            if (meaning == null || meaning == ANY || meaning == OWN) return null;
            left.add(meaning);
            // «кроме «…»»: the frame word of a single thing («предмета») reads badly in a list.
            if (left.size() <= NAMED) names.append(names.length() == 0 ? ", кроме " : ", ").append(meaning.genitive().replace("предмета ", ""));
        }
        // «Кроме редстоуна» is the dust, the ore, the block, the torch…: the line names the first few.
        if (left.size() > NAMED) names.append(" и ещё ").append(left.size() - NAMED);
        return new Meaning("вещи" + names, "вещи" + names, "вещей" + names, stack -> {
            for (Meaning meaning : left) if (meaning.is(stack)) return false;
            return true;
        }, null, null, 0, "", true);
    }

    /** A meat and its cooked counterpart are one meaning to a player: «курица» is the raw one and the fried one. */
    private static Meaning meat(Item item) {
        String path = key(item);
        Item raw = path.startsWith("cooked_") ? counterpart(item, "") : item;
        Item cooked = path.startsWith("cooked_") ? item : counterpart(item, "cooked_");
        if (raw == null || cooked == null) return null;
        var game = CompanionGame.Kind.of(BuiltInRegistries.ITEM.getKey(raw).toString());
        String fallback = game == null ? null : "minecraft:" + game.key;
        return new Meaning(name(raw), accusative(raw), genitive(raw), stack -> stack.is(raw) || stack.is(cooked),
                fallback == null ? null : "hunt_animals", fallback, 1, fallback == null ? "" : "Иду охотиться.");
    }

    /** The tag group the item belongs to, or null for one that is only itself. */
    private static Meaning group(Item item) {
        ItemStack stack = new ItemStack(item);
        for (Group group : GROUPS) {
            if (group.base() == item || stack.is(group.tag())) {
                return new Meaning(group.name(), group.accusative(), group.genitive(),
                        drop -> group.base() != null && drop.is(group.base()) || drop.is(group.tag()),
                        group.action(), group.item(), group.count(), group.note());
            }
        }
        return null;
    }

    /**
     * A thing that is only itself; a shovel's loose drop still names the work that gets it when none lies near. A word
     * that names the plainest form of a thing names every form of it («железо» is the ore, the raw drop, the ingot and
     * the block); a word that names one form is that form alone («угольный блок» is no loose coal, «светящийся
     * чернильный мешок» no plain ink sac).
     */
    private static Meaning single(Item item) {
        if (item == Items.GRAVEL) return new Meaning(name(item), accusative(item), genitive(item),
                stack -> stack.is(Items.GRAVEL), "gather_loose", "minecraft:gravel", GATHER_COUNT, "Возьму лопату.");
        if (item == Items.FLINT) return new Meaning(name(item), accusative(item), genitive(item),
                stack -> stack.is(Items.FLINT), "gather_loose", "minecraft:flint", FLINT_COUNT, "Возьму лопату.");
        List<Item> family = family(item);
        if (item != plainest(family)) return new Meaning(name(item), accusative(item), genitive(item),
                stack -> stack.is(item), null, null, 0, "");
        return new Meaning(name(item), accusative(item), genitive(item), stack -> {
            for (Item member : family) if (stack.is(member)) return true;
            return false;
        }, null, null, 0, "");
    }

    /** The affixes the game builds another form of the same thing with: «глубинносланцевая руда», «сырое железо», «слиток». */
    private static final List<String> FORM_PREFIXES = List.of("deepslate_", "nether_", "raw_", "glow_");
    private static final List<String> FORM_SUFFIXES = List.of("_ore", "_ingot", "_block", "_lazuli");
    /**
     * The materials the game builds a nether or a glowing form of: «незерское золото» is gold and «светящийся чернильный
     * мешок» is ink. «Незерский кирпич» is no brick and «светящаяся рамка» no frame, so those prefixes are stripped only
     * here.
     */
    private static final List<String> NETHER_GLOW_MATERIALS = List.of("iron", "gold", "copper", "quartz", "ink_sac");

    /**
     * The plainest form of the thing: the shortest id of its family that is not itself built from a form suffix — the raw
     * drop «рудное железо» is the word «железо», while the ore is «железная руда». Lapis lazuli is the exception to the
     * suffix rule: the game builds its own forms on top of «lapis_lazuli», so «лазурит» is that drop and not an affixed
     * form of it. Only a word that names this form names the whole family; a word naming «угольный блок» or
     * «глубинносланцевая руда» is that one thing. A family with no such member at all is no family: each of its forms is
     * itself alone, so «незеритовый слиток» is the ingot and not the block, though the two ids tie in length and the tie
     * used to fall to registry order.
     */
    private static Item plainest(List<Item> family) {
        Item plainest = null;
        for (Item member : family) {
            if (hasFormSuffix(key(member)) && !key(member).endsWith("_lazuli")) continue;
            if (plainest == null || key(member).length() < key(plainest).length()) plainest = member;
        }
        return plainest;
    }

    /**
     * Every form of the thing the game holds: «железо» is the ore, the raw drop, the ingot and the block, «чернила» both
     * ink sacs. A form is built from the same base id by the game's own affixes, so the family is every item with that
     * base — a mod's own ore, raw drop, ingot and block count the same way.
     */
    private static List<Item> family(Item item) {
        String base = base(key(item));
        List<Item> family = new ArrayList<>();
        for (Item other : BuiltInRegistries.ITEM) {
            if (other != Items.AIR && base.equals(base(key(other)))) family.add(other);
        }
        return family;
    }

    /** The id without the affixes of a form: «raw_iron_block» and «iron_ore» are both «iron». */
    private static String base(String path) {
        String base = path;
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String prefix : FORM_PREFIXES) {
                if (base.startsWith(prefix) && base.length() > prefix.length()
                        && anotherForm(prefix, base.substring(prefix.length()))) {
                    base = base.substring(prefix.length());
                    changed = true;
                }
            }
            for (String suffix : FORM_SUFFIXES) {
                if (base.endsWith(suffix) && base.length() > suffix.length()) {
                    base = base.substring(0, base.length() - suffix.length());
                    changed = true;
                }
            }
        }
        return base;
    }

    /**
     * Whether a prefix really builds another form of the same thing: «nether_gold_ore» is gold and «glow_ink_sac» is ink,
     * while «nether_brick» is no brick and «glow_item_frame» no frame; deepslate is another stone of an ore, not of
     * «brick_slab».
     */
    private static boolean anotherForm(String prefix, String rest) {
        if ("deepslate_".equals(prefix)) return hasFormSuffix(rest);
        if ("nether_".equals(prefix) || "glow_".equals(prefix)) {
            for (String material : NETHER_GLOW_MATERIALS) {
                if (rest.equals(material) || rest.startsWith(material + "_")) return true;
            }
            return false;
        }
        return true;
    }

    /** Whether the id is built from a form suffix: «iron_ore» and «coal_block» are, «brick» and «raw_iron» are not. */
    private static boolean hasFormSuffix(String path) {
        for (String suffix : FORM_SUFFIXES) if (path.endsWith(suffix) && path.length() > suffix.length()) return true;
        return false;
    }

    /**
     * «Всё, кроме лазурита» has begun: the lapis within the radius is marked, or he would take it in passing on the way
     * to the rest. What a walk back for lost belongings takes by passing is not marked.
     */
    static void leave(ServerLevel level, BlockPos center, int radius, Meaning meaning) {
        if (!meaning.leaving()) return;
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(radius))) {
            var data = drop.getPersistentData();
            if (meaning.is(drop.getItem()) || data.hasUUID(CompanionBag.BELONGINGS) || data.hasUUID(CompanionBag.BELONGINGS_SPOT)
                    || data.getBoolean(CompanionPlayersThings.MARK)) continue;
            data.putBoolean(LEFT, true);
        }
    }

    /**
     * The drops of that meaning lying within the radius, nearest first: in water, on a ledge or at another height all
     * count, a gift handed to the player and a stack aimed at somebody else do not.
     */
    static List<ItemEntity> find(ServerLevel level, BlockPos center, int radius, Meaning meaning, int limit, java.util.UUID playerId) {
        List<ItemEntity> found = new ArrayList<>();
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(radius))) {
            if (!within(drop, center, radius) || !pickable(drop, playerId, meaning != ANY && !meaning.leaving()) || !meaning.is(drop.getItem())) continue;
            found.add(drop);
        }
        found.sort(Comparator.comparingDouble(drop -> drop.distanceToSqr(center.getCenter())));
        return found.size() > limit ? new ArrayList<>(found.subList(0, limit)) : found;
    }

    /**
     * The empty buckets the planner may count: within the radius a pick_up searches, not given up as out of reach (the plan then
     * makes one). Reach carries the count; no walk is planned apart from the pick_up itself.
     */
    static CompanionObsidian.Loose emptyBuckets(CompanionEntity c, ServerLevel level) {
        long now = level.getGameTime();
        int count = 0;
        for (ItemEntity drop : find(level, c.blockPosition(), c.pickUpRadius(), EMPTY, ALL_AT_ONCE, c.getOwnerId())) {
            long given = drop.getPersistentData().getLong(UNREACHED);
            if (given == 0 || now - given > UNREACHED_TICKS) count += drop.getItem().getCount();
        }
        return new CompanionObsidian.Loose(count, 0, false);
    }

    /**
     * How many of this item lie on the ground about a point, as the order's own pickup would take them: the count a drop still
     * waiting holds, asked by a plan before it decides the world has nothing left (the owner, 25.11: the block was gone and its
     * drop lay there, and the order was given up as a failure).
     */
    public static int lying(ServerLevel level, BlockPos center, int radius, String item, java.util.UUID playerId) {
        Meaning meaning = of(item);
        return meaning == null ? 0 : total(find(level, center, radius, meaning, ALL_AT_ONCE, playerId));
    }

    /**
     * How many drops of exactly this item lie about: the plan's own fetch. «Ведро» is a group that also means a full bucket,
     * but an order for a milk bucket must take the empty one and leave the water — the count is of the item, not of the group.
     */
    public static int lyingOf(ServerLevel level, BlockPos center, int radius, String item, java.util.UUID playerId) {
        var id = net.minecraft.resources.ResourceLocation.tryParse(item == null ? "" : item);
        var wanted = id == null ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        if (wanted == null) return 0;
        Meaning exact = new Meaning("предмет", "предмет", "предмета", stack -> stack.is(wanted), null, null, 0, "");
        return total(find(level, center, radius, exact, ALL_AT_ONCE, playerId));
    }

    /** How many items those drops hold: «Лежит рядом: курица (2), но сумка полна.» */
    static int total(List<ItemEntity> drops) {
        int count = 0;
        for (ItemEntity drop : drops) count += drop.getItem().getCount();
        return count;
    }

    /**
     * «Лежит рядом: minecraft:cobblestone (3), minecraft:chicken (1).» — what really lies around, for the honest answer
     * when nothing matched. The radius is the scan's own: the answer never names a drop the order would not have looked
     * at. The ids are the game's; the client says their names in the player's language, so a modded drop is named by its
     * own lang file too.
     */
    static String lying(ServerLevel level, BlockPos center, int radius, java.util.UUID playerId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(center).inflate(radius))) {
            if (!within(drop, center, radius) || !pickable(drop, playerId)) continue;
            counts.merge(id(drop.getItem()), drop.getItem().getCount(), Integer::sum);
        }
        if (counts.isEmpty()) return "Рядом вообще ничего не лежит.";
        StringBuilder line = new StringBuilder("Лежит рядом: ");
        int shown = 0;
        for (var entry : counts.entrySet()) {
            if (shown++ > 0) line.append(", ");
            line.append(entry.getKey()).append(" (").append(entry.getValue()).append(')');
            if (shown == 3) break;
        }
        return line.append('.').toString();
    }

    /**
     * «курица (2), алмаз (1)»: what lies around a point, for the model's game snapshot. Unlike the order's own list this
     * has no player to judge gifts by, so every living drop counts; the names are the game's own in the language of the
     * caller — the client's, so the model reads what the player reads.
     */
    public static String nearby(Level level, Vec3 center, double radius) {
        List<ItemEntity> drops = new ArrayList<>(level.getEntitiesOfClass(ItemEntity.class,
                new AABB(center, center).inflate(radius)));
        drops.sort(Comparator.comparingDouble(drop -> drop.position().distanceToSqr(center)));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (ItemEntity drop : drops) {
            // The box reaches further than the radius at its corners: a drop just outside is outside.
            if (!drop.isAlive() || drop.getItem().isEmpty() || drop.position().distanceToSqr(center) > radius * radius) continue;
            counts.merge(label(drop.getItem()), drop.getItem().getCount(), Integer::sum);
        }
        if (counts.isEmpty()) return "ничего не лежит";
        StringBuilder line = new StringBuilder();
        int shown = 0;
        for (var entry : counts.entrySet()) {
            if (shown++ > 0) line.append(", ");
            line.append(entry.getKey()).append(" (").append(entry.getValue()).append(')');
            if (shown == 6) break;
        }
        return line.toString();
    }

    /**
     * «, на полу рядом=курица (2), алмаз (1)» for the model's snapshot: the companion's own scan radius from the
     * settings, and nothing at all when his ground pickup is switched off — the line must not promise drops he will
     * not take.
     */
    public static String snapshotLine(Level level, Vec3 center, CompanionEntity companion) {
        if (companion != null && !companion.pickUpNearby()) return "";
        double radius = companion == null ? 16.0D : companion.pickUpRadius();
        return ", на полу рядом=" + nearby(level, center, radius);
    }

    /**
     * The drops lying around that the order may take, each with its id and the name the game shows for it: the exact
     * list the model picks from when the player's word is not one the registry answers. A gift, junk he let go and a
     * stack aimed at somebody else are left out, so the model cannot pick what the order would refuse.
     */
    public static List<Drop> drops(Level level, Vec3 center, double radius, java.util.UUID playerId) {
        Map<String, Drop> byId = new LinkedHashMap<>();
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(center, center).inflate(radius))) {
            if (!drop.isAlive() || drop.getItem().isEmpty() || drop.position().distanceToSqr(center) > radius * radius) continue;
            if (!pickable(drop, playerId)) continue;
            String id = id(drop.getItem());
            Drop seen = byId.get(id);
            byId.put(id, new Drop(id, label(drop.getItem()), (seen == null ? 0 : seen.count()) + drop.getItem().getCount()));
        }
        return new ArrayList<>(byId.values());
    }

    /** A drop the order may take: alive, not empty, not a gift, not junk he let go and not aimed at somebody else. */
    static boolean pickable(ItemEntity drop, java.util.UUID playerId) { return pickable(drop, playerId, false); }

    /** {@code named}: the order names the thing, so what he threw out of a full bag is taken back. */
    private static boolean pickable(ItemEntity drop, java.util.UUID playerId, boolean named) {
        if (!drop.isAlive() || drop.getItem().isEmpty()) return false;
        if (drop.getPersistentData().getBoolean("aicompanion:gift")) return false;
        // Junk he let go to free a slot: the loose pickup leaves it, and so does «подбери всё».
        if (drop.getPersistentData().getBoolean(CompanionBag.JUNK) && !(named && drop.getPersistentData().getBoolean(CompanionBag.SPARED))) return false;
        return drop.getTarget() == null || drop.getTarget().equals(playerId);
    }

    /** The radius is a distance, not the reach of the box the entities were asked for: a drop just outside is outside. */
    private static boolean within(ItemEntity drop, BlockPos center, int radius) {
        return drop.position().distanceToSqr(center.getCenter()) <= (double) radius * radius;
    }

    /** What a drop is called in the game: the name its own lang file gives it, custom name and all. */
    private static String label(ItemStack stack) {
        return stack.getHoverName().getString();
    }

    /** Any meat of the game's animals, raw or cooked: «мясо» without a kind of its own. */
    private static boolean anyMeat(ItemStack stack) {
        for (CompanionGame.Kind kind : CompanionGame.Kind.values()) {
            Item cooked = counterpart(kind.meat, "cooked_");
            if (stack.is(kind.meat) || cooked != null && stack.is(cooked)) return true;
        }
        return false;
    }

    /** The id of a thing, in quotes for a line: «minecraft:amethyst_shard», a modded id just the same. */
    private static String name(Item item) {
        return "«" + id(new ItemStack(item)) + "»";
    }

    /** «подобрал предмет «…»»: the frame declines, the name the client puts inside does not. */
    private static String accusative(Item item) {
        return "предмет " + name(item);
    }

    /** «нет предмета «…»». */
    private static String genitive(Item item) {
        return "предмета " + name(item);
    }

    private static String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }

    private static String key(Item item) { return BuiltInRegistries.ITEM.getKey(item).getPath(); }

    /** The item next to this one in its own namespace: a mod's «cooked_…» is next to its raw meat just the same. */
    private static Item counterpart(Item item, String prefix) {
        var key = BuiltInRegistries.ITEM.getKey(item);
        var location = ResourceLocation.fromNamespaceAndPath(key.getNamespace(), prefix + key.getPath());
        return BuiltInRegistries.ITEM.getOptional(location).orElse(null);
    }

    private static Item itemObject(String id) {
        var location = ResourceLocation.tryParse(id.contains(":") ? id : "minecraft:" + id);
        return location == null ? null : BuiltInRegistries.ITEM.getOptional(location).orElse(null);
    }

    /**
     * «Подбери <X>»: what of that meaning lies on the ground around him is walked to and taken by the game's own pickup,
     * in water and at another height too. Nothing of it near: the honest answer names what does lie around, and only
     * then does he take up the usual work (a hunt for meat, a dig for stone and the like). With the setting off he
     * skips the ground and goes straight to that work.
     */
    static CompanionActionResult start(CompanionEntity c, String item, int count) {
        Meaning meaning = of(item);
        if (meaning == null) return CompanionActionResult.failed("Не понял, что подобрать: «" + item + "».");
        if (count < 1 || count > 64) return CompanionActionResult.failed("За раз подбираю от 1 до 64 предметов.");
        if (!(c.level() instanceof ServerLevel level)) return CompanionActionResult.failed("Для подбора нужен загруженный мир.");
        if (meaning == OWN) {
            String fell = c.deathTrip.active() ? "Уже иду за ними." : c.deathTrip.sentFor(stack -> true);
            if (fell != null) return CompanionActionResult.blocked(fell);
            if (find(level, c.blockPosition(), c.pickUpRadius(), ANY, 1, c.getOwnerId()).isEmpty()) return CompanionActionResult.failed("Своих вещей нигде не вижу.");
            return start(c, ANY_ITEM, count);
        }
        // The player in another world asks for what lies there; a hunt or a dig in its place needs an order of its own.
        boolean fallback = meaning.fallbackAction() != null && !CompanionAway.playerElsewhere(c);
        // The order says how much: «подбери 8 брёвен» falls back on 8, the route's 64 («no number») keeps the meaning's own amount.
        int wanted = count < ALL_AT_ONCE ? count : meaning.fallbackCount();
        if (!c.pickUpNearby() && fallback) return c.startWork(meaning.fallbackAction(), meaning.fallbackItem(), wanted);
        var found = find(level, c.blockPosition(), c.pickUpRadius(), meaning, count, c.getOwnerId());
        var room = new ArrayList<ItemEntity>();
        for (ItemEntity drop : found) if (c.loot.hasRoomFor(drop)) room.add(drop);
        if (!room.isEmpty()) {
            CompanionActionResult started = c.startWork("pick_up_nearby", item, count);
            if (started.success()) { c.loot.claim(room); c.stuckArrows.retry(); }
            return started;
        }
        var stuck = CompanionStuckArrows.find(level, c.blockPosition(), c.pickUpRadius(), meaning::is);
        if (stuck.stream().anyMatch(arrow -> c.canStoreDrops(List.of(arrow.getPickupItemStackOrigin())))) {
            CompanionActionResult started = c.startWork("pick_up_nearby", item, count);
            if (started.success()) c.stuckArrows.retry();
            return started;
        }
        if (!found.isEmpty() || !stuck.isEmpty()) {
            // Matching drops lie there, but none of them fits: the bag is full, not the ground empty.
            return CompanionActionResult.failed("Лежит рядом: " + meaning.name() + " (" + (total(found) + stuck.size()) + "), но сумка полна.");
        }
        if (CompanionStuckArrows.onlyUntakeable(level, c.blockPosition(), c.pickUpRadius(), meaning::is))
            return CompanionActionResult.failed("Стрелы тут торчат, но такие игра поднять не даёт.");
        String honest = "Рядом нет " + meaning.genitive() + ". " + lying(level, c.blockPosition(), c.pickUpRadius(), c.getOwnerId());
        if (!fallback) {
            String fell = c.deathTrip.sentFor(meaning::is);
            return fell == null ? CompanionActionResult.failed(honest) : CompanionActionResult.blocked(fell);
        }
        CompanionActionResult taken = c.startWork(meaning.fallbackAction(), meaning.fallbackItem(), wanted);
        if (!taken.success()) return CompanionActionResult.failed(honest);
        // The fallback is the rest of this order, not a refusal of it: the workId is kept so the plan waits for that work,
        // the honest answer stays in the report, and the following steps of the plan still run.
        long workId = c.activeWorkId();
        if (workId <= 0) return CompanionActionResult.failed(honest);
        return c.recordActionResult(CompanionActionResult.accepted(honest + " " + meaning.fallbackNote())
                .withEvidence(new CompanionActionResult.Evidence(workId, meaning.fallbackAction(), meaning.fallbackItem(),
                        wanted, null, null, null)));
    }

    /**
     * pick_up_nearby: the drops of the named meaning were claimed and he walks to them like a player, the game's own
     * pickup taking them. The order ends when the bag gained what was asked or when nothing is left to walk to.
     */
    static void tick(CompanionWork w, ServerLevel level) {
        int gained = carried(w) - w.pickUpBefore;
        // The drops first, then the arrows stuck in blocks, up to the number asked.
        if (!w.owner.hasPendingLoot() && !(gained < w.requestedCount && w.owner.stuckArrows.step(level, arrow -> w.pickUp.is(arrow.getPickupItemStackOrigin())))) {
            int left = left(w, level);
            if (gained == 0 && left == 0) {
                w.finish(false, "Не смог подобрать " + w.pickUp.accusative() + ".");
                return;
            }
            if (gained == 0) giveUp(w, level);
            if (left == 0) {
                w.finish(true, "Подобрал " + w.pickUp.accusative() + " (" + gained + " шт.).");
                return;
            }
            // What is left lying is counted, never hidden behind a bare «не смог подобрать»: the pieces are still there,
            // and the next «подбери» takes them (game 08.11: three pieces in the water, one taken, «Не смог подобрать»).
            String full = fits(w, level) ? "" : ", сумка полна";
            String report = gained > 0 ? "Подобрал " + w.pickUp.accusative() + " (" + gained + " шт.)" : "Не достал " + w.pickUp.accusative();
            w.finish(gained > 0 && gained >= w.requestedCount, report + ", осталось " + left + " шт." + full);
            return;
        }
        if (level.getGameTime() - w.pickUpSince > ORDER_TICKS) {
            giveUp(w, level);
            w.finish(false, "Не успел подобрать " + w.pickUp.accusative() + ".");
            return;
        }
        w.owner.workStatus("Подбираю " + w.pickUp.accusative() + ".");
    }

    /** An empty bucket no way led to is marked, so the next plan of the order makes one instead of asking for it again. */
    private static void giveUp(CompanionWork w, ServerLevel level) {
        if (w.pickUp != EMPTY) return;
        for (ItemEntity drop : find(level, w.owner.blockPosition(), w.owner.pickUpRadius(), EMPTY, ALL_AT_ONCE, w.owner.getOwnerId()))
            drop.getPersistentData().putLong(UNREACHED, level.getGameTime());
    }

    /** Whether any of what is left would still go into the bag. */
    private static boolean fits(CompanionWork w, ServerLevel level) {
        var owner = w.owner;
        return find(level, owner.blockPosition(), owner.pickUpRadius(), w.pickUp, ALL_AT_ONCE, owner.getOwnerId()).stream()
                        .anyMatch(drop -> owner.canStoreDrops(List.of(drop.getItem().copyWithCount(1))))
                || CompanionStuckArrows.find(level, owner.blockPosition(), owner.pickUpRadius(), w.pickUp::is).stream()
                        .anyMatch(arrow -> owner.canStoreDrops(List.of(arrow.getPickupItemStackOrigin())));
    }

    /** What of the meaning still lies within the scan radius: the honest count of what the order left behind. */
    private static int left(CompanionWork w, ServerLevel level) {
        return total(find(level, w.owner.blockPosition(), w.owner.pickUpRadius(), w.pickUp, ALL_AT_ONCE, w.owner.getOwnerId()))
                + CompanionStuckArrows.find(level, w.owner.blockPosition(), w.owner.pickUpRadius(), w.pickUp::is).size();
    }

    /** What the bag holds of the meaning he went for, for the order's own report; the player's own things kept apart count too. */
    static int carried(CompanionWork w) {
        int count = 0;
        for (ItemStack stack : w.items.carriedItems()) if (w.pickUp != null && w.pickUp.is(stack)) count += stack.getCount();
        for (ItemStack stack : w.owner.getArmorSlots()) if (w.pickUp != null && w.pickUp.is(stack)) count += stack.getCount(); // put on as he took it
        for (ItemStack stack : w.owner.playersThings.held()) if (w.pickUp != null && w.pickUp.is(stack)) count += stack.getCount();
        return count;
    }
}
