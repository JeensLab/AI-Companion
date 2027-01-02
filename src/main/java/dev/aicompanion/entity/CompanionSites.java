package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.Structure;

import net.neoforged.neoforge.common.Tags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * A building or a biome an order names («веди в деревню», «веди в пустыню», CompanionCourse): where the nearest one is
 * (CompanionMapSearch or CompanionBiomeSearch, one search an order), the walk there, and «где ближайшая деревня?» with no walk.
 */
public final class CompanionSites {
    /**
     * What he finds so: another building is one more line here. The buildings of the overworld («веди в деревню») are the ones with a
     * word on arrival; the Nether's fortress and the portal home are older and speak their own way.
     */
    enum Site {
        FORTRESS("fortress", "к адской крепости", "Крепость", "Адской крепости", Level.NETHER, key(BuiltinStructures.FORTRESS), 800,
                "Адская крепость — в Незере: сначала нужен портал туда."),
        /** Not on the map: the portal he remembers, the way back he came by («веди к порталу», «домой» in the Nether). */
        PORTAL("portal", "к порталу", "Портал", null, null, null, 0, null),
        VILLAGE("to_village", "в деревню", "Деревня", "деревни", tag(StructureTags.VILLAGE), 1600, "ней", false,
                "Жители уже приготовили изумруды и подозрительные взгляды."),
        VILLAGE_PLAINS("to_village_plains", "в равнинную деревню", "Равнинная деревня", "равнинной деревни", key(BuiltinStructures.VILLAGE_PLAINS), 3200, "ней", false,
                "Равнина, колокол, картошка. Курорт."),
        VILLAGE_DESERT("to_village_desert", "в пустынную деревню", "Пустынная деревня", "пустынной деревни", key(BuiltinStructures.VILLAGE_DESERT), 3200, "ней", false,
                "Песок в сапогах входит в стоимость тура."),
        VILLAGE_SAVANNA("to_village_savanna", "в деревню саванны", "Деревня саванны", "деревни саванны", key(BuiltinStructures.VILLAGE_SAVANNA), 3200, "ней", false,
                "Жарко, рыжо, акация. Жить можно."),
        VILLAGE_SNOWY("to_village_snowy", "в снежную деревню", "Снежная деревня", "снежной деревни", key(BuiltinStructures.VILLAGE_SNOWY), 3200, "ней", false,
                "С наступающим! Только Деда Мороза тут заменяет торговец."),
        VILLAGE_TAIGA("to_village_taiga", "в таёжную деревню", "Таёжная деревня", "таёжной деревни", key(BuiltinStructures.VILLAGE_TAIGA), 3200, "ней", false,
                "Ёлки есть, мандаринов не завезли."),
        SWAMP_HUT("to_swamp_hut", "к хижине ведьмы", "Хижина ведьмы", "хижины ведьмы", key(BuiltinStructures.SWAMP_HUT), 1600, "ней", false,
                "Стучать будешь ты."),
        DESERT_PYRAMID("to_desert_pyramid", "к пустынной пирамиде", "Пустынная пирамида", "пустынной пирамиды", key(BuiltinStructures.DESERT_PYRAMID), 1600, "ней", false,
                "Пол не трогай, он тут с характером."),
        JUNGLE_PYRAMID("to_jungle_pyramid", "к храму в джунглях", "Храм в джунглях", "храма в джунглях", key(BuiltinStructures.JUNGLE_TEMPLE), 1600, "ним", false,
                "Рычаги дёргать только по моей команде, то есть никогда."),
        IGLOO("to_igloo", "к иглу", "Иглу", "иглу", key(BuiltinStructures.IGLOO), 1600, "ним", false,
                "Уютно, и в подвале наверняка что-то скрывают."),
        MANSION("to_mansion", "к особняку", "Лесной особняк", "особняка", key(BuiltinStructures.WOODLAND_MANSION), 3200, "ним", false,
                "Хозяева с топорами, приём по записи."),
        OUTPOST("to_outpost", "к аванпосту", "Аванпост разбойников", "аванпоста", key(BuiltinStructures.PILLAGER_OUTPOST), 1600, "ним", false,
                "Улыбайся и не махай флагом."),
        MONUMENT("to_monument", "к океанскому монументу", "Океанский монумент", "монумента", key(BuiltinStructures.OCEAN_MONUMENT), 1600, "ним", true,
                "Стражи рады гостям примерно никак."),
        SHIPWRECK("to_shipwreck", "к затонувшему кораблю", "Затонувший корабль", "корабля", tag(StructureTags.SHIPWRECK), 1600, "ним", false,
                "Капитан, видимо, тоже шёл за мной."),
        OCEAN_RUIN("to_ocean_ruin", "к подводным руинам", "Подводные руины", "подводных руин", tag(StructureTags.OCEAN_RUIN), 1600, "ними", true,
                "Утопленники уже накрывают на стол."),
        TREASURE("to_treasure", "к кладу", "Зарытый клад", "клада", key(BuiltinStructures.BURIED_TREASURE), 800, "ним", true,
                "Лопата твоя, половина моя."),
        MINESHAFT("to_mineshaft", "к шахте", "Заброшенная шахта", "шахты", tag(StructureTags.MINESHAFT), 800, "ней", true,
                "Пауки уже поставили чайник."),
        TRIAL_CHAMBERS("to_trial_chambers", "к испытательным камерам", "Испытательные камеры", "испытательных камер", key(BuiltinStructures.TRIAL_CHAMBERS), 1600, "ними", true,
                "Я буду тебя морально поддерживать. Отсюда."),
        ANCIENT_CITY("to_ancient_city", "к древнему городу", "Древний город", "древнего города", key(BuiltinStructures.ANCIENT_CITY), 1600, "ним", true,
                "Дальше шёпотом: соседи очень ранимые."),
        TRAIL_RUINS("to_trail_ruins", "к тропе руин", "Тропа руин", "тропы руин", key(BuiltinStructures.TRAIL_RUINS), 1600, "ней", true,
                "Бери кисточку, археолог."),
        RUINED_PORTAL("to_ruined_portal", "к разрушенному порталу", "Разрушенный портал", "разрушенного портала", tag(StructureTags.RUINED_PORTAL), 1600, "ним", false,
                "Ремонт за чей счёт?"),
        STRONGHOLD("to_stronghold", "к крепости Края", "Крепость Края", "крепости Края", key(BuiltinStructures.STRONGHOLD), 1600, "ней", true,
                "Дракон уже нервничает."),
        // Biomes («пойдём в пустыню»), not buildings: searched by CompanionBiomeSearch.
        BIOME_SNOWY("to_biome_snowy", "в снежный биом", "Снежный биом", "снежного биома", "ним",
                b -> b.is(Tags.Biomes.IS_SNOWY) && !b.is(BiomeTags.IS_BEACH), "Шапку не взял? Я тоже."),
        BIOME_JUNGLE("to_biome_jungle", "в джунгли", "Джунгли", "джунглей", "ними", b -> b.is(BiomeTags.IS_JUNGLE), "Бананами пахнет, а бананов не завезли."),
        BIOME_DESERT("to_biome_desert", "в пустыню", "Пустыня", "пустыни", "ней", b -> b.is(Tags.Biomes.IS_DESERT), "Песок, кактусы и ни одного шезлонга."),
        BIOME_SWAMP("to_biome_swamp", "на болото", "Болото", "болота", "ним", b -> b.is(Tags.Biomes.IS_SWAMP), "Носки можно больше не сушить."),
        BIOME_SAVANNA("to_biome_savanna", "в саванну", "Саванна", "саванны", "ней", b -> b.is(BiomeTags.IS_SAVANNA), "Акации растут боком, так и задумано."),
        BIOME_TAIGA("to_biome_taiga", "в тайгу", "Тайга", "тайги", "ней", b -> b.is(BiomeTags.IS_TAIGA), "Ёлок хватит на все праздники."),
        BIOME_MOUNTAINS("to_biome_mountains", "в горы", "Горы", "гор", "ними",
                b -> b.is(BiomeTags.IS_HILL) || b.is(Tags.Biomes.IS_MOUNTAIN) && !b.is(Biomes.MEADOW) && !b.is(Biomes.CHERRY_GROVE),
                "Вниз не смотри. Я уже посмотрел."),
        BIOME_PLAINS("to_biome_plains", "на равнину", "Равнина", "равнины", "ней", b -> b.is(Tags.Biomes.IS_PLAINS), "Видно всё, даже то, чего не хотелось."),
        BIOME_OCEAN("to_biome_ocean", "к океану", "Океан", "океана", "ним", b -> b.is(BiomeTags.IS_OCEAN), "Купаться в доспехах не советую."),
        BIOME_MUSHROOM("to_biome_mushroom", "в грибной биом", "Грибной биом", "грибного биома", "ним", b -> b.is(Tags.Biomes.IS_MUSHROOM),
                "Тут даже коровы в грибах. С земли ничего не ешь."),
        BIOME_CHERRY("to_biome_cherry", "в вишнёвую рощу", "Вишнёвая роща", "вишнёвой рощи", "ней", b -> b.is(Biomes.CHERRY_GROVE),
                "Лепестки падают бесплатно, пользуйся."),
        BIOME_DARK_FOREST("to_biome_dark_forest", "в тёмный лес", "Тёмный лес", "тёмного леса", "ним", b -> b.is(Biomes.DARK_FOREST),
                "Темно как в сундуке. Держись рядом."),
        BIOME_BADLANDS("to_biome_badlands", "в бедлендс", "Бедлендс", "бедлендса", "ним", b -> b.is(BiomeTags.IS_BADLANDS),
                "Горки в полоску: кто-то долго красил."),
        BIOME_HOT("to_biome_hot", "в жаркое место", "Жаркое место", "жаркого места", "ним",
                b -> b.is(Tags.Biomes.IS_DESERT) || b.is(BiomeTags.IS_SAVANNA) || b.is(BiomeTags.IS_BADLANDS), "Жарко. Мороженого не будет."),
        BIOME_WARPED("to_biome_warped", "в искажённый лес", "Искажённый лес", "искажённого леса", "ним", Level.NETHER,
                "Искажённый лес — это в Незере: сначала портал туда.", b -> b.is(Biomes.WARPED_FOREST), "Эндерменам в глаза не смотри."),
        /** Never searched in its own world: the answer is about the portal. */
        END_CITY("to_end_city", "к городу Края", "Город Края", "города Края", key(BuiltinStructures.END_CITY), 0, "ним", false, "");

        /** The item of the order; «к …»; its name as he says it on the way; the same for «… нет»; the answer in another world. */
        final String item, to, name, none, elsewhere;
        final ResourceKey<Level> world;
        final Predicate<Holder<Structure>> match;
        /** So far round (blocks) the map is looked through. */
        final int radius;
        /** «Над ней», «над ним»; under ground or water, so he leads to the place over it; the word on arrival, null for the old ones. */
        final String over, joke;
        final boolean under;
        /** Of a kind of biome, which biomes; null for a building. */
        final Predicate<Holder<Biome>> biome;

        Site(String item, String to, String name, String none, ResourceKey<Level> world, Predicate<Holder<Structure>> match, int radius, String elsewhere) {
            this.item = item; this.to = to; this.name = name; this.none = none; this.world = world; this.match = match; this.radius = radius;
            this.elsewhere = elsewhere; this.over = this.joke = null; this.under = false; this.biome = null;
        }

        Site(String item, String to, String name, String none, Predicate<Holder<Structure>> match, int radius, String over, boolean under, String joke) {
            this.item = item; this.to = to; this.name = name; this.none = Character.toUpperCase(none.charAt(0)) + none.substring(1);
            this.world = Level.OVERWORLD; this.match = match; this.radius = radius; this.over = over; this.under = under; this.joke = joke;
            this.elsewhere = name + " — в верхнем мире: сначала вернись туда через портал."; this.biome = null;
        }

        Site(String item, String to, String name, String none, String over, Predicate<Holder<Biome>> biome, String joke) {
            this(item, to, name, none, over, Level.OVERWORLD, "Этот биом — в верхнем мире: сначала вернись туда через портал.", biome, joke);
        }

        Site(String item, String to, String name, String none, String over, ResourceKey<Level> world, String elsewhere,
                Predicate<Holder<Biome>> biome, String joke) {
            this.item = item; this.to = to; this.name = name; this.none = Character.toUpperCase(none.charAt(0)) + none.substring(1);
            this.world = world; this.match = structure -> false; this.radius = CompanionBiomeSearch.RADIUS; this.over = over;
            this.under = false; this.joke = joke; this.biome = biome; this.elsewhere = elsewhere;
        }

        /** The like biome offered when there is none of this one near; null when there is no like one. */
        Site similar() {
            return this == BIOME_SNOWY ? BIOME_TAIGA : this == BIOME_TAIGA ? BIOME_SNOWY : this == BIOME_DESERT ? BIOME_BADLANDS
                    : this == BIOME_BADLANDS ? BIOME_DESERT : this == BIOME_SAVANNA ? BIOME_PLAINS : this == BIOME_PLAINS ? BIOME_SAVANNA : null;
        }

        /** A building or a biome, led to beside the player. */
        boolean building() { return joke != null; }

        private static Predicate<Holder<Structure>> key(ResourceKey<Structure> key) { return structure -> structure.is(key); }
        private static Predicate<Holder<Structure>> tag(TagKey<Structure> tag) { return structure -> structure.is(tag); }

        static Site of(String item) {
            for (Site site : values()) if (site.item.equals(item)) return site;
            return null;
        }
    }

    /** Every «веди …» a hint of his can name for a building: each has to be a direct command (CompanionHintPhraseTests). */
    public static List<String> ways() { return java.util.Arrays.stream(Site.values()).map(site -> site.to).toList(); }

    /** The nearest one looked for over ticks: on the game's map of buildings, or on the biomes. */
    interface Search {
        /** One tick of reading: null while not done; a result with no pieces when there is none. */
        CompanionMapSearch.Found step(ServerLevel level);
        default boolean here() { return false; }
        default boolean leftUnderfoot() { return false; }
        default CompanionMapSearch.Found similar() { return null; }
    }

    /** «В другую»: the same kind as the last one, not that one. With the kind named: «to_village_other». */
    private static final String OTHER = "to_other", SUFFIX = "_other";

    /** «В деревню» for an item of walk_heading that names a building, else null. */
    static String where(String item) {
        if (OTHER.equals(item)) return "в другую такую же";
        Site site = Site.of(item != null && item.endsWith(SUFFIX) ? item.substring(0, item.length() - SUFFIX.length()) : item);
        return site == null ? null : site.to;
    }

    /** The portal itself is walked to from this near it; short of it by so much he stops, as when he leads to one he built. */
    private static final int LAST_STEPS = 24;
    static final int SHORT_OF = 3;
    /** Come to: this near a piece of it across the ground. That much above or below him is told. */
    static final int BESIDE = 8, LEVEL = 6;
    /** To a place under ground or water he comes right over it: a chest of treasure is one block. */
    private static final int OVER_IT = 2;
    /** In a biome he is come to from no farther off the place picked: a patch of it on the way is not the one led to. */
    private static final int DEEP_IN = 64;
    /** Water wider than this on the straight way is told of once; it is looked for so far. Lava deeper below him is not what stops him. */
    private static final int WIDE = 32, SEEN = 128, DEEP = 8;
    /** The next point of the walk, {ahead, aside}: straight on, then round by the side he goes by, by the other, at last aside and back. Those of a line are asked together. */
    private static final int[][][] WAYS = {{{48, 0}, {44, 20}, {44, -20}}, {{24, 0}, {32, 40}, {20, 20}}, {{32, -40}, {20, -20}}, {{0, 48}, {-24, 40}}, {{0, -48}, {-24, -40}}};
    /** From this line of them on it is no way nearer: over what lies ahead first, if it can be (CompanionCrossing). */
    private static final int ROUND = 3;
    /** So many points without coming nearer, and no way is left. */
    private static final int TRIES = 16;
    /** A point nearer than this to one he has been to is the same; floors are looked for so far above and below him. */
    private static final int APART = 12, HILL = 32;
    /**
     * A walk to a building keeps beside the player: he waits for one farther than LAG, till within REJOIN. Ordered from farther than
     * LAG, he first comes to them, from FETCH at most.
     */
    private static final int LAG = 12, REJOIN = 8, FETCH = 128, WAIT_TICKS = 20 * 60, URGE_PAUSE = 20 * 30, TELL_EVERY = 20 * 45;
    /** Lava is what stopped him if it lies this near on the straight way. */
    private static final int AHEAD = 48;

    private final CompanionCourse course;
    /** The player's switch «Находит постройки», not saved. */
    private boolean on = true;
    /** The building of the walk going on, or null; the boxes of its pieces: null while the map is read, empty when there is none near. */
    Site site;
    List<BoundingBox> pieces;
    /** A GameTest, whose world has no buildings, puts the pieces of its arena here. */
    List<BoundingBox> arena;
    /** And, its arena being loaded whole, names here the columns to count as not loaded. */
    Predicate<BlockPos> unloaded = at -> false;
    /** A GameTest puts the buildings of its arena here, the nearest first: the search that would read the map. */
    List<CompanionMapSearch.Found> found;
    /** A GameTest, whose world is one biome, puts the biomes of its surface here. */
    CompanionBiomeSearch.At biomes;
    /** The player's switch «Водить к постройкам», not saved. */
    boolean leads = true;
    /** The map being read for the walk; the one read for an alternative when none of the kind is near. */
    private Search map;
    private CompanionMapSearch offer;
    /** The biome asked for is all round the player at the order; the like one seen when there is none. */
    private boolean here;
    private CompanionMapSearch.Found like;
    /** The building last led to and the starts «в другую» skips; set while «продолжай» takes a walk up again. */
    private Site last;
    private long lastAt;
    private final Set<Long> skip = new HashSet<>();
    private boolean other;
    boolean resuming;
    /** The question «где деревня?» being read, and what it asked for. */
    private Search question;
    private Site askedSite;
    /** He has been beside the player since the order: from then on the walk leads. */
    private boolean met;
    private long waitingSince = -1, urged = -URGE_PAUSE, told;
    /** The way was said. */
    private boolean said, warned;
    /** The points of the walk since he last came nearer; the side he goes round by, 1 or -1. */
    private final List<BlockPos> been = new ArrayList<>();
    private int side = 1;
    /** The search for the next point: the line of WAYS asked now and its floors. */
    private int group;
    private Map<BlockPos, Integer> asked;
    private boolean waits;
    /** The portal he leads to; no way to it was found from where he stands: round by the points first. */
    private BlockPos portal;
    private boolean noWay;
    /** Up to a portal high over him, where no way on foot leads. */
    final CompanionPortalClimb climb;
    /** A column of this search was not loaded; he stands waiting for such ground; no new look before this time. */
    private boolean unseen, waited;
    private long again;
    /** By the fortress across the ground: on to one of its floors. */
    private final CompanionFortressFoot foot;

    CompanionSites(CompanionCourse course) { this.course = course; climb = new CompanionPortalClimb(course); foot = new CompanionFortressFoot(course); }

    /**
     * A walk he leads is under way: a new walk order takes its place (CompanionHeadingCommands.leavesTheRound). The client
     * asks, and its copy of him has no walk of its own: only the synched flag is true there.
     */
    public static boolean leading(CompanionEntity companion) { return companion.getEntityData().get(CompanionEntity.DATA_LEADING) > 0; }
    public static boolean leadingByBoats(CompanionEntity companion) { return companion.getEntityData().get(CompanionEntity.DATA_LEADING) == 2; }

    public static void setOn(CompanionEntity companion, boolean on) { companion.work.course.sites.on = on; }

    public static void setLeads(CompanionEntity companion, boolean on) { companion.work.course.sites.leads = on; }

    boolean on() { return on; }

    boolean active() { return site != null; }

    /**
     * The walk to a named place. «Пошли домой», «иди к порталу» in the Nether with no mark of that name and no home there is the
     * walk to the portal they came by: the home and the player's marks lie behind it.
     */
    static CompanionActionResult goToPlace(CompanionEntity companion, String name, boolean lead) {
        CompanionActionResult result = goToPlace(companion, name);
        // The way out of the Nether is a walk_heading, which waits for the player of itself.
        if (lead && result.status() == CompanionActionResult.Status.ACCEPTED && companion.workPhase().startsWith("PLACE"))
            companion.work.escort.begin();
        return result;
    }

    static CompanionActionResult goToPlace(CompanionEntity companion, String name) {
        boolean home = name != null && CompanionMarkerNames.isHome(name);
        if (companion.level() instanceof ServerLevel level && level.dimension() == Level.NETHER
                && (home || name != null && name.toLowerCase(Locale.ROOT).contains("портал"))
                && !(home && companion.placeTarget(name).refusal().isEmpty())
                && !(companion.markersEnabled() && companion.getOwnerId() != null && CompanionMarkers.get(level.getServer())
                        .matching(companion.getOwnerId(), name).stream().anyMatch(mark -> mark.dimension().equals(level.dimension()))))
            return companion.startWork("walk_heading", Site.PORTAL.item, 0);
        if (home) companion.portals.leg.leadHome();
        return companion.goToPlace(name);
    }

    /** Begins the walk to the nearest one an item names; null, or why not. */
    String begin(ServerLevel level, String item) {
        boolean again = OTHER.equals(item) || item.endsWith(SUFFIX);
        Site wanted = OTHER.equals(item) ? last : Site.of(again ? item.substring(0, item.length() - SUFFIX.length()) : item);
        if (wanted == null) return "Мы ещё никуда не ходили: скажи, к чему вести.";
        said = warned = false; been.clear(); side = 1; group = 0; asked = null; unseen = waited = false; this.again = 0; pieces = arena; map = null; offer = null; here = false; like = null; portal = null; noWay = false; climb.reset(); foot.reset();
        waitingSince = -1; met = false; told = 0;
        if (wanted == Site.PORTAL) return beginPortal(level);
        String refused = refusal(level, wanted);
        if (refused != null) return refused;
        // What was led to counts for its own kind alone; 0: nothing of it found yet.
        if (wanted != last) lastAt = 0;
        if (again && wanted == last) { if (lastAt != 0) skip.add(lastAt); }
        else if (!(resuming && wanted == last)) skip.clear();
        other = again;
        BlockPos from = course.w.owner.blockPosition();
        var player = course.w.owner.getOwnerPlayer();
        if (wanted.building() && player != null && player.level() == level) from = player.blockPosition();
        if (arena == null) map = look(level, wanted, from, skip, again);
        // Left out for «стоп» and «продолжай» too, which know nothing of «в другую».
        if (map != null && map.leftUnderfoot()) skip.add(from.asLong());
        site = last = wanted;
        return null;
    }

    /** Why this kind of building is not looked for here and now, or null. */
    private String refusal(ServerLevel level, Site wanted) {
        if (arena != null) return null;
        if (wanted == Site.END_CITY) return level.dimension() == Level.END ? "Город Края где-то за пустотой, туда я тебя не проведу: нужны мосты или элитры."
                : "Город Края есть только в Краю — нужен портал. Скажи «веди к крепости Края»: там он и есть.";
        // A GameTest's biomes of the Nether lie in its arena, which is in the overworld.
        if (level.dimension() != wanted.world && !(biomes != null && wanted.world == Level.NETHER)) return wanted.elsewhere;
        if (wanted.building() ? !leads : !on) return "Постройки не ищу: «" + (wanted.building() ? "Водить к постройкам" : "Находит постройки") + "» выключено в настройках.";
        if (found == null && wanted.biome == null && !level.getServer().getWorldData().worldGenOptions().generateStructures()) return "В этом мире построек нет: их отключили, когда его создавали.";
        return null;
    }

    /** Whether the map can lead to the stronghold with no eye of ender. */
    boolean canLead(ServerLevel level) { return refusal(level, Site.STRONGHOLD) == null; }

    private CompanionMapSearch search(ServerLevel level, Set<Site> wanted, BlockPos from) {
        return new CompanionMapSearch(wanted, skip, found).around(level, from);
    }

    private Search look(ServerLevel level, Site wanted, BlockPos from, Set<Long> before, boolean again) {
        if (wanted.biome == null) return new CompanionMapSearch(Set.of(wanted), before, found).around(level, from);
        return new CompanionBiomeSearch(wanted, wanted.similar(), from, before, again,
                biomes(level), level.getMinBuildHeight(), level.getMaxBuildHeight());
    }

    void end() { site = null; pieces = null; map = null; offer = null; portal = null; climb.reset(); foot.reset(); }

    boolean beside() { return active() && site.building(); }

    /** The nearest to the player of the portals he has been by; however far: across the Nether it is the only way home. */
    private String beginPortal(ServerLevel level) {
        // The End has no portal of this kind, and «выйдем к нему» would promise one.
        if (level.dimension() == Level.END) return "Из Края выход — посреди острова, открывается после дракона.";
        var owner = course.w.owner;
        portal = CompanionPortalBuild.known(owner, level, CompanionPortalBuild.center(owner), Integer.MAX_VALUE);
        if (portal == null) return "Не знаю, где тут горящий портал. Выйдем к нему — запомню.";
        while (level.hasChunkAt(portal) && level.getBlockState(portal.below()).is(Blocks.NETHER_PORTAL)) portal = portal.below();
        pieces = List.of(new BoundingBox(portal));
        site = Site.PORTAL;
        return null;
    }

    /** The player knew the way and went through first: the walk after him is CompanionPortals', as when he follows. */
    boolean wentThrough() {
        BlockPos last = portal == null ? null : course.w.owner.portals.lastHere();
        if (last == null || !last.closerThan(portal, 4)) return false;
        course.w.owner.portals.playerWentThrough(portal);
        return true;
    }

    /** By the portal: to it and no further, it takes whoever steps in; true when it took the tick. */
    private boolean portalTick(ServerLevel level) {
        var owner = course.w.owner;
        if (level.hasChunkAt(portal) && !level.getBlockState(portal).is(Blocks.NETHER_PORTAL)) { course.w.finish(false, "Портала там больше нет."); return true; }
        if (!said) {
            said = true;
            int far = (int) Math.round(course.line(portal));
            owner.workStatus("Веду к порталу: " + CompanionWorkItems.blocks(far) + ", направление — " + course.side() + ".");
        }
        if (noWay || owner.social.fightHolds() || far(owner.getX(), owner.getZ()) > LAST_STEPS && !roundAbout(level)) return false;
        // Near the portal and between two rescues too, the player left behind is waited for as on the rest of the walk, with nothing meant meanwhile.
        var player = owner.getOwnerPlayer();
        if (player != null && player.level() == level && course.lags(player.getX(), player.getZ(), course.along())) { owner.movementIntent(null); return false; }
        if (course.waitingSince >= 0) { course.waitingSince = -1; said = false; }
        if (climb.on()) {
            if (climb.arrived()) {
                course.w.route.stop(); climb.stop(); course.w.finish(true, CompanionPortalBuild.LED); return true;
            }
            climb.tick(level);
            course.lastAdvance = level.getGameTime();
            if (climb.ended()) closed(level);
            return true;
        }
        var step = course.w.route.legs(portal, SHORT_OF);
        if (step == CompanionTravel.Step.NEAR) { course.w.route.legsEnd(true); course.w.finish(true, CompanionPortalBuild.LED); }
        else if (step == CompanionTravel.Step.FAILED || climb.wanders(portal)) { course.w.route.legsEnd(false); noWay = !climb.begin(level, portal, false); }
        return true;
    }

    /**
     * The whole way to the portal, found near it, bends farther off than that (from a plateau over it, down by its side): walked to its end all the same.
     * Left there, the walk took him back to over the portal, and so to and fro for four minutes (game 1.01). Not with the player left behind.
     */
    private boolean roundAbout(ServerLevel level) {
        var owner = course.w.owner;
        var player = owner.getOwnerPlayer();
        return !climb.on() && portal.equals(owner.travel().goal()) && owner.travel().wholeWay()
                && (player == null || player.level() != level || !course.lags(player.getX(), player.getZ(), course.along()));
    }

    /** Before the walk's own tick; true when it took the tick: the map is read, there is none, he is there. */
    boolean tick(ServerLevel level) {
        if (portal != null) return portalTick(level);
        var owner = course.w.owner;
        if (offer != null) { offerTick(level); return true; }
        if (pieces == null) { searchTick(level); return true; }
        if (pieces.isEmpty()) { none(level); return true; }
        // The player first: called from afar, he may stand at the place already, and it is the player who is led there.
        if (!met && site.building() && !owner.social.fightHolds() && fetch(level)) return true;
        if (site == Site.FORTRESS && (foot.going() || arrived(level))) {
            var step = foot.tick(level, pieces);
            if (step == CompanionTravel.Step.NEAR) arrive();
            return step != CompanionTravel.Step.FAILED;
        }
        if (arrived(level)) { if (met || !site.building()) arrive(); return true; } // else in a fight: after it
        if (!said) {
            said = true;
            int far = (int) Math.round(course.line(nearest()));
            told = level.getGameTime();
            if (site.building()) line(site.name + " на " + course.side() + "е, примерно " + CompanionWorkItems.blocks(rounded(far)) + ". Пошли за мной!"
                    + (site.under ? " Это под землёй или водой: доведу до места над " + site.over + "." : ""));
            else course.say("Понял, где " + site.name.toLowerCase(Locale.ROOT) + ": где-то на " + course.side() + "е. Веду товарища туда.",
                    "Погнали, за мной. " + site.name + " где-то на " + course.side() + "е.");
        } else if (site.building() && waitingSince < 0 && level.getGameTime() - told >= TELL_EVERY) {
            told = level.getGameTime();
            int far = (int) Math.round(course.line(nearest()));
            line("До " + site.none.toLowerCase(Locale.ROOT) + " ещё примерно " + CompanionWorkItems.blocks(rounded(far)) + ", идём на " + course.side() + ".");
        }
        if (!warned && site.building() && level.getGameTime() % 20 == 0 && wideWater(level)) {
            warned = true;
            line("Впереди по прямой большая вода, держи лодку под рукой.");
        }
        return false;
    }

    /**
     * By the building; in a biome, well inside it near the place, or on the place itself (at once when the player already stands in
     * the biome). The ocean is its shore.
     */
    private boolean arrived(ServerLevel level) {
        var owner = course.w.owner;
        double far = far(owner.getX(), owner.getZ());
        if (site.biome == null) return far <= (site.under ? OVER_IT : BESIDE);
        // Not in the middle of his bridge: the walk's end would cut it off there. It takes him on to the shore or to the place.
        if (course.crossing.on()) return false;
        return here || far <= OVER_IT || within(level, far) || CompanionBiomeSearch.atShore(level, biomes(level), site, owner.blockPosition(), nearest());
    }

    /** Well inside the very patch he leads to: another of the kind on the way, a gap between them, is not it. */
    private boolean within(ServerLevel level, double far) {
        var at = course.w.owner.blockPosition();
        return far <= DEEP_IN && CompanionBiomeSearch.deep(level, at, site) && CompanionBiomeSearch.unbroken(biomes(level), site, at, nearest());
    }

    private CompanionBiomeSearch.At biomes(ServerLevel level) { return biomes != null ? biomes : CompanionBiomeSearch.surface(level); }

    /** Wider than WIDE on the straight way, as far as the ground is loaded: told at the start or when the shore comes into view. */
    boolean wideWater(ServerLevel level) {
        double far = Math.min(course.line(nearest()), SEEN);
        for (int at = 4, run = 0; at <= far; at += 4) {
            BlockPos column = course.column(at, 0);
            if (!ready(level, column)) return false;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
            run = level.getFluidState(top.below()).is(FluidTags.WATER) ? run + 4 : 0;
            if (run > WIDE) return true;
        }
        return false;
    }

    /** The very place he is to come right over: not dropped from a few blocks off as a point on the way is (CompanionCourse). */
    boolean overIt(BlockPos point) { return active() && (site.under || site.biome != null) && far(point.getX() + .5, point.getZ() + .5) <= 1; }

    private void searchTick(ServerLevel level) {
        var result = map == null ? null : map.step(level);
        if (result == null) return;
        here = map.here(); like = map.similar();
        map = null; pieces = result.pieces();
        if (!pieces.isEmpty()) lastAt = result.at();
    }

    private void arrive() {
        var owner = course.w.owner;
        int up = nearest().getY() - owner.blockPosition().getY();
        course.w.route.stop();
        if (site.biome != null) {
            course.w.finish(true, CompanionBiomeArrival.words(site, here, (ServerLevel) owner.level(), owner.blockPosition()));
            return;
        }
        String there = (Math.abs(up) < LEVEL ? "." : ", только " + (up > 0 ? "выше" : "ниже") + " на " + Math.abs(up) + " " + CompanionCourse.blocksWord(Math.abs(up)) + ".");
        // The map tells no depth: under ground or water is said of the kind (the box of a real building is the whole column).
        if (site.under) there = ": прямо под нами. Внутрь не поведу, копать — отдельный разговор.";
        course.w.finish(true, (said || foot.going() ? "Пришли: " : "Мы уже на месте: ") + site.name.toLowerCase(Locale.ROOT) + (there.startsWith(":") ? "" : " рядом") + there
                + (site.building() ? " " + site.joke : ""));
    }

    /** None near: he says so, and of a building he looks for the nearest other one first. */
    private void none(ServerLevel level) {
        if (!site.building() || other || arena != null || site.biome != null) {
            String another = "ним".equals(site.over) ? "Другого " : "ними".equals(site.over) ? "Других " : "Другой ";
            var owner = course.w.owner;
            course.w.finish(false, (other ? another + site.none.toLowerCase(Locale.ROOT) : site.none) + nowhere(site)
                    + instead(like, owner.getX(), owner.getZ()));
            return;
        }
        var others = EnumSet.noneOf(Site.class);
        for (Site one : Site.values()) if (one.building() && one.radius > 0 && one.biome == null && one != site && one != Site.MINESHAFT && one != Site.TREASURE
                && !(one.name().startsWith("VILLAGE_"))) others.add(one);
        offer = search(level, others, course.w.owner.blockPosition());
    }

    private void offerTick(ServerLevel level) {
        var result = offer.step(level);
        if (result == null) return;
        offer = null;
        String instead = "";
        if (!result.pieces().isEmpty()) {
            pieces = result.pieces();
            int far = (int) Math.round(course.line(nearest()));
            instead = " Ближе всего другое: " + result.site().name.toLowerCase(Locale.ROOT) + " на " + course.side() + "е, примерно "
                    + CompanionWorkItems.blocks(rounded(far)) + ". Скажи «веди " + result.site().to + "».";
        }
        course.w.finish(false, site.none + nowhere(site) + instead);
    }

    /** «… поблизости нет», in the gender of the building. */
    private static String nowhere(Site site) {
        return " поблизости нет: блоков на " + site.radius + " вокруг "
                + ("ним".equals(site.over) ? "ни одного." : "ними".equals(site.over) ? "ничего такого." : "ни одной.");
    }

    /** To the player before he leads them anywhere; true while on the way there. */
    private boolean fetch(ServerLevel level) {
        var player = course.w.owner.getOwnerPlayer();
        double apart = player == null || player.level() != level ? 0 : Math.hypot(player.getX() - course.w.owner.getX(), player.getZ() - course.w.owner.getZ());
        if (apart <= (told < 0 ? REJOIN : LAG)) {
            met = true;
            if (told < 0) { course.w.route.stop(); course.w.owner.travel().reset(); }
            return false;
        }
        if (apart > FETCH) course.w.finish(false, "Ты слишком далеко. Подойди ко мне, тогда поведу " + site.to + ".");
        else {
            told = -1;
            course.w.owner.workStatus("Иду к тебе, потом поведу " + site.to + ".");
            if (course.w.route.follow(player.blockPosition(), 4) == CompanionTravel.Step.FAILED)
                course.w.finish(false, "Не могу до тебя дойти. Подойди ко мне, тогда поведу " + site.to + ".");
        }
        course.lastAdvance = level.getGameTime();
        return true;
    }

    /** A walk to a building keeps beside the player; true while he stands waiting for one left behind. */
    boolean holds(ServerLevel level) {
        var owner = course.w.owner;
        var player = owner.getOwnerPlayer();
        if (player == null || player.level() != level || course.crossing.digs()) return false;
        double apart = Math.hypot(player.getX() - owner.getX(), player.getZ() - owner.getZ());
        // One who has run ahead is not waited for.
        if (apart <= (waitingSince < 0 ? LAG : REJOIN) || far(player.getX(), player.getZ()) <= far(owner.getX(), owner.getZ())) {
            if (waitingSince >= 0) { waitingSince = -1; owner.workStatus("Веду " + site.to + "."); }
            return false;
        }
        long now = level.getGameTime();
        if (waitingSince < 0) {
            waitingSince = now;
            course.w.route.stop();
            owner.travel().reset();
            owner.workStatus(CompanionTravelText.KEEP_UP);
            if (now - urged >= URGE_PAUSE) { urged = now; owner.petSay("Не отставай, жду тебя!"); }
        }
        owner.getLookControl().setLookAt(player, 30, 30);
        if (now - waitingSince > WAIT_TICKS) course.w.finish(false, CompanionTravelText.LEFT_BEHIND);
        return true;
    }

    /** A ready line of the walk, in the chat and aloud: no model request. */
    private void line(String text) {
        course.w.owner.workStatus(text);
        course.w.owner.petSay(text);
    }

    private static int rounded(int blocks) { return Math.max(10, (int) Math.round(blocks / 10.0) * 10); }

    /**
     * «Где ближайшая деревня?»: the direction and how far, no walk and his work is not touched. {@code item}: of a walk_heading, or
     * «which <word>» for an ambiguous word. Answered at once when it can be, else said once the map is read (answerTick).
     */
    static CompanionActionResult ask(CompanionEntity companion, ServerPlayer player, String item) {
        if (item.startsWith(WHICH)) return CompanionActionResult.ok(switch (item.substring(WHICH.length())) {
            case "temple" -> "Какой храм: в пустыне, в джунглях или подводный?";
            case "ruins" -> "Какие руины: подводные, тропа руин или разрушенный портал?";
            default -> "Какой город: древний под землёй или город Края?";
        });
        var sites = companion.work.course.sites;
        if (!(companion.level() instanceof ServerLevel level) || player.level() != level) return CompanionActionResult.failed("Мы в разных мирах, отсюда не скажу.");
        Site wanted = "fortress_here".equals(item) ? level.dimension() == Level.NETHER ? Site.FORTRESS : Site.STRONGHOLD
                : "stronghold".equals(item) ? Site.STRONGHOLD : Site.of(item);
        if (wanted == null || wanted == Site.PORTAL) return CompanionActionResult.failed("Не понял, что искать.");
        String refused = sites.refusal(level, wanted);
        if (refused != null) return CompanionActionResult.failed(refused);
        sites.askedSite = wanted;
        sites.question = sites.look(level, wanted, player.blockPosition(), Set.of(), false);
        String answer = sites.answer(level, player);
        return CompanionActionResult.ok(answer == null ? "Сейчас гляну на карту." : answer);
    }

    static final String WHICH = "which ";

    private String answer(ServerLevel level, ServerPlayer player) {
        var result = question.step(level);
        if (result == null) return null;
        var similar = question.similar();
        question = null;
        if (result.pieces().isEmpty()) return askedSite.none + nowhere(askedSite) + instead(similar, player.getX(), player.getZ());
        String bearing = bearing(result, player.getX(), player.getZ());
        if (bearing == null) return "Да мы уже тут: " + askedSite.name.toLowerCase(Locale.ROOT) + " рядом.";
        return askedSite.name + " " + bearing + "." + (askedSite.building() ? " Скажи «веди " + askedSite.to + "» — провожу." : "");
    }

    /** «на востоке, примерно 300 блоков» from a place to the nearest piece; null when it is right there. */
    private static String bearing(CompanionMapSearch.Found result, double x, double z) {
        BoundingBox box = result.pieces().stream().min(Comparator.comparingDouble(piece -> far(piece, x, z))).orElseThrow();
        double dx = Mth.clamp(x, box.minX(), box.maxX() + 1) - x, dz = Mth.clamp(z, box.minZ(), box.maxZ() + 1) - z;
        int far = (int) Math.round(Math.hypot(dx, dz));
        if (far <= BESIDE) return null;
        String side = CompanionCourse.byVector((int) Math.round(dx / far), (int) Math.round(dz / far)).name();
        return "на " + side + "е, примерно " + CompanionWorkItems.blocks(rounded(far));
    }

    /** The like biome seen when there is none of the one asked; empty when there is nothing to tell. */
    private static String instead(CompanionMapSearch.Found like, double x, double z) {
        String bearing = like == null ? null : bearing(like, x, z);
        return bearing == null ? "" : " Ближе всего похожее: " + like.site().name.toLowerCase(Locale.ROOT) + " " + bearing
                + ". Скажи «веди " + like.site().to + "».";
    }

    /** Each tick of his: the map read for a question, and the answer said when it is there. */
    public void answerTick() {
        if (question == null || !(course.w.owner.level() instanceof ServerLevel level)) return;
        var player = course.w.owner.getOwnerPlayer();
        if (player == null || player.level() != level) { question = null; return; }
        String answer = answer(level, player);
        if (answer != null) course.w.owner.petSay(answer);
    }

    /**
     * Where to walk now: a floor on the way to the building or round what lies there, no farther than one search sees and with a whole
     * way to it; null when there is none, or not known yet ({@link #waits}). Sent to the building itself he had no way at all: it lies
     * hundreds of blocks off in ground not loaded yet, and the legs of such a walk (CompanionTravel) lead by the top of the ground,
     * in the Nether the roof over the world.
     *
     * <p>Ground still loading is no «no way»: he waits for it ({@link #waits}), and goes off to a side or back (the lines of WAYS that
     * make no step ahead) only when what lies ahead is all there. The walk's own limit of standing still ends the wait.
     */
    BlockPos way(ServerLevel level) {
        waits = level.getGameTime() < again;
        if (waits) return null;
        if (group == 0 && asked == null) unseen = false;
        for (; been.size() < TRIES && group < WAYS.length && !(unseen && WAYS[group][0][0] <= 0); group++, asked = null) {
            if (group == ROUND && asked == null && course.crossing.begin(level)) { group = 0; waits = true; return null; }
            if (asked == null) asked = floors(level, WAYS[group]);
            if (asked.isEmpty()) continue;
            var nav = (CompanionNavigation) course.w.owner.getNavigation();
            var search = nav.advance(asked.keySet(), 1, nav.followRange(1));
            if (search == null || search.state() == CompanionSearch.State.RUNNING) { waits = true; return null; }
            var path = search.from(course.w.owner.position());
            if (path == null || !path.canReach()) continue;
            BlockPos to = path.getTarget();
            int aside = asked.getOrDefault(to, 0);
            if (aside != 0) side = Integer.signum(aside);
            group = 0; asked = null; waited = false;
            return to;
        }
        group = 0; asked = null;
        waits = waited = unseen;
        if (unseen) again = level.getGameTime() + 20;
        return null;
    }

    BlockPos portal() { return portal; }
    boolean unseenAhead() { return waited; }

    /** The search for the next point is going on. */
    boolean waits() { return waits; }

    /** The floors one over another at these points, with how far aside each is; none by a place he has been to or by lava. */
    Map<BlockPos, Integer> floors(ServerLevel level, int[][] ways) {
        double left = course.line(nearest());
        Map<BlockPos, Integer> floors = new HashMap<>();
        for (int[] way : ways) {
            int aside = way[1] * side;
            // The building itself is walked to from a point right by it too.
            double apart = aside == 0 && left <= way[0] ? 1 : APART;
            BlockPos column = course.column(Math.min(way[0], left), aside);
            // Loaded as far round as lava is looked for (CompanionCourse.lavaNear): a block read in a chunk that is not there waits for it.
            if (been.stream().anyMatch(at -> Math.hypot(at.getX() - column.getX(), at.getZ() - column.getZ()) < apart)) continue;
            if (!ready(level, column.offset(-2, 0, -2)) || !ready(level, column.offset(2, 0, -2))
                    || !ready(level, column.offset(-2, 0, 2)) || !ready(level, column.offset(2, 0, 2))) { unseen = true; continue; }
            int y = course.w.owner.blockPosition().getY();
            // On the ground of the overworld a building is walked to by the top of it: the caves on the way are no road.
            var here = course.w.owner.blockPosition();
            if (beside() && level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, here.getX(), here.getZ()) <= y + 4) {
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
                if (!level.getBlockState(top.below()).is(BlockTags.LOGS) && CompanionCourse.stands(level, top) && !CompanionCourse.lavaNear(level, top)) floors.put(top, aside);
                continue;
            }
            for (int at = y - HILL; at <= y + HILL; at++) {
                BlockPos pos = column.atY(at);
                if (CompanionCourse.stands(level, pos) && !CompanionCourse.lavaNear(level, pos)) floors.put(pos, aside);
            }
        }
        return floors;
    }

    private boolean ready(ServerLevel level, BlockPos at) {
        return !unloaded.test(at) && level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(at.getX()), SectionPos.blockToSectionCoord(at.getZ())) != null;
    }

    /** He has been to this point, or there was no way to it: not again till he comes nearer to the building. */
    void done(BlockPos point) { if (active()) been.add(point); noWay = false; }
    void nearer() { been.clear(); }

    /** No way is left: what is in the way, on which side it is and how far about. Not remembered: ordered again, he looks for a way anew. */
    void closed(ServerLevel level) {
        var owner = course.w.owner;
        if (portal != null && far(owner.getX(), owner.getZ()) <= LAST_STEPS && climb.begin(level, portal, true)) { course.w.route.stop(); noWay = false; return; }
        // Over the water or the rock he could not come right over it: from this near it he is there all the same.
        if (portal == null && (site.under || site.biome != null) && far(owner.getX(), owner.getZ()) <= BESIDE) { arrive(); return; }
        if (portal == null && site.biome != null && within(level, far(owner.getX(), owner.getZ()))) { arrive(); return; }
        int left = Math.max(10, (int) Math.round(course.line(nearest()) / 10) * 10);
        boolean lava = false;
        for (int at = 1; at <= AHEAD && !lava && ready(level, course.column(at, 0)); at++) {
            BlockPos pos = course.column(at, 0).atY(owner.blockPosition().getY() + 1);
            while (pos.getY() > owner.blockPosition().getY() - DEEP && level.getBlockState(pos).isAir()) pos = pos.below();
            lava = CompanionLava.at(level, pos);
        }
        course.w.route.stop();
        String rest = portal != null ? whereItIs() : " " + site.name + " ещё блоков за " + left + " на " + course.side() + ".";
        course.w.finish(false, (lava ? "Дальше лава, обхода не нашёл"
                : waited ? "Местность вокруг так и не прогрузилась, дороги не вижу" : "Дальше не пройти, обхода не нашёл")
                + (course.crossing.why() == null ? "." : ", " + course.crossing.why()) + rest
                + " Подойдём с другого места — скажи «веди " + site.to + "».");
    }

    /** The portal he leads to, for a walk that ends short of it: how far and which side, above or below, and the coordinates. Empty for another walk. */
    String whereItIs() {
        if (portal == null) return "";
        int far = (int) Math.round(course.line(portal)), up = portal.getY() - course.w.owner.blockPosition().getY();
        return " Портал: " + CompanionWorkItems.blocks(far) + " на " + course.side()
                + (Math.abs(up) < LEVEL ? "" : ", " + (up > 0 ? "выше" : "ниже") + " на " + Math.abs(up)) + " — " + portal.toShortString() + ".";
    }

    /** The place of the nearest piece nearest to him, at his level where the piece is as high. */
    BlockPos nearest() {
        BlockPos from = course.w.owner.blockPosition();
        BoundingBox box = pieces.stream().min(Comparator.comparingDouble(piece -> far(piece, from.getX(), from.getZ()))).orElseThrow();
        return new BlockPos(Mth.clamp(from.getX(), box.minX(), box.maxX()), Mth.clamp(from.getY(), box.minY(), box.maxY()), Mth.clamp(from.getZ(), box.minZ(), box.maxZ()));
    }

    /** From a place to the nearest piece of the building, across the ground. */
    double far(double x, double z) { return pieces.stream().mapToDouble(piece -> far(piece, x, z)).min().orElse(0); }

    private static double far(BoundingBox box, double x, double z) {
        return Math.hypot(x - Mth.clamp(x, box.minX(), box.maxX() + 1), z - Mth.clamp(z, box.minZ(), box.maxZ() + 1));
    }
}
