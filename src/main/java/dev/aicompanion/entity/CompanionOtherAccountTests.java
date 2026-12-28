package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * A single-player world opened under another account (CompanionOtherAccount). The test server has no owner of its world, so the scenes ask
 * as CompanionChunks does for him; its own pass, once a second, takes everybody in them for a guest.
 */
@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionOtherAccountTests {
    private static final String REGISTERED = "aicompanion:canonical_companion";
    private static final BlockPos BASE = new BlockPos(5, 1, 5), OTHER_BASE = new BlockPos(28, 1, 28);

    /** The companion goes over with his bag and with all that is kept for his player, his animals too, loaded or not. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void theWorldsNewAccountTakesHimOver(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var server = level.getServer();
        UUID former = UUID.randomUUID();
        ServerPlayer player = CompanionLostTests.owner(h);
        CompanionEntity companion = registered(h, player, former);
        build(h, former, BASE, Blocks.DIRT);
        CompanionMarkers.get(server).add(former, "роща", level.dimension(), h.absolutePos(BASE), 1);
        CompanionBonds.get(server).addLike(former, "рыбалка");
        CompanionBonds.get(server).markSeen(player.getUUID(), 1); // his login has made an entry of his own
        CompanionAgendaData.get(server).setDeferred(former, new CompanionAgendaData.Goal(UUID.randomUUID(), "gear_up", 1));
        CompanionDeathSpots.get(server).died(former, level.dimension(), h.absolutePos(BASE), 100, 1);
        Cat cat = h.spawnWithNoFreeWill(EntityType.CAT, new BlockPos(20, 1, 20));
        Wolf wolf = h.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(22, 1, 20));
        Horse horse = h.spawnWithNoFreeWill(EntityType.HORSE, new BlockPos(24, 1, 20));
        h.assertTrue(CompanionPetBonds.get(server, CompanionPet.CAT).adopt(level, companion, cat) && CompanionPetBonds.get(server, CompanionPet.DOG).adopt(level, companion, wolf)
                && CompanionHorseBonds.get(server).claim(level, companion, horse), "The animals were not his from the start");
        CompoundTag unloadedWolf = new CompoundTag();
        wolf.saveWithoutId(unloadedWolf);
        wolf.setRemoved(Entity.RemovalReason.UNLOADED_TO_CHUNK);

        CompanionOtherAccount.settle(player, companion.getUUID(), true);
        UUID now = player.getUUID();
        h.assertTrue(CompanionEvents.getOwnedCompanion(player) == companion && CompanionLostTests.carries(companion, Items.DIAMOND) == 3, "He stands there and is nobody's");
        h.assertTrue(CompanionPlayerBuilds.get(server).placedNatural(now, level).test(h.absolutePos(BASE)), "The player's own block is forgotten");
        h.assertTrue(markers(h, now).equals(Set.of("роща " + h.absolutePos(BASE).toShortString())), "The marker is forgotten: " + markers(h, now));
        h.assertTrue(CompanionBonds.get(server).memory(now).likes().contains("рыбалка"), "He does not know the player any more");
        h.assertTrue(CompanionDeathSpots.get(server).all(now).size() == 1, "The place of his fall is forgotten");
        CompanionDeathSpots.get(server).taken(now, CompanionDeathSpots.get(server).all(now).getFirst().id()); // or he would walk there
        h.assertTrue(CompanionAgendaData.get(server).deferred(now) != null, "The long goal is forgotten");
        CompanionAgendaData.get(server).setDeferred(now, null);
        h.assertTrue(CompanionPetBonds.belongsTo(companion, cat) && CompanionPetBonds.get(server, CompanionPet.CAT).pet(companion).id().equals(cat.getUUID()), "The cat is nobody's");
        h.assertTrue(CompanionHorseBonds.get(server).loaded(level, now) == horse, "The horse is nobody's");
        Wolf later = EntityType.WOLF.create(level);
        later.load(unloadedWolf);
        level.addFreshEntity(later);
        h.assertTrue(CompanionPetBonds.belongsTo(companion, later), "The dog whose chunk loaded later is nobody's");
        h.startSequence()
                .thenExecuteAfter(45, () -> h.assertTrue(CompanionEvents.getOwnedCompanion(player) == companion, "He is not the player's for long"))
                .thenSucceed();
    }

    /**
     * The world was already opened under the new account when he could not go over yet: he stood there, obeyed nobody, and talked. What he was
     * told then is added to what he knew, the friendship is the old one, and a late answer about those lines takes no line out of the journal.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void whatHeWasToldBeforeHeWentOverIsAddedToWhatHeKnew(GameTestHelper h) {
        var bonds = CompanionBonds.get(h.getLevel().getServer());
        UUID former = UUID.randomUUID();
        ServerPlayer player = CompanionLostTests.owner(h);
        UUID now = player.getUUID();
        CompanionEntity companion = registered(h, player, former);
        bonds.rescued(former, 0);
        bonds.setCallMe(former, "Петрович");
        bonds.addLike(former, "рыбалка");
        bonds.remember(former, CompanionMemory.PLAYER_FACT, "Строит башню у реки");
        bonds.recordTalk(former, true, "Завтра пойдём в шахту");
        bonds.happened(former, "gift", "Товарищ положил мне в сумку хлеб.", 1, CompanionHappenings.Importance.NORMAL);
        bonds.setCallMe(now, "Капитан");
        bonds.addLike(now, "пироги");
        bonds.addDislike(now, "гроза");
        bonds.remember(now, CompanionMemory.PLAYER_FACT, "Сменил имя");
        bonds.recordTalk(now, true, "Почему ты меня не слушаешься");
        bonds.recordTalk(now, false, "Я тебя слышу");
        bonds.adapt(now, java.util.Map.of(), java.util.List.of("Интересно, кто жил здесь до нас"));
        bonds.happened(now, "player_death", "Товарищ погиб.", 2, CompanionHappenings.Importance.HIGH);
        long asked = bonds.pendingEnd(now);

        CompanionOtherAccount.settle(player, companion.getUUID(), true);
        bonds.ackPending(now, asked);
        var memory = bonds.memory(now);
        h.assertTrue(memory.likes().equals(java.util.List.of("рыбалка", "пироги")) && memory.entries().size() == 2, "He has forgotten one of the two: " + memory.likes() + " " + memory.entries());
        h.assertTrue(bonds.bond(now).score() == CompanionBond.BASE + CompanionBond.RESCUE_POINTS, "The friendship is gone: " + bonds.bond(now).score());
        h.assertTrue(memory.callMe().equals("Капитан") && memory.dislikes().contains("гроза") && memory.soul().ownTopics().size() == 1, "What he was told last is lost: " + memory.callMe());
        h.assertTrue(memory.pendingTalk().size() == 3 && memory.recentTalk().size() == 3, "Lines of the talk are lost: " + memory.pendingTalk());
        h.assertTrue(bonds.happenings(now).all().size() == 2, "What has happened is lost: " + bonds.happenings(now).all());
        h.succeed();
    }

    /**
     * The former player is in the game as a guest: his file has the same registration. The companion of the world's own player is never
     * given to him, and he is not left without any: he gets a new one.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void theFormerPlayerAsAGuestGetsAnotherOne(GameTestHelper h) {
        ServerPlayer guest = CompanionLostTests.owner(h), host = CompanionLostTests.owner(h);
        CompanionEntity companion = registered(h, host, guest.getUUID());
        guest.getPersistentData().putUUID(REGISTERED, companion.getUUID());
        CompanionOtherAccount.settle(host, companion.getUUID(), true);
        h.assertTrue(CompanionEvents.getOwnedCompanion(host) == companion, "The host did not take him over");
        h.startSequence()
                .thenExecuteAfter(45, () -> {
                    CompanionEntity his = CompanionEvents.getOwnedCompanion(guest);
                    h.assertTrue(his != null, "The former player is left without a companion");
                    h.assertTrue(his != companion && his.distanceTo(guest) < 8 && his.getUUID().equals(guest.getPersistentData().getUUID(REGISTERED)), "Not one of his own: " + his);
                    h.assertTrue(CompanionLostTests.carries(his, Items.DIAMOND) == 0, "He has the host's things");
                    h.assertTrue(CompanionEvents.getOwnedCompanion(host) == companion && CompanionLostTests.carries(companion, Items.DIAMOND) == 3, "The guest took the host's companion");
                })
                .thenSucceed();
    }

    /**
     * The world's new player was a guest here before: what he has built, named and told is not overwritten by what the old one had, and the
     * old one's is not lost. A base of both is one base, however often the world changes hands. The one he had here gives his bag away.
     */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void whatTheNewPlayerHadHereAsAGuestIsKept(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var server = level.getServer();
        ServerPlayer former = CompanionLostTests.owner(h), player = CompanionLostTests.owner(h);
        UUID old = former.getUUID(), now = player.getUUID();
        CompanionEntity companion = registered(h, player, old), stale = AICompanionMod.COMPANION.get().create(level);
        stale.setItem(0, new ItemStack(Items.EMERALD, 2));
        CompanionLostTests.load(h, stale, now, 10.5, 10.5);
        companion.goals().accept(former);

        BlockPos beside = BASE.east(2), hisDirt = BASE.south(), oldDirt = beside.south(), hisStone = BASE.south(2), oldStone = beside.south(2);
        build(h, now, BASE, Blocks.CHEST);
        build(h, now, hisDirt, Blocks.DIRT);
        build(h, now, hisStone, Blocks.ANDESITE);
        build(h, old, beside, Blocks.CHEST);
        build(h, old, oldDirt, Blocks.DIRT);
        build(h, old, oldStone, Blocks.ANDESITE);
        build(h, old, OTHER_BASE, Blocks.CHEST);
        var markers = CompanionMarkers.get(server);
        markers.add(now, "дом", level.dimension(), h.absolutePos(BASE), 1);
        markers.add(old, "дом", level.dimension(), h.absolutePos(OTHER_BASE), 2);
        markers.add(old, "роща", level.dimension(), h.absolutePos(beside), 3);
        var spots = CompanionDeathSpots.get(server);
        spots.died(now, level.dimension(), h.absolutePos(BASE), 100, 1);
        spots.died(old, level.dimension(), h.absolutePos(OTHER_BASE), 100, 1);
        CompanionBonds.get(server).addLike(now, "рыбалка");
        CompanionBonds.get(server).sharedDeed(now, 0); // with the one he had here; the friendship has faded since
        CompanionBonds.get(server).advanceBond(now, 5);
        CompanionBonds.get(server).addLike(old, "шахта");

        CompanionOtherAccount.settle(player, companion.getUUID(), true);
        h.assertTrue(CompanionEvents.getOwnedCompanion(player) == companion, "He stands there and is nobody's");
        both(h, now, "The new player");
        h.assertTrue(chests(h, old).equals(Set.of(h.absolutePos(beside), h.absolutePos(OTHER_BASE))) && kept(h, old, oldDirt, oldStone), "The old player's buildings are gone");
        h.assertTrue(markers(h, now).equals(Set.of(at(h, "дом", BASE), at(h, "дом 2", OTHER_BASE), at(h, "роща", beside))), "The new player's markers: " + markers(h, now));
        h.assertTrue(markers(h, old).equals(Set.of(at(h, "дом", OTHER_BASE), at(h, "роща", beside))), "The old player's markers: " + markers(h, old));
        h.assertTrue(spots.all(now).size() == 2 && spots.all(old).isEmpty(), "Places of a fall: " + spots.all(now).size() + " and " + spots.all(old).size());
        h.assertTrue(CompanionBonds.get(server).memory(now).likes().equals(java.util.List.of("рыбалка"))
                && CompanionBonds.get(server).memory(old).likes().equals(java.util.List.of("шахта")), "He takes one of them for the other");
        h.assertTrue(stale.isRemoved() && CompanionLostTests.carries(companion, Items.EMERALD) == 2 && CompanionLostTests.carries(companion, Items.DIAMOND) == 3, "Two of them, or a bag is lost");
        companion.goals().tick();
        h.assertTrue(!companion.goals().status().contains("Владелец"), "The order he had is broken: " + companion.goals().status());
        companion.goals().cancel();

        // The folder goes back.
        former.getPersistentData().putUUID(REGISTERED, companion.getUUID());
        CompanionOtherAccount.settle(former, companion.getUUID(), true);
        h.assertTrue(CompanionEvents.getOwnedCompanion(former) == companion, "He did not go back");
        both(h, old, "The old player, back again,");
        h.assertTrue(markers(h, old).equals(Set.of(at(h, "дом", OTHER_BASE), at(h, "дом 2", BASE), at(h, "роща", beside))), "The markers after the way back: " + markers(h, old));
        h.succeed();
    }

    /** The world's new player left a companion of his own here as a guest: that one is his again, and the old one's stays the old one's. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void hisOwnFromTheTimeHeWasAGuestIsHisAgain(GameTestHelper h) throws IOException {
        ServerLevel level = h.getLevel();
        UUID former = UUID.randomUUID();
        ServerPlayer player = CompanionLostTests.owner(h);
        CompanionEntity companion = registered(h, player, former), own = AICompanionMod.COMPANION.get().create(level);
        own.setItem(0, new ItemStack(Items.EMERALD, 2));
        own.places.nameHome(h.absolutePos(BASE));
        CompanionLostTests.load(h, own, player.getUUID(), 10.5, 10.5);
        build(h, former, OTHER_BASE, Blocks.CHEST);
        CompoundTag file = new CompoundTag(), data = new CompoundTag();
        data.putUUID(REGISTERED, own.getUUID());
        data.putLong("aicompanion:last_chunk", own.chunkPosition().toLong());
        data.putString("aicompanion:last_dimension", level.dimension().location().toString());
        file.put("NeoForgeData", data);
        var path = level.getServer().getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat");
        NbtIo.writeCompressed(file, path);
        try {
            CompanionOtherAccount.settle(player, companion.getUUID(), true);
        } finally {
            Files.delete(path);
        }
        stays(h, player, companion, former);
        h.assertTrue(CompanionEvents.getOwnedCompanion(player) == own && own.places.home() != null && CompanionLostTests.carries(own, Items.EMERALD) == 2, "His own one is not his any more");
        h.succeed();
    }

    /** The same while his own one is dead and waits to come back to him: he comes back, with his memory. */
    @GameTest(template = "tall_tree", timeoutTicks = 200)
    public static void hisOwnWhoFellHereStillComesBackToHim(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        UUID former = UUID.randomUUID();
        ServerPlayer player = CompanionLostTests.owner(h);
        CompanionEntity companion = registered(h, player, former);
        CompanionMemorial.get(level.getServer()).died(player.getUUID(), UUID.randomUUID(), new CompoundTag(), level.getServer().overworld().getGameTime() + 10);
        CompanionOtherAccount.settle(player, companion.getUUID(), true);
        stays(h, player, companion, former);
        h.startSequence()
                .thenWaitUntil(() -> h.assertTrue(CompanionEvents.getOwnedCompanion(player) != null, "His own one did not come back"))
                .thenExecute(() -> stays(h, player, companion, former))
                .thenSucceed();
    }

    private static void stays(GameTestHelper h, ServerPlayer player, CompanionEntity companion, UUID former) {
        h.assertTrue(former.equals(companion.getOwnerId()) && CompanionLostTests.carries(companion, Items.DIAMOND) == 3 && CompanionEvents.getOwnedCompanion(player) != companion,
                "Taken from the old player by one who has his own");
        h.assertTrue(chests(h, player.getUUID()).isEmpty(), "The old player's buildings are taken for his");
    }

    /** The companion of {@code former}, three diamonds on him, whom the world's character is registered to. */
    private static CompanionEntity registered(GameTestHelper h, ServerPlayer player, UUID former) {
        CompanionEntity companion = AICompanionMod.COMPANION.get().create(h.getLevel());
        companion.setItem(0, new ItemStack(Items.DIAMOND, 3));
        CompanionLostTests.load(h, companion, former, 14.5, 14.5);
        player.getPersistentData().putUUID(REGISTERED, companion.getUUID());
        return companion;
    }

    private static void build(GameTestHelper h, UUID player, BlockPos at, Block block) {
        h.setBlock(at, block);
        CompanionPlayerBuilds.get(h.getLevel().getServer()).record(player, h.getLevel(), h.absolutePos(at), block.defaultBlockState());
    }

    private static void both(GameTestHelper h, UUID player, String who) {
        var chests = CompanionPlayerBuilds.get(h.getLevel().getServer()).chests(player, h.getLevel());
        h.assertTrue(chests.size() == 3 && new HashSet<>(chests).equals(Set.of(h.absolutePos(BASE), h.absolutePos(BASE.east(2)), h.absolutePos(OTHER_BASE))), who + " has the chests " + chests);
        h.assertTrue(kept(h, player, BASE.south(), BASE.south(2)) && kept(h, player, BASE.east(2).south(), BASE.east(2).south(2)), who + " may see a block of the two players dug up");
    }

    private static boolean kept(GameTestHelper h, UUID player, BlockPos dirt, BlockPos stone) {
        var builds = CompanionPlayerBuilds.get(h.getLevel().getServer());
        return builds.placedNatural(player, h.getLevel()).test(h.absolutePos(dirt)) && builds.placedStone(player, h.getLevel()).test(h.absolutePos(stone));
    }

    private static Set<BlockPos> chests(GameTestHelper h, UUID player) { return new HashSet<>(CompanionPlayerBuilds.get(h.getLevel().getServer()).chests(player, h.getLevel())); }

    private static Set<String> markers(GameTestHelper h, UUID player) {
        return CompanionMarkers.get(h.getLevel().getServer()).all(player).stream().map(marker -> marker.name() + " " + marker.pos().toShortString()).collect(Collectors.toSet());
    }

    private static String at(GameTestHelper h, String name, BlockPos pos) { return name + " " + h.absolutePos(pos).toShortString(); }
}
