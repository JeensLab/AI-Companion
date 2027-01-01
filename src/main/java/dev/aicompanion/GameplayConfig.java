package dev.aicompanion;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Work, inventory, movement, combat and rescue settings. Defined on the single specification builder. */
public final class GameplayConfig {
    private static final ModConfigSpec.Builder BUILDER = SettingsSpec.BUILDER;

    public static final ModConfigSpec.IntValue SEARCH_RADIUS = BUILDER
            .comment("Maximum independent resource-search and roaming distance, in loaded chunks.")
            .defineInRange("searchRadius", 64, 16, 128);

    public static final ModConfigSpec.BooleanValue DANGER_SENSE = BUILDER
            .comment("Weigh his weapon, bow, shield, armour and health against the monsters he can see before a fight. Too many for him: he does not strike unless told twice, backs off behind you; cornered, he fights, and so he does when one of them strikes you, unless they are twice what he can take. A mine trip keeps its own rules. Off: as before, he fights whatever comes.")
            .translation("config.aicompanion.danger_sense")
            .define("dangerSense", true);

    public static final ModConfigSpec.BooleanValue CHUNK_LOADING = BUILDER.define("companionChunkLoading", true);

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

    private GameplayConfig() {}
}
