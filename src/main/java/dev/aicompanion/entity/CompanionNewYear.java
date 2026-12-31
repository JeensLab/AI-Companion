package dev.aicompanion.entity;

import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Supplier;

/**
 * The New Year's Oleg, all under the player's one switch «Новогодний Олег»: the snowball game on request (with real snowballs
 * from his bag, gathered from real snow when he has none) and the salute of real rockets, crafted from his bag when he has
 * none, both asked by the local commands only, no model request; and his greeting on the New Year, once a year in a world.
 * Only the year of that greeting is saved, with the player: a reload ends whatever he was at. The hat is the client's own (client/CompanionSantaHatLayer).
 */
public final class CompanionNewYear {
    /** Why a festive ask cannot even reach him: he is dead, gone or in another world. Null when he is here. */
    public static String away(ServerPlayer player, CompanionEntity companion) {
        if (companion != null && companion.isAlive() && companion.level() == player.level()) return null;
        if (companion != null && companion.isAlive()) return "Я сейчас в другом мире, праздник подождёт.";
        return CompanionMemorial.get(player.getServer()).whyAway(player, "Меня сейчас нет рядом. Позови, и устроим.");
    }

    /** The abilities' names of what may be asked (client/CompanionAbilities). */
    public static final String SNOWBALLS = "snowball_game", FIREWORKS = "fireworks";
    public static final int MOST_ROCKETS = 5;
    private static final int ROCKET_PAUSE = 30, GREETING_ROCKETS = 3, SETTLED_TICKS = 100;
    /** In the player's saved data: the year he was last greeted in this world. */
    public static final String GREETED = "aicompanion:newyear_greeted";
    /** A game is about a minute long, or till one side has this many hits. */
    static final int GAME_TICKS = 20 * 60, WINNING = 5;
    private static final int ENOUGH = 3, WET_TICKS = 40, GATHERED = 16, SNOW_RANGE = 12, MONSTER_RANGE = 12, GATHER_TICKS = 20 * 60 * 3;
    private static final double LEFT_BLOCKS = 24, THROW_BLOCKS = 16;

    private enum State { IDLE, GATHERING, PLAYING, SALUTE }

    private final CompanionEntity c;
    private boolean on = true;
    private State state = State.IDLE;
    private final java.util.ArrayDeque<CompanionObtain.Step> steps = new java.util.ArrayDeque<>();
    private long until, nextThrow, nextRemark, graceUntil, emptySince;
    private int startTick, mine, theirs;
    private float playerHealth;
    private int rockets, wet;
    /** The last craft had all it takes but no room for what it makes. */
    private boolean noRoom;
    private static final String NO_ROOM_FOR_SNOW = "В сумке нет места под снежки. Освободи ячейку.";
    /** Today, for the greeting: none until the client's settings arrive (client/CompanionPreferences), or a GameTest's own. */
    private Supplier<LocalDate> today;
    /** How far his throw strays and how often it is meant to miss: a GameTest sets both to nothing. */
    private double spread = .05, missChance = .3;

    CompanionNewYear(CompanionEntity c) { this.c = c; }

    /** The hat is worn from 20 December to 10 January by the computer's clock. */
    public static boolean hatSeason(LocalDate day) {
        return day.getMonth() == Month.DECEMBER && day.getDayOfMonth() >= 20 || day.getMonth() == Month.JANUARY && day.getDayOfMonth() <= 10;
    }

    /** The player's switch: off ends whatever is going on. */
    public void setOn(boolean on) {
        this.on = on;
        if (!on) stop("switch_off");
    }

    public void setToday(Supplier<LocalDate> today) { this.today = today; }

    public boolean active() { return state != State.IDLE; }
    public boolean playing() { return state == State.PLAYING; }
    public boolean saluting() { return state == State.SALUTE; }
    /** Hits of this or the last game: his on the player, then the player's on him. */
    public int hitsOnPlayer() { return mine; }
    public int hitsOnHim() { return theirs; }
    public void aimExactly() { spread = 0; missChance = 0; }

    /** «Давай в снежки»: the game, or first the snow for it, or an honest reason against. */
    public void snowballs(ServerPlayer player) {
        if (!(c.level() instanceof ServerLevel level)) return;
        if (!on) { say("Новогодний режим выключен в настройках, так что без снежков."); return; }
        if (state == State.PLAYING) { say("Да мы уже играем! Лови!", "Мы и так играем, не зевай!", "Уже идёт бой, ты где?"); return; }
        if (state == State.SALUTE) { say("Дай салют отгремит, и в бой!", "Секунду, досалютую.", "Сначала салют, потом снежки."); return; }
        // His own digging for this game is no other business to be busy with.
        if (state == State.GATHERING) { say("Да леплю уже, сейчас начнём!", "Погоди, ещё снежки не готовы.", "Уже вооружаюсь, не торопи."); return; }
        String refusal = refusal(level, player);
        if (refusal != null) { say(refusal); return; }
        int have = count(Items.SNOWBALL);
        if (have >= ENOUGH) { makeRoomFor("snowballs"); begin(player); return; }
        boolean snow = snowNear(level);
        boolean room = c.canStore(new ItemStack(Items.SNOWBALL));
        // A snowball or two make no game while there is snow to make more of; with none to make, they are what he plays with.
        if (have > 0 && (!snow || !room)) { makeRoomFor("snowballs"); begin(player); return; }
        if (!room) { say(NO_ROOM_FOR_SNOW); return; }
        if (!snow) {
            say("Снежков нет, и снега рядом нет. Из воздуха не слеплю.", "Лепить не из чего: в сумке пусто и вокруг ни снежинки.",
                    "Ни снежка, ни сугроба. Отведи меня туда, где снег: иди первым, а я за тобой.");
            return;
        }
        // The same chain a model's «добудь снежки» unfolds to: a shovel first if he has none, then the snow itself.
        var plan = c.obtainPlan("minecraft:snowball", GATHERED);
        if (plan.refused()) {
            if (have > 0) { makeRoomFor("snowballs"); begin(player); }
            else say(plan.refusal());
            return;
        }
        makeRoomFor("snowballs");
        steps.clear();
        steps.addAll(plan.steps());
        state = State.GATHERING;
        until = level.getGameTime() + GATHER_TICKS;
        say("Сейчас налеплю боеприпасов, не уходи!", "Погоди, наскребу снежков лопатой.", "Минутку, вооружаюсь. Не подглядывай!");
    }

    /**
     * «Запусти фейерверк»: up to {@link #MOST_ROCKETS} real rockets of his bag, one at a time, under the open sky. With too few he
     * crafts more by the game's own recipes, with a star for the burst when the powder and a dye are there.
     */
    public void fireworks(ServerPlayer player, int asked) {
        if (!(c.level() instanceof ServerLevel level)) return;
        if (!on) { say("Новогодний режим выключен в настройках, салюта не будет."); return; }
        if (state == State.PLAYING) { say("Доиграем в снежки, потом салют!", "Руки в снегу! Сначала доиграем.", "Погоди, у нас бой идёт."); return; }
        if (state == State.SALUTE) { say("Уже салютую, смотри вверх!", "Да вот же он, голову подними!", "Не торопи, ракеты летят."); return; }
        if (level.dimensionType().hasCeiling()) { say("В Незере салют не пускаю: неба нет, а рвануть может по нам."); return; }
        String refusal = refusal(level, player);
        if (refusal != null) { say(refusal); return; }
        if (launchCell(level) == null) {
            say("Под крышей не запускаю, выйдем на воздух.", "Тут потолок: ракета вернётся к нам. Пошли под небо.", "Нужно открытое небо, не то устроим салют в комнате.");
            return;
        }
        int want = Math.max(1, Math.min(MOST_ROCKETS, asked));
        boolean elytra = flies(player);
        noRoom = false;
        // Three rockets a craft: two crafts cover the most that is asked. A plain one is not made when it would be kept for wings.
        for (int i = 0; i < 2 && usableRockets(player) < want && craftRockets(level, !elytra); i++) { }
        int have = usableRockets(player);
        if (have == 0) {
            if (noRoom) say("Из чего крутить, есть, а в сумке нет места под ракеты. Освободи ячейку.");
            else if (elytra && rocketWith(stack -> !bangs(stack))) say("Простые ракеты приберегу тебе для элитр. Дай порох и краситель, сделаю со взрывом.");
            else if (rocketWith(stack -> bangs(stack) && stack.get(DataComponents.FIREWORKS).flightDuration() < 1))
                say("Эти ракеты без порохового заряда: рванут прямо возле нас. Не запущу.");
            else say("Ракет нет. Нужны бумага и порох, а чтобы бабахнуло, ещё порох и краситель.",
                    "Салют отменяется: дай бумагу и порох, а для взрыва ещё порох с красителем.",
                    "Пусто. Принеси бумагу, порох и краситель, и будет красиво. Без бумаги и пороха никак.");
            return;
        }
        salute(level, player, Math.min(want, have));
        if (!bangs(c.getItem(rocketSlot(player))))
            say("Звезда не вышла, так что без взрыва: только свист. Нужны порох и краситель.", "Взрыва не будет, ракеты без звезды. Зато летят!",
                    "Эти без звёзд: фьють, и всё. Неси краситель и порох.");
        else say("Внимание, салют!", "Головы вверх, начинаем!", "С наступающим! Смотри на небо.", "Бахаем! Уши не закрывать.");
        CompanionDiagnostics.event(c.diagnosticTrace(), "salute_begin", "entity", c.getUUID(), "rockets", rockets);
    }

    private void salute(ServerLevel level, ServerPlayer player, int count) {
        makeRoomFor("fireworks");
        state = State.SALUTE;
        rockets = count;
        nextThrow = level.getGameTime() + 15;
        startTick = c.tickCount;
        playerHealth = player.getHealth();
        c.getNavigation().stop();
    }

    /**
     * On 1 or 2 January, once a year in this world: the first moment he is free and calm beside the player, so at midnight if they
     * are playing then. With rockets of his bag and the sky open, up to three of them; none is crafted for it.
     */
    private void greet(ServerLevel level) {
        LocalDate day = today.get();
        if (day.getMonth() != Month.JANUARY || day.getDayOfMonth() > 2 || c.tickCount < SETTLED_TICKS || !c.talksOnOwn()) return;
        ServerPlayer player = c.getOwnerPlayer();
        if (player == null || !player.isAlive() || player.isSpectator()) return;
        // On his way to bed or indoors for the night: the greeting waits, the year is not spent.
        if (c.sleep.preparingAutomatically() || c.isSleeping()) return;
        var kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (kept.getInt(GREETED) == day.getYear() || refusal(level, player) != null || c.campfire().active() || c.breathBet().active() || c.hasPendingLoot()
                || player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < CompanionAutonomy.COMBAT_TICKS) return;
        kept.putInt(GREETED, day.getYear());
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        say("С Новым годом! Желаю алмазов под ногами и ни одного крипера за спиной.", "С Новым годом! Пусть кирка не ломается, а сундуки не пустеют.",
                "С наступившим! Обещаю в этом году почти не падать в лаву.", "С Новым годом, напарник! Мандаринов нет, зато есть я.",
                "С Новым годом! Загадывай желание, только не «накопай ещё булыжника».");
        CompanionDiagnostics.event(c.diagnosticTrace(), "new_year_greeting", "entity", c.getUUID(), "year", day.getYear());
        int have = Math.min(GREETING_ROCKETS, usableRockets(player));
        if (have > 0 && !level.dimensionType().hasCeiling() && launchCell(level) != null) salute(level, player, have);
    }

    /** A cell beside him with nothing at all above it, or null. */
    private BlockPos launchCell(ServerLevel level) {
        BlockPos feet = c.blockPosition();
        for (BlockPos cell : new BlockPos[]{feet.relative(c.getDirection()), feet, feet.relative(c.getDirection().getClockWise()),
                feet.relative(c.getDirection().getCounterClockWise())}) {
            if (level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty()
                    && level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, cell.getX(), cell.getZ()) <= cell.getY() + 1) return cell;
        }
        return null;
    }

    private void launch(ServerLevel level, ServerPlayer player) {
        int slot = rocketSlot(player);
        BlockPos cell = launchCell(level);
        if (slot < 0 || cell == null) {
            say(slot < 0 ? "Ракеты кончились, салют окончен." : "Ушли под крышу, салют окончен.");
            stop(slot < 0 ? "no_rockets" : "roof");
            return;
        }
        ItemStack held = c.getItem(slot);
        var rocket = new FireworkRocketEntity(level, c, cell.getX() + .5, cell.getY() + 1, cell.getZ() + .5, held.copyWithCount(1));
        c.animateAction(1, cell.above(8), held);
        spend(slot);
        c.setChanged();
        c.refreshInventorySummary();
        level.addFreshEntity(rocket);
        if (--rockets > 0) return;
        say("Вот это я понимаю праздник!", "Всё, отстрелялся. Аплодисменты можно.", "Красота! Почти как у людей.", "Салют окончен. Соседи в восторге.");
        stop("salute_done");
    }

    /** Whether a rocket of this kind lies in his bag as his own to spend. */
    private boolean rocketWith(java.util.function.Predicate<ItemStack> kind) {
        return spare(stack -> stack.is(Items.FIREWORK_ROCKET) && kind.test(stack)) >= 0;
    }

    private static boolean bangs(ItemStack rocket) {
        var flight = rocket.get(DataComponents.FIREWORKS);
        return flight != null && !flight.explosions().isEmpty();
    }

    private static boolean flies(ServerPlayer player) {
        // By the item: elytra that are worn, enchanted or named are no other thing.
        return player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof ElytraItem
                || player.getInventory().contains(stack -> stack.getItem() instanceof ElytraItem);
    }

    /**
     * A rocket the salute may spend: not one he carries for the player; a plain one is the flight fuel of a player with wings; a
     * bursting one needs a fuse, or it goes off beside them.
     */
    private boolean mayLaunch(ItemStack stack, ServerPlayer player) {
        if (!stack.is(Items.FIREWORK_ROCKET) || c.carriedForPlayer(stack)) return false;
        return bangs(stack) ? stack.get(DataComponents.FIREWORKS).flightDuration() >= 1 : !flies(player);
    }

    private int usableRockets(ServerPlayer player) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (mayLaunch(c.getItem(slot), player)) count += c.getItem(slot).getCount();
        return count;
    }

    /** The bursting ones first. */
    private int rocketSlot(ServerPlayer player) {
        int plain = -1;
        for (int slot = 0; slot < c.getContainerSize(); slot++) {
            if (!mayLaunch(c.getItem(slot), player)) continue;
            if (bangs(c.getItem(slot))) return slot;
            plain = slot;
        }
        return plain;
    }

    /** One craft of rockets from his bag: paper, gunpowder and a star if there is one or can be made. */
    private boolean craftRockets(ServerLevel level, boolean plainToo) {
        int paper = spare(stack -> stack.is(Items.PAPER)), powder = spare(stack -> stack.is(Items.GUNPOWDER));
        if (paper < 0 || powder < 0) return false;
        int star = spare(stack -> stack.is(Items.FIREWORK_STAR)), dye = spare(stack -> stack.getItem() instanceof DyeItem);
        // A star takes a gunpowder of its own, and one more is left for the rocket.
        if (star < 0 && dye >= 0 && count(Items.GUNPOWDER) >= 2 && craft(level, powder, dye)) {
            star = spare(stack -> stack.is(Items.FIREWORK_STAR));
            paper = spare(stack -> stack.is(Items.PAPER));
            powder = spare(stack -> stack.is(Items.GUNPOWDER));
            if (paper < 0 || powder < 0) return false;
        }
        if (star >= 0) return craft(level, paper, powder, star);
        return plainToo && craft(level, paper, powder);
    }

    private int spare(java.util.function.Predicate<ItemStack> wanted) {
        for (int slot = 0; slot < c.getContainerSize(); slot++)
            if (wanted.test(c.getItem(slot)) && !c.carriedForPlayer(c.getItem(slot))) return slot;
        return -1;
    }

    /** The game's own recipe over one item of each of these cells of the bag; nothing is taken unless the result fits. */
    private boolean craft(ServerLevel level, int... slots) {
        List<ItemStack> grid = new ArrayList<>();
        for (int slot : slots) grid.add(c.getItem(slot).copyWithCount(1));
        while (grid.size() < 4) grid.add(ItemStack.EMPTY);
        CraftingInput input = CraftingInput.of(2, 2, grid);
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, level);
        if (recipe.isEmpty()) return false;
        ItemStack made = recipe.get().value().assemble(input, level.registryAccess());
        if (made.isEmpty()) return false;
        if (!c.canStore(made)) { noRoom = true; return false; }
        for (int slot : slots) spend(slot);
        c.setChanged();
        c.storeInCompanionInventory(made);
        c.refreshInventorySummary();
        return true;
    }

    /** The next step of the gathering, or the game once there is no step left. */
    private void gather(ServerLevel level, ServerPlayer player) {
        var step = steps.poll();
        if (step != null) {
            // The order of this game's own step must not end the game.
            state = State.IDLE;
            var result = CompanionEvents.executeAction(player, step.type(), step.item(), step.count());
            if (result.success()) state = State.GATHERING;
            else say(result.message());
            return;
        }
        String refusal = refusal(level, player);
        if (count(Items.SNOWBALL) > 0 && refusal == null) { begin(player); return; }
        if (count(Items.SNOWBALL) > 0) say(refusal);
        else if (!c.canStore(new ItemStack(Items.SNOWBALL))) say(NO_ROOM_FOR_SNOW);
        else say("Не вышло набрать снежков, в другой раз.");
        stop("no_snowballs");
    }

    /** Why nothing festive can begin now, or null. */
    private String refusal(ServerLevel level, ServerPlayer player) {
        if (player.level() != c.level() || c.distanceToSqr(player) > LEFT_BLOCKS * LEFT_BLOCKS) return "Подойди поближе, отсюда не получится.";
        if (c.getTarget() != null || monsterNear(level, player)) return "Какой праздник, монстры рядом!";
        if (c.deathTrip.active()) return "Сначала заберу вещи, потом праздник.";
        if (c.busyForOrders() || CompanionAgenda.suppressesDeeds(c)) return "Я занят делом. Скажи «стоп», и начнём.";
        if (c.isInWater() || c.isPassenger() || c.isSelfRescuing()) return "Не сейчас, дай на ноги встать.";
        return null;
    }

    /** His own pastimes and his way to bed give way to what the player asked for. */
    private void makeRoomFor(String why) {
        c.sleep.giveWayToOrder();
        c.campfire().playerOrder(why);
        c.gestures.end();
        c.breathBet().playerOrder();
        c.autonomy().dropDeed(why);
    }

    private void begin(ServerPlayer player) {
        state = State.PLAYING;
        long now = c.level().getGameTime();
        until = now + GAME_TICKS;
        nextThrow = now + 30;
        nextRemark = 0;
        emptySince = 0;
        mine = theirs = 0;
        startTick = c.tickCount;
        playerHealth = player.getHealth();
        c.getNavigation().stop();
        say("Ну всё, берегись! Играем до пяти попаданий.", "Снежный бой объявляю открытым! До пяти.",
                "Прячься, у меня разряд по метанию снежков. До пяти!", "Лепи свои снежки, а я начинаю. До пяти!");
        CompanionDiagnostics.event(c.diagnosticTrace(), "snowball_game_begin", "entity", c.getUUID(), "snowballs", count(Items.SNOWBALL));
    }

    /** An order of the player ends it. True if something was going on. */
    boolean playerOrder(String action) {
        c.gestures.end(); // every order passes here
        if (state == State.IDLE) return false;
        if (state == State.SALUTE) say("Ладно, сворачиваю салют.", "Как скажешь, гашу фитиль.", "Всё, салют окончен.");
        if (state == State.GATHERING) say("Ладно, снежки потом.", "Как скажешь, бросаю лепить.", "Отложим снежный бой.");
        if (state == State.PLAYING) say("Ладно, перемирие. " + score(), "Всё, бросаю. " + score(), "Как скажешь, складываю снежки. " + score());
        stop("player_order:" + action);
        return true;
    }

    /** Ends it without a word: death, a portal, a stop. */
    void stop(String why) {
        if (state == State.IDLE) return;
        if (state == State.PLAYING) {
            graceUntil = c.level().getGameTime() + 40; // what is still in the air is no attack either
            c.getNavigation().stop();
        }
        boolean gathering = state == State.GATHERING;
        rockets = wet = 0;
        state = State.IDLE;
        // The digging for the game ends with it; after a player's order what runs is that order's own.
        if (gathering && (why.equals("switch_off") || why.equals("player_left") || why.equals("gathering_too_long"))) {
            say(why.equals("switch_off") ? "Новогодний режим выключили, больше не леплю."
                    : why.equals("player_left") ? "Без тебя лепить не буду, снежки потом." : "Долго вожусь со снегом. Давай в другой раз.");
            if (c.hasActiveWorkOrder() || c.isGatheringTask()) c.stopGathering();
        }
        CompanionDiagnostics.event(c.diagnosticTrace(), "new_year_end", "entity", c.getUUID(), "why", why, "mine", mine, "theirs", theirs);
    }

    /** Every tick on the server. */
    void tick() {
        if (!(c.level() instanceof ServerLevel level)) return;
        if (state == State.IDLE) {
            if (on && today != null && c.tickCount % 20 == 0) greet(level);
            return;
        }
        ServerPlayer player = c.getOwnerPlayer();
        // While he digs snow it is he who goes off, so the distance counts only once the fun has begun.
        if (player == null || !player.isAlive() || player.isSpectator()
                || state != State.GATHERING && c.distanceToSqr(player) > LEFT_BLOCKS * LEFT_BLOCKS) {
            stop("player_left");
            return;
        }
        long now = level.getGameTime();
        if (state == State.GATHERING) {
            if (now > until) stop("gathering_too_long");
            else if (!c.hasActiveWorkOrder() && !c.isGatheringTask() && !c.hasPendingLoot()) gather(level, player);
            return;
        }
        if (c.lastHurtTick > startTick || player.getHealth() < playerHealth - .01F) {
            if (state == State.SALUTE) say("Салют отставить, тут бьют!");
            else say("Стоп игра, тут уже по-настоящему бьют! " + score(), "Тайм-аут, кому-то досталось всерьёз. " + score(),
                    "Всё, игрушки кончились. " + score());
            stop("hurt");
            return;
        }
        playerHealth = player.getHealth();
        if (c.getTarget() != null || c.tickCount % 5 == 0 && monsterNear(level, player)) {
            if (state == State.SALUTE) say("Салют отставить, монстр!");
            else say("Стоп игра, монстр! " + score(), "Перерыв, у нас гости! " + score(), "Прячь снежки, тут нечисть! " + score());
            stop("monster");
            return;
        }
        wet = c.isInWater() ? wet + 1 : 0;
        if (c.hasActiveWorkOrder() || c.isGatheringTask() || c.autonomy().running() || wet > WET_TICKS || c.isPassenger() || c.isSleeping()
                || c.isSelfRescuing() || c.deathTrip.active()) {
            if (state == State.SALUTE) say("Салют отставить, не до него.");
            else say("Всё, мне не до снежков. " + score(), "Прервёмся, у меня тут другое. " + score());
            stop("busy");
            return;
        }
        if (state == State.SALUTE) {
            if (now >= nextThrow) {
                nextThrow = now + ROCKET_PAUSE;
                launch(level, player);
            }
            return;
        }
        if (now >= until) { finish(); return; }
        if (count(Items.SNOWBALL) == 0) {
            // The last one is still in the air.
            if (emptySince == 0) emptySince = now;
            else if (now - emptySince > 30) finish();
            return;
        }
        if (now >= nextThrow && c.distanceTo(player) <= THROW_BLOCKS && c.getSensing().hasLineOfSight(player) && throwAt(level, player))
            nextThrow = now + 30 + c.getRandom().nextInt(20);
    }

    private void finish() {
        if (mine > theirs) say("Моя взяла! " + score() + " Тренируйся.", "Победа за мной! " + score() + " Без обид, я просто гений.",
                score() + " Чемпион по снежкам перед тобой, автографы потом.");
        else if (mine < theirs) say("Твоя взяла. " + score() + " Мне снег в глаза попал!", "Сдаюсь! " + score() + " Это всё ветер.",
                score() + " Ладно, поддавался я. Почти.");
        else say("Ничья! " + score() + " Победила дружба и мокрые носки.", score() + " Поровну. Требую реванш!",
                    "Ничья. " + score() + " Зато согрелись.");
        stop("finished");
    }

    private String score() { return "Счёт: у меня " + mine + ", у тебя " + theirs + "."; }

    /** One real snowball from his bag in an arc at the player, unless someone else stands in the way. */
    private boolean throwAt(ServerLevel level, ServerPlayer player) {
        Vec3 from = new Vec3(c.getX(), c.getEyeY() - .1, c.getZ());
        Vec3 aim = player.position().add(0, player.getBbHeight() * .6, 0);
        if (c.getRandom().nextDouble() < missChance) {
            Vec3 side = new Vec3(from.z - aim.z, 0, aim.x - from.x).normalize();
            aim = aim.add(side.scale(c.getRandom().nextBoolean() ? 1.4 : -1.4));
        }
        if (someoneBetween(level, player, from, aim)) return false;
        int slot = slot(Items.SNOWBALL);
        ItemStack held = c.getItem(slot);
        var ball = new Thrown(level, c);
        ball.setItem(held.copyWithCount(1));
        // The game moves a snowball by its speed, keeps 0.99 of it and takes 0.03 off the climb each tick: solved for the flight's time.
        double dx = aim.x - from.x, dy = aim.y - from.y, dz = aim.z - from.z;
        double ticks = Math.max(5, Math.sqrt(dx * dx + dz * dz) / .7), sum = (1 - Math.pow(.99, ticks)) / .01;
        ball.setDeltaMovement(new Vec3(dx / sum, (dy + 3 * (ticks - sum)) / sum, dz / sum).add(
                c.getRandom().nextGaussian() * spread, c.getRandom().nextGaussian() * spread, c.getRandom().nextGaussian() * spread));
        c.animateAction(1, BlockPos.containing(aim), held);
        c.getLookControl().setLookAt(player, 30, 30);
        spend(slot);
        c.setChanged();
        c.refreshInventorySummary();
        level.addFreshEntity(ball);
        c.playSound(SoundEvents.SNOWBALL_THROW, .5F, .4F / (c.getRandom().nextFloat() * .4F + .8F));
        return true;
    }

    private boolean someoneBetween(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 to) {
        for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(1.5),
                other -> other != c && other != player && other.isAlive())) {
            AABB body = other.getBoundingBox().inflate(.8);
            if (body.contains(from) || body.clip(from, to).isPresent()) return true;
        }
        return false;
    }

    private static final class Thrown extends Snowball {
        private final CompanionEntity by;
        Thrown(ServerLevel level, CompanionEntity by) { super(level, by); this.by = by; }
        @Override protected void onHitEntity(EntityHitResult result) {
            super.onHitEntity(result);
            if (result.getEntity() == by.getOwnerPlayer()) by.newYear.scored();
        }
    }

    /** Just after a game he is still on his way back to the player: the night's one try for the bed waits for him. */
    boolean walkingBack(ServerPlayer player) {
        return c.level().getGameTime() < graceUntil + 160 && c.distanceToSqr(player) > 8 * 8;
    }

    private void scored() {
        if (state != State.PLAYING) return;
        mine++;
        if (mine >= WINNING) finish();
        else remark("Есть! Прямо в цель.", "Попал! Снайпер, между прочим.", "Ха, получи!", "Это тебе с наступающим!", "Ой, прости. Нет, не прости!");
    }

    /**
     * The player's snowball while they play (CompanionEntity.hurt): a point to the player, and no blow at all, so no grumble, no
     * grudge and no end of the game.
     */
    boolean struckBySnowball(DamageSource source) {
        // Running into his own snowball is no blow either.
        if (source.getDirectEntity() instanceof Thrown ball && ball.by == c) return true;
        if (!(source.getDirectEntity() instanceof Snowball) || !(source.getEntity() instanceof ServerPlayer player)
                || !player.getUUID().equals(c.getOwnerId())) return false;
        // While he digs for the game the player's snowball is part of the fun already, with no point for it yet.
        if (state != State.PLAYING) return state == State.GATHERING || c.level().getGameTime() < graceUntil;
        theirs++;
        if (theirs >= WINNING) finish();
        else remark("Ай, холодно же!", "За шиворот! Ну ты даёшь.", "Засчитано. Случайно, конечно.", "Эй, в шапку-то за что?", "Метко. Запомню!");
        return true;
    }

    private void remark(String... lines) {
        long now = c.level().getGameTime();
        if (now < nextRemark) return;
        nextRemark = now + 60;
        say(lines);
    }

    /** Not the same words twice in a row. */
    private void say(String... lines) {
        String line = lines[c.getRandom().nextInt(lines.length)];
        if (line.equals(lastLine) && lines.length > 1) line = lines[(java.util.Arrays.asList(lines).indexOf(line) + 1) % lines.length];
        lastLine = line;
        c.autonomySay(line, false);
    }

    private String lastLine = "";

    /**
     * A monster one of them sees, set on a fight: not one in a cave under their feet, nor a calm enderman passing by. A zombified
     * piglin counts even when calm: a stray snowball past the player raises the whole group.
     */
    private boolean monsterNear(ServerLevel level, ServerPlayer player) {
        return !level.getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().minmax(player.getBoundingBox()).inflate(MONSTER_RANGE),
                one -> one.isAlive() && CompanionCombat.hostile(one) && (one instanceof ZombifiedPiglin || !c.combat.calm(one))
                        && (c.hasLineOfSight(one) || player.hasLineOfSight(one))).isEmpty();
    }

    private boolean snowNear(ServerLevel level) {
        BlockPos at = c.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-SNOW_RANGE, -4, -SNOW_RANGE), at.offset(SNOW_RANGE, 4, SNOW_RANGE))) {
            var block = level.getBlockState(pos);
            if (block.is(Blocks.SNOW) || block.is(Blocks.SNOW_BLOCK)) return true;
        }
        return false;
    }

    /** One item out of a cell of the bag; the cell it empties holds no leftover stack. */
    private void spend(int slot) {
        ItemStack stack = c.getItem(slot);
        stack.shrink(1);
        if (stack.isEmpty()) c.setItem(slot, ItemStack.EMPTY);
    }

    private int slot(net.minecraft.world.item.Item item) {
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) return slot;
        return -1;
    }

    private int count(net.minecraft.world.item.Item item) {
        int count = 0;
        for (int slot = 0; slot < c.getContainerSize(); slot++) if (c.getItem(slot).is(item)) count += c.getItem(slot).getCount();
        return count;
    }

    /** While they play he keeps a few blocks off the player, steps about and looks at the player; for the salute he stands. */
    static final class PlayGoal extends Goal {
        private final CompanionEntity c;
        private int wait;
        PlayGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }
        @Override public boolean canUse() { return (c.newYear.state == State.PLAYING || c.newYear.state == State.SALUTE) && c.getOwnerPlayer() != null; }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { wait = 0; c.getNavigation().stop(); }
        @Override public void stop() { c.getNavigation().stop(); }
        @Override public void tick() {
            ServerPlayer player = c.getOwnerPlayer();
            if (player == null) return;
            if (c.newYear.state == State.SALUTE) {
                c.getNavigation().stop();
                c.getLookControl().setLookAt(c.getX() + c.getDirection().getStepX() * 2, c.getEyeY() + 6, c.getZ() + c.getDirection().getStepZ() * 2);
                return;
            }
            c.getLookControl().setLookAt(player, 30, 30);
            if (--wait > 0) return;
            wait = 20 + c.getRandom().nextInt(20);
            double distance = c.distanceTo(player);
            Vec3 to = distance < 5 ? DefaultRandomPos.getPosAway(c, 6, 2, player.position())
                    : distance > 10 ? DefaultRandomPos.getPosTowards(c, 6, 2, player.position(), Math.PI / 2) : DefaultRandomPos.getPos(c, 3, 2);
            if (to == null || distance >= 5 && distance <= 10 && (to.distanceTo(player.position()) < 5 || to.distanceTo(player.position()) > 10)) return;
            c.getNavigation().moveTo(to.x, to.y, to.z, 1.2);
        }
    }
}
