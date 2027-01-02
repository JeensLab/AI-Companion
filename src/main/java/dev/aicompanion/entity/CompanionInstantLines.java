package dev.aicompanion.entity;

import dev.aicompanion.OpenRouterConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Instant lines: his own ready words on an event of the world, said at once with no model request. Each event has a deck: a line
 * comes back only after the rest of its deck and never twice in a row. A first-time line is said once per companion, kept in the
 * world. A warning goes over every pause; any other line is an ordinary remark (CompanionSocial). Only what he hears or sees.
 */
public final class CompanionInstantLines {
    /** A creeper's hiss carries as far as any sound at full volume. */
    static final double HEARING = 16, SIGHT = 32;
    /** The first-time lines said, kept in the world and through his return after a death. */
    static final String KEY = "InstantFirsts";

    public enum Event {
        CREEPER(true, 0, null, List.of("Крипер шипит! Назад!", "Крипер! Отходи, сейчас рванёт!", "Шипение! Беги от крипера!",
                "Шипит рядом, крипер! Отходим!")),
        BEHIND(true, 0, null, List.of("Сзади!", "Сзади монстр, обернись!", "Оглянись, он за спиной!", "За спиной, берегись!")),
        TNT(true, 0, null, List.of("Динамит горит! Уходим!", "Фитиль шипит, прочь от динамита!", "Динамит! Беги отсюда!",
                "Подожгли динамит, отходим живо!")),
        /** A monster he newly sees, its name put in (CompanionFoeSight): one call in a minute unless the player sets another pause, however many come. */
        FOE(true, 20 * 60, null, List.of("%s!", "Там %s!", "Гляди, %s!", "Осторожно, %s!")),
        /** The owner's blows (CompanionGrumble): said on the blow itself, no fuse or call to wait for; the pause between two is the ladder's, not the event's. */
        HIT(true, 0, null, List.of("Ай! Ты чего творишь!", "Ай, больно же!", "Эй, ты чего дерёшься!", "Ой! За что!")),
        HIT_AGAIN(true, 0, null, List.of("Да хорош уже!", "Хватит, а!", "Прекрати давай!", "Ну всё, хватит!")),
        HIT_FOE(true, 0, null, List.of("Эй, я свой!", "Свои, свои!", "Осторожно, я свой!", "Не по мне, я свой!")),
        /**
         * An order to attack held back (CompanionDanger.holds), by the reason: a crowd, no armour, health low. The line is the order's reply, not a call of its own.
         * A refusal, never a proposal («давай отойдём», «подлечиться»): the player's bare yes after it asks the attack again (CompanionDangerAnswer), and must not read as agreeing to a retreat.
         */
        DANGER(true, 0, null, List.of("Опасно, их много!", "Их слишком много, не полезу!", "Стой, там толпа, так не пойдёт!", "Опасно, там целая толпа!")),
        /** His own word as he backs off from a crowd (CompanionDanger.backOffBegan), said by the pause of a call; for no armour or low health the two events below are said. */
        BACK_OFF(true, 0, null, List.of("Их много, отхожу!", "Их слишком много, отступаю!", "Много их, отхожу назад!", "Не потяну, отхожу!")),
        /** The same by the reason: he backs off and strikes back at who comes after him, so no «не полезу» here (game 29.12: said, and two seconds later he was at them). */
        BACK_OFF_ARMOUR(true, 0, null, List.of("Я без брони, отхожу!", "Брони нет, держусь подальше!", "Отхожу, без доспехов сомнут!", "Назад, я без брони!")),
        BACK_OFF_HEALTH(true, 0, null, List.of("Мало здоровья, отхожу!", "Я ранен, отхожу!", "Меня потрепали, держусь подальше!", "Отхожу, здоровья мало!")),
        /** Guarding when a crowd comes (CompanionDanger.propose): his proposal to leave, once in a fight; no question mark, a murmur never leaves a question open. The player's yes takes it (CompanionDangerAnswer). */
        FLEE_ASK(true, 0, null, List.of("Их очень много, давай валить отсюда!", "Их слишком много, давай уйдём отсюда!", "Не вытянем, давай уходить!", "Толпа, не справимся, давай бежим!")),
        DANGER_ARMOUR(true, 0, null, List.of("Без брони не полезу!", "Без брони туда соваться глупо!", "Я без брони, не пойду на них!", "Без доспехов не полезу, они сильнее!")),
        DANGER_HEALTH(true, 0, null, List.of("Мало здоровья, не полезу!", "Я ранен, туда нельзя!", "Здоровья мало, не потяну!", "Я ранен, в таком виде не полезу!")),
        /** An odd grudge of an offended Oleg, an ordinary remark of his own: once in the grudge pause (five minutes by default). */
        GRUDGE(false, 20 * 60 * OpenRouterConfig.DEFAULT_GRUDGE_MINUTES, null, List.of("Помню, как ты меня бил. Всё помню.", "Помню, как ты меня лупил, между прочим.",
                "Ты меня бил, а я не забыл.", "Синяки-то помню, как ты меня бил.")),
        DIAMOND(false, 20 * 60 * 20, "Ого, алмазы! Первый раз вижу их вживую.", List.of("Глянь, алмазы блестят.",
                "Алмазы рядом, не проходи мимо.", "Вон алмазная руда, только железной киркой бери.", "Опять алмазы, живём!")),
        LIGHTNING(false, 20 * 60 * 2, null, List.of("Ух, молния рядом шарахнула!", "Ничего себе грохнуло!",
                "Вот это вспышка, аж в глазах рябит.", "Гроза разгулялась, держись пониже.")),
        /** Weather begun or ended where he sees it (CompanionWorldTalk); the same word again no sooner than in five minutes. */
        RAIN(false, 20 * 60 * 5, null, List.of("Ну вот, на улице дождь.", "Дождик идёт, сейчас вымокнем.",
                "Эх, льёт, промокнем до нитки.", "Вот тебе и дождь.")),
        SNOW(false, 20 * 60 * 5, null, List.of("Ого, снег идёт!", "Смотри, снежок сыплет.", "Вот и снег, красота какая.",
                "Снег валит, прямо в лицо летит.")),
        THUNDER(false, 20 * 60 * 5, null, List.of("Гроза идёт, как бы не шарахнуло.", "Ого, настоящая гроза!",
                "Гроза, небо совсем почернело.", "Ну и погодка, гроза прямо над нами.")),
        /** Said of rain and of snow alike. */
        RAIN_OVER(false, 20 * 60 * 5, null, List.of("О, всё, перестало.", "Кажется, распогодилось.",
                "Ну наконец-то, прояснилось.", "Вроде кончилось, красота.")),
        /** A blast near him that hurt neither him nor the player; its pause is kept by CompanionWorldTalk, for say() keeps none. */
        BLAST(true, 20 * 60 * 2, null, List.of("Ого, вот это рвануло!", "Ничего себе бахнуло!",
                "Здорово грохнуло!", "Ух, аж уши заложило!"));

        final boolean warning;
        /** The pause before the same remark again; a warning waits at least its own short one (CompanionSocial). */
        final int gap;
        private final String first;
        private final List<String> lines;

        Event(boolean warning, int gap, String first, List<String> lines) {
            this.warning = warning; this.gap = gap; this.first = first; this.lines = lines;
        }

        public String first() { return first; }
        public List<String> lines() { return lines; }
    }

    private final Map<Event, ArrayDeque<String>> decks = new EnumMap<>(Event.class);
    private final Map<Event, String> last = new EnumMap<>(Event.class);
    private final Set<Event> firsts = EnumSet.noneOf(Event.class);

    /** The line for this event now: its first-time line until that is said, then the next of its deck. */
    public String next(Event event, RandomSource random) {
        if (firstAhead(event)) return event.first;
        var deck = decks.computeIfAbsent(event, unused -> new ArrayDeque<>());
        if (deck.isEmpty()) {
            var shuffled = new ArrayList<>(event.lines);
            Collections.shuffle(shuffled, new java.util.Random(random.nextLong()));
            // A new round never opens with the line that closed the last one.
            if (shuffled.getFirst().equals(last.get(event))) Collections.swap(shuffled, 0, shuffled.size() - 1);
            deck.addAll(shuffled);
        }
        String line = deck.poll();
        last.put(event, line);
        return line;
    }

    /** A line with a place for a name (FOE): the name put in, the line opened with a capital. */
    static String named(String line, String name) {
        String said = String.format(java.util.Locale.ROOT, line, name);
        return Character.toUpperCase(said.charAt(0)) + said.substring(1);
    }

    /** Whether he speaks of the weather and of a blast (the player's setting). */
    public static void setWorldComments(CompanionEntity companion, boolean on) { companion.social.world.configure(on); }

    /** The same, with the pause between such remarks in percent of the usual one (the player's setting). */
    public static void setWorldComments(CompanionEntity companion, boolean on, int percent) {
        companion.social.world.configure(on);
        companion.social.setCommentIntervalPercent(percent);
    }

    /** Whether a monster he newly sees is named and glanced at, and the pause in seconds between two names (the player's setting). */
    public static void setFoeCalls(CompanionEntity companion, boolean on, int seconds) { companion.social.foeSight.configure(on, seconds); }

    public boolean firstAhead(Event event) { return event.first != null && !firsts.contains(event); }

    /** The line was said: a first-time line is spent. A line drawn but not said is simply lost. */
    public void said(Event event) { if (event.first != null) firsts.add(event); }

    public void save(CompoundTag tag) {
        ListTag said = new ListTag();
        for (Event event : firsts) said.add(StringTag.valueOf(event.name()));
        tag.put(KEY, said);
    }

    /** An old save has no record: every first-time line is still ahead. */
    public void load(CompoundTag tag) {
        firsts.clear();
        for (Tag entry : tag.getList(KEY, Tag.TAG_STRING))
            for (Event event : Event.values()) if (event.name().equals(entry.getAsString())) firsts.add(event);
    }

    /** A creeper's or TNT's fuse heard on the server: every companion within hearing warns. Any other sound costs one comparison. */
    public static void heard(PlayLevelSoundEvent.AtPosition event) {
        if (event.getSound() == null || !(event.getLevel() instanceof ServerLevel level)) return;
        var sound = event.getSound().value();
        Event warning = sound == SoundEvents.CREEPER_PRIMED ? Event.CREEPER : sound == SoundEvents.TNT_PRIMED ? Event.TNT : null;
        if (warning == null) return;
        var at = event.getPosition();
        // The creeper that hissed, the sound at its feet: warned of, so it is not named «Крипер!» after (CompanionFoeSight).
        var hissed = warning == Event.CREEPER ? level.getEntitiesOfClass(Creeper.class, new AABB(at, at).inflate(1.5)).stream()
                .min(Comparator.comparingDouble(creeper -> creeper.position().distanceToSqr(at))).orElse(null) : null;
        for (var companion : level.getEntitiesOfClass(CompanionEntity.class, new AABB(at, at).inflate(HEARING),
                companion -> companion.position().distanceToSqr(at) <= HEARING * HEARING)) {
            companion.social.shout(warning);
            if (hissed != null) companion.social.foeSight.seen(hissed);
        }
    }

    /** Nothing solid over his head but leaves, by the height map: no light lookup, and right in the tick the roof was built. */
    static boolean underSky(ServerLevel level, CompanionEntity companion) {
        BlockPos at = BlockPos.containing(companion.getEyePosition());
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ()) <= at.getY();
    }

    /** A bolt of lightning nearby: every companion under the open sky sees its flash and has a word to say. */
    public static void struck(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof LightningBolt bolt) || event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)) return;
        for (var companion : level.getEntitiesOfClass(CompanionEntity.class, bolt.getBoundingBox().inflate(SIGHT),
                companion -> companion.social.world.on() && companion.distanceToSqr(bolt) <= SIGHT * SIGHT && underSky(level, companion)))
            companion.social.line(Event.LIGHTNING);
    }

    /** A blast nearby, not a gust of a wind charge: every companion within thirty-two blocks may have a word once it is over. */
    public static void blown(ExplosionEvent.Detonate event) {
        var blast = event.getExplosion();
        // ponytail: every end crystal's blast is taken for the fight's own, one a player set down too; telling them apart is by its base.
        if (!(event.getLevel() instanceof ServerLevel level) || blast.getBlockInteraction() == Explosion.BlockInteraction.TRIGGER_BLOCK
                || blast.getDirectSourceEntity() instanceof EndCrystal) return;
        var at = blast.center();
        for (var companion : level.getEntitiesOfClass(CompanionEntity.class, new AABB(at, at).inflate(SIGHT),
                companion -> companion.position().distanceToSqr(at) <= SIGHT * SIGHT))
            companion.social.world.heardBlast(level.getGameTime());
    }
}
