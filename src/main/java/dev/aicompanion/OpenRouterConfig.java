package dev.aicompanion;

import dev.aicompanion.client.SpeechProvider;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Public settings facade kept for existing callers: the fields are grouped in the domain config classes
 * ({@link ConnectionConfig}, {@link VoiceConfig}, {@link DisplayConfig}, {@link BuildConfig},
 * {@link CompanionBehaviorConfig}, {@link GameplayConfig}) and all share one flat {@link #SPEC}.
 */
public final class OpenRouterConfig {

    public static final ModConfigSpec.ConfigValue<String> API_KEY = ConnectionConfig.API_KEY;
    public static final ModConfigSpec.ConfigValue<String> MODEL = ConnectionConfig.MODEL;
    public static final ModConfigSpec.ConfigValue<String> API_URL = ConnectionConfig.API_URL;
    public static final ModConfigSpec.BooleanValue THINKING = ConnectionConfig.THINKING;
    public static final ModConfigSpec.ConfigValue<String> TEMPERATURE = ConnectionConfig.TEMPERATURE;
    public static final ModConfigSpec.ConfigValue<String> TOP_P = ConnectionConfig.TOP_P;
    public static final ModConfigSpec.EnumValue<SpeechProvider> SPEECH_PROVIDER = ConnectionConfig.SPEECH_PROVIDER;
    public static final ModConfigSpec.ConfigValue<String> INWORLD_API_KEY = ConnectionConfig.INWORLD_API_KEY;
    public static final ModConfigSpec.ConfigValue<String> INWORLD_VOICE_ID = ConnectionConfig.INWORLD_VOICE_ID;
    public static final ModConfigSpec.ConfigValue<String> ELEVENLABS_API_KEY = ConnectionConfig.ELEVENLABS_API_KEY;
    public static final ModConfigSpec.ConfigValue<String> ELEVENLABS_VOICE_ID = ConnectionConfig.ELEVENLABS_VOICE_ID;
    public static final ModConfigSpec.BooleanValue OPENROUTER_MICROPHONE = ConnectionConfig.OPENROUTER_MICROPHONE;

    public static final ModConfigSpec.IntValue VOICE_DISTANCE = VoiceConfig.VOICE_DISTANCE;
    public static final ModConfigSpec.BooleanValue WINDOWS_VOICE = VoiceConfig.WINDOWS_VOICE;
    public static final ModConfigSpec.BooleanValue MACOS_VOICE = VoiceConfig.MACOS_VOICE;
    public static final ModConfigSpec.BooleanValue THINKING_SOUND = VoiceConfig.THINKING_SOUND;
    public static final ModConfigSpec.BooleanValue SPEECH_BUBBLE = VoiceConfig.SPEECH_BUBBLE;

    public static final ModConfigSpec.BooleanValue COMPANION_MARKER = DisplayConfig.COMPANION_MARKER;
    public static final ModConfigSpec.BooleanValue COMPANION_CAMERA = DisplayConfig.COMPANION_CAMERA;
    public static final ModConfigSpec.BooleanValue MOOD_PANEL = DisplayConfig.MOOD_PANEL;
    public static final ModConfigSpec.BooleanValue DAMAGE_NUMBERS = DisplayConfig.DAMAGE_NUMBERS;
    public static final ModConfigSpec.BooleanValue HEALTH_HEARTS = DisplayConfig.HEALTH_HEARTS;
    public static final ModConfigSpec.BooleanValue DIAGNOSTICS = DisplayConfig.DIAGNOSTICS;
    public static final ModConfigSpec.BooleanValue CHAT_INPUT_HISTORY = DisplayConfig.CHAT_INPUT_HISTORY;

    public static final ModConfigSpec.BooleanValue BUILD_LIVE_PREVIEW = BuildConfig.BUILD_LIVE_PREVIEW;
    public static final ModConfigSpec.IntValue BUILD_PREVIEW_TRANSPARENCY = BuildConfig.BUILD_PREVIEW_TRANSPARENCY;
    public static final ModConfigSpec.BooleanValue BUILD_FOUNDATION = BuildConfig.BUILD_FOUNDATION;
    public static final ModConfigSpec.BooleanValue BUILD_SHOW_BOARD = BuildConfig.BUILD_SHOW_BOARD;
    public static final ModConfigSpec.IntValue BUILD_GHOST_TRANSPARENCY = BuildConfig.BUILD_GHOST_TRANSPARENCY;
    public static final ModConfigSpec.BooleanValue BUILD_SITE_CHEST = BuildConfig.BUILD_SITE_CHEST;
    public static final ModConfigSpec.IntValue BUILD_CHEST_RADIUS = BuildConfig.BUILD_CHEST_RADIUS;
    public static final ModConfigSpec.BooleanValue BUILD_MAKE_GLASS = BuildConfig.BUILD_MAKE_GLASS;
    public static final ModConfigSpec.BooleanValue BUILD_PLAYER_BLOCKS = BuildConfig.BUILD_PLAYER_BLOCKS;
    public static final ModConfigSpec.BooleanValue PEN_COMFORT = BuildConfig.PEN_COMFORT;
    public static final ModConfigSpec.BooleanValue PEN_HERDING = BuildConfig.PEN_HERDING;

    public static final ModConfigSpec.ConfigValue<String> COMPANION_NAME = CompanionBehaviorConfig.COMPANION_NAME;
    public static final ModConfigSpec.BooleanValue AUTONOMOUS_SPEECH = CompanionBehaviorConfig.AUTONOMOUS_SPEECH;
    public static final ModConfigSpec.BooleanValue LISTEN_NORMAL_CHAT = CompanionBehaviorConfig.LISTEN_NORMAL_CHAT;
    public static final ModConfigSpec.BooleanValue SWEARING = CompanionBehaviorConfig.SWEARING;
    public static final ModConfigSpec.BooleanValue DREAMS = CompanionBehaviorConfig.DREAMS;
    public static final ModConfigSpec.IntValue DREAM_INTERVAL = CompanionBehaviorConfig.DREAM_INTERVAL;
    public static final ModConfigSpec.BooleanValue ACTIVITY_OFFERS = CompanionBehaviorConfig.ACTIVITY_OFFERS;
    public static final ModConfigSpec.IntValue ACTIVITY_OFFER_MINUTES = CompanionBehaviorConfig.ACTIVITY_OFFER_MINUTES;
    public static final ModConfigSpec.BooleanValue CHOP_HELP = CompanionBehaviorConfig.CHOP_HELP;
    public static final ModConfigSpec.BooleanValue FISHING_INVITATIONS = CompanionBehaviorConfig.FISHING_INVITATIONS;
    public static final ModConfigSpec.IntValue FISHING_INVITE_MINUTES = CompanionBehaviorConfig.FISHING_INVITE_MINUTES;
    public static final ModConfigSpec.BooleanValue UNDERWATER_BET = CompanionBehaviorConfig.UNDERWATER_BET;
    public static final ModConfigSpec.IntValue UNDERWATER_BET_MINUTES = CompanionBehaviorConfig.UNDERWATER_BET_MINUTES;
    public static final ModConfigSpec.IntValue FISHING_LEISURE_MINUTES = CompanionBehaviorConfig.FISHING_LEISURE_MINUTES;
    public static final ModConfigSpec.BooleanValue SLEEP = CompanionBehaviorConfig.SLEEP;
    public static final ModConfigSpec.BooleanValue SLEEP_WITH_PLAYER = CompanionBehaviorConfig.SLEEP_WITH_PLAYER;
    public static final ModConfigSpec.BooleanValue LIVELY_HABITS = CompanionBehaviorConfig.LIVELY_HABITS;
    public static final ModConfigSpec.BooleanValue GESTURES = CompanionBehaviorConfig.GESTURES;
    public static final ModConfigSpec.BooleanValue PET_CAT = CompanionBehaviorConfig.PET_CAT;
    public static final ModConfigSpec.BooleanValue PET_DOG = CompanionBehaviorConfig.PET_DOG;
    public static final ModConfigSpec.BooleanValue PET_PARROT = CompanionBehaviorConfig.PET_PARROT;
    public static final ModConfigSpec.BooleanValue PET_HORSE = CompanionBehaviorConfig.PET_HORSE;
    public static final ModConfigSpec.IntValue PET_SEARCH_RADIUS = CompanionBehaviorConfig.PET_SEARCH_RADIUS;
    public static final ModConfigSpec.BooleanValue FACTS = CompanionBehaviorConfig.FACTS;
    public static final ModConfigSpec.BooleanValue JOKES = CompanionBehaviorConfig.JOKES;
    public static final ModConfigSpec.IntValue JOKE_INTERVAL_MINUTES = CompanionBehaviorConfig.JOKE_INTERVAL_MINUTES;
    public static final ModConfigSpec.BooleanValue SHORT_MURMURS = CompanionBehaviorConfig.SHORT_MURMURS;
    public static final ModConfigSpec.IntValue MURMUR_INTERVAL_PERCENT = CompanionBehaviorConfig.MURMUR_INTERVAL_PERCENT;
    public static final ModConfigSpec.BooleanValue WORLD_COMMENTS = CompanionBehaviorConfig.WORLD_COMMENTS;
    public static final ModConfigSpec.BooleanValue FOE_CALL = CompanionBehaviorConfig.FOE_CALL;
    public static final ModConfigSpec.IntValue FOE_CALL_SECONDS = CompanionBehaviorConfig.FOE_CALL_SECONDS;
    public static final ModConfigSpec.BooleanValue BUILDING_CALL = CompanionBehaviorConfig.BUILDING_CALL;
    public static final ModConfigSpec.BooleanValue HIT_GRUMBLE = CompanionBehaviorConfig.HIT_GRUMBLE;
    public static final ModConfigSpec.BooleanValue BATTLE_SHOUTS = CompanionBehaviorConfig.BATTLE_SHOUTS;
    public static final ModConfigSpec.BooleanValue PLAYS_BY_THE_FIRE = CompanionBehaviorConfig.PLAYS_BY_THE_FIRE;
    public static final ModConfigSpec.BooleanValue NEW_YEAR = CompanionBehaviorConfig.NEW_YEAR;
    public static final ModConfigSpec.BooleanValue GUITAR_ON_INSIST = CompanionBehaviorConfig.GUITAR_ON_INSIST;
    public static final ModConfigSpec.ConfigValue<String> PERSONALITY = CompanionBehaviorConfig.PERSONALITY;
    public static final ModConfigSpec.BooleanValue LONG_TERM_MEMORY = CompanionBehaviorConfig.LONG_TERM_MEMORY;
    public static final ModConfigSpec.BooleanValue CLOCK_ANSWERS = CompanionBehaviorConfig.CLOCK_ANSWERS;

    public static final ModConfigSpec.IntValue SEARCH_RADIUS = GameplayConfig.SEARCH_RADIUS;
    public static final ModConfigSpec.BooleanValue DANGER_SENSE = GameplayConfig.DANGER_SENSE;
    public static final ModConfigSpec.BooleanValue CHUNK_LOADING = GameplayConfig.CHUNK_LOADING;
    public static final ModConfigSpec.IntValue DEATH_RECOVERY_ATTEMPTS = GameplayConfig.DEATH_RECOVERY_ATTEMPTS;
    public static final ModConfigSpec.IntValue DEATH_RECOVERY_DEATHS = GameplayConfig.DEATH_RECOVERY_DEATHS;
    public static final ModConfigSpec.BooleanValue DEATH_RECOVERY = GameplayConfig.DEATH_RECOVERY;
    public static final ModConfigSpec.BooleanValue GUARD_NEAREST_TO_PLAYER = GameplayConfig.GUARD_NEAREST_TO_PLAYER;
    public static final ModConfigSpec.BooleanValue OTHER_CONTAINERS = GameplayConfig.OTHER_CONTAINERS;
    public static final ModConfigSpec.BooleanValue CARRY_HOME = GameplayConfig.CARRY_HOME;
    public static final ModConfigSpec.BooleanValue MOVE_THINGS = GameplayConfig.MOVE_THINGS;
    public static final ModConfigSpec.BooleanValue PLAYERS_CHESTS = GameplayConfig.PLAYERS_CHESTS;
    public static final ModConfigSpec.BooleanValue URGENT_ORDER = GameplayConfig.URGENT_ORDER;
    public static final ModConfigSpec.BooleanValue BOAT_RIDE = GameplayConfig.BOAT_RIDE;
    public static final ModConfigSpec.BooleanValue BOAT_CROSSING = GameplayConfig.BOAT_CROSSING;
    public static final ModConfigSpec.BooleanValue BOAT_CLUTCH = GameplayConfig.BOAT_CLUTCH;
    public static final ModConfigSpec.BooleanValue DIVE_DIG = GameplayConfig.DIVE_DIG;
    public static final ModConfigSpec.BooleanValue SELF_EXTINGUISH = GameplayConfig.SELF_EXTINGUISH;
    public static final ModConfigSpec.BooleanValue DRINK_POTIONS = GameplayConfig.DRINK_POTIONS;
    public static final ModConfigSpec.BooleanValue SHIELD_COVER = GameplayConfig.SHIELD_COVER;
    public static final ModConfigSpec.BooleanValue OWN_SHIELD = GameplayConfig.OWN_SHIELD;
    public static final ModConfigSpec.BooleanValue RETURN_SPARE_TOOLS = GameplayConfig.RETURN_SPARE_TOOLS;
    public static final ModConfigSpec.BooleanValue COLUMN_DESCENT = GameplayConfig.COLUMN_DESCENT;
    public static final ModConfigSpec.BooleanValue CRIT_JUMP = GameplayConfig.CRIT_JUMP;
    public static final ModConfigSpec.BooleanValue BOW_DISTANCE = GameplayConfig.BOW_DISTANCE;
    public static final ModConfigSpec.BooleanValue SWORD_SWEEP = GameplayConfig.SWORD_SWEEP;
    public static final ModConfigSpec.BooleanValue REPLANT_SAPLINGS = GameplayConfig.REPLANT_SAPLINGS;
    public static final ModConfigSpec.BooleanValue RIGHT_TOOL_FOR_BLOCK = GameplayConfig.RIGHT_TOOL_FOR_BLOCK;
    public static final ModConfigSpec.BooleanValue BREWING = GameplayConfig.BREWING;
    public static final ModConfigSpec.BooleanValue NETHERITE_UPGRADE = GameplayConfig.NETHERITE_UPGRADE;
    public static final ModConfigSpec.BooleanValue FENCE_GATES = GameplayConfig.FENCE_GATES;
    public static final ModConfigSpec.BooleanValue IRON_DOORS = GameplayConfig.IRON_DOORS;
    public static final ModConfigSpec.BooleanValue HUNT_FARTHER = GameplayConfig.HUNT_FARTHER;
    public static final ModConfigSpec.BooleanValue LAVA_BY_EAR = GameplayConfig.LAVA_BY_EAR;
    public static final ModConfigSpec.BooleanValue ROOM_ENTRY = GameplayConfig.ROOM_ENTRY;
    public static final ModConfigSpec.BooleanValue BUILD_WAY = GameplayConfig.BUILD_WAY;
    public static final ModConfigSpec.BooleanValue HIGH_GROUND = GameplayConfig.HIGH_GROUND;
    public static final ModConfigSpec.BooleanValue CREEPER_WALL = GameplayConfig.CREEPER_WALL;
    public static final ModConfigSpec.BooleanValue DRAGON_ARROWS = GameplayConfig.DRAGON_ARROWS;
    public static final ModConfigSpec.BooleanValue CRYSTAL_CAGES = GameplayConfig.CRYSTAL_CAGES;
    public static final ModConfigSpec.BooleanValue CRYSTAL_BY_HAND = GameplayConfig.CRYSTAL_BY_HAND;
    public static final ModConfigSpec.BooleanValue DRAGON_BLADE = GameplayConfig.DRAGON_BLADE;
    public static final ModConfigSpec.BooleanValue LEAD_TO_BUILDINGS = GameplayConfig.LEAD_TO_BUILDINGS;
    public static final ModConfigSpec.BooleanValue FIND_BUILDINGS = GameplayConfig.FIND_BUILDINGS;
    public static final ModConfigSpec.BooleanValue LAVA_BRIDGE = GameplayConfig.LAVA_BRIDGE;
    public static final ModConfigSpec.BooleanValue DIG_THROUGH = GameplayConfig.DIG_THROUGH;
    public static final ModConfigSpec.BooleanValue MAKE_ROOM = GameplayConfig.MAKE_ROOM;
    public static final ModConfigSpec.BooleanValue CAVE_EXIT = GameplayConfig.CAVE_EXIT;
    public static final ModConfigSpec.BooleanValue PLAYER_DEATH_PLACES = GameplayConfig.PLAYER_DEATH_PLACES;
    public static final ModConfigSpec.BooleanValue LANDSCAPE_UNDERSTANDING = GameplayConfig.LANDSCAPE_UNDERSTANDING;
    public static final ModConfigSpec.BooleanValue SAMPLE_ORDER = GameplayConfig.SAMPLE_ORDER;
    public static final ModConfigSpec.BooleanValue BREAK_TARGET = GameplayConfig.BREAK_TARGET;
    public static final ModConfigSpec.BooleanValue TOSS_SPARE = GameplayConfig.TOSS_SPARE;
    public static final ModConfigSpec.BooleanValue PICK_UP_NEARBY = GameplayConfig.PICK_UP_NEARBY;
    public static final ModConfigSpec.IntValue PICK_UP_RADIUS = GameplayConfig.PICK_UP_RADIUS;
    public static final ModConfigSpec.BooleanValue DIAMOND_MINE = GameplayConfig.DIAMOND_MINE;
    public static final ModConfigSpec.BooleanValue PORTAL_ROAD = GameplayConfig.PORTAL_ROAD;
    public static final ModConfigSpec.BooleanValue MARKERS = GameplayConfig.MARKERS;

    public static ModConfigSpec.ConfigValue<String> speechKey(SpeechProvider provider) {
        return ConnectionConfig.speechKey(provider);
    }

    public static ModConfigSpec.ConfigValue<String> speechVoiceId(SpeechProvider provider) {
        return ConnectionConfig.speechVoiceId(provider);
    }

    public static final ModConfigSpec SPEC = SettingsSpec.BUILDER.build();

    private OpenRouterConfig() {
    }
}
