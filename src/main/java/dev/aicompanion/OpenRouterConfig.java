package dev.aicompanion;

import dev.aicompanion.entity.CompanionBuildPlans;

import dev.aicompanion.client.SpeechProvider;
import dev.aicompanion.entity.CompanionPet;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Client-local settings for the OpenRouter connection and companion personality. */
public final class OpenRouterConfig {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.ConfigValue<String> COMPANION_NAME = BUILDER
            .comment("Companion name, used in speech and above the character.")
            .define("companionName", CompanionIdentity.DEFAULT_NAME);

    public static final ModConfigSpec.BooleanValue BUILD_LIVE_PREVIEW = BUILDER
            .comment("Show the building preview as soon as the catalogue opens.")
            .translation("config.aicompanion.build_live_preview")
            .define("buildLivePreview", true);
    public static final ModConfigSpec.IntValue BUILD_PREVIEW_TRANSPARENCY = BUILDER
            .comment("Building preview transparency while choosing a location, in percent.")
            .translation("config.aicompanion.build_preview_transparency")
            .defineInRange("buildPreviewTransparency", 50, 0, 90);
    public static final ModConfigSpec.BooleanValue BUILD_FOUNDATION = BUILDER
            .comment("Allow preparing foundations from the construction menu.")
            .translation("config.aicompanion.build_foundation")
            .define("buildFoundation", true);
    public static final ModConfigSpec.BooleanValue BUILD_SHOW_BOARD = BUILDER
            .comment("Show and interact with construction boards and plans at confirmed sites.")
            .translation("config.aicompanion.build_show_board")
            .define("buildShowBoard", true);
    public static final ModConfigSpec.IntValue BUILD_GHOST_TRANSPARENCY = BUILDER
            .comment("Transparency of unfinished blocks after confirming a site, in percent.")
            .translation("config.aicompanion.build_ghost_transparency")
            .defineInRange("buildGhostTransparency", 68, 0, 90);
    public static final ModConfigSpec.BooleanValue BUILD_SITE_CHEST = BUILDER
            .comment("Use the construction chest and nearby chests for supplies.")
            .translation("config.aicompanion.build_site_chest")
            .define("buildSiteChest", true);
    public static final ModConfigSpec.IntValue BUILD_CHEST_RADIUS = BUILDER
            .comment("Search loaded chests within this many blocks of the construction site centre.")
            .translation("config.aicompanion.build_chest_radius")
            .defineInRange("buildChestRadius", CompanionBuildPlans.DEFAULT_CHEST_RADIUS,
                    CompanionBuildPlans.MIN_CHEST_RADIUS, CompanionBuildPlans.MAX_CHEST_RADIUS);
    public static final ModConfigSpec.BooleanValue BUILD_MAKE_GLASS = BUILDER
            .comment("Glaze windows: dig sand, smelt it and craft panes when a building needs glass and none is carried.")
            .translation("config.aicompanion.build_make_glass")
            .define("buildMakeGlass", true);
    public static final ModConfigSpec.BooleanValue BUILD_PLAYER_BLOCKS = BUILDER
            .comment("Accept the owner's blocks in confirmed blueprints even when the material differs.")
            .translation("config.aicompanion.build_player_blocks")
            .define("buildPlayerBlocks", true);
    public static final ModConfigSpec.IntValue SEARCH_RADIUS = BUILDER
            .comment("Maximum independent resource-search and roaming distance, in loaded chunks.")
            .defineInRange("searchRadius", 64, 16, 128);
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
    public static final ModConfigSpec.BooleanValue DANGER_SENSE = BUILDER
            .comment("Weigh his weapon, bow, shield, armour and health against the monsters he can see before a fight. Too many for him: he does not strike unless told twice, backs off behind you; cornered, he fights, and so he does when one of them strikes you, unless they are twice what he can take. A mine trip keeps its own rules. Off: as before, he fights whatever comes.")
            .translation("config.aicompanion.danger_sense")
            .define("dangerSense", true);
    public static final ModConfigSpec.BooleanValue COMPANION_MARKER = BUILDER
            .comment("Outline the companion through walls when he is out of sight, and mark him on the screen when he is too far to be seen (toggled with the key G).")
            .define("companionMarker", true);
    public static final ModConfigSpec.BooleanValue COMPANION_CAMERA = BUILDER
            .comment("Allow the camera key to toggle a first-person view through your companion's eyes. Off returns to your view.")
            .translation("config.aicompanion.companion_camera")
            .define("companionCamera", true);
    public static final ModConfigSpec.BooleanValue MOOD_PANEL = BUILDER
            .comment("Show the companion's mood, bond and character as a thin panel on the right of the screen (toggled with the key N).")
            .define("moodPanel", true);
    public static final ModConfigSpec.BooleanValue DAMAGE_NUMBERS = BUILDER
            .comment("Show above the companion, to his owner, the health he lost or regained and «блок» when his shield stopped a hit.")
            .define("damageNumbers", true);
    /** The owner's pick of 30.12: the bar with numbers, or hearts and chestplates like the player's own. */
    public static final ModConfigSpec.BooleanValue HEALTH_HEARTS = BUILDER
            .comment("Show the companion's health and armor over his head as hearts and chestplates, like the player's own; off: a bar with numbers.")
            .define("healthHearts", false);
    /** Whether his words also show in a bubble beside his head. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue SPEECH_BUBBLE = BUILDER
            .comment("Show the companion's words in a bubble beside his head while his voice sounds, or for 2 to 8 seconds without one; the chat is as before.")
            .translation("config.aicompanion.speech_bubble")
            .define("speechBubble", true);
    public static final ModConfigSpec.BooleanValue CHUNK_LOADING = BUILDER.define("companionChunkLoading", true);
    public static final ModConfigSpec.BooleanValue DIAGNOSTICS = BUILDER
            .comment("Write local diagnostic events, dialogue and game state to logs/aicompanion. May include private conversations and coordinates.")
            .define("diagnosticLogging", true);
    public static final ModConfigSpec.IntValue VOICE_DISTANCE = BUILDER.defineInRange("voiceDistance", 32, 8, 64);
    public static final ModConfigSpec.BooleanValue WINDOWS_VOICE = BUILDER
            .comment("Without a key for the selected speech provider, speak with an installed Russian Windows voice.")
            .define("windowsVoice", true);

    public static final ModConfigSpec.BooleanValue MACOS_VOICE = BUILDER
            .comment("Without a key for the selected speech provider, speak with an installed Russian macOS voice.")
            .define("macosVoice", true);
    public static final ModConfigSpec.BooleanValue THINKING_SOUND = BUILDER
            .comment("While the model is slow to answer (over 0.7 s), he says a short «Хм.» or «Так…» in his own voice, never over his speech. With a cloud voice each of the four lines is synthesized once per game, one after another; after an error not again until the voice or key changes, or 10 minutes pass.")
            .translation("config.aicompanion.thinking_sound")
            .define("thinkingSound", true);

    /** Whether the microphone may go to OpenRouter when the selected voice service has no key. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue OPENROUTER_MICROPHONE = BUILDER
            .comment("Without a key for the selected speech provider, the push-to-talk recording is transcribed by an OpenRouter model with the dialogue's OpenRouter key; OpenRouter and the model's provider receive the audio. Off: the microphone needs the voice service's key, as before.")
            .translation("config.aicompanion.openrouter_microphone")
            .define("openRouterMicrophone", true);

    public static final ModConfigSpec.ConfigValue<String> API_KEY = BUILDER
            .comment("Your provider's API key: OpenRouter or direct OpenAI; usually not needed for a local server. Stored in the local Minecraft config folder.")
            .translation("config.aicompanion.api_key")
            .define("apiKey", "");

    public static final ModConfigSpec.ConfigValue<String> MODEL = BUILDER
            .comment("Model ID: an OpenRouter model such as deepseek/deepseek-v4.1-flash, or openrouter/auto to let OpenRouter choose; gpt-6-luna or gpt-6.1-terra for direct OpenAI; a loaded model name for a local server.")
            .translation("config.aicompanion.model")
            .define("model", "deepseek/deepseek-v4.1-flash");

    public static final ModConfigSpec.ConfigValue<String> API_URL = BUILDER
            .comment("Empty means OpenRouter. https://api.openai.com/v1 uses Responses API directly; compatible/local servers keep Chat Completions, e.g. http://localhost:11434/v1 for Ollama or http://localhost:1234/v1 for LM Studio.")
            .translation("config.aicompanion.api_url")
            .define("apiUrl", "");

    /** Off by default: on a full prompt the model spent 2263 hidden reasoning tokens and 100 s before the plan. */
    public static final ModConfigSpec.BooleanValue THINKING = BUILDER
            .comment("Let the model reason before answering. Off: the same prompt is answered in seconds instead of minutes. On: the server's own default — slower, and sometimes a more careful choice of materials.")
            .translation("config.aicompanion.model_thinking")
            .define("thinking", false);

    /** Empty means «не задавать»: the server's own sampling, unchanged. The mod imposes no range: models differ. */
    public static final ModConfigSpec.ConfigValue<String> TEMPERATURE = BUILDER
            .comment("Sampling temperature, sent as typed (dot or comma, negative too); the acceptable range depends on your model, and a value it rejects comes back as its own error. Empty keeps the model server's own default.")
            .translation("config.aicompanion.temperature")
            .define("temperature", "");

    /** Empty means «не задавать»: the server's own sampling, unchanged. The mod imposes no range: models differ. */
    public static final ModConfigSpec.ConfigValue<String> TOP_P = BUILDER
            .comment("Nucleus sampling top_p, sent as typed (dot or comma, negative too); the acceptable range depends on your model, and a value it rejects comes back as its own error. Empty keeps the model server's own default.")
            .translation("config.aicompanion.top_p")
            .define("topP", "");

    public static final ModConfigSpec.EnumValue<SpeechProvider> SPEECH_PROVIDER = BUILDER
            .comment("Cloud provider for microphone transcription and voice synthesis.")
            .translation("config.aicompanion.speech_provider")
            .defineEnum("speechProvider", SpeechProvider.INWORLD);

    public static final ModConfigSpec.ConfigValue<String> INWORLD_API_KEY = BUILDER
            .comment("Inworld Basic credential copied from the Inworld portal.")
            .translation("config.aicompanion.inworld_api_key")
            .define("inworldApiKey", "");

    public static final ModConfigSpec.ConfigValue<String> INWORLD_VOICE_ID = BUILDER
            .comment("Inworld voice ID used for the companion's speech.")
            .translation("config.aicompanion.inworld_voice_id")
            .define("inworldVoiceId", "Ashley");

    public static final ModConfigSpec.ConfigValue<String> ELEVENLABS_API_KEY = BUILDER
            .comment("Your ElevenLabs API key. Stored locally in the Minecraft config folder.")
            .translation("config.aicompanion.elevenlabs_api_key")
            .define("elevenLabsApiKey", "");

    public static final ModConfigSpec.ConfigValue<String> ELEVENLABS_VOICE_ID = BUILDER
            .comment("ElevenLabs voice ID used for the companion's speech.")
            .translation("config.aicompanion.elevenlabs_voice_id")
            .define("elevenLabsVoiceId", "");

    public static ModConfigSpec.ConfigValue<String> speechKey(SpeechProvider provider) {
        return switch (provider) {
            case INWORLD -> INWORLD_API_KEY;
            case ELEVENLABS -> ELEVENLABS_API_KEY;
        };
    }

    public static ModConfigSpec.ConfigValue<String> speechVoiceId(SpeechProvider provider) {
        return switch (provider) {
            case INWORLD -> INWORLD_VOICE_ID;
            case ELEVENLABS -> ELEVENLABS_VOICE_ID;
        };
    }

    public static final ModConfigSpec.ConfigValue<String> PERSONALITY = BUILDER
            .comment("Additional personality preferences. Shared character directions also apply to existing saved settings.")
            .translation("config.aicompanion.personality")
            .define("personality", "Ты мой товарищ по выживанию в Minecraft: язвительный, разговорчивый и надёжный. Помни наш разговор, интересуйся происходящим, шути и матерись естественно, без постоянных комплиментов.");

    /** How many times he arrives at one place before letting it lie, and how many deaths going for it are too many. */
    public static final ModConfigSpec.IntValue DEATH_RECOVERY_ATTEMPTS = BUILDER
            .comment("Tries at one death place before he lets it lie (1-20).")
            .translation("config.aicompanion.death_recovery_attempts")
            .defineInRange("deathRecoveryAttempts", 5, 1, 20);
    public static final ModConfigSpec.IntValue DEATH_RECOVERY_DEATHS = BUILDER
            .comment("Deaths going for one death place, on the way or at it, after which he lets it lie (1-50).")
            .translation("config.aicompanion.death_recovery_deaths")
            .defineInRange("deathRecoveryDeaths", 10, 1, 50);

    /** Whether he goes back for his own things after a death. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue DEATH_RECOVERY = BUILDER
            .comment("Go back for his own belongings after a death: the dearest place first, junk left alone.")
            .translation("config.aicompanion.death_recovery")
            .define("deathRecovery", true);

    /** Whether the guard order goes for the monster nearest to the player. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue GUARD_NEAREST_TO_PLAYER = BUILDER
            .comment("On the guard order, go for the monster nearest to the player within fifty blocks of him. Off: only the monsters near the player or near the companion, the nearest to the companion first.")
            .translation("config.aicompanion.guard_nearest_to_player")
            .define("guardNearestToPlayer", true);
    /** Whether he also stores into and takes from barrels, shulker boxes, furnaces, hoppers and dispensers. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue OTHER_CONTAINERS = BUILDER
            .comment("Store into and take from barrels, shulker boxes, furnaces, hoppers and dispensers when asked by name, and sort barrels with the chests. Off: chests only.")
            .translation("config.aicompanion.other_containers")
            .define("otherContainers", true);
    /** Whether «отнеси ресурсы домой» is taken here: into the chests of the home and back. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue CARRY_HOME = BUILDER
            .comment("«Carry the loot home»: store it into the chests of the home, keeping his own gear and a stock, and come back. Off: the phrase goes to the model.")
            .translation("config.aicompanion.carry_home")
            .define("carryHome", true);
    /** Whether «перенеси всё из этого сундука на дачу» is taken here: there and back until done. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue MOVE_THINGS = BUILDER
            .comment("«Move everything from this chest to the dacha»: carry it trip by trip until the source is empty or the target full. Off: the phrase goes to the model.")
            .translation("config.aicompanion.move_things")
            .define("moveThings", true);
    /** Whether, putting things away on his own, he also uses a chest of the player that already keeps the same group (#268). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue PLAYERS_CHESTS = BUILDER
            .comment("Putting things away on his own, also use a chest of the player near you that already keeps the same group and has room; nothing is taken from it on his own, a village chest is never used. A craft he is asked for takes what it lacks from the chests round him and at home. Off: only his own chests, a new one when they are full, and no materials for a craft from chests.")
            .translation("config.aicompanion.players_chests")
            .define("playersChests", true);
    /** Whether an urgent order («иди ко мне», «стой», «защищай») puts a dig aside for later instead of ending it. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue URGENT_ORDER = BUILDER
            .comment("An urgent order (come, stay, guard) interrupts the dig and puts the rest aside; he digs it once he is free. Off: the order ends the dig.")
            .translation("config.aicompanion.urgent_order")
            .define("urgentOrder", true);
    /** Whether he gets into the player's boat with a seat free and out of it with the player. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue BOAT_RIDE = BUILDER
            .comment("Get into the player's boat or raft when a seat is free, and out of it with the player, onto land beside it; never stay in a boat without the player. Off: he swims after the boat.")
            .translation("config.aicompanion.boat_ride")
            .define("boatRide", true);

    public static final ModConfigSpec.BooleanValue BOAT_CROSSING = BUILDER
            .comment("Let Oleg cross water in a boat from his bag when asked.")
            .translation("config.aicompanion.boat_crossing")
            .define("boatCrossing", true);
    /** Whether a hurtful fall the water bucket does not catch is caught in a boat from his bag. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue BOAT_CLUTCH = BUILDER
            .comment("Catch a hurtful fall the water bucket cannot (the Nether, no bucket) in a boat from his bag, then break it and take it back. Off: he takes the fall.")
            .translation("config.aicompanion.boat_clutch")
            .define("boatClutch", true);
    /** Whether stone, ore, sand and clay under water are dived for and dug. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue DIVE_DIG = BUILDER
            .comment("Dive for stone, ore, sand, gravel and clay on the bed of water and dig them there, coming up to breathe. Off: what lies deep under water is left.")
            .translation("config.aicompanion.dive_dig")
            .define("diveDig", true);
    /** Whether a fire on him is put out by himself: his water bucket, else water or rain nearby. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue SELF_EXTINGUISH = BUILDER
            .comment("On fire, he pours his water bucket about himself and scoops it back, or without one steps into water or the rain nearby. Off: he burns until the fire goes out, as before.")
            .translation("config.aicompanion.self_extinguish")
            .define("selfExtinguish", true);
    /** Whether he drinks a potion of his own when badly hurt in a fight or on fire. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue DRINK_POTIONS = BUILDER
            .comment("Badly hurt with a foe about he drinks his healing potion, on fire with no water at hand his fire resistance; not on a mine trip. Off: only when asked.")
            .translation("config.aicompanion.drink_potions")
            .define("drinkPotions", true);
    /** Whether «прикрой меня щитом» puts him between the player and the shooter (CompanionBodyguard). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue SHIELD_COVER = BUILDER
            .comment("Asked to cover with the shield, he keeps between the player and whoever shoots at them. Off: the same request is the ordinary guard.")
            .translation("config.aicompanion.shield_cover")
            .define("shieldCover", true);
    /** Whether a shield of his own goes into his left hand by itself and he makes himself one. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue OWN_SHIELD = BUILDER
            .comment("A shield of his own in his bag goes into his empty left hand by itself, and with spare iron he makes himself one. Off: a shield is worn only when the player says so, and he makes none himself.")
            .translation("config.aicompanion.own_shield")
            .define("ownShield", true);
    /** Whether a third tool the player throws to him, no better than his own two, is thrown back. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue RETURN_SPARE_TOOLS = BUILDER
            .comment("A tool or sword you throw to him: better than his own is used, a second one is a spare, a third one no better is thrown back to you. Named and enchanted ones are never thrown. Off: he keeps everything without a word.")
            .translation("config.aicompanion.return_spare_tools")
            .define("returnSpareTools", true);
    /** Whether a free-standing column of his own blocks is come down when no way leads to the player. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue COLUMN_DESCENT = BUILDER
            .comment("Stuck on a free-standing column of dirt, cobblestone or netherrack with no way to the player, he steps off it with a water bucket or into water at its foot, else breaks it under himself block by block. Off: he waits on top, as before; trees are come down as ever.")
            .translation("config.aicompanion.column_descent")
            .define("columnDescent", true);
    /** Whether he jumps before a blow at one or two foes to strike in the fall, a player's crit. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue CRIT_JUMP = BUILDER
            .comment("At one or two foes in melee he jumps before a blow and strikes in the fall: a player's critical hit, the weapon's damage x1.5 with the sparks. Not at a crowd of three, a creeper, by a drop or lava, in water or under a low ceiling. Off: no jump for it (a blow that happens to fall is still a crit, as a player's).")
            .translation("config.aicompanion.crit_jump")
            .define("critJump", true);
    /** Whether with a bow he backs away from a slow foe of hand to hand and goes on shooting. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue BOW_DISTANCE = BUILDER
            .comment("With a bow and arrows he keeps a slow melee foe (a zombie) off: steps back facing it and goes on shooting, while the cells behind are safe, the player is near and he is not surrounded. Not in a mine. Off: the bow from farther off, the blade up close.")
            .translation("config.aicompanion.bow_distance")
            .define("bowDistance", true);
    /** Whether his sword blow from the ground also takes the foes beside the target, a player's sweep. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue SWORD_SWEEP = BUILDER
            .comment("A sword blow from the ground also strikes the foes beside the target, as a player's sweep: 1 + the sweeping ratio x the weapon's damage, with knockback. Only foes he fights anyway, never the player, villagers, pets, animals, neutral mobs or creepers. Off: his sword strikes the target alone.")
            .translation("config.aicompanion.sword_sweep")
            .define("swordSweep", true);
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
    /** Whether a tree he felled gets a sapling of its wood back on the stump from his bag. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue REPLANT_SAPLINGS = BUILDER
            .comment("Put a sapling of the same wood from his bag on the stump of a tree he felled (a dark oak only from four). Off: the stumps stay bare.")
            .translation("config.aicompanion.replant_saplings")
            .define("replantSaplings", true);

    /** Whether he breaks a block with the tool from his bag that speeds it up most, or with whatever is in his hand. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue RIGHT_TOOL_FOR_BLOCK = BUILDER
            .comment("Break a block with the tool from his bag that speeds it up most — a pickaxe for stone, an axe for wood, a shovel for earth, shears for leaves — and by hand when he has none. Off: he breaks with whatever is in his hand.")
            .translation("config.aicompanion.right_tool_for_block")
            .define("rightToolForBlock", true);

    /** Whether he brews potions on order (issue 83). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue BREWING = BUILDER
            .comment("He brews healing, fire resistance and strength potions on order in a brewing stand, from his bag and the chests of the home. Off: he refuses such an order.")
            .translation("config.aicompanion.brewing")
            .define("brewing", true);

    /** Whether he makes diamond gear netherite at a smithing table on order (issue 365). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue NETHERITE_UPGRADE = BUILDER
            .comment("He makes diamond gear netherite at a smithing table on order, for an ingot and a template from his bag. Off: he refuses such an order.")
            .translation("config.aicompanion.netherite_upgrade")
            .define("netheriteUpgrade", true);

    /** Whether a shut wooden fence gate on his route is opened, walked through and shut behind him, as a door. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue FENCE_GATES = BUILDER
            .comment("A shut wooden fence gate on his route is opened, walked through and shut behind him, as a door; a gate a redstone signal decides is left alone. Off: a shut gate is a fence to him, as it was, and he goes round it.")
            .translation("config.aicompanion.fence_gates")
            .define("fenceGates", true);
    /** Whether a shut iron door on his route is opened by a button, lever or pressure plate beside it (or, in a stronghold's prison cell, broken). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue IRON_DOORS = BUILDER
            .comment("A shut iron door on his route is opened by a button, lever or pressure plate within two blocks of it, on his side (a lever is put back after he passes); a door of a stronghold's prison cell that nothing opens he may break with a pickaxe. Any other iron door is never broken. Off: an iron door is a wall to him, as it was.")
            .translation("config.aicompanion.iron_doors")
            .define("ironDoors", true);
    public static final ModConfigSpec.BooleanValue HUNT_FARTHER = BUILDER
            .comment("A long goal that finds no game, tree, gravel, water or lava near walks by day up to 128 blocks to look for it and comes back. Off: it looks only as far as the search distance reaches.")
            .define("huntFarther", true);
    public static final ModConfigSpec.BooleanValue LAVA_BY_EAR = BUILDER
            .comment("A long goal that wants obsidian and has seen no lava looks for it under the ground: from his mine he listens for its sound (16 blocks, as a player hears it) and digs to it. Off: he looks for lava on the surface only.")
            .define("lavaByEar", true);
    public static final ModConfigSpec.BooleanValue ROOM_ENTRY = BUILDER
            .comment("Enter the player's room through a wooden door on request and close it after crossing.")
            .translation("config.aicompanion.room_entry")
            .define("roomEntry", true);

    /**
     * Whether he builds a way up to a block no walk reaches (PATH7, #105): a short column of his own soil when the target stands
     * above him and the route search has proven there is no path. On unless the player turns it off.
     */
    public static final ModConfigSpec.BooleanValue BUILD_WAY = BUILDER
            .comment("Build a way up to a block no walk reaches: a column of his own soil, taken back afterwards. Off: such a block is refused as before.")
            .translation("config.aicompanion.build_way")
            .define("buildWay", true);
    /** Whether three zombies after him (two when he is hurt) are met from a column of blocks out of his bag. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue HIGH_GROUND = BUILDER
            .comment("Against three zombies after him (two when he is hurt) he lays two or three blocks from his bag under his feet, strikes from above and takes the blocks back after the fight. Off: he fights them on the ground.")
            .translation("config.aicompanion.high_ground")
            .define("highGround", true);

    /** Whether a lit creeper he cannot run from under rock is walled out with two blocks from his bag. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue CREEPER_WALL = BUILDER
            .comment("Under rock, with a lit creeper he cannot run from, he sets two blocks from his bag between them and takes them back afterwards; in his mine he shuts the stairs the same way. Off: no blocks against a creeper, he strikes it as before.")
            .translation("config.aicompanion.creeper_wall")
            .define("creeperWall", true);

    /** Whether he shoots the End's dragon itself once its crystals are down. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue DRAGON_ARROWS = BUILDER
            .comment("In the fight with the Ender Dragon, with no crystal left standing, his arrows go at the flying dragon and hurt it as a player's do; he may kill it. Off: the dragon is the player's alone, he only shoots the crystals.")
            .translation("config.aicompanion.dragon_arrows")
            .define("dragonArrows", true);

    /** Whether he opens the iron cage round a crystal of the End himself. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue CRYSTAL_CAGES = BUILDER
            .comment("In the fight with the Ender Dragon he raises a column of his own blocks beside a pillar whose crystal stands in iron bars, breaks the bars on that side with his pickaxe, comes down and shoots the crystal. Off: the caged crystals are left to the player.")
            .translation("config.aicompanion.crystal_cages")
            .define("crystalCages", true);

    /** Whether he breaks by hand a crystal of the End he cannot shoot. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue CRYSTAL_BY_HAND = BUILDER
            .comment("In the fight with the Ender Dragon, a crystal he cannot shoot (no bow or arrows, or no place to shoot from outside its blast) he breaks with a blow from a column of his own blocks two blocks under it, where its pillar shields him from the blast. High pillars only with a water bucket in his bag for a fall. Off: such crystals are left to the player.")
            .translation("config.aicompanion.crystal_by_hand")
            .define("crystalByHand", true);

    /** Whether he goes at the End's dragon with his sword once it sits on the portal. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue DRAGON_BLADE = BUILDER
            .comment("In the fight with the Ender Dragon, with no crystal left standing, he hits the dragon sitting on the portal with his sword or axe; he may kill it. Off: he does not go to the sitting dragon, the finishing blow there is left to the player.")
            .translation("config.aicompanion.dragon_blade")
            .define("dragonBlade", true);

    /** Whether he leads to a building or a kind of biome of the overworld named in the chat («пойдём в деревню», «веди в пустыню»). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue LEAD_TO_BUILDINGS = BUILDER
            .comment("«Let's go to the village»: he looks for the nearest building of that kind on the game's own map of its structures and leads the player there on foot; «where is the nearest village» answers the direction and distance. The same for a kind of biome («let's go to the desert»). Off: he does neither.")
            .translation("config.aicompanion.lead_to_buildings")
            .define("leadToBuildings", true);
    public static final ModConfigSpec.BooleanValue PEN_COMFORT = BUILDER
            .comment("Building a pen he also sinks a water source into its floor, puts a torch or lantern in when it is dark and clears flowers and bushes off the ring where there is no clean site. Off: fences and gate only.")
            .translation("config.aicompanion.pen_comfort")
            .define("penComfort", true);
    public static final ModConfigSpec.BooleanValue PEN_HERDING = BUILDER
            .comment("Animals outside a pen of his are led in with their food in his hand; the food is not spent. Off: a pen is only put up round the animals where they stand.")
            .translation("config.aicompanion.pen_herding")
            .define("penHerding", true);

    /** Whether he finds a building of the world by the game's map of them and leads there. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue FIND_BUILDINGS = BUILDER
            .comment("«Lead me to the fortress» in the Nether: he knows on which side the nearest one stands by the game's own map of its structures (as /locate) and leads there on foot. Off: he does not look for it.")
            .translation("config.aicompanion.find_buildings")
            .define("findBuildings", true);

    /** Whether lava is bridged with his blocks: narrow on his way to the player or to work, a sea of it where he leads the player. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue LAVA_BRIDGE = BUILDER
            .comment("Lava one or two blocks wide on his way to the player or to work: he lays cobblestone, dirt or netherrack from his bag into it and walks over; the bridge stays. Too few blocks: he digs them near by, or asks for a couple. Where he leads the player to a fortress or by compass in the Nether he bridges a sea of lava too. Off: lava is no way for him, as before.")
            .translation("config.aicompanion.lava_bridge")
            .define("lavaBridge", true);

    /** Whether a wall of natural ground on his way is dug through when the way round is at least twice as long. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue DIG_THROUGH = BUILDER
            .comment("A wall of earth, sand or stone on his way to the player or to work: if the way round is at least twice as long, he digs through it (stone with a pickaxe he has), never what was built by hand and never near a door, bed or glass. Off: he only walks round, as before.")
            .translation("config.aicompanion.dig_through")
            .define("digThrough", true);

    /** Whether he steps out of the cell his owner puts a block in. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue MAKE_ROOM = BUILDER
            .comment("You put a block where the free companion stands: he steps to a cell beside it, over safe floor only, and the block goes in. Off: he stays where he is.")
            .translation("config.aicompanion.make_room")
            .define("makeRoom", true);

    /** Whether he remembers the last way down into a cave with the player and leads him back out by it («найди выход из пещеры»). */
    public static final ModConfigSpec.BooleanValue CAVE_EXIT = BUILDER
            .comment("Remember the last way down into a cave together with the player and lead him back out by it. Off: the way is not recorded and is forgotten, and a guide under way stops.")
            .translation("config.aicompanion.cave_exit")
            .define("caveExit", true);
    public static final ModConfigSpec.BooleanValue PLAYER_DEATH_PLACES = BUILDER
            .comment("Remember the player's death positions and guide them to one on request.")
            .translation("config.aicompanion.player_death_places")
            .define("playerDeathPlaces", true);
    public static final ModConfigSpec.BooleanValue LANDSCAPE_UNDERSTANDING = BUILDER
            .comment("Survey terrain and remember visible caves and ore along the way. Off: pause observations, recall and guidance without clearing the saved places.")
            .translation("config.aicompanion.landscape_understanding")
            .define("landscapeUnderstanding", true);

    public static final ModConfigSpec.BooleanValue CHAT_INPUT_HISTORY = BUILDER
            .comment("Recall messages sent in the companion chat with Up and Down. Off: new messages are not recorded and recall is disabled.")
            .translation("config.aicompanion.chat_input_history")
            .define("chatInputHistory", true);

    public static final ModConfigSpec.BooleanValue LONG_TERM_MEMORY = BUILDER
            .comment("Let the companion remember facts, promises and recent talk between sessions, adapt his character and raise topics of his own. Stored in the world save.")
            .translation("config.aicompanion.long_term_memory")
            .define("longTermMemory", true);

    /** Whether «принеси такое же» brings a stack like the one in the player's hand. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue SAMPLE_ORDER = BUILDER
            .comment("«Принеси такое же»: the companion brings as many of the item in the player's main hand from his bag, chests and around. Off: such requests are refused.")
            .translation("config.aicompanion.sample_order")
            .define("sampleOrder", true);
    public static final ModConfigSpec.BooleanValue BREAK_TARGET = BUILDER
            .comment("«Копай вот этот блок»: Oleg breaks the single block the player aims at within five blocks and picks up its drop. Off: such requests are refused.")
            .translation("config.aicompanion.break_target")
            .define("breakTargetBlock", true);

    /** Whether a full bag is made room in by throwing spare things out in the middle of an order. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue TOSS_SPARE = BUILDER
            .comment("Working on an order with a full bag, he throws what he can do without on the ground (rubble, mob leftovers, outdated tools) and goes on. Off: he throws nothing out and says the bag is full.")
            .translation("config.aicompanion.toss_spare")
            .define("tossSpare", true);

    /** Whether «подбери» takes what lies on the ground around him, and how far the scan goes. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue PICK_UP_NEARBY = BUILDER
            .comment("«Подбери <X>» takes what of it lies on the ground around the companion instead of starting a hunt or a dig. Off: the usual hunt or dig starts at once.")
            .translation("config.aicompanion.pick_up_nearby")
            .define("pickUpNearby", true);
    public static final ModConfigSpec.IntValue PICK_UP_RADIUS = BUILDER
            .comment("How far around the companion the ground is scanned for «подбери», in blocks.")
            .translation("config.aicompanion.pick_up_radius")
            .defineInRange("pickUpRadius", 16, 4, 32);

    /** Whether he takes the long goal of a diamond mine («добудь алмазы»). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue DIAMOND_MINE = BUILDER
            .comment("Take the long goal of a diamond mine: dig down, search the tunnels and bring the diamonds back. Off: he says the mine is switched off.")
            .translation("config.aicompanion.diamond_mine")
            .define("diamondMine", true);

    /** Whether a walk to a place in the other dimension takes a portal (CompanionPortalLeg). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue PORTAL_ROAD = BUILDER
            .comment("«Go home», «lead me to the marker» with the place in the other dimension (Overworld and Nether): walk through a known portal. Off: he does not go through and says so.")
            .translation("config.aicompanion.portal_road")
            .define("portalRoad", true);
    /** Named map markers: remembering places by name, walking to them and the settings list. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue MARKERS = BUILDER
            .comment("Named map markers: «запомни это место, дача» saves a place, «иди к даче» walks to it. Off: no recognition, no walks, the settings list stays readable.")
            .translation("config.aicompanion.markers")
            .define("markers", true);

    /** Whether «сколько до рассвета?», the moon, the weather and sleep are answered from the game's data. On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue CLOCK_ANSWERS = BUILDER
            .comment("Answer questions about the time of day, the moon, the weather and sleep from the game's data, without the model. Off: they go to the model.")
            .translation("config.aicompanion.clock_answers")
            .define("clockAnswers", true);

    /** Whether he hides from a shooter he cannot reach (CompanionCover). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue COVER = BUILDER
            .comment("Hide behind cover from a shooter he cannot reach with his blade or bow, and step back when there is none. Off: he stays in the open as before.")
            .translation("config.aicompanion.cover")
            .define("companionCover", true);
    /** Whether a hurtful fall is caught with his water bucket (CompanionWaterBucket). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue WATER_BUCKET_CLUTCH = BUILDER
            .comment("Catch a hurtful fall with his water bucket and scoop it back. Off: the bucket does not catch falls; putting out a fire on himself keeps its own switch.")
            .translation("config.aicompanion.water_bucket_clutch")
            .define("waterBucketClutch", true);
    /** Whether he shoots the End's crystals on the pillars himself (CompanionEndCrystals). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue DRAGON_CRYSTALS = BUILDER
            .comment("In the fight with the Ender Dragon, shoot the crystals on the pillars himself. Off: the crystals are the player's; shooting and hitting the dragon keep their own switches.")
            .translation("config.aicompanion.dragon_crystals")
            .define("dragonCrystals", true);
    /** Whether he scouts traders and trades with villagers (CompanionTrading, CompanionScouting). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue TRADING = BUILDER
            .comment("Look for traders and trade with villagers on order. Off: such orders are refused and activity offers do not propose a trader round.")
            .translation("config.aicompanion.trading")
            .define("trading", true);
    /** Whether he builds animal pens and breeds animals (CompanionPen, CompanionBreeding). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue PEN_AND_BREEDING = BUILDER
            .comment("Build animal pens and breed animals on order. Off: such orders are refused.")
            .translation("config.aicompanion.pen_and_breeding")
            .define("penAndBreeding", true);
    /** Whether he smelts and cooks in furnaces and collects the batches himself (CompanionFurnaceBatches). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue SMELTING = BUILDER
            .comment("Smelt and cook in furnaces and collect the finished batches by himself. Off: smelting orders are refused and no batch is collected automatically.")
            .translation("config.aicompanion.smelting")
            .define("smelting", true);
    /** Whether he sorts things into chests (CompanionSorting). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue SORTING = BUILDER
            .comment("Sort things into chests on order. Off: such orders are refused.")
            .translation("config.aicompanion.sorting")
            .define("sorting", true);
    /** Whether he opens the End portal with his eyes of ender (CompanionEndPortal). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue END_PORTAL = BUILDER
            .comment("Open the End portal with his eyes of ender on order. Off: such orders are refused.")
            .translation("config.aicompanion.end_portal")
            .define("endPortal", true);
    /** Whether he builds iron or snow golems (CompanionGolem). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue GOLEM_BUILD = BUILDER
            .comment("Build iron or snow golems on order. Off: such orders are refused.")
            .translation("config.aicompanion.golem_build")
            .define("golemBuild", true);
    /** Whether he repairs tools and grinds enchantments off (CompanionGrinding). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue GRINDING = BUILDER
            .comment("Repair things and grind enchantments off on order. Off: such orders are refused.")
            .translation("config.aicompanion.grinding")
            .define("grinding", true);
    /** Whether he works the composter (CompanionComposting). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue COMPOSTING = BUILDER
            .comment("Put plants into a composter and take bone meal out on order. Off: such orders are refused.")
            .translation("config.aicompanion.composting")
            .define("composting", true);
    /** Whether he fishes (CompanionFishing). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue FISHING = BUILDER
            .comment("Fish with a rod on order, accept invitations to fish and go fishing by himself. Off: no fishing at all.")
            .translation("config.aicompanion.fishing")
            .define("fishing", true);
    /** Whether he eats and heals from food (CompanionEating). On unless the player turns it off. */
    public static final ModConfigSpec.BooleanValue EATING = BUILDER
            .comment("Eat from his bag on order and by himself when hurt, and heal from a full stomach. Off: he neither eats nor heals that way; drinking potions keeps its own switch.")
            .translation("config.aicompanion.eating")
            .define("eating", true);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private OpenRouterConfig() {
    }
}
