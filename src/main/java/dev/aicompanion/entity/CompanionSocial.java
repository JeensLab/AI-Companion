package dev.aicompanion.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.block.Blocks;
import dev.aicompanion.CompanionConversation;
import dev.aicompanion.CompanionDiagnostics;
import dev.aicompanion.OpenRouterConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import java.util.LinkedHashMap;
import java.util.Map;

/** Actual observations only. A chance, per-event deduplication and a global cooldown limit chatter. */
final class CompanionSocial {
    private final CompanionEntity owner;
    private final Map<String, Long> seen = new LinkedHashMap<>();
    private long nextSpeech;
    long jokeWalkUntil;
    private boolean initialized;
    private int timeBand = -1;
    final CompanionWorldTalk world = new CompanionWorldTalk();
    private boolean attacked;
    /** A foe after him or the player that he does not take on himself (out of his reach) holds a walk he leads this long, no longer. */
    private static final int IDLE_FOE = 20 * 4;
    /** Ticks a foe has been about with him fighting none; out of sight for a moment, it goes down as slowly. */
    private int idleFoe;
    private boolean environmentInitialized;
    private final CompanionUrgent urgent = new CompanionUrgent();
    private String urgentKey = "";
    private final CompanionInstantLines lines = new CompanionInstantLines();
    /** Scales the pauses between ready remarks on the world (CompanionInstantLines). */
    private int commentIntervalPercent = OpenRouterConfig.DEFAULT_WORLD_COMMENT_INTERVAL_PERCENT;
    /** The tick a call was last said at (a monster's name) or may next be said at (the others): the name's pause is the player's, changed any time. */
    private final java.util.EnumMap<CompanionInstantLines.Event, Long> nextShout = new java.util.EnumMap<>(CompanionInstantLines.Event.class);
    /** Until then a fuse warning or a call behind is still being heard: a call behind waits for a fuse, a monster's name for both. */
    private long warningHeardThrough;
    /** Until then a monster's name is still being heard: «отхожу» right after it would cut it, and he is seen backing off anyway. */
    private long nameHeardThrough;
    private final CompanionFightTalk fightTalk;
    final CompanionFoeSight foeSight;
    final CompanionBuildingSight buildingSight;
    final CompanionGrumble grumble = new CompanionGrumble();
    final CompanionShouts shouts = new CompanionShouts();
    CompanionSocial(CompanionEntity owner) { this.owner = owner; fightTalk = new CompanionFightTalk(owner); foeSight = new CompanionFoeSight(owner); buildingSight = new CompanionBuildingSight(owner); }

    boolean approachForJoke() {
        if (owner.level().getGameTime() >= jokeWalkUntil || !owner.talksOnOwn() || !owner.conversationAvailable()
                || !sociallySafe() || owner.isVisiblyBusy() || CompanionEvents.guideBusy(owner) || owner.autonomy.staysAtWork()
                || owner.isPassenger() || owner.isSleeping() || owner.campfirePose() != CompanionCampfire.STANDING || owner.newYear.active()) return false;
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        return player != null && player.isAlive() && !player.isSpectator() && !player.isOnFire() && !player.isInLava()
                && owner.distanceToSqr(player) >= voice * voice;
    }

    private long next(long now) { return now + CompanionConversation.gap(owner.getRandom().nextInt(CompanionConversation.MAX_GAP - CompanionConversation.MIN_GAP + 1), owner.murmurIntervalPercent()); }
    void observe(String key, String fact) {
        offer(key, fact, 20 * 60 * 20);
    }
    private boolean offer(String key, String fact, int topicGap) { return offer(key, () -> fact, topicGap, false); }
    /** The fact is made only once the remark is taken, so a ready line refused by the pacing does not use up a card of its deck. */
    private boolean offer(String key, java.util.function.Supplier<String> fact, int topicGap, boolean sure) {
        long now = owner.level().getGameTime();
        if (!initialized) { initialized = true; nextSpeech = next(now); }
        if (!owner.talksOnOwn() || !owner.conversationAvailable() || !owner.sociallySafe() || now < nextSpeech) return false;
        if (seen.containsKey(key) && now - seen.get(key) < topicGap) return false;
        // A missed random chance must not silence this topic for the next twenty minutes.
        // Stop selecting topics after an eligible attempt, even when the chance misses.
        if (!sure && owner.getRandom().nextFloat() > .65F) return true;
        seen.put(key, now);
        while (seen.size() > 32) seen.remove(seen.keySet().iterator().next());
        emit(fact.get());
        return true;
    }
    private void emit(String fact) {
        nextSpeech = next(owner.level().getGameTime());
        owner.socialEvent(fact);
    }
    /**
     * His ready warning at a fuse heard (creeper, TNT), a monster behind the player or one he newly sees, at once with no model request,
     * over the pacing and the client being busy, but only with the owner within earshot. Once in five seconds per event, or its own
     * longer pause (a monster's name: the player's setting). A fuse is heard only once, so its warning never waits; a monster is looked
     * for again in a second or two, so its call waits a little for a fuse warning, and a monster's name also for a call behind, to be
     * heard through.
     */
    boolean shout(CompanionInstantLines.Event event) { return shout(event, null); }

    private static boolean backOff(CompanionInstantLines.Event event) {
        return event == CompanionInstantLines.Event.BACK_OFF || event == CompanionInstantLines.Event.BACK_OFF_ARMOUR || event == CompanionInstantLines.Event.BACK_OFF_HEALTH;
    }

    /** {@code mob}: the name for a line with a place for it (FOE), else null. */
    boolean shout(CompanionInstantLines.Event event, String mob) {
        long now = owner.level().getGameTime();
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        boolean fuse = event == CompanionInstantLines.Event.CREEPER || event == CompanionInstantLines.Event.TNT;
        if (!event.warning || !owner.isAlive() || !owner.talksOnOwn() || now < shoutDue(event) || player == null
                || player.level() != owner.level() || owner.distanceToSqr(player) > voice * voice
                || !fuse && now < warningHeardThrough || backOff(event) && now < nameHeardThrough) return false;
        nextShout.put(event, event == CompanionInstantLines.Event.FOE ? now : now + Math.max(100, commentGap(event)));
        if (event != CompanionInstantLines.Event.FOE) warningHeardThrough = now + 60;
        else nameHeardThrough = now + 60;
        String line = lines.next(event, owner.getRandom());
        emit(CompanionConversation.URGENT_MARK + CompanionConversation.LINE_MARK + (mob == null ? line : CompanionInstantLines.named(line, mob)));
        lines.said(event);
        if (mob == null) CompanionDiagnostics.event("", "instant_line", "line", event.name(), "warning", "true");
        else CompanionDiagnostics.event("", "instant_line", "line", event.name(), "warning", "true", "mob", mob);
        return true;
    }
    /**
     * His ready question to the player (CompanionDanger.propose): said at once with the owner within earshot, and, like the refusal of an order, not
     * held back by «Олег заговаривает сам»; the client takes it as a warning (CompanionAmbientClient) and keeps it for the player's answer.
     */
    boolean offer(CompanionInstantLines.Event event) {
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        if (!owner.isAlive() || player == null || player.level() != owner.level() || owner.distanceToSqr(player) > voice * voice) return false;
        // As a shout, it is heard through for a moment: the newest warning wins on the client, and a back-off or a foe line must not cover the question.
        warningHeardThrough = owner.level().getGameTime() + 60;
        announce(event, true);
        return true;
    }
    /** Emits the event's next instant line, marks it said and logs it, with the warning flag when asked. */
    private void announce(CompanionInstantLines.Event event, boolean warning) {
        emit(CompanionConversation.URGENT_MARK + CompanionConversation.LINE_MARK + lines.next(event, owner.getRandom()));
        lines.said(event);
        if (warning) CompanionDiagnostics.event("", "instant_line", "line", event.name(), "warning", "true");
        else CompanionDiagnostics.event("", "instant_line", "line", event.name());
    }
    /** His ready reaction (CompanionGrumble): at once and over the pacing, with the owner within earshot; the caller keeps its own pauses. */
    boolean say(CompanionInstantLines.Event event) {
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        if (!owner.isAlive() || !owner.talksOnOwn() || player == null || player.level() != owner.level() || owner.distanceToSqr(player) > voice * voice) return false;
        // A fuse warning still being heard is not cut by «Ай!» (the newest warning wins on the client); a fuse still cuts this one.
        if (warningHeard()) return false;
        announce(event, false);
        return true;
    }
    /** His ready line for an event as the answer to an order (CompanionDanger): the next of its deck, handed back to be the order's own reply, not emitted on its own channel. */
    String quip(CompanionInstantLines.Event event) {
        String line = lines.next(event, owner.getRandom());
        lines.said(event);
        CompanionDiagnostics.event("", "instant_line", "line", event.name());
        return line;
    }
    /** A name is due the current pause after the last one, so a shorter pause set during the game applies at once. */
    private long shoutDue(CompanionInstantLines.Event event) {
        Long last = nextShout.get(event);
        if (last == null) return 0;
        return event == CompanionInstantLines.Event.FOE ? last + Math.max(100, foeSight.gap()) : last;
    }
    /** A fuse warning or a call behind is still being heard: no monster's name over it. */
    boolean warningHeard() { return owner.level().getGameTime() < warningHeardThrough; }
    /** His ready remark on an event: the ordinary pacing and pause per event, but not left to chance. True when it was said. */
    boolean line(CompanionInstantLines.Event event) {
        return line(event, commentGap(event));
    }

    /** The same with the pause the caller set for this remark. */
    boolean line(CompanionInstantLines.Event event, int gap) {
        if (event.warning) return false;
        // A first-time line is said once, so only with the owner within earshot to hear it.
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        if (lines.firstAhead(event) && (player == null || player.level() != owner.level() || owner.distanceToSqr(player) > voice * voice)) return false;
        int before = socialSequence();
        offer("line:" + event.name(), () -> CompanionConversation.LINE_MARK + lines.next(event, owner.getRandom()), gap, true);
        if (socialSequence() == before) return false;
        lines.said(event);
        CompanionDiagnostics.event("", "instant_line", "line", event.name());
        return true;
    }
    /** The pause between two lines of an event, scaled by the player's setting. */
    int commentGap(CompanionInstantLines.Event event) { return event.gap * commentIntervalPercent / 100; }
    void setCommentIntervalPercent(int percent) { commentIntervalPercent = percent; }
    /** An ordinary remark could be said now: he talks and is safe, the pause is over and the owner is within earshot. */
    boolean remarkDue() {
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        return owner.talksOnOwn() && owner.conversationAvailable() && owner.sociallySafe() && owner.level().getGameTime() >= nextSpeech
                && player != null && player.level() == owner.level() && owner.distanceToSqr(player) <= voice * voice;
    }
    /** A component's own ready words (CompanionBuildingSight) at the ordinary pacing, not left to chance. True when they were said. */
    boolean remark(String key, String line) {
        return remarkDue() && offer(key, () -> CompanionConversation.LINE_MARK + line, 0, true);
    }
    void inheritLines(CompoundTag memory) { lines.load(memory); foeSight.load(memory); buildingSight.load(memory); }
    void urgent(String key, String fact) { urgent(key, fact, owner.level().getGameTime()); }
    private void urgent(String key, String fact, long since) {
        urgentKey = key;
        urgent.offer(fact, since);
    }
    private void tickUrgent() {
        if (!owner.isAlive()) return;
        long now = owner.level().getGameTime();
        if (!urgent.pending()) {
            var waiting = CompanionHappeningEvents.claim(owner.getOwnerId());
            if (waiting != null) urgent(waiting.key(), waiting.fact(), waiting.since());
        }
        if (!urgent.pending()) return;
        var player = owner.getOwnerPlayer();
        double voice = CompanionHappeningEvents.voiceBlocks();
        boolean heard = player != null && owner.talksOnOwn() && owner.distanceToSqr(player) < voice * voice;
        String fact = urgent.step(now, heard, sociallySafe());
        if (fact == null) return;
        CompanionDiagnostics.event("", "urgent_released", "key", urgentKey);
        // Through emit(): the ordinary pacing restarts, so no ordinary topic overwrites this line within the same tick.
        emit(CompanionConversation.URGENT_MARK + fact);
    }
    void tick() {
        tickUrgent();
        world.answerBlast(owner, this);
        if (owner.tickCount % 5 == 0) shouts.tick(owner, this);
        if (owner.tickCount % 40 != 0 || !owner.talksOnOwn() || !owner.isAlive()) return;
        long now = owner.level().getGameTime();
        if (!initialized) { initialized = true; nextSpeech = next(now); }
        // By the clock, not by isDay(): a thunderstorm darkens the sky at noon and is no night.
        long time = owner.level().getDayTime() % 24000;
        int band = !owner.level().dimensionType().hasFixedTime() && (time < 12542 || time >= 23460) ? 0 : 1;
        if (!environmentInitialized) { timeBand = band; environmentInitialized = true; }
        // Ahead of the time of day: his own word on the weather is to take the slot.
        world.look(owner, this);
        if (timeBand >= 0 && band != timeBand) observe("time:" + band, band == 1 ? "В мире наступает ночь." : "В мире наступило утро.");
        timeBand = band;
        fightTalk.tick(this);
        // Once in ten seconds, not every second: the grudge itself is paced by its own pause (the event's five minutes unless set).
        if (owner.tickCount % 200 == 0) CompanionGrumble.remember(owner, this);
        var threats = owner.level().getEntitiesOfClass(Monster.class, owner.getBoundingBox().inflate(8),
                monster -> CompanionHostiles.observed(owner, monster, 8));
        // Threats are for actions and facial state, not a paid conversation opportunity.
        if (!threats.isEmpty()) return;
        // The dragon is no Monster: he spoke of chests and torches in the middle of that fight (game 30.12).
        if (owner.level() instanceof net.minecraft.server.level.ServerLevel here && CompanionEndCrystals.dragonNear(here, owner)) return;
        // A building first seen goes ahead of the ordinary topics, which would otherwise take every pause.
        if (buildingSight.look(this)) return;
        if (owner.tickCount % 100 == 0 && owner.level() instanceof net.minecraft.server.level.ServerLevel level) {
            BlockPos feet = owner.blockPosition();
            java.util.List<BlockPos> diamonds = new java.util.ArrayList<>(), common = new java.util.ArrayList<>();
            for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-4, -2, -4), feet.offset(4, 2, 4))) {
                if (!owner.level().hasChunkAt(pos)) continue;
                var state = owner.level().getBlockState(pos);
                if (state.is(net.minecraft.tags.BlockTags.DIAMOND_ORES)) diamonds.add(pos.immutable());
                else if (state.is(Blocks.COAL_ORE) || state.is(Blocks.IRON_ORE) || state.is(Blocks.COPPER_ORE)) common.add(pos.immutable());
            }
            // One look, the nearest first: a diamond in sight is worth his own word, ahead of a common ore seen in the same look around.
            var look = new CompanionOre.Look(level, owner.getEyePosition());
            if (look.nearest(diamonds) == null || !line(CompanionInstantLines.Event.DIAMOND)) {
                BlockPos ore = look.nearest(common);
                if (ore != null) observe("ore", "Видна руда: " + level.getBlockState(ore).getBlock().getName().getString() + ". Я её пока не добывал.");
            }
        }
        var player = owner.getOwnerPlayer();
        if (player != null && owner.distanceToSqr(player) < 12 * 12 && owner.tickCount >= CompanionConversation.MIN_GAP) {
            // Ordinary company is repeatable; a specific discovery still has its twenty-minute guard.
            int topicGap = 20 * 60 * 4;
            String activity = owner.getActivityForAi();
            if (activity.length() > 180) activity = activity.substring(0, 180);
            if (owner.hasActiveWorkOrder() && offer("company:work", "Товарищ рядом, я продолжаю работу: " + activity
                    + ". Можно перекинуться словом о занятии, не отчитываясь о каждой партии; завершение дела не подтверждено.", topicGap)) return;
            // By the item: a crafting table held for hours was remarked on every four minutes (game 31.12).
            if (!player.getMainHandItem().isEmpty() && offer("company:equipment:" + player.getMainHandItem().getItem(), "Товарищ рядом, в его руке сейчас: "
                    + player.getMainHandItem().getHoverName().getString() + ". Можно высказать отношение к этому предмету, без выдуманной истории его получения.", 20 * 60 * 20)) return;
            // A world loaded in the rain has it in the Nether and the End as well, for good.
            if (world.on() && owner.level().isRaining() && owner.level().getBrightness(net.minecraft.world.level.LightLayer.SKY, BlockPos.containing(owner.getEyePosition())) > 0 && offer("company:weather", "Мы рядом, сейчас идёт дождь. Начался ли он только что и есть ли у нас крыша — неизвестно.", topicGap)) return;
            String memory = owner.deeds.conversationMemory(now);
            if (!memory.isEmpty() && offer("company:memory", "Мы рядом. Можно вспомнить подтверждённое прошлое дело из журнала, "
                    + "если оно связано с разговором; не повторяй жалобы и перечень добычи. Прошлые записи: "
                    + memory, topicGap)) return;
            if (offer("company:light", "Мы рядом. Повод поделиться своим отношением к факелам и пути обратно из шахты. "
                    + "Это разговор о предпочтениях, не утверждение, что мы сейчас в шахте или без света.", topicGap)) return;
            if (offer("company:order", "Мы рядом. Повод поделиться мыслью о порядке в сундуках и запасах для выживания. "
                    + "Состояние наших сундуков и нехватка ресурсов этим не подтверждены.", topicGap)) return;
            offer("company:company", "Мы рядом. Моя текущая активность: " + activity
                    + ". Можно продолжить недавнюю тему, ответить на прежний стёб или поделиться спокойной мыслью о совместном выживании. Вопрос о планах не обязателен.", topicGap);
        }
    }

    void reactToSpeech(String text) {
        if (!owner.level().isClientSide) owner.expressions.react(dev.aicompanion.CompanionExpression.speech(text), owner.level().getGameTime(), 120);
    }
    void updateExpression() {
        if (owner.tickCount % 20 == 0) {
            var player = owner.getOwnerPlayer();
            var threats = owner.level().getEntitiesOfClass(Monster.class, owner.getBoundingBox().inflate(12),
                    monster -> CompanionHostiles.observed(owner, monster, 12)
                            || player != null && CompanionHostiles.observed(player, monster, 12));
            foeSight.look(threats, this);
            owner.nearbySocialThreat = !threats.isEmpty() || player != null && player.level() == owner.level()
                    && !owner.level().getEntitiesOfClass(Monster.class, player.getBoundingBox().inflate(12),
                            monster -> CompanionHostiles.observed(player, monster, 12)).isEmpty();
            owner.nearbyExplosiveThreat = threats.stream().anyMatch(monster -> monster instanceof net.minecraft.world.entity.monster.Creeper creeper
                    && (creeper.getSwellDir() > 0 || creeper.distanceToSqr(owner) < 36));
            // Endermen, zombified piglins and spiders by day are monsters too, but only one after him or the player makes a fight.
            attacked = threats.stream().anyMatch(monster -> monster.getTarget() == owner || player != null && monster.getTarget() == player);
        }
        foeSight.glance();
        boolean danger = owner.getHealth() <= owner.getMaxHealth() * .35F || owner.isOnFire() || owner.isInLava() || owner.isUnderWater() && owner.getAirSupply() < 40
                || owner.recovery.active() || owner.nearbyExplosiveThreat;
        boolean combat = owner.getTarget() != null && owner.getTarget().isAlive();
        var expression = owner.expressions.update(owner.level().getGameTime(), danger, combat,
                owner.hasActiveWorkOrder() || owner.isMiningAnimation() || owner.actionAnimation() != 0);
        // Playing by the fire the tune sets the face; a danger or a fight ends the music first (CompanionCampfire).
        if (owner.campfirePose() == CompanionCampfire.PLAYING) expression = owner.campfire.mood();
        owner.getEntityData().set(CompanionEntity.DATA_EXPRESSION, expression.ordinal());
        // A hunt for meat is no fight; a monster he fights or one near him after either of them is.
        boolean foe = combat && CompanionCombat.hostile(owner.getTarget());
        owner.getEntityData().set(CompanionEntity.DATA_FIGHTING, foe || attacked);
        // A shooter there is no way to, with no arrow for it, stays his target and is no fight of his (CompanionShooters).
        boolean fights = foe && (owner.archery.armed() || !owner.waterBucket.shooters.beyondReach(owner.getTarget()));
        idleFoe = fights ? 0 : attacked ? Math.min(idleFoe + 1, 2 * IDLE_FOE) : Math.max(0, idleFoe - 1);
        owner.getEntityData().set(CompanionEntity.DATA_SOCIAL_SAFE, !danger && !combat && !owner.nearbySocialThreat && owner.tickCount - owner.lastHurtTick > 200
                && (owner.getOwnerPlayer() == null || owner.getOwnerPlayer().getHealth() > 8 && owner.getOwnerPlayer().hurtTime == 0));
    }
    /** A fight that a walk he leads waits for: not a blaze behind a wall that only looks at them, he stood by it for good (the fortress, 01.01). */
    boolean fightHolds() { return owner.fighting() && idleFoe <= IDLE_FOE; }
    boolean sociallySafe() { return owner.getEntityData().get(CompanionEntity.DATA_SOCIAL_SAFE); }
    String socialObservation() { return owner.getEntityData().get(CompanionEntity.DATA_SOCIAL); }
    int socialSequence() { return owner.getEntityData().get(CompanionEntity.DATA_SOCIAL_SERIAL); }
    long socialTime() { return owner.getEntityData().get(CompanionEntity.DATA_SOCIAL_TIME); }
    void socialEvent(String fact) { owner.getEntityData().set(CompanionEntity.DATA_SOCIAL, fact); owner.getEntityData().set(CompanionEntity.DATA_SOCIAL_SERIAL, socialSequence() + 1); owner.getEntityData().set(CompanionEntity.DATA_SOCIAL_TIME, owner.level().getGameTime()); }

    void save(CompoundTag tag) {
        lines.save(tag); foeSight.save(tag); buildingSight.save(tag);
        if (!initialized) return;
        CompoundTag social = new CompoundTag(); social.putLong("Next", nextSpeech);
        ListTag entries = new ListTag();
        seen.forEach((key, tick) -> { CompoundTag entry = new CompoundTag(); entry.putString("Key", key); entry.putLong("Tick", tick); entries.add(entry); });
        social.put("Seen", entries); tag.put("SocialCadence", social);
    }
    void load(CompoundTag tag) {
        lines.load(tag); foeSight.load(tag); buildingSight.load(tag);
        seen.clear(); initialized = tag.contains("SocialCadence");
        if (!initialized) { nextSpeech = 0; return; }
        CompoundTag social = tag.getCompound("SocialCadence");
        long now = owner.level().getGameTime();
        nextSpeech = Math.max(now, Math.min(now + CompanionConversation.MAX_GAP, social.getLong("Next")));
        ListTag entries = social.getList("Seen", 10);
        for (int i = Math.max(0, entries.size() - 32); i < entries.size(); i++) {
            CompoundTag entry = entries.getCompound(i); String key = entry.getString("Key");
            if (key.length() <= 80) seen.put(key, Math.min(now, entry.getLong("Tick")));
        }
    }
}
