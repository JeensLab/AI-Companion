package dev.aicompanion.entity;

import dev.aicompanion.CompanionActivityOfferSession;
import dev.aicompanion.CompanionDiagnostics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.FluidState;

import java.util.EnumSet;
import java.util.List;
import java.util.regex.Pattern;

/**
 * The bet «who stays under water longer» (#105, SPOR1): he stays on the bank and times the player's head under water by
 * server ticks. Nothing of the bet itself is saved, only the player's record of this world, in his persisted data.
 */
public final class CompanionBreathBet {
    /** Nobody dived this long: the bet is off. */
    static final int WAIT_TICKS = 20 * 45;
    /** A head under for less is a splash, not a dive. */
    static final int MIN_DIVE = 60;
    /** With water breathing a dive has no end of its own. */
    static final int MAX_DIVE = 20 * 60 * 5;
    private static final int SHOUT_EVERY = 60, LOW_AIR = 30, PLAYER_RANGE = 16, LEFT_RANGE = 32;
    private static final String RECORD = "aicompanion_underwater_record";

    private static final String PREFIX = "(?:(?:а|ну|слушай|эй|может|давай|давайте|го|погнали) )*";
    private static final String WHO = "кто (?:из нас )?";
    private static final String LAST = "(?:продержится|продержимся|просидит|просидим|пробудет|не дышит|задержит дыхание|задержим дыхание)";
    private static final String LONGER = "(?:" + WHO + "дольше(?: " + LAST + ")? под водой|" + WHO + "под водой дольше(?: " + LAST + ")?)";
    private static final String BET = "(?:(?:по)?спорим|поспорить|(?:на )?спор|посоревнуемся|соревнуемся)(?: с тобой| на спор| что)?";
    private static final String MINE = "(?:продержусь|просижу|пробуду)";
    private static final Pattern ASKED = Pattern.compile(PREFIX + "(?:"
            + BET + "(?: " + LONGER + "| под водой"
            + "| " + WHO + "дольше (?:задержит|задержим) дыхание(?: под водой)?"
            + "| я дольше тебя " + MINE + " под водой| я " + MINE + " под водой дольше тебя)"
            + "|(?:на спор )?" + LONGER + "(?: " + BET + ")?"
            + "|засеки(?: мне)?(?: время)?(?: сколько)?(?: секунд)?(?: я)?(?: (?:продержусь|просижу|пробуду|не вынырну))? под водой"
            + ")(?: я или ты| ты или я)?(?: пожалуйста)?");
    /** What agrees to his own offer besides the words of consent to any offer of his. */
    private static final Pattern TAKEN = Pattern.compile("(?:ну )?(?:а )?(?:(?:да|ок|окей) )?(?:давай )?(?:(?:по)?спорим|(?:на )?спор)"
            + "|(?:ну )?(?:забились|погнали|го|поехали|а давай|не слабо)");
    /** «Давай сходи», «давай принеси» agree to an errand, not to a bet. */
    private static final Pattern ERRAND = Pattern.compile("(?U).*\\b(?:сходи|отнеси|собери|принеси|узнай)\\b.*");
    private static final List<String> START = List.of("Спорим! Ныряй, а я засекаю. Я тут, на берегу, на подстраховке.",
            "Забились! Голову под воду — и время пошло. Я сужу с суши, судьям мокнуть нельзя.",
            "Идёт! Ныряй первым. Я пока разомнусь. Морально.",
            "Принято. Как скроешься под водой, начну считать.");
    private static final List<String> DIVE = List.of("Вижу, считаю!", "Нырнул всерьёз! Считаю.", "Секундомер идёт. Я смотрю.");
    private static final List<String> AT_15 = List.of("Пятнадцать! Неплохо для сухопутного.", "Пятнадцать секунд, держись!",
            "Пятнадцать. Рыбы пока не впечатлены.");
    private static final List<String> AT_30 = List.of("Полминуты! Жабры уже растут.", "Тридцать! Я бы уже сдался. Я, собственно, и не начинал.",
            "Полминуты. Кальмары записывают.");
    private static final List<String> AT_60 = List.of("Минута! Ты там спишь, что ли.", "Целая минута. Это уже не спор, это переезд.",
            "Минута! Начинаю подозревать, что ты лосось.");
    private static final List<String> DROWNING = List.of("Всплывай! Всплывай, говорю!", "Воздух кончился! Наверх!",
            "Бросай спор, выныривай!", "Наверх, быстро! Ты дороже рекорда!");
    private static final List<String> JOKE = List.of("Моя очередь… Я пошутил!", "Теперь я… Ой, у меня ботинки новые.",
            "Мой ход… Пропускаю. Из уважения.", "Я бы повторил, но кто тогда будет считать?",
            "Мне нельзя, я заржавею. Не проверял и не буду.");
    private static final List<String> NO_DIVE = List.of("Ладно, нырять никто не хочет. Спор снят.",
            "Вода ждала-ждала и остыла. Отменяем.", "Засчитываю ничью по сухости.");
    private static final List<String> FIGHT = List.of("Спор отменяется, тут заварушка!", "Не до рекордов, у нас гости!",
            "Всё, спор потом. Сейчас драка.");

    private final CompanionEntity c;
    private boolean on = true;
    private ServerPlayer rival;
    private int waited, dived, shoutedAt;
    private String aid = "";
    private String ended = "";

    CompanionBreathBet(CompanionEntity c) { this.c = c; }

    /** The whole phrase asks for the bet; {@code said}: lower case, «е» for «ё», without his name. */
    public static boolean asked(String said) {
        return ASKED.matcher(said.replaceAll("[^а-я0-9]+", " ").strip()).matches();
    }

    /** The reply to his open offer, one per offer; UNRELATED: no offer open, or the words are about something else. */
    public static CompanionActivityOfferSession.Answer answer(CompanionActivityOfferSession offer, String said, long now) {
        if (!offer.waiting(now)) return CompanionActivityOfferSession.Answer.UNRELATED;
        String words = said.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е').replaceAll("[^а-я0-9]+", " ").strip();
        if (ERRAND.matcher(words).matches()) {
            offer.cancel();
            return CompanionActivityOfferSession.Answer.UNRELATED;
        }
        // Any consent counts alike: it closes the question and forgets the offers left without a reply.
        return offer.answer(TAKEN.matcher(words).matches() ? "давай" : said, now);
    }

    public boolean active() { return rival != null; }
    public int divedTicks() { return dived; }
    /** Why the last bet ended (surfaced, no_dive, player_order, fight, …), or empty. */
    public String ended() { return ended; }

    public void setEnabled(boolean enabled) {
        on = enabled;
        if (!enabled) end("switch_off");
    }

    /** His record of this world, whole seconds; 0 none yet. Kept through death with the player's persisted data. */
    public static int record(ServerPlayer player) { return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getInt(RECORD); }

    private static void saveRecord(ServerPlayer player, int seconds) {
        var kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        kept.putInt(RECORD, seconds);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
    }

    /** «Спорим, кто дольше под водой»: the reply to say, and the bet on when it says so. */
    public CompanionActionResult request(ServerPlayer player) {
        if (!on) return CompanionActionResult.blocked("Споры под водой выключены в настройках.");
        if (active()) return CompanionActionResult.ok("Мы уже спорим. Ныряй!");
        if (!(c.level() instanceof ServerLevel level) || player.level() != level || player.isSpectator() || !player.isAlive()
                || c.distanceToSqr(player) > PLAYER_RANGE * PLAYER_RANGE)
            return CompanionActionResult.blocked("Подойди поближе к берегу и ко мне, иначе нечестно засеку.");
        if (busy(player) || c.autonomy().running() || c.isSleeping())
            return CompanionActionResult.blocked("Сейчас я занят. Освобожусь — поспорим.");
        if (c.getTarget() != null || c.fighting() || !level.getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(12),
                monster -> CompanionHostiles.observed(player, monster, 12)).isEmpty())
            return CompanionActionResult.blocked("Не сейчас, тут монстры. Отобьёмся — тогда и нырнёшь.");
        // Following the player into the water he is there himself: the bet is judged from the bank.
        if (c.isInWater()) return CompanionActionResult.blocked("Я сам в воде. Отойди на берег, я за тобой, тогда и поспорим.");
        if (c.isPassenger()) return CompanionActionResult.blocked("Дай сначала вылезу, потом спорим.");
        if (headUnder(player)) return CompanionActionResult.blocked("Сначала вынырни, а то старт нечестный.");
        if (!CompanionFishing.waterNearby(level, player.blockPosition()))
            return CompanionActionResult.blocked("А где вода? Дойдём до берега — поспорим.");
        c.campfire().playerOrder("underwater_bet");
        c.newYear().stop("underwater_bet");
        rival = player;
        waited = dived = shoutedAt = 0;
        aid = ended = "";
        CompanionDiagnostics.event(c.diagnosticTrace(), "breath_bet_begin", "entity", c.getUUID());
        return CompanionActionResult.ok(pick(START));
    }

    /** Work of his own or a long goal at it: a goal waiting for the player's word does not count. */
    private boolean busy(ServerPlayer player) {
        return c.hasActiveWorkOrder() || c.isGatheringTask() || c.deathTrip.active() || CompanionAgenda.working(player)
                || c.goals().state() == CompanionGoals.State.ACTIVE || c.goals().state() == CompanionGoals.State.PAUSED_COMBAT;
    }

    /** Any order of the player takes the bet off; the order has its own reply. */
    public void playerOrder() { end("player_order"); }

    void end(String why) {
        if (!active()) return;
        CompanionDiagnostics.event(c.diagnosticTrace(), "breath_bet_end", "entity", c.getUUID(), "why", why, "ticks", dived);
        rival = null;
        ended = why;
    }

    void tick() {
        if (!active() || !(c.level() instanceof ServerLevel)) return;
        ServerPlayer player = rival;
        if (c.getOwnerPlayer() != player || !player.isAlive() || player.isSpectator() || player.level() != c.level()
                || c.distanceToSqr(player) > LEFT_RANGE * LEFT_RANGE) { end("left"); return; }
        if (busy(player) || c.isPassenger()) {
            say("Спор потом, дело зовёт." + (dived >= MIN_DIVE ? " Насчитал " + seconds(dived / 20) + "." : ""));
            end("work");
            return;
        }
        if (c.getTarget() != null || c.fighting() || c.tickCount - c.lastHurtTick < 20
                || player.getLastHurtByMob() != null && player.tickCount - player.getLastHurtByMobTimestamp() < 20) {
            say(pick(FIGHT));
            end("fight");
            return;
        }
        boolean under = headUnder(player);
        if (under) {
            String helped = aid(player);
            if (!helped.isEmpty()) aid = helped;
            dived++;
            // One line at a time: the shout goes over the milestones, and after it there are none.
            if (player.getAirSupply() <= LOW_AIR && (shoutedAt == 0 || dived - shoutedAt >= SHOUT_EVERY)) {
                shoutedAt = dived;
                say(pick(DROWNING));
            } else if (shoutedAt == 0) {
                if (dived == MIN_DIVE) say(pick(DIVE));
                else if (dived == 20 * 15) say(pick(AT_15));
                else if (dived == 20 * 30) say(pick(AT_30));
                else if (dived == 20 * 60) say(pick(AT_60));
            }
            if (dived >= MAX_DIVE) result(player);
        } else if (dived >= MIN_DIVE) {
            result(player);
        } else {
            dived = shoutedAt = 0;
            aid = "";
            if (++waited >= WAIT_TICKS) { say(pick(NO_DIVE)); end("no_dive"); }
        }
    }

    /** The time is the measured one; with a breathing aid it is said but not written as the record. */
    private void result(ServerPlayer player) {
        int seconds = dived / 20, best = record(player);
        String text = "Засёк: " + seconds(seconds) + "! ";
        if (!aid.isEmpty()) text += aid + " В рекорд не пишу. ";
        else if (best == 0) text += "Первый твой рекорд в этом мире. ";
        else if (seconds > best) text += "Новый рекорд! Прежний, в " + seconds(best) + ", побит. ";
        else if (seconds == best) text += "Ровно твой рекорд, ни туда ни сюда. ";
        else text += "До рекорда в " + seconds(best) + " не дотянул. ";
        if (aid.isEmpty() && seconds > best) saveRecord(player, seconds);
        say(text + pick(JOKE));
        end("surfaced");
    }

    /** Accusative, as after «засёк» and «рекорд в»: 1 секунду, 2 секунды, 5 секунд, 11 секунд, 21 секунду. */
    public static String seconds(int count) {
        int tens = count % 100, ones = count % 10;
        return count + (tens >= 11 && tens <= 14 ? " секунд" : ones == 1 ? " секунду" : ones >= 2 && ones <= 4 ? " секунды" : " секунд");
    }

    private static String aid(ServerPlayer player) {
        if (player.getAbilities().invulnerable) return "Но в творческом и я бы так смог.";
        if (player.getItemBySlot(EquipmentSlot.HEAD).is(Items.TURTLE_HELMET)) return "Но на тебе черепаший панцирь, хитрец.";
        if (player.hasEffect(MobEffects.CONDUIT_POWER)) return "Но тебе помогал проводник, так-то.";
        if (player.hasEffect(MobEffects.WATER_BREATHING)) return "Но ты под зельем, я всё вижу.";
        if (player.level().getBlockState(eyes(player)).is(Blocks.BUBBLE_COLUMN)) return "Но ты дышал из пузырьков, я видел.";
        if (EnchantmentHelper.getItemEnchantmentLevel(player.level().registryAccess().holderOrThrow(Enchantments.RESPIRATION),
                player.getItemBySlot(EquipmentSlot.HEAD)) > 0) return "Но шлем у тебя зачарован на подводное дыхание.";
        return "";
    }

    private static BlockPos eyes(ServerPlayer player) { return BlockPos.containing(player.getX(), player.getEyeY(), player.getZ()); }

    static boolean headUnder(ServerPlayer player) {
        BlockPos at = eyes(player);
        FluidState fluid = player.level().getFluidState(at);
        return fluid.is(FluidTags.WATER) && player.getEyeY() < at.getY() + fluid.getHeight(player.level(), at);
    }

    private void say(String text) { c.autonomySay(text, false); }

    private String pick(List<String> lines) { return lines.get(c.getRandom().nextInt(lines.size())); }

    /** He stands where he is and looks at the player: above following and strolling. */
    static final class HoldGoal extends Goal {
        private final CompanionEntity c;
        HoldGoal(CompanionEntity c) { this.c = c; setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }
        @Override public boolean canUse() { return c.breathBet.active(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { c.getNavigation().stop(); c.travel().reset(); }
        @Override public void tick() {
            c.getNavigation().stop();
            var player = c.breathBet.rival;
            if (player != null) c.getLookControl().setLookAt(player, 30, 30);
        }
    }
}
