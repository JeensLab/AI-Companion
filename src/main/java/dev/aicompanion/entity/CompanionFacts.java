package dev.aicompanion.entity;

import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * What Oleg has right now, read on the server thread. A long goal reconciles with this, never with what it did before:
 * after a reload, a death or an interruption the next step is chosen from the bag, the armour and the world as they are.
 */
public final class CompanionFacts {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Set<Item> NO_RATION = Set.of(Items.COD, Items.SALMON, Items.GOLDEN_APPLE, Items.ENCHANTED_GOLDEN_APPLE);
    /**
     * How far from where he stands iron counts as near, for what is optional: further than this and the goal goes on without it. At most half of
     * his search range, so that the wood for the same shield, fetched first, can take him off and the ore is still inside the range;
     * the ore search itself does not see farther than {@link CompanionOre#SIGHT}.
     */
    private static final int IRON_IN_SIGHT_RADIUS = CompanionOre.SIGHT, OWN_WAY_SQR = 16;
    /** The player this near has his bag counted with his own. */
    private static final int BESIDE = 32;
    private final Map<Item, Integer> carried;
    private final Map<EquipmentSlot, Item> worn;
    private final boolean dragonDead;
    private final int mineOpened;
    private final boolean belowMine;
    private final boolean onOwnWay;
    private final BooleanSupplier ironInSight, coalInSight;
    private final boolean shieldTrekSpent;
    /** Looked up when asked (a goal with a portal stage), not every second for any goal. */
    private final CompanionEntity c;
    private Boolean portal;

    private CompanionFacts(Map<Item, Integer> carried, Map<EquipmentSlot, Item> worn, boolean dragonDead, int mineOpened, boolean belowMine,
                           boolean onOwnWay, BooleanSupplier ironInSight, BooleanSupplier coalInSight, boolean shieldTrekSpent, CompanionEntity c) {
        this.carried = Map.copyOf(carried); this.worn = Map.copyOf(worn); this.dragonDead = dragonDead; this.mineOpened = mineOpened; this.belowMine = belowMine; this.onOwnWay = onOwnWay;
        this.ironInSight = ironInSight; this.coalInSight = coalInSight; this.shieldTrekSpent = shieldTrekSpent; this.c = c;
    }

    public static CompanionFacts of(CompanionEntity c) {
        Map<Item, Integer> carried = new HashMap<>();
        for (int i = 0; i < c.getContainerSize(); i++) add(carried, c.getItem(i));
        add(carried, c.getItemBySlot(EquipmentSlot.MAINHAND));
        add(carried, c.getItemBySlot(EquipmentSlot.OFFHAND));
        Map<EquipmentSlot, Item> worn = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : ARMOR) if (usable(c.getItemBySlot(slot))) worn.put(slot, c.getItemBySlot(slot).getItem());
        if (usable(c.getOffhandItem())) worn.put(EquipmentSlot.OFFHAND, c.getOffhandItem().getItem());
        boolean dragonDead = dragonDead(c.getServer());
        // The record of the mine keeps no dimension, and a mine is dug in the Overworld only.
        boolean belowMine = c.level().dimension() == Level.OVERWORLD && c.mineSite().exists() && !CompanionExpeditionRecord.underSky(c.level(), c.blockPosition().above())
                && (c.getY() < c.mineSite().entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH || c.mineSite().buried())
                && !CompanionExpeditionRecord.indoors(c.level(), c.blockPosition().above(), c.mineSite());
        BlockPos here = c.blockPosition();
        var site = c.mineSite();
        boolean onOwnWay = belowMine && (site.buried() || site.stands().isEmpty() || site.stands().stream().anyMatch(stand -> stand.distSqr(here) <= OWN_WAY_SQR)
                || site.above().stream().anyMatch(cell -> cell.distSqr(here) <= OWN_WAY_SQR) || site.nearTunnel(here, OWN_WAY_SQR));
        return new CompanionFacts(carried, worn, dragonDead, site.openedTotal(), belowMine, onOwnWay,
                inSight(c, CompanionOre.Kind.IRON, Math.min(IRON_IN_SIGHT_RADIUS, c.getSearchRadius() / 2), true),
                inSight(c, CompanionOre.Kind.COAL, c.getSearchRadius(), false), false, c);
    }

    /** Looked up once, and only if a plan asks: ore of the kind in sight around where he stands now (dry: no liquid beside it), in one look. */
    private static BooleanSupplier inSight(CompanionEntity c, CompanionOre.Kind kind, int radius, boolean dry) {
        Boolean[] seen = {null};
        return () -> {
            // The facts of a goal look no farther than a player's eyes: the setting's sixty-four blocks are the mine's, not this look's.
            int sight = Math.min(radius, CompanionOre.SIGHT);
            if (seen[0] == null) seen[0] = c.level() instanceof ServerLevel level
                    && new CompanionOre.Search(level, c.blockPosition(), c, sight, kind).anyInSight(level, dry);
            return seen[0];
        };
    }

    /** The same facts, told whether the goal has already gone out for the iron of a shield (it goes once). */
    public CompanionFacts withShieldTrekSpent(boolean spent) {
        return new CompanionFacts(carried, worn, dragonDead, mineOpened, belowMine, onOwnWay, ironInSight, coalInSight, spent, c);
    }

    /** How many of the item he carries in the bag and in his hands; armour he wears is not counted here. */
    public int carried(Item item) { return carried.getOrDefault(item, 0); }

    /** In his bag and the bag of the player beside him: what the two of them have for the road together. */
    int ours(Item item) {
        var player = c.getOwnerPlayer();
        return carried(item) + (beside(player, c) ? player.getInventory().countItem(item) : 0);
    }

    static boolean beside(Player player, CompanionEntity c) { return player != null && player.isAlive() && player.level() == c.level() && player.distanceToSqr(c) <= BESIDE * BESIDE; }

    /** One that drops the item is about him now ({@link CompanionMobDrops}). */
    boolean prey(Item item) { return c.level() instanceof ServerLevel level && CompanionMobDrops.near(c, level, item); }

    CompanionEntity companion() { return c; }

    /** In the world where the gear, the food and the portal are made. */
    boolean home() { return c.level().dimension() == Level.OVERWORLD; }

    public int carried(Predicate<Item> kind) {
        return carried.entrySet().stream().filter(entry -> kind.test(entry.getKey())).mapToInt(Map.Entry::getValue).sum();
    }

    /**
     * The food he has for the mine, in points of hunger: whatever he eats when hurt ({@link CompanionEating#safeFood}) but raw meat and fish, which are
     * cooked first, and golden apples, which are no ration.
     */
    public int foodPoints() {
        int points = 0;
        for (var entry : carried.entrySet()) {
            ItemStack food = new ItemStack(entry.getKey());
            if (CompanionEating.safeFood(food) && !CompanionMilestones.RAW_MEAT.contains(entry.getKey()) && !NO_RATION.contains(entry.getKey()))
                points += entry.getValue() * food.get(DataComponents.FOOD).nutrition();
        }
        return points;
    }

    /** He stands down in his mine, say after a reload: what is made on the surface waits for the next time he is up. */
    public boolean belowMine() { return belowMine; }

    /** The player is under the ground too, lower than the entrance of the mine. */
    boolean playerBelow() {
        var player = c.getOwnerPlayer();
        return player != null && player.level() == c.level() && c.mineSite().exists() && player.getY() < c.mineSite().entrance().getY() - CompanionMineSite.UNDERGROUND_DEPTH
                && !CompanionExpeditionRecord.underSky(c.level(), player.blockPosition().above());
    }

    /** Below the entrance and within a few blocks of his own stairs, way up or tunnels (not in a pit he fell into farther off): the surface kit really waits for the next time he is up. */
    public boolean inMine() { return onOwnWay; }

    /** Iron ore in the open within a short walk of where he stands; ore inside the rock does not count, he does not see through stone. */
    public boolean ironInSight() { return ironInSight.getAsBoolean(); }

    /** Coal the coal step's own search sees, not coal inside the rock: the torches are topped up to the full stock only when it is there to be had. */
    public boolean coalInSight() { return coalInSight.getAsBoolean(); }

    /** The goal has already gone out for the iron of a shield once. */
    public boolean shieldTrekSpent() { return shieldTrekSpent; }

    /** The armour piece in the slot (or what the left hand holds), or null. */
    public Item worn(EquipmentSlot slot) { return worn.get(slot); }

    public boolean dragonDead() { return dragonDead; }
    /** Dead now, not once: a dragon summoned again is alive, though one was killed before it. */
    static boolean dragonDead(net.minecraft.server.MinecraftServer server) {
        var end = server == null ? null : server.getLevel(Level.END);
        return end != null && end.getDragonFight() != null && end.getDragonFight().saveData().dragonKilled();
    }

    /** Cells his diamond mine has opened since it began (stairs and tunnels, none counted twice for a cut-back): what a step of the expedition leaves behind even without a diamond. */
    public int mineOpened() { return mineOpened; }

    /** A lit Nether portal he knows in this world, wherever the player is: one he built or saw, its block still a portal (decided 09.11). */
    public boolean portal() {
        if (portal == null) portal = c.level() instanceof net.minecraft.server.level.ServerLevel level
                && CompanionPortalBuild.known(c, level, CompanionPortalBuild.center(c), Integer.MAX_VALUE) != null;
        return portal;
    }

    /** Obsidian of the portal frame he has begun and not lit ({@link CompanionPortalBuild#standing}). */
    int inFrame() { return c.level() instanceof ServerLevel level ? c.work.portal.standing(level) : 0; }

    private static void add(Map<Item, Integer> carried, ItemStack stack) {
        if (usable(stack)) carried.merge(stack.getItem(), stack.getCount(), Integer::sum);
    }

    /** A broken tool or a worn-out piece is not something he has. */
    static boolean usable(ItemStack stack) {
        return !stack.isEmpty() && (!stack.isDamageableItem() || stack.getDamageValue() < stack.getMaxDamage());
    }
}
