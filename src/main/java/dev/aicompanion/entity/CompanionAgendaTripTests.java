package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.client.PlannedAction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** The kit of a trip to the mine (task 103): what the chests of the home hold, as the take orders of the kit will find it. */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionAgendaTripTests {
    private CompanionAgendaTripTests() { }

    /** A double chest of 20 + 20 torches holds 40, not 80: each half opens the whole chest, and a kit that asked for 64 would come back short and stop. */
    @GameTest(template = "empty")
    public static void aDoubleChestAtHomeIsCountedOnce(GameTestHelper h) {
        BlockPos left = h.absolutePos(new BlockPos(2, 1, 2)), right = left.relative(Direction.NORTH.getClockWise());
        var chest = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH);
        h.getLevel().setBlock(left, chest.setValue(ChestBlock.TYPE, ChestType.LEFT), 2 | 16);
        h.getLevel().setBlock(right, chest.setValue(ChestBlock.TYPE, ChestType.RIGHT), 2 | 16);
        for (BlockPos half : new BlockPos[]{left, right}) ((ChestBlockEntity) h.getLevel().getBlockEntity(half)).setItem(0, new ItemStack(Items.TORCH, 20));
        int torches = CompanionAgendaTrip.homeChests(h.getLevel(), left).getOrDefault(Items.TORCH, 0);
        h.assertTrue(torches == 40, "Torches counted at home: " + torches);
        h.succeed();
    }

    /**
     * «Добудь 20 железа» cut by the codec into 16 and 4: the first part took its 16 in sight, so the second part, should it take none, becomes a
     * trip for the 4 left, not for the whole 20 (he would bring 36).
     */
    @GameTest(template = "empty")
    public static void aLaterPartOfACutOreOrderGoesForWhatIsLeftOfIt(GameTestHelper h) {
        UUID owner = UUID.randomUUID();
        List<PlannedAction> plan = List.of(new PlannedAction("mine_ore", 0, 16, "minecraft:iron_ore"), new PlannedAction("mine_ore", 0, 4, "minecraft:iron_ore"));
        CompanionAgenda.request(owner, plan, 0);
        int first = CompanionAgenda.loneNorm(owner, 16);
        CompanionAgenda.request(owner, plan, 1);
        int second = CompanionAgenda.loneNorm(owner, 4);
        CompanionAgenda.request(owner, List.of(), 0);
        h.assertTrue(first == 20 && second == 4, "Trip norms of the parts: " + first + ", " + second);
        h.succeed();
    }

    /**
     * A mine saved by #256 (spec «Совместимость»: no worked floors, corridors with no branches; its stairs went down to the diamonds) loads as one
     * floor at -58: its foot is there, a trip for any ore works it, and its corridor is there to go on with.
     */
    @GameTest(template = "empty")
    public static void aMineSavedBeforeTheFloorsIsTheDiamondFloor(GameTestHelper h) {
        BlockPos entrance = new BlockPos(0, 64, 0);
        List<BlockPos> stairs = CompanionShaftPlan.stands(entrance, Direction.EAST, 64 - CompanionShaftPlan.DEEPEST_FEET_Y);
        CompoundTag mine = new CompoundTag(), corridor = new CompoundTag(), tag = new CompoundTag();
        mine.putLong("Entrance", entrance.asLong());
        mine.putByte("Direction", (byte) Direction.EAST.get2DDataValue());
        mine.putLongArray("Stands", stairs.subList(1, stairs.size()).stream().mapToLong(BlockPos::asLong).toArray());
        mine.putLongArray("Seals", new long[0]);
        corridor.putByte("Direction", (byte) Direction.NORTH.get2DDataValue());
        corridor.putInt("Length", 8);
        ListTag tunnels = new ListTag();
        tunnels.add(corridor);
        mine.put("Tunnels", tunnels);
        tag.put(CompanionMineSite.KEY, mine);
        CompanionMineSite site = new CompanionMineSite();
        site.load(tag);
        h.assertTrue(site.foot().getY() == CompanionShaftPlan.DEEPEST_FEET_Y && site.stands().size() == stairs.size() - 1, "The foot of the old mine: " + site.foot().toShortString());
        h.assertTrue(CompanionExpeditionRecord.deepestFloor(site, h.getLevel().getMinBuildHeight()) == CompanionOre.Kind.DIAMOND, "The old mine is not the diamond floor");
        h.assertTrue(site.tunnels().equals(List.of(new CompanionMineSite.Tunnel(Direction.NORTH, 8))), "The old corridor: " + site.tunnels());
        h.succeed();
    }

    /** Ore remembered under the floor of his stairs' entrance is no target, and the remembered ore beyond it is still the next one, though farther. */
    @GameTest(template = "empty")
    public static void oreUnderHisStairsDoesNotHoldBackTheOtherRememberedOre(GameTestHelper h) {
        for (int x = 0; x <= 8; x++) for (int z = 0; z <= 4; z++) h.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        BlockPos under = h.absolutePos(new BlockPos(2, 1, 2)), beyond = h.absolutePos(new BlockPos(7, 1, 2));
        h.setBlock(new BlockPos(2, 1, 2), Blocks.IRON_ORE);
        h.setBlock(new BlockPos(7, 1, 2), Blocks.IRON_ORE);
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 3, 2, 2);
        c.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.STONE_PICKAXE));
        c.work.mine.start(under.above(), Direction.EAST);
        c.work.mine.unbroken.remember(under, CompanionOre.Kind.IRON);
        c.work.mine.unbroken.remember(beyond, CompanionOre.Kind.IRON);
        BlockPos next = new CompanionExpeditionOre(c.work, new CompanionExpeditionDig(c.work)).known(h.getLevel(), c.blockPosition(), 16);
        h.assertTrue(beyond.equals(next), "The next remembered ore: " + next + ", not " + beyond);
        h.succeed();
    }

    /**
     * The mine by the home serves within {@link CompanionExpeditionEntrance#HOME_REACH} of its entrance (the owner 05.12): farther, on the surface or
     * under it, its record is put aside for a temporary mine near him and kept through a save; nearer than {@link CompanionExpeditionEntrance#HOME_BACK},
     * it is his mine again, stairs and all.
     */
    @GameTest(template = "empty")
    public static void farFromTheMineByTheHomeATemporaryOneIsDugAndTheHomeOneKept(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        BlockPos here = c.blockPosition(), atHome = here.offset(CompanionExpeditionEntrance.HOME_REACH + 40, 0, 0), stand = atHome.north().below(), near = here.offset(10, 0, 0);
        c.places.nameHome(atHome.offset(CompanionShaftPlan.HOME_NEAR, 0, 0));
        CompanionMineSite mine = c.work.mine;
        mine.start(atHome, Direction.NORTH);
        mine.reached(stand);
        CompanionExpeditionEntrance entrances = new CompanionExpeditionEntrance(c.work);
        h.assertTrue(!entrances.homeOrAway(atHome.offset(-CompanionExpeditionEntrance.HOME_REACH, 0, 0)) && atHome.equals(mine.entrance()) && mine.homeAside() == null, "Put aside within reach of the home mine");
        h.assertTrue(entrances.homeOrAway(here.below(20)) && !mine.exists() && atHome.equals(mine.homeAside()), "The home mine is not put aside from a cave " + (CompanionExpeditionEntrance.HOME_REACH + 40) + " blocks off it");
        mine.start(near, Direction.EAST);
        CompoundTag tag = new CompoundTag();
        mine.save(tag);
        CompanionMineSite loaded = new CompanionMineSite();
        loaded.load(tag);
        h.assertTrue(near.equals(loaded.entrance()) && atHome.equals(loaded.homeAside()), "Not both mines after a save: " + loaded.entrance() + ", home " + loaded.homeAside());
        h.assertTrue(!entrances.homeOrAway(atHome.offset(-CompanionExpeditionEntrance.HOME_BACK, 0, 0)) && near.equals(mine.entrance()), "The home mine is back at the edge of its reach");
        h.assertTrue(entrances.homeOrAway(atHome.offset(1 - CompanionExpeditionEntrance.HOME_BACK, 0, 0)) && atHome.equals(mine.entrance()) && mine.stands().equals(List.of(stand)) && mine.homeAside() == null, "The home mine is not back: " + mine.entrance() + ", stands " + mine.stands());
        h.succeed();
    }

    /** Deep down his stairs and along them past {@link CompanionExpeditionEntrance#HOME_REACH} from the entrance, he is in the mine by the home: it stays his. */
    @GameTest(template = "empty")
    public static void deepInTheMineByTheHomeFarFromItsEntranceItStaysHis(GameTestHelper h) {
        CompanionEntity c = h.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        BlockPos entrance = c.blockPosition().offset(8, 0, 0);
        List<BlockPos> stairs = CompanionShaftPlan.stands(entrance, Direction.EAST, CompanionExpeditionEntrance.HOME_REACH + 20);
        c.places.nameHome(c.blockPosition());
        CompanionMineSite mine = c.work.mine;
        mine.start(entrance, Direction.EAST);
        for (BlockPos stand : stairs.subList(1, stairs.size())) mine.reached(stand);
        CompanionExpeditionEntrance entrances = new CompanionExpeditionEntrance(c.work);
        h.assertTrue(!entrances.homeOrAway(stairs.getLast().north(3)) && entrance.equals(mine.entrance()) && mine.homeAside() == null, "The mine he stands in was put aside");
        h.assertTrue(entrances.homeOrAway(entrance.offset(-CompanionExpeditionEntrance.HOME_REACH - 1, 0, 0)) && mine.homeAside() != null, "Not put aside past its reach on the other side");
        h.succeed();
    }
}
