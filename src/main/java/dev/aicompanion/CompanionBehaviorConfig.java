package dev.aicompanion;

import dev.aicompanion.entity.CompanionPet;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Companion identity, speech, habits, leisure and pet settings. Defined on the single specification builder. */
public final class CompanionBehaviorConfig {
    private static final ModConfigSpec.Builder BUILDER = SettingsSpec.BUILDER;

    public static final ModConfigSpec.ConfigValue<String> COMPANION_NAME = BUILDER
            .comment("Companion name, used in speech and above the character.")
            .define("companionName", CompanionIdentity.DEFAULT_NAME);

    public static final ModConfigSpec.BooleanValue AUTONOMOUS_SPEECH = BUILDER.define("autonomousSpeech", true);

    /** Idea KRPEW (#105): a message in the normal Minecraft chat that names him goes into his own chat. */
    public static final ModConfigSpec.BooleanValue LISTEN_NORMAL_CHAT = BUILDER
            .comment("Listen to the normal Minecraft chat: a message that names the companion goes into his own chat and is answered as an address to him. Off: the normal chat is not heard.")
            .translation("config.aicompanion.listen_normal_chat")
            .define("listenNormalChat", true);

    public static final ModConfigSpec.BooleanValue SWEARING = BUILDER
            .comment("Let the companion swear. Off: the prompt asks for none, and a swear word of the model still gets a mild one instead or is cut out.")
            .translation("config.aicompanion.swearing")
            .define("swearing", true);

    public static final ModConfigSpec.BooleanValue DREAMS = BUILDER
            .comment("Keep track of Oleg's dreams. Switching off pauses progress and keeps earned hearts.")
            .translation("config.aicompanion.dreams")
            .define("dreams", true);

    public static final ModConfigSpec.IntValue DREAM_INTERVAL = BUILDER
            .comment("Seconds between attempts to start or resume a dream while working independently.")
            .translation("config.aicompanion.dream_interval")
            .defineInRange("dreamInterval", 60, 10, 600);

    public static final ModConfigSpec.BooleanValue ACTIVITY_OFFERS = BUILDER
            .comment("Let Oleg suggest available work and start it after the player agrees.")
            .translation("config.aicompanion.activity_offers")
            .define("activityOffers", true);

    public static final ModConfigSpec.IntValue ACTIVITY_OFFER_MINUTES = BUILDER
            .comment("Minimum active minutes between Oleg's offers of work.")
            .translation("config.aicompanion.activity_offer_minutes")
            .defineInRange("activityOfferMinutes", 10, 1, 60);

    public static final ModConfigSpec.BooleanValue CHOP_HELP = BUILDER
            .comment("While the player fells a tree, Oleg fells the tree beside it and tosses him the logs he gathered. Off: he only follows.")
            .translation("config.aicompanion.chop_help")
            .define("chopHelp", true);

    public static final ModConfigSpec.BooleanValue FISHING_INVITATIONS = BUILDER
            .comment("Let Oleg invite the player to fish in quiet moments near water.")
            .define("fishingInvitations", true);

    public static final ModConfigSpec.IntValue FISHING_INVITE_MINUTES = BUILDER
            .comment("Minimum active minutes between fishing invitations. A random delay up to the same duration is added.")
            .defineInRange("fishingInviteMinutes", 20, 5, 60);

    public static final ModConfigSpec.BooleanValue UNDERWATER_BET = BUILDER
            .comment("Oleg may bet the player who stays under water longer: he times the dive from the bank.")
            .define("underwaterBet", true);

    public static final ModConfigSpec.IntValue UNDERWATER_BET_MINUTES = BUILDER
            .comment("Minimum active minutes between his own offers of the underwater bet.")
            .defineInRange("underwaterBetMinutes", 30, 5, 120);

    public static final ModConfigSpec.IntValue FISHING_LEISURE_MINUTES = BUILDER
            .comment("Minimum minutes between short fishing trips in autonomy mode. 0 disables trips.")
            .defineInRange("fishingLeisureMinutes", 20, 0, 60);

    public static final ModConfigSpec.BooleanValue SLEEP = BUILDER.define("companionSleep", true);

    public static final ModConfigSpec.BooleanValue SLEEP_WITH_PLAYER = BUILDER.define("sleepWithPlayer", true);

    public static final ModConfigSpec.BooleanValue LIVELY_HABITS = BUILDER
            .comment("A free Oleg turns his head to the sound of a monster or an explosion, looks where you have been looking and crouches when you crouch beside him. Off: none of the three.")
            .translation("config.aicompanion.lively_habits")
            .define("livelyHabits", true);

    public static final ModConfigSpec.BooleanValue GESTURES = BUILDER
            .comment("Oleg waves, bows, dances, jumps and sits down when asked («помаши», «станцуй», «сядь»), without the model. Off: such words go to the model.")
            .translation("config.aicompanion.gestures")
            .define("gestures", true);

    public static final ModConfigSpec.BooleanValue PET_CAT = BUILDER.define("petCat", true);

    public static final ModConfigSpec.BooleanValue PET_DOG = BUILDER.define("petDog", true);

    public static final ModConfigSpec.BooleanValue PET_PARROT = BUILDER.define("petParrot", true);

    public static final ModConfigSpec.BooleanValue PET_HORSE = BUILDER.define("petHorse", true);

    public static final ModConfigSpec.IntValue PET_SEARCH_RADIUS = BUILDER
            .comment("How far Oleg looks for stray cats, wild wolves and parrots in loaded chunks, in blocks.")
            .defineInRange("catSearchRadius", CompanionPet.DEFAULT_SEARCH_RADIUS,
                    CompanionPet.MIN_SEARCH_RADIUS, CompanionPet.MAX_SEARCH_RADIUS);

    /** Whether he tells facts about Minecraft: asked, and rarely on his own. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue FACTS = BUILDER
            .comment("Facts about Minecraft without a model request: «tell me a fact», and rarely one of his own in a quiet moment. Off: the phrase goes to the model and he tells none of his own.")
            .translation("config.aicompanion.facts")
            .define("facts", true);

    public static final ModConfigSpec.BooleanValue JOKES = BUILDER
            .comment("Occasional short local jokes in quiet moments, without a model request.")
            .define("jokes", true);

    public static final ModConfigSpec.IntValue JOKE_INTERVAL_MINUTES = BUILDER
            .comment("Minimum minutes between jokes; a random delay up to the same duration is added. Each joke repeats no sooner than an hour.")
            .defineInRange("jokeIntervalMinutes", 30, 1, 60);

    public static final ModConfigSpec.BooleanValue SHORT_MURMURS = BUILDER
            .comment("Keep his own idle remarks short (at most 15 words, no digits) and, when you are out of earshot, show them in chat without voice. Off: long remarks are voiced only within earshot.")
            .translation("config.aicompanion.short_murmurs")
            .define("shortMurmurs", true);

    public static final ModConfigSpec.IntValue MURMUR_INTERVAL_PERCENT = BUILDER
            .comment("How long he waits between remarks of his own, in percent of the usual pause (100 = as designed, 200 = twice as rare).")
            .translation("config.aicompanion.murmur_interval_percent")
            .defineInRange("murmurIntervalPercent", 100, 25, 400);

    public static final ModConfigSpec.BooleanValue WORLD_COMMENTS = BUILDER
            .comment("A ready word on rain, snow, a thunderstorm, lightning, its end and a blast nearby, with no model request. Off: none of these, nor the rain as a topic for the model; the fuse warnings stay.")
            .translation("config.aicompanion.world_comments")
            .define("worldComments", true);

    public static final ModConfigSpec.BooleanValue FOE_CALL = BUILDER
            .comment("Call out a monster he newly sees by name («Зомби!») and glance at it, with no model request. Off: neither the word nor the glance; «Сзади!» and the fuse warnings stay.")
            .translation("config.aicompanion.foe_call")
            .define("foeCall", true);

    public static final ModConfigSpec.IntValue FOE_CALL_SECONDS = BUILDER
            .comment("Pause between two such calls, in seconds, however many monsters come. Under ten seconds it would be chatter; over ten minutes the switch is the better choice.")
            .translation("config.aicompanion.foe_call_seconds")
            .defineInRange("foeCallSeconds", 60, 10, 600);

    public static final ModConfigSpec.BooleanValue BUILDING_CALL = BUILDER
            .comment("A ready word on a building he first sees (a village, a temple, a wreck), with no model request. Off: he does not look for buildings, and each first sight stays ahead.")
            .translation("config.aicompanion.building_call")
            .define("buildingCall", true);

    public static final ModConfigSpec.BooleanValue HIT_GRUMBLE = BUILDER
            .comment("Grumble at the owner's blows with ready words, no model request: «Ай!», then «Да хорош уже!», then silence; «Эй, я свой!» in a fight; an odd grudge while offended. Off: no words.")
            .translation("config.aicompanion.hit_grumble")
            .define("hitGrumble", true);

    public static final ModConfigSpec.BooleanValue BATTLE_SHOUTS = BUILDER
            .comment("A very short ready exclamation, in chat and by voice, after a hostile mob he killed and when he gets into or out of real peril, with no model request. Off: none.")
            .translation("config.aicompanion.battle_shouts")
            .define("battleShouts", true);

    /** Whether he plays his guitar by the fire at all: on his own by a fire the player lingers at, and on «сыграй». On by default. */
    public static final ModConfigSpec.BooleanValue PLAYS_BY_THE_FIRE = BUILDER
            .comment("Oleg sits down with his guitar by a campfire the player lingers at, and plays on «сыграй». Off: no guitar at all, and «сыграй» says so.")
            .translation("config.aicompanion.plays_by_the_fire")
            .define("playsByTheFire", true);

    /** The New Year's Oleg: the hat in season, the greeting, snowballs and the salute (entity/CompanionNewYear). On by default. */
    public static final ModConfigSpec.BooleanValue NEW_YEAR = BUILDER
            .comment("New Year's Oleg: a Santa hat from 20 December to 10 January, a greeting on 1-2 January, a snowball game and fireworks on request. Off: none of these.")
            .translation("config.aicompanion.new_year")
            .define("newYear", true);

    /** Whether the player's request makes him play though monsters stand near. On by default. */
    public static final ModConfigSpec.BooleanValue GUITAR_ON_INSIST = BUILDER
            .comment("Asked to play, Oleg plays though monsters stand near (once they are after him or the player, on the second request within a minute); a creeper close by is refused, a blow on him or the player ends it. Off: while monsters are near he refuses however often he is asked.")
            .translation("config.aicompanion.guitar_on_insist")
            .define("guitarOnInsist", true);

    public static final ModConfigSpec.ConfigValue<String> PERSONALITY = BUILDER
            .comment("Additional personality preferences. Shared character directions also apply to existing saved settings.")
            .translation("config.aicompanion.personality")
            .define("personality", "Ты мой товарищ по выживанию в Minecraft: язвительный, разговорчивый и надёжный. Помни наш разговор, интересуйся происходящим, шути и матерись естественно, без постоянных комплиментов.");

    public static final ModConfigSpec.BooleanValue LONG_TERM_MEMORY = BUILDER
            .comment("Let the companion remember facts, promises and recent talk between sessions, adapt his character and raise topics of his own. Stored in the world save.")
            .translation("config.aicompanion.long_term_memory")
            .define("longTermMemory", true);

    /** Whether «сколько до рассвета?», the moon, the weather and sleep are answered from the game's data. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue CLOCK_ANSWERS = BUILDER
            .comment("Answer questions about the time of day, the moon, the weather and sleep from the game's data, without the model. Off: they go to the model.")
            .translation("config.aicompanion.clock_answers")
            .define("clockAnswers", true);

    private CompanionBehaviorConfig() {}
}
