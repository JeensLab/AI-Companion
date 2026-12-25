package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.projectile.EyeOfEnder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.Locale;
import java.util.Map;

/**
 * walk_heading (issue #71): he leads the player along a compass heading, «веди на северо-восток». The way is a line from where
 * he started; he walks to points a dozen blocks ahead on it (CompanionTravel goes round walls and hills), and every next point is
 * on the line again, so a way round does not lead him off course. A point in lava is moved aside; water up to CROSSING wide is
 * swum, wider is gone round when that is not much longer; when no point is fit, he stops and says why, before wide water asking
 * whether to swim, and swims when told the same way again. He waits for a player left
 * behind and hurries him on, and stops after the blocks asked, at the thing looked for, or at «стоп». The moments of the walk
 * are said by the model in his own words (the urgent remark of CompanionSocial); the work status keeps the plain line.
 *
 * «Веди к крепости» (item «stronghold»): the heading is where an eye of ender of his flies. He throws one as a player does
 * (the game's own entity, one eye spent; four in five fall back and he picks his up), walks where it flew, throws a second some
 * two hundred blocks on, as a player who finds the place by two throws, walks to that place and throws the last over it: that
 * one goes down. The game names the place at the first throw; he walks as one who learns it by the second. He does not dig down.
 *
 * «Веди к адской крепости» (item «fortress», CompanionSites): no line, points nearer to the place are walked to; where no way comes nearer, a
 * way round to one side or the other first. «Веди к порталу» (item «portal») is the same walk to the portal he remembers.
 */
public final class CompanionCourse {
    public static final int MAX_BLOCKS = 500;
    /** A walk until «стоп» is still bounded: this long, then he stops by himself. */
    public static final int LIMIT_SECONDS = 20 * 60;
    /** Points this far ahead are walked to at a walk (CompanionTravel runs to goals farther than twelve blocks). */
    private static final int LEG = 12;
    /** The next point is taken this near the current one, so the walk goes on without a stop at every point. */
    private static final double NEXT_AT = 5;
    /** The last point lies this far past the end: the route stops two blocks short of its point, the walk ends on the count. */
    private static final int PAST = 3;
    /** Points tried when the one on the line is unfit or out of reach: on it, then aside of it. */
    private static final int[] ASIDE = {0, 8, -8, 16, -16};
    /**
     * Water this wide along the way is swum across, nothing asked (stream 29.11, #264: he stood on every shore the eye led over);
     * wider is a lake or the sea: gone round when the way round is not much longer, else he asks.
     */
    private static final int CROSSING = 32;
    /** The far shore of wide water is looked for this far, to name its width. */
    private static final int SHORE = 192;
    /**
     * Under a roof a column's floor is looked for from this far above the floor before it down to this far below, and a few blocks
     * higher still (a ledge).
     */
    private static final int RISE = 4, FALL = 24, CLIMB = 3;
    /** The same order given this near where wide water stopped him is «плывём»: from the shore, not after a way round (some 28 blocks). */
    private static final int SWIM_NEAR = 12;
    /** A player farther behind than this is waited for, at most WAIT_TICKS. */
    private static final int LAG = 24;
    private static final int WAIT_TICKS = 20 * 60;
    /** A player still behind after this is hurried on once more, before the wait runs out. */
    private static final int URGE_AGAIN = 20 * 30;
    /** A way round wide water is looked for this far to either side of the line. */
    private static final int DETOUR = 96;
    /**
     * Where the way was closed is remembered this long. A new walk is not led into it again: the same heading from this near,
     * or any heading that points (within thirty degrees) at a closing this far ahead.
     */
    private static final long REMEMBER_TICKS = 20L * 60 * 30;
    private static final int REMEMBER_NEAR = 32, REMEMBER_AHEAD = 400;
    /**
     * Said once wide water has closed the way twice, instead of a new heading at random (game 01.11: north — water, back south —
     * water, and so on): the way on is over water, and the player says whether to swim.
     */
    private static final String ONLY_WATER = "Похоже, дальше отсюда только через большую воду. Плывём? Или скажи «переплыви на лодке».";
    /**
     * Without coming on along the line for this long, the way is closed. A route that failed restarts the count, at most as many
     * times as there are points to try (ASIDE) since he last came on, so a way round is still tried after one that failed (the
     * ravine of a waterfall, game 24.11: on the line he failed, a point aside led across). Points reached aside without coming on
     * get no more restarts.
     */
    private static final int STUCK_TICKS = 20 * 60;
    private static final int SCAN_RADIUS = 24;
    private static final String STRONGHOLD = "stronghold";
    /** «К крепости» with no word which: the fortress of the Nether there, elsewhere the End's by his eye. */
    private static final String FORTRESS_HERE = "fortress_here";
    /** This near the place the last eye is thrown: within a dozen blocks an eye flies down into it. */
    private static final int OVER = 10;
    /** Times the rest of the way is laid anew from where a way round has brought him, before he says he cannot come nearer. */
    private static final int AIMS = 3;
    /** His fallen eye is gone for at most this long before he walks on without it (round a rock, behind a fence). */
    private static final int PICK_TICKS = 20 * 15;
    /** His fallen eye is taken where it came to lie within this many blocks of his feet up or down, and has this long to land. */
    private static final int AT_HAND = 4, LAND_TICKS = 20 * 5;
    /**
     * Where an eye of ender thrown here flies: the game's own search (EnderEyeItem.use). A GameTest, whose flat world has no
     * stronghold, puts its point here.
     */
    static java.util.function.BiFunction<ServerLevel, BlockPos, BlockPos> stronghold =
            (level, from) -> level.findNearestMapStructure(StructureTags.EYE_OF_ENDER_LOCATED, from, 100, false);
    /** Blocks walked where the first eye flew before the second is thrown; fewer in a GameTest's arena. */
    static int secondThrow = 192;

    private record Heading(int x, int z, String name) { }
    /** A heading the way was closed on: where and when, and by what («большая вода», «лава», «нет прохода»). */
    private record Closed(Heading heading, String item, double x, double z, long time, String what) { }
    private final java.util.List<Closed> closedWays = new java.util.ArrayList<>();
    private static final Map<String, Heading> HEADINGS = Map.of(
            "north", new Heading(0, -1, "север"), "northeast", new Heading(1, -1, "северо-восток"),
            "east", new Heading(1, 0, "восток"), "southeast", new Heading(1, 1, "юго-восток"),
            "south", new Heading(0, 1, "юг"), "southwest", new Heading(-1, 1, "юго-запад"),
            "west", new Heading(-1, 0, "запад"), "northwest", new Heading(-1, -1, "северо-запад"));
    /** What he can look for on the way, and how it is said when found. */
    private static final Map<String, String> TARGETS = Map.of("village", "деревню", "jungle", "джунгли", "water", "воду", "forest", "лес", "animals", "животных");

    final CompanionWork w;
    private Heading heading;
    private String target;
    private CompanionGame.Kind animal;
    private double startX, startZ, dirX, dirZ, best;
    private int blocks, aside, failed;
    private BlockPos point, villageApproach;
    private long began, lastAdvance, waitingSince, nextScan;
    /** The eye's walk: where it flies, eyes thrown so far, whether the last was thrown over the place, ways laid anew to it. */
    private BlockPos goal;
    private int thrown, aims;
    private boolean over;
    /**
     * His eye in the air (kept past «стоп»: it is still his), whether it goes into the ground, and of the last one down: when,
     * whether it broke, and whether he is picking it up.
     */
    private EyeOfEnder flying;
    private ItemEntity lying;
    private boolean sinks, broke, picking, claimed;
    private long fell;
    private int urged;
    private String closed;
    /**
     * The player said to swim (the same way again from the shore where wide water stopped him): no water stops this walk. {@code shift}:
     * the line moved this far aside, round wide water, till the line itself goes on.
     */
    private boolean swim;
    private int shift;
    /** The order as given («east:village», «stronghold»): the same one again from the shore is «плывём», another is not. */
    private String item;
    /** Wide water met at {@code seenAt} along the line: how far aside it is gone round (0: not) and how wide it is (-1: not known). */
    private double seenAt = Double.NaN;
    private int seenRound, seenWalk, seenWidth;
    /** The walk to a building of the world. */
    final CompanionSites sites = new CompanionSites(this);
    /** Over the lava or the drop that closed the way. */
    final CompanionCrossing crossing = new CompanionCrossing(this);

    CompanionCourse(CompanionWork w) { this.w = w; }

    /** «east», «east:village», «east:cow»: a heading and, after a colon, what to look for on the way. */
    public static boolean valid(String item) {
        if (item == null) return false;
        if (place(item) != null) return true;
        String[] parts = item.trim().toLowerCase(Locale.ROOT).split(":", -1);
        if (parts.length > 2 || !HEADINGS.containsKey(parts[0])) return false;
        return parts.length == 1 || TARGETS.containsKey(parts[1]) || CompanionGame.Kind.of(parts[1]) != null;
    }

    /** «К крепости Края», «к адской крепости»: a place named instead of a heading, or null. */
    private static String place(String item) {
        String name = item == null ? "" : item.trim().toLowerCase(Locale.ROOT);
        CompanionSites.Site site = CompanionSites.Site.of(name);
        return site != null ? site.to : name.equals(STRONGHOLD) ? "к крепости Края" : name.equals(FORTRESS_HERE) ? "к крепости" : null;
    }

    /** «на северо-восток», «к крепости Края» for the dialogue; empty for an unknown heading. */
    public static String where(String item) {
        String place = place(item);
        if (place != null) return place;
        Heading heading = item == null ? null : HEADINGS.get(item.trim().toLowerCase(Locale.ROOT).split(":")[0]);
        return heading == null ? "" : "на " + heading.name;
    }

    /** A pet search may carry the proposed heading. The direction alone never starts a walk. */
    public static String petSearchCourse(String item, CompanionPet kind) {
        String habitat = kind.habitat;
        if (habitat.equals(item)) return "south:" + habitat;
        if (item == null || !item.startsWith(habitat + ":")) return null;
        String heading = item.substring(habitat.length() + 1);
        return HEADINGS.containsKey(heading) ? heading + ":" + habitat : null;
    }

    static boolean atPetHabitat(ServerLevel level, CompanionEntity owner, CompanionPet kind) {
        return kind == CompanionPet.PARROT ? level.getBiome(owner.blockPosition()).is(BiomeTags.IS_JUNGLE)
                : atVillage(level, owner);
    }

    static net.minecraft.world.phys.Vec3 compassVector(String item) {
        Heading heading = item == null ? null : HEADINGS.get(item);
        return heading == null ? null : new net.minecraft.world.phys.Vec3(heading.x, 0, heading.z).normalize();
    }

    static boolean atVillage(ServerLevel level, CompanionEntity owner) {
        return level.structureManager().getStructureWithPieceAt(owner.blockPosition(), StructureTags.VILLAGE).isValid()
                || !level.getEntitiesOfClass(Villager.class, owner.getBoundingBox().inflate(8),
                        villager -> villager.isAlive() && owner.distanceToSqr(villager) <= 8 * 8).isEmpty();
    }

    /** {@code count}: blocks to walk, 0 for «until told to stop». Null when it can begin, else the refusal. */
    CompanionActionResult begin(String item, int count) {
        if (!valid(item)) return CompanionActionResult.failed("Не понял направление: север, юг, запад, восток или между ними.");
        if (count < 0 || count > MAX_BLOCKS) return CompanionActionResult.failed("За раз веду не дальше " + MAX_BLOCKS + " блоков.");
        this.item = item.trim().toLowerCase(Locale.ROOT);
        if (FORTRESS_HERE.equals(this.item)) this.item = w.owner.level().dimension() == net.minecraft.world.level.Level.NETHER ? CompanionSites.Site.FORTRESS.item : STRONGHOLD;
        String[] parts = this.item.split(":");
        goal = null; shift = 0; seenAt = Double.NaN; sites.end(); crossing.reset();
        CompanionSites.Site site = CompanionSites.Site.of(this.item);
        if (site != null) return beginSite(site);
        // The same order again from the shore where wide water stopped him: the player's «плывём». Forgotten once the walk begins.
        Closed told = w.owner.level() instanceof ServerLevel here ? swimTold(here) : null;
        swim = told != null;
        if (STRONGHOLD.equals(parts[0])) {
            CompanionActionResult refused = beginEye();
            if (refused == null) closedWays.remove(told);
            return refused;
        }
        heading = HEADINGS.get(parts[0]);
        target = parts.length > 1 ? parts[1] : null;
        animal = target == null ? null : CompanionGame.Kind.of(target);
        // Into the water or lava again that stopped him a while ago: no walk, he says so (game 01.11: stopped by the sea in the south,
        // then told to look for a village, the model sent him south again).
        if (w.owner.level() instanceof ServerLevel level) {
            Closed ahead = closedAhead(level, heading, told);
            if (ahead != null) {
                int far = (int) Math.round(Math.hypot(ahead.x - w.owner.getX(), ahead.z - w.owner.getZ()));
                return CompanionActionResult.failed(far <= REMEMBER_NEAR ? "На " + heading.name + " отсюда мы уже упёрлись: " + ahead.what + "."
                        : "На " + heading.name + " мы уже ходили: в " + far + " " + blocksWord(far) + " отсюда " + ahead.what + ".");
            }
        }
        closedWays.remove(told);
        double length = Math.hypot(heading.x, heading.z);
        dirX = heading.x / length; dirZ = heading.z / length;
        startX = w.owner.getX(); startZ = w.owner.getZ();
        blocks = count; best = 0; aside = 0; failed = 0; point = villageApproach = null; closed = null;
        began = lastAdvance = nextScan = w.owner.level().getGameTime(); waitingSince = -1;
        return null;
    }

    void cancel() { heading = null; point = villageApproach = null; goal = null; sites.end(); crossing.reset(); }

    /** What «продолжай» after a «стой» takes up: the order as it was given, a counted walk by the blocks left of it. */
    String order() { return item; }
    int blocksLeft() { return blocks == 0 || goal != null ? 0 : Math.max(1, (int) Math.ceil(blocks - best)); }

    String jobName() { return sites.active() ? "путь " + sites.site.to : goal != null ? "путь к крепости Края" : heading == null ? "путь" : "путь на " + heading.name; }

    /** The game's map is read in the ticks of the walk (CompanionSites.tick); the way is said when the place is known. */
    private CompanionActionResult beginSite(CompanionSites.Site site) {
        if (!(w.owner.level() instanceof ServerLevel level)) return CompanionActionResult.failed("Сейчас не могу.");
        String refused = sites.begin(level, site);
        if (refused != null) return CompanionActionResult.failed(refused);
        heading = null; target = null; animal = null; blocks = 0; aside = failed = 0; point = villageApproach = null; closed = null; best = -Double.MAX_VALUE;
        began = nextScan = lastAdvance = level.getGameTime(); waitingSince = -1;
        return null;
    }

    /** The first eye is thrown on the first tick of the walk, not at the order: an order refused after this would have spent it. */
    private CompanionActionResult beginEye() {
        if (!(w.owner.level() instanceof ServerLevel level)) return CompanionActionResult.failed("Сейчас не могу.");
        // The Nether and the End have no stronghold: the game's search finds none there, and a player's eye does not fly either.
        // Asked first: «веди к крепости» in the Nether is answered about the place, not about his bag.
        BlockPos found = stronghold.apply(level, w.owner.blockPosition());
        if (found == null) return CompanionActionResult.failed(level.dimension() == net.minecraft.world.level.Level.NETHER
                ? "Око Края в Незере не летит. Нужна адская крепость — скажи «веди к адской крепости»."
                : "Здесь око не полетит: крепости Края отсюда не найти.");
        if (w.items.countCarried(Items.ENDER_EYE) == 0) return CompanionActionResult.failed("Нет ока Края: дай мне или скажи сделать.");
        goal = found; target = null; animal = null; thrown = 0; aims = 0; over = false; broke = false;
        began = nextScan = level.getGameTime(); waitingSince = -1;
        aim(began);
        return null;
    }

    /** The line from where he stands to the place: walked whole once two eyes have shown it, till then only to where the second is thrown. */
    private void aim(long now) {
        double far = line(goal);
        blocks = (int) Math.max(1, Math.round(thrown < 2 ? Math.min(far, secondThrow) : far));
        best = 0; aside = 0; shift = 0; seenAt = Double.NaN; point = null; closed = null; lastAdvance = now;
    }

    /** The line from where he stands to a place, and how far it is. */
    double line(BlockPos to) {
        double dx = to.getX() + .5 - w.owner.getX(), dz = to.getZ() + .5 - w.owner.getZ(), far = Math.hypot(dx, dz);
        startX = w.owner.getX(); startZ = w.owner.getZ();
        dirX = far < 1 ? 1 : dx / far; dirZ = far < 1 ? 0 : dz / far;
        heading = byVector((int) Math.round(dirX), (int) Math.round(dirZ));
        return far;
    }

    /** «Восток»: the heading of the line. */
    String side() { return heading.name; }

    /** An eye of his thrown as a player throws one (EnderEyeItem.use): it flies a dozen blocks toward the stronghold, or down into it. */
    private boolean throwEye(ServerLevel level) {
        var owner = w.owner;
        if (!owner.getMainHandItem().is(Items.ENDER_EYE) && !owner.equipForWork("minecraft:ender_eye").success()) return false;
        ItemStack held = owner.getMainHandItem();
        if (!held.is(Items.ENDER_EYE)) return false;
        EyeOfEnder eye = new EyeOfEnder(level, owner.getX(), owner.getY(.5), owner.getZ());
        eye.setItem(held);
        eye.signalTo(goal);
        level.gameEvent(GameEvent.PROJECTILE_SHOOT, eye.position(), GameEvent.Context.of(owner));
        level.addFreshEntity(eye);
        level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.ENDER_EYE_LAUNCH, SoundSource.NEUTRAL, 1F, Mth.lerp(level.random.nextFloat(), .33F, .5F));
        held.shrink(1);
        owner.setChanged();
        owner.swing(InteractionHand.MAIN_HAND);
        owner.refreshInventorySummary();
        w.route.stop(); owner.travel().reset(); point = null;
        flying = eye; sinks = over; thrown++;
        return true;
    }

    /**
     * Every tick (CompanionEntity), also while a fight or the pickup has his legs and after «стоп»: the eye in the air is his until it breaks or
     * falls, and the fallen one is found the tick it falls (a tick of the walk that came late found none where it had hung and
     * called it broken). He swims for it too, with the same height limit as on land: not off a tree, not from a pit (game
     * 24.11: he went down a cave after one, thirty blocks, and the walk was over). The one thrown over the place goes into the
     * ground and is left there. One he still cannot get to is given up (that one only: what else he has to pick up is his as
     * before), so the pickup does not turn him back for it again and again. Told to stand («стой», «жди») he does not go for it;
     * at another work begun after «стоп» he does.
     */
    void watch() {
        if (!(w.owner.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        if (flying != null && !flying.isAlive()) {
            // The one born this tick where his hung: not a player's own eye that lies by.
            lying = sinks ? null : level.getEntitiesOfClass(ItemEntity.class, flying.getBoundingBox().inflate(2), item -> item.getItem().is(Items.ENDER_EYE) && item.getAge() <= 2).stream().findFirst().orElse(null);
            flying = null; broke = lying == null; picking = !broke; claimed = false; fell = now;
        }
        if (lying == null) return;
        if (!claimed) {
            boolean landed = lying.onGround() || lying.isInWater();
            // The route starts at the surface. A route to the riverbed can lead all the way round the bank while the eye floats up.
            boolean rising = lying.isInWater() && level.getFluidState(lying.blockPosition().above()).is(net.minecraft.tags.FluidTags.WATER);
            if (lying.isAlive() && (!landed || rising) && now - fell <= LAND_TICKS) return;
            claimed = lying.isAlive() && landed && Math.abs(lying.getY() - w.owner.getY()) <= AT_HAND
                    && (goal != null || w.isActive() || w.owner.isFollowing());
            if (claimed) w.owner.claimDrops(java.util.List.of(lying));
        } else if (lying.isAlive() && now - fell > PICK_TICKS) { w.owner.loot.shun(lying.getUUID(), now + 20 * 300); claimed = false; }
        // In his bag, left where it lies, or given up.
        if (!claimed || !lying.isAlive()) { lying = null; picking = false; }
    }

    /** The eye's part of a tick; true when it took the tick (an eye in the air, his fallen one being picked up, a throw, the end). */
    private boolean eyeTick(ServerLevel level, long now, double along) {
        var owner = w.owner;
        // He watches it, as a player does: four seconds, then it falls or breaks.
        if (flying != null) { owner.getLookControl().setLookAt(flying, 30, 30); lastAdvance = now; return true; }
        if (over && thrown > 0) { w.finish(true, "Крепость под нами: око ушло в землю."); return true; }
        // His eye that fell is picked up before he walks on.
        if (picking) { lastAdvance = now; return true; }
        boolean eye = w.items.countCarried(Items.ENDER_EYE) > 0;
        // The place is not known by one throw: with no eye left he stops at once, and says where it flew.
        if (thrown == 1 && !eye) { w.finish(false, (broke ? "Око разбилось, больше нет." : "Око подобрать не смог, больше нет.") + " Летело на " + heading.name + "."); return true; }
        int far = (int) Math.round(Math.hypot(goal.getX() + .5 - owner.getX(), goal.getZ() + .5 - owner.getZ()));
        if (thrown > 0 && along < blocks - .5) return false;
        if (thrown >= 2 && far > OVER) {
            // Come off the line by a way round: the rest from here, a few times at most (the place may be in a lake, on a rock).
            aim(now);
            if (++aims > AIMS) w.finish(false, "Крепость в " + far + " " + blocksWord(far) + " на " + heading.name + ", но ближе подойти не смог.");
            return true;
        }
        if (!eye) {
            if (thrown == 0) w.finish(false, "Нет ока Края: дай мне или скажи сделать.");
            else w.finish(true, "По двум броскам крепость должна быть под нами. Проверить нечем: очи кончились.");
            return true;
        }
        over = far <= OVER;
        if (!throwEye(level)) { w.finish(false, "Не могу взять око в руку: в сумке нет места."); return true; }
        if (over) owner.workStatus("Бросил око над крепостью.");
        else if (thrown == 1) owner.workStatus("Бросил око Края: летит на " + heading.name + ".");
        else {
            aim(now);
            say("Бросил второе око Края и по двум броскам понял, где крепость: ещё " + far + " " + blocksWord(far) + " на " + heading.name
                    + ". Веду товарища туда.", "Крепость в " + far + " " + blocksWord(far) + " на " + heading.name + ".");
        }
        return true;
    }

    void tick(ServerLevel level) {
        var owner = w.owner;
        // He leads the player: with the player in another world he would walk on alone for twenty minutes, loading chunks.
        if (CompanionAway.playerElsewhere(owner)) {
            if (sites.wentThrough()) w.finish(true, "Ты прошёл первым.");
            else w.finish(false, "Мы в разных местах. Остановился.");
            return;
        }
        long now = level.getGameTime();
        if (sites.active() && sites.tick(level)) return;
        double along = along(owner.getX(), owner.getZ());
        if (along > best + 1) { failed = 0; sites.nearer(); }
        if (along > best + 1) { best = along; lastAdvance = now; }
        if (goal != null && eyeTick(level, now, along)) return;
        if (blocks > 0 && along >= blocks - .5) { w.finish(true, "Прошли " + blocks + " " + blocksWord(blocks) + " на " + heading.name + "."); return; }
        if (now - began >= LIMIT_SECONDS * 20L) {
            String to = sites.active() ? sites.site.to : "к крепости";
            if (goal != null || sites.active()) w.finish(false, "Идём " + to + " уже двадцать минут, остановился передохнуть. Скажи «веди " + to + "» — пойдём дальше.");
            else w.finish(true, "Идём на " + heading.name + " уже двадцать минут, остановился передохнуть.");
            return;
        }
        boolean petTrip = w.activePet != null && w.activePet.kind.habitat.equals(target);
        // Ordinary courses skip what was in sight at the start. The pet search begins as soon as they enter the habitat.
        if (target != null && now >= nextScan && (petTrip || along >= SCAN_RADIUS)) {
            nextScan = now + 20;
            if (petTrip) {
                if (atPetHabitat(level, owner, w.activePet.kind)) { w.beginPetSearchInHabitat(level); return; }
                if ("village".equals(target) && villageApproach == null) {
                    villageApproach = level.getEntitiesOfClass(Villager.class, owner.getBoundingBox().inflate(SCAN_RADIUS, 8, SCAN_RADIUS),
                                    Villager::isAlive).stream().min(java.util.Comparator.comparingDouble(owner::distanceToSqr))
                            .map(Villager::blockPosition).orElse(null);
                    if (villageApproach != null) { owner.travel().reset(); point = null; lastAdvance = now; }
                }
            } else if (found(level)) {
                w.route.stop(); w.finish(true, "Нашли " + (animal != null ? animal.many : TARGETS.get(target)) + ", вон там."); return;
            }
        }
        if (crossing.driven(level) || owner.fighting()) { lastAdvance = now; return; }
        var player = owner.getOwnerPlayer();
        if (player != null && player.level() == level && !crossing.digs() && lags(player.getX(), player.getZ(), along)) {
            int behind = (int) Math.round(Math.hypot(player.getX() - owner.getX(), player.getZ() - owner.getZ()));
            if (waitingSince < 0) {
                waitingSince = now; urged = 1; w.route.stop(); owner.travel().reset(); point = null;
                say("Веду товарища на " + heading.name + ", а он отстал на " + behind + " " + blocksWord(behind)
                        + ". Я остановился и жду: подгони его, пусть догоняет.", "Не отставай, жду тебя.");
            } else if (urged == 1 && now - waitingSince >= URGE_AGAIN) {
                urged = 2;
                say("Товарищ так и не догнал: отстал на " + behind + " " + blocksWord(behind) + ", жду уже полминуты. "
                        + "Поторопи его: ещё полминуты, и дальше без него не пойду.", "Ну ты идёшь? Жду.");
            }
            owner.getLookControl().setLookAt(player, 30, 30);
            if (now - waitingSince > WAIT_TICKS) { w.finish(false, "Ты отстал, дальше без тебя не пойду. Стою тут." + sites.whereItIs()); return; }
            lastAdvance = now;
            return;
        }
        if (waitingSince >= 0) { waitingSince = -1; owner.workStatus("Веду на " + heading.name + "."); }
        if (crossing.on()) {
            crossing.tick(level);
            lastAdvance = now;
            if (!crossing.on() && crossing.why() == null) { aside = failed = 0; closed = null; }
            else if (!crossing.on() && crossing.starved()) { if (sites.active()) sites.closed(level); else closedWay(level, along); } // walking the shore brings no blocks
            return;
        }
        if (villageApproach != null) {
            var step = w.route.legs(villageApproach, 5);
            if (step == CompanionTravel.Step.NEAR) {
                w.route.legsEnd(true);
                if (atVillage(level, owner)) w.beginPetSearchInHabitat(level);
                else villageApproach = null;
            } else if (step == CompanionTravel.Step.FAILED) {
                w.route.legsEnd(false);
                w.finish(false, "Вижу жителя, но до деревни добраться не удалось.");
            }
            return;
        }
        if (now - lastAdvance > STUCK_TICKS) { if (!crosses(level)) { if (sites.active()) sites.closed(level); else closedWay(level, along); } return; }
        if (point == null) {
            point = sites.active() ? sites.way(level) : nextPoint(level, along);
            if (point == null) {
                if (sites.active()) { if (!sites.waits() && !crosses(level)) sites.closed(level); return; }
                if (aside >= ASIDE.length && !crosses(level)) closedWay(level, along);
                return;
            }
        }
        var step = w.route.legs(point, 2);
        if (step == CompanionTravel.Step.FAILED) { w.route.legsEnd(false); sites.done(point); point = null; aside++; if (++failed <= ASIDE.length || sites.active()) lastAdvance = now; return; }
        if (step == CompanionTravel.Step.NEAR || Math.hypot(point.getX() + .5 - owner.getX(), point.getZ() + .5 - owner.getZ()) <= NEXT_AT) {
            if (step == CompanionTravel.Step.NEAR) w.route.legsEnd(true);
            sites.done(point); if (sites.active()) lastAdvance = now;
            point = null; aside = 0; closed = null;
        }
    }

    /** How far along the line from the start a place is; on the way to a building, how near it (less than nothing). */
    private double along(double x, double z) { return sites.active() ? -sites.far(x, z) : (x - startX) * dirX + (z - startZ) * dirZ; }

    double along() { return along(w.owner.getX(), w.owner.getZ()); }

    /** Over what closed the way (CompanionCrossing): on the way to a building, and by compass in the Nether, whose lava has no way round. */
    private boolean crosses(ServerLevel level) {
        // No bridge into ground not loaded yet: the way there is not «closed», it is not seen.
        if ((sites.active() ? sites.unseenAhead() : level.dimension() != net.minecraft.world.level.Level.NETHER || wideWater()) || !crossing.begin(level)) return false;
        point = null;
        return true;
    }

    /** How far the way still goes on: to the building, or of the blocks asked. */
    double left() { return sites.active() ? line(sites.nearest()) : blocks > 0 ? blocks + PAST - along() : Double.MAX_VALUE; }

    /** The column so far on from him along the way and aside of it, no farther than the way goes. */
    BlockPos ahead(int at, int aside) {
        double on = Math.min(at, left());
        return sites.active() ? column(on, aside) : column(along() + on, shift + aside);
    }

    /** The player is far and not ahead of him: he waits. */
    private boolean lags(double x, double z, double along) {
        return Math.hypot(x - w.owner.getX(), z - w.owner.getZ()) > LAG && along(x, z) < along;
    }

    /**
     * The next fit point from the current {@code aside} on, or null: not loaded yet (aside kept), or none fit (aside past the end).
     * Wide water ahead is gone round, the line moved aside, when the way round is not much longer: aside no farther than the water
     * is wide. Round it the line itself is taken again as soon as it goes on.
     */
    private BlockPos nextPoint(ServerLevel level, double along) {
        double ahead = blocks > 0 ? Math.min(along + LEG, blocks + PAST) : along + LEG;
        if (shift != 0 && aside == 0 && level.hasChunkAt(column(along + LEG + CROSSING, 0))) {
            BlockPos back = fit(level, along, ahead, 0);
            if (back != null) { shift = 0; seenAt = Double.NaN; closed = null; return back; }
        }
        for (; aside < ASIDE.length; aside++) {
            if (!level.hasChunkAt(column(along + LEG + CROSSING, shift + ASIDE[aside]))) return null;
            BlockPos fit = fit(level, along, ahead, shift + ASIDE[aside]);
            if (fit != null) return fit;
        }
        if (shift == 0 && wideWater()) {
            see(level, along);
            if (seenWalk != 0 && seenWidth >= 0 && (seenWidth == 0 || Math.abs(seenWalk) <= seenWidth)) {
                shift = seenWalk; seenAt = Double.NaN; aside = 0; closed = null;
                return nextPoint(level, along);
            }
        }
        return null;
    }

    /** The way round and the width of the wide water met here, looked for once (each is some ten thousand blocks looked at). */
    private void see(ServerLevel level, double along) {
        if (along == seenAt) return;
        seenRound = round(level, along, false); seenWalk = round(level, along, true); seenWidth = width(level, along); seenAt = along;
    }

    private boolean wideWater() { return closed != null && closed.startsWith("большая вода"); }

    BlockPos column(double along, int aside) {
        return BlockPos.containing(startX + dirX * along - dirZ * aside, 0, startZ + dirZ * along + dirX * aside);
    }

    /**
     * The standing place {@code ahead} on the line moved {@code aside}, or past a narrow water there; null (and the reason noted)
     * when lava lies on the way to it or the water on the way is wider than a crossing. Every block of the way is looked at, not
     * the point alone: lava between him and a fit point is walked into by no search, and he is not to stand at its edge either.
     */
    private BlockPos fit(ServerLevel level, double along, double ahead, int aside) {
        int water = 0;
        boolean wet = false;
        BlockPos from = w.owner.blockPosition();
        for (double at = along + 1; at <= ahead + CROSSING; at++) {
            BlockPos top = top(level, column(at, aside), from);
            // No floor near (a stem, a wall under a roof): neither a point nor water.
            wet = top != null && level.getFluidState(top.below()).is(FluidTags.WATER);
            if (top == null) continue;
            from = top;
            if (lavaNear(level, top)) { closed = "лава, обойти не вышло."; return null; }
            if (swim || !wet) { if (at >= ahead) return top; water = 0; continue; }
            if (++water > CROSSING) break;
        }
        // Wide water: the leg ends in it. Not a puddle before a drop or a wall with no floor near: that is no way, «не пройти».
        if (wet && (closed == null || !closed.startsWith("лава"))) closed = "большая вода";
        return null;
    }

    /**
     * Where one stands in a column, {@code from} the standing place of the column before it. Under the open sky, the top of it, as
     * before. Under a roof (the Nether's bedrock, a cave, the trees) a top high above is out of reach, and a walk led there climbs
     * what is highest near (stream 29.11, #264: up a huge fungus, where he stood): then the floor near {@code from}, not below the
     * ground under it (a cave) and at most a few blocks up (a step, not the stem of a fungus). None there: in the Nether and on a
     * trunk null, else the top.
     */
    private static BlockPos top(ServerLevel level, BlockPos column, BlockPos from) {
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        int y = from.getY();
        if (top.getY() <= y + RISE || !level.dimensionType().hasCeiling() && level.canSeeSky(from)) return top;
        for (int at = y + RISE; at >= Math.max(y - FALL, level.getMinBuildHeight() + 1); at--) {
            BlockPos pos = column.atY(at);
            if (stands(level, pos)) return pos;
            if (at <= y && !open(level, pos)) break;
        }
        for (int at = y + RISE + 1; at <= y + RISE + CLIMB; at++) if (stands(level, column.atY(at))) return column.atY(at);
        // Under the trees by a cliff: its top, as before (the walk goes up the hill); the top of a trunk is no place to stand.
        return level.dimensionType().hasCeiling() || level.getBlockState(top.below()).is(BlockTags.LOGS) ? null : top;
    }

    /** Room for him here, on something solid or on water or lava (which the walk then looks at). */
    static boolean stands(ServerLevel level, BlockPos at) {
        BlockPos below = at.below();
        return open(level, at) && open(level, at.above())
                && (!level.getBlockState(below).getCollisionShape(level, below).isEmpty() || !level.getFluidState(below).isEmpty());
    }

    static boolean open(ServerLevel level, BlockPos at) {
        return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getFluidState(at).isEmpty();
    }

    /**
     * How wide the wide water on the line ahead is, to its far shore (narrow water before it is not counted); 0 when no shore is
     * seen within SHORE blocks or before the land not loaded yet (the sea), -1 when not loaded before the wide water.
     */
    private int width(ServerLevel level, double along) {
        int water = 0;
        BlockPos from = w.owner.blockPosition();
        for (double at = along + 1; at <= along + SHORE; at++) {
            if (!level.hasChunkAt(column(at, shift))) return water > CROSSING ? 0 : -1;
            BlockPos top = top(level, column(at, shift), from);
            if (top == null) continue;
            from = top;
            if (level.getFluidState(top.below()).is(FluidTags.WATER)) water++;
            else if (water > CROSSING) return water;
            else water = 0;
        }
        return 0;
    }

    /**
     * The way on is closed: he says by what and remembers it. Wide water met the first time gets the nearer way round it; met
     * again, or all round him (an island), he says honestly that the way on is over water, and names no new heading at random.
     */
    private void closedWay(ServerLevel level, double along) {
        boolean water = wideWater();
        String reason = closed == null ? "не пройти: обойти не вышло." : closed;
        if (water) {
            see(level, along);
            reason = "большая вода, " + (seenWidth > 0 ? "около " + seenWidth + " " + blocksWord(seenWidth) : "другого берега не видать") + ".";
        }
        // No blocks for the bridge is no way closed for good: with more of them the same order goes over.
        if (!water && crossing.why() != null) reason = "лава, обхода нет, " + crossing.why();
        else closedWays.add(new Closed(heading, item, w.owner.getX(), w.owner.getZ(), level.getGameTime(),
                water ? "большая вода" : closed != null && closed.startsWith("лава") ? "лава" : "нет прохода"));
        while (closedWays.size() > 16) closedWays.removeFirst();
        boolean island = water && HEADINGS.values().stream().noneMatch(other -> dry(level, other));
        String more = island ? " Кругом вода, мы на острове. Плывём? Или скажи «переплыви на лодке»." : water && waters(level) >= 2 ? " " + ONLY_WATER : water ? " " + detour(level, along) : "";
        w.finish(false, "Дальше на " + heading.name + " " + reason + more);
    }

    /**
     * The wide water that stopped him on this shore lately when the same order is given again from there (SWIM_NEAR, he or his
     * player): the player's
     * «плывём». Null for any other order (another heading, another thing looked for) or farther off.
     */
    private Closed swimTold(ServerLevel level) {
        long now = level.getGameTime();
        for (Closed earlier : closedWays)
            if (now - earlier.time <= REMEMBER_TICKS && earlier.what.equals("большая вода") && item.equals(earlier.item)
                    && (near(earlier, w.owner) || near(earlier, w.owner.getOwnerPlayer()))) return earlier;
        return null;
    }

    /** Within SWIM_NEAR of where it closed: he, or his player (he follows the player off the shore while they talk). */
    private static boolean near(Closed closing, net.minecraft.world.entity.Entity who) {
        return who != null && Math.hypot(closing.x - who.getX(), closing.z - who.getZ()) <= SWIM_NEAR;
    }

    /** A remembered closing this walk would lead into again, or null; {@code swum}, the water the player said to swim, is not one. */
    private Closed closedAhead(ServerLevel level, Heading heading, Closed swum) {
        long now = level.getGameTime();
        double length = Math.hypot(heading.x, heading.z);
        for (Closed earlier : closedWays) {
            if (now - earlier.time > REMEMBER_TICKS || earlier == swum) continue;
            double dx = earlier.x - w.owner.getX(), dz = earlier.z - w.owner.getZ(), far = Math.hypot(dx, dz);
            if (far <= REMEMBER_NEAR ? earlier.heading == heading
                    : far <= REMEMBER_AHEAD && !earlier.what.equals("нет прохода") && (dx * heading.x + dz * heading.z) / (far * length) >= Math.cos(Math.toRadians(30)))
                return earlier;
        }
        return null;
    }

    /** How many times wide water closed the way lately. */
    private long waters(ServerLevel level) {
        long now = level.getGameTime();
        return closedWays.stream().filter(earlier -> now - earlier.time <= REMEMBER_TICKS && earlier.what.equals("большая вода")).count();
    }

    /** Dry ground this heading from where he stands: land a leg away, with no lava and no water wider than a crossing before it. */
    private boolean dry(ServerLevel level, Heading heading) {
        double length = Math.hypot(heading.x, heading.z);
        int water = 0;
        BlockPos from = w.owner.blockPosition();
        for (int d = 1; d <= LEG + 2 * CROSSING; d++) {
            BlockPos column = BlockPos.containing(w.owner.getX() + heading.x / length * d, 0, w.owner.getZ() + heading.z / length * d);
            if (!level.hasChunkAt(column)) return false;
            BlockPos top = top(level, column, from);
            if (top == null) continue;
            from = top;
            if (lavaNear(level, top)) return false;
            if (level.getFluidState(top.below()).is(FluidTags.WATER)) { if (++water > CROSSING) return false; continue; }
            water = 0;
            if (d >= LEG) return true;
        }
        return false;
    }

    /**
     * The nearer way round wide water when it is longer than he takes by himself, as he offers it to the player: so far to the side
     * where the line ahead has dry ground again, then on along the heading; the player decides, swim or go round.
     */
    private String detour(ServerLevel level, double along) {
        see(level, along);
        if (seenRound == 0) return "Обойти тут негде. Плывём?";
        // From where he stands, aside of the line (the line may be moved round water already). Positive aside is to the right of
        // the heading: (-z, x); the left is (z, -x).
        int off = shift + seenRound - (int) Math.round((w.owner.getX() - startX) * -dirZ + (w.owner.getZ() - startZ) * dirX);
        Heading turn = byVector(off > 0 ? -heading.z : heading.z, off > 0 ? heading.x : -heading.x);
        int walk = Math.abs(off) + 4;
        return "Можно обойти: примерно " + walk + " " + blocksWord(walk) + " на " + turn.name + ", потом снова на " + heading.name + ". Плывём или обходим?";
    }

    /**
     * How far aside of the line he walks the line ahead has dry ground again, nearer side first, up to DETOUR blocks: signed as
     * ASIDE; 0 when none. {@code walked}: one he goes by himself, the way aside to it plain too.
     */
    private int round(ServerLevel level, double along, boolean walked) {
        String reason = closed;
        try {
            for (int off = 24; off <= DETOUR; off += 8) for (int side : new int[]{-1, 1}) {
                if (!level.hasChunkAt(column(along + LEG + CROSSING, shift + side * off))) continue;
                if (fit(level, along, along + LEG, shift + side * off) != null && (!walked || plain(level, along, shift + side * off))) return side * off;
            }
            return 0;
        } finally { closed = reason; }
    }

    /**
     * The way round is one he goes by himself: from where he stands aside to it, dry ground with no water, no lava, no step up
     * higher than a block nor down more than three (a wall, a cliff: then he asks); trees on it are stepped round.
     */
    private boolean plain(ServerLevel level, double along, int off) {
        BlockPos from = w.owner.blockPosition();
        int at = (int) Math.round((w.owner.getX() - startX) * -dirZ + (w.owner.getZ() - startZ) * dirX), side = Integer.signum(off - at);
        for (int s = at + side; side != 0 && s != off + side; s += side) {
            BlockPos column = column(along, s);
            if (!level.hasChunkAt(column)) return false;
            BlockPos top = top(level, column, from);
            // A trunk, or no floor near (a stem): stepped round, as a tree on a shore.
            if (top == null || level.getBlockState(top.below()).is(BlockTags.LOGS)) continue;
            if (top.getY() > from.getY() + 1 || top.getY() < from.getY() - 3 || !level.getFluidState(top.below()).isEmpty() || lavaNear(level, top)) return false;
            from = top;
        }
        return true;
    }

    private static Heading byVector(int x, int z) {
        for (Heading heading : HEADINGS.values()) if (heading.x == x && heading.z == z) return heading;
        throw new IllegalArgumentException(x + "," + z);
    }

    /** A moment of the walk for the model to say in his words, at once (not after the two-minute gap of other urgent remarks). */
    void say(String fact, String status) {
        w.owner.workStatus(status);
        w.owner.socialEvent(dev.aicompanion.CompanionConversation.URGENT_MARK + fact);
    }

    static boolean lavaNear(ServerLevel level, BlockPos top) {
        for (BlockPos pos : BlockPos.betweenClosed(top.offset(-2, -2, -2), top.offset(2, 0, 2)))
            if (level.getFluidState(pos).is(FluidTags.LAVA)) return true;
        return false;
    }

    private boolean found(ServerLevel level) {
        var owner = w.owner;
        AABB around = owner.getBoundingBox().inflate(SCAN_RADIUS, 8, SCAN_RADIUS);
        return switch (target) {
            case "village" -> level.structureManager().getStructureWithPieceAt(owner.blockPosition(), StructureTags.VILLAGE).isValid()
                    || !level.getEntitiesOfClass(Villager.class, around, Villager::isAlive).isEmpty();
            case "jungle" -> level.getBiome(owner.blockPosition()).is(BiomeTags.IS_JUNGLE);
            case "water", "forest" -> surface(level, target.equals("water")) >= 3;
            default -> !level.getEntitiesOfClass(Animal.class, around, animal -> animal.isAlive()
                    && (this.animal == null ? CompanionGame.Kind.of(animal) != null : animal.getType() == this.animal.type)).isEmpty();
        };
    }

    /** Columns round him (every fourth block) whose top is water, or a tree trunk. */
    private int surface(ServerLevel level, boolean water) {
        int count = 0;
        BlockPos at = w.owner.blockPosition();
        for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx += 4) for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz += 4) {
            BlockPos column = at.offset(dx, 0, dz);
            if (!level.hasChunkAt(column)) continue;
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column).below();
            if (water ? level.getFluidState(top).is(FluidTags.WATER) : level.getBlockState(top).is(BlockTags.LOGS)) count++;
        }
        return count;
    }

    /** «1 блок», «3 блока», «200 блоков». */
    static String blocksWord(int count) {
        int last = count % 10, tens = count % 100;
        return last == 1 && tens != 11 ? "блок" : last >= 2 && last <= 4 && (tens < 12 || tens > 14) ? "блока" : "блоков";
    }
}
