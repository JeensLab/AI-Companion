package dev.aicompanion.entity;

import dev.aicompanion.AICompanionMod;
import dev.aicompanion.dream.DreamArtifacts;
import dev.aicompanion.dream.DreamProject;
import dev.aicompanion.dream.DreamWorkshop;
import dev.aicompanion.dream.Dreams;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(AICompanionMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionDreamSurvivalTests {
    private static final int LIMIT = 24000;

    @GameTest(template = "tall_tree", batch = "dream_library", timeoutTicks = LIMIT)
    public static void buildsReadingRoomFromTrees(GameTestHelper h) { run(h, DreamProject.LIBRARY); }

    @GameTest(template = "large_search", skyAccess = true)
    public static void cityFindsLevelGroundBesideAnUnreachableRoof(GameTestHelper h) {
        var start = new BlockPos(64, 4, 64);
        for (var pos : BlockPos.betweenClosed(34, 3, 34, 94, 3, 94)) h.setBlock(pos, Blocks.STONE);
        // The first candidate is four blocks above the plain, like the roof of the previous library.
        for (var pos : BlockPos.betweenClosed(58, 7, 58, 62, 7, 62)) h.setBlock(pos, Blocks.OAK_PLANKS);
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), start);
        var player = h.makeMockServerPlayerInLevel();
        var feet = h.absolutePos(start.offset(0, 0, 3));
        player.teleportTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
        oleg.setOwnerId(player.getUUID());
        Dreams.configure(player, true, 10);
        player.getPersistentData().getCompound("aicompanion:dreams").putString("active", DreamProject.CITY.dream.id());
        h.runAfterDelay(3, () -> {
            h.assertTrue(oleg.onGround(), "Companion did not land");
            oleg.autonomy().setEnabled(true);
            var shift = new CompanionDreamWork(oleg);
            h.assertTrue(shift.start(h.getLevel(), player), "An inaccessible roof hid the open ground beside it");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "dream_clouds", timeoutTicks = LIMIT)
    public static void buildsCloudsAndReturnsToGround(GameTestHelper h) { run(h, DreamProject.CITY); }

    @GameTest(template = "large_search", batch = "dream_city_route", skyAccess = true, timeoutTicks = 180)
    public static void cityContinuesPastAnIsolatedLevelSite(GameTestHelper h) {
        var start = new BlockPos(64, 4, 64);
        var isolated = start.offset(-4, 0, -4);
        for (var p : BlockPos.betweenClosed(16, 3, 16, 111, 3, 111)) h.setBlock(p, Blocks.STONE);
        // An open column on level ground, but unreachable across the enclosing wall.
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++)
            if (Math.max(Math.abs(x), Math.abs(z)) == 2) for (int y = 0; y < 3; y++)
                h.setBlock(isolated.offset(x, y, z), Blocks.OBSIDIAN);
        var player = h.makeMockServerPlayerInLevel();
        var feet = h.absolutePos(start.offset(0, 0, 3));
        player.teleportTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), start);
        oleg.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        Dreams.configure(player, true, 600);
        player.getPersistentData().getCompound("aicompanion:dreams").putString("active", DreamProject.CITY.dream.id());
        oleg.clearContent();
        oleg.setItem(0, new ItemStack(Items.OAK_LOG));
        oleg.setItem(1, new ItemStack(Items.OAK_PLANKS, 64));
        for (int i = 2; i < 7; i++) oleg.setItem(i, new ItemStack(Items.DIRT, 64));
        int before = oleg.work.route.busyAnswers();
        oleg.autonomy().setEnabled(true);
        h.onEachTick(() -> {
            h.assertTrue(!Dreams.answer(player, Dreams.QUESTION).contains("Для города нужна свободная площадка"),
                    "A busy path search triggered the ten-minute pause");
            var site = DreamWorkshop.base(player, DreamProject.CITY);
            if (site == null) return;
            h.assertTrue(oleg.work.route.busyAnswers() > before, "The first route did not exhaust the tick budget");
            h.assertTrue(!site.equals(h.absolutePos(isolated)), "Chose the inaccessible column");
            oleg.autonomy().setEnabled(false);
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree", batch = "dream_meadow", timeoutTicks = LIMIT)
    public static void sheltersTheHerdFromScratch(GameTestHelper h) { run(h, DreamProject.RESERVE); }

    @GameTest(template = "tall_tree", batch = "dream_herd", timeoutTicks = 400)
    public static void freeCowsWalkThroughTheUnfinishedEntrance(GameTestHelper h) {
        var center = new BlockPos(16, 4, 16);
        for (var pos : BlockPos.betweenClosed(1, 3, 1, 30, 8, 30))
            h.setBlock(pos, pos.getY() == 3 ? Blocks.GRASS_BLOCK : Blocks.AIR);
        var pieces = DreamWorkshop.plan(DreamProject.RESERVE).pieces();
        for (var piece : pieces.subList(0, pieces.size() - 3)) h.setBlock(center.offset(piece.offset()), piece.state());
        var left = h.spawn(EntityType.COW, 13, 4, 6);
        var right = h.spawn(EntityType.COW, 19, 4, 6);
        var site = h.absolutePos(center);
        h.assertTrue(!DreamWorkshop.herdInside(h.getLevel(), site), "Animals outside the fence counted as sheltered");
        h.onEachTick(() -> {
            if (h.getTick() % 20 == 0) DreamWorkshop.invitePair(h.getLevel(), site);
            if (!DreamWorkshop.herdInside(h.getLevel(), site)) {
                if (h.getTick() >= 398) h.fail("Cows relative to centre: " + left.blockPosition().subtract(site)
                        + ", " + right.blockPosition().subtract(site) + "; " + DreamWorkshop.needs(h.getLevel(), DreamProject.RESERVE, site));
                return;
            }
            h.assertTrue(left.isAlive() && right.isAlive() && !left.isLeashed() && !right.isLeashed(), "Herd was not free");
            h.succeed();
        });
    }

    @GameTest(template = "tall_tree")
    public static void leftoverTimberFinishesTheMeadowWithoutAnotherTree(GameTestHelper h) {
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 4, 16);
        var base = h.absolutePos(new BlockPos(8, 4, 8));
        for (var p : BlockPos.betweenClosed(1, 3, 1, 20, 8, 20))
            h.setBlock(p, p.getY() == 3 ? Blocks.GRASS_BLOCK : Blocks.AIR);
        oleg.clearContent();
        // 48 fence sections, one gate, 21 roof and post blocks, one log and one board for the gift.
        oleg.setItem(0, new ItemStack(Items.ACACIA_LOG, 12));
        oleg.setItem(1, new ItemStack(Items.ACACIA_PLANKS, 44));
        oleg.setItem(2, new ItemStack(Items.STICK, 36));
        oleg.setItem(3, new ItemStack(Items.CRAFTING_TABLE));
        for (int i = 0; i < 16; i++) {
            var order = CompanionDreamSupplies.prepare(oleg, h.getLevel(), DreamProject.RESERVE, base, false);
            if (order == null) break;
            h.assertTrue(order.action().equals("craft"), "Had enough supplies but got " + order);
        }
        h.assertTrue(oleg.countItem(Items.ACACIA_FENCE) == 48 && oleg.countItem(Items.ACACIA_FENCE_GATE) == 1
                && oleg.countItem(Items.ACACIA_PLANKS) == 22 && oleg.countItem(Items.ACACIA_LOG) == 1,
                "Did not preserve building and gift supplies");
        h.succeed();
    }

    @GameTest(template = "tall_tree", batch = "dream_fort", timeoutTicks = LIMIT)
    public static void buildsGatehouseNearVillagers(GameTestHelper h) { run(h, DreamProject.KINGDOM); }

    @GameTest(template = "empty")
    public static void restoresTheWholeTowerAfterSavingAboveTheClouds(GameTestHelper h) {
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), 2, 1, 2);
        var base = h.absolutePos(new BlockPos(2, 1, 2)).atY(62);
        var saved = new net.minecraft.nbt.CompoundTag();
        saved.putLong("PillarBase", base.asLong());
        saved.putString("PillarDimension", h.getLevel().dimension().location().toString());
        var blocks = new net.minecraft.nbt.ListTag();
        for (int y = 62; y <= 200; y++) {
            var block = new net.minecraft.nbt.CompoundTag();
            block.putLong("Pos", base.atY(y).asLong());
            block.putString("Block", "minecraft:dirt");
            blocks.add(block);
        }
        saved.put("PillarSupports", blocks);
        var pillar = new CompanionPillar(oleg);
        pillar.load(saved);
        h.assertTrue(pillar.supportCount() == 139 && pillar.isRecovering(), "Upper supports lost on reload");
        h.succeed();
    }

    private static CommonListenerCookie profile() {
        return CommonListenerCookie.createInitial(new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "DreamTester"), false);
    }

    private static ServerPlayer connect(ServerLevel level, CommonListenerCookie cookie) {
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void startEmpty(GameTestHelper h, CompanionEntity oleg, ServerPlayer player, BlockPos feet) {
        player.teleportTo(feet.getX() + .5, feet.getY(), feet.getZ() + .5);
        player.setGameMode(GameType.SURVIVAL);
        oleg.setOwnerId(player.getUUID());
        player.getPersistentData().putUUID("aicompanion:canonical_companion", oleg.getUUID());
        CompanionEvents.getOwnedCompanion(player);
        oleg.setSearchRadius(24);
        player.getInventory().clearContent();
        oleg.clearContent();
        oleg.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
        oleg.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, net.minecraft.world.item.ItemStack.EMPTY);
        h.assertTrue(!player.isCreative() && !player.isSpectator() && player.getInventory().isEmpty() && oleg.isEmpty(), "Expected empty survival start");
        Dreams.configure(player, true, 10);
    }

    private static void collectGift(ServerLevel level, ServerPlayer player) {
        var journal = Dreams.read(player);
        if (journal.gift() != null && level.getEntity(journal.gift()) instanceof net.minecraft.world.entity.item.ItemEntity gift) {
            // An embedded connection sends no movement packets. Walk only the recipient to the landed gift.
            var delta = gift.position().subtract(player.position()).multiply(1, 0, 1);
            if (gift.onGround()) {
                // Soil for the pillar can leave a step down. An embedded player has no client gravity.
                double dy = player.onGround() && (player.horizontalCollision || gift.getY() > player.getY() + .7)
                        ? .42 : (player.getDeltaMovement().y - .08) * .98;
                player.setDeltaMovement(0, dy, 0);
                player.move(net.minecraft.world.entity.MoverType.PLAYER,
                        delta.normalize().scale(Math.min(.15, delta.length())).add(0, dy, 0));
            }
            if (player.getBoundingBox().inflate(1, .5, 1).intersects(gift.getBoundingBox())) gift.playerTouch(player);
        }
    }

    @GameTest(template = "large_search", batch = "dream_chain", skyAccess = true, timeoutTicks = 48000)
    public static void fourDreamsInOneSurvivalWorld(GameTestHelper h) {
        var level = h.getLevel();
        var start = new BlockPos(64, 4, 64);
        // A meadow to the west, a topsoil patch to the east, a village and trees around the workplace.
        for (int x = -30; x <= 30; x++) for (int z = -30; z <= 30; z++) {
            var ground = Math.abs(x + 14) <= 5 && Math.abs(z - 8) <= 5 ? Blocks.GRASS_BLOCK
                    : x >= 6 && x <= 22 && Math.abs(z) <= 17 ? Blocks.DIRT : Blocks.STONE;
            for (int y = -4; y <= 0; y++)
                h.setBlock(start.offset(x, y, z), y == 0 ? Blocks.AIR : y == -1 ? ground : Blocks.DIRT);
        }
        for (int x = -20; x <= 20; x += 5) for (int z = -20; z <= 20; z += 5) {
            if (x < 15 && z > -15 && z < 20 || x * x + z * z > 23 * 23) continue;
            for (int y = 0; y <= 5; y++) h.setBlock(start.offset(x, y, z), Blocks.OAK_LOG);
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++)
                h.setBlock(start.offset(x + i, 6, z + j), Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        }
        h.setBlock(start.offset(-15, -1, 5), Blocks.WATER);
        h.setBlock(start.offset(-14, -1, 5), Blocks.WATER);
        var left = h.spawn(EntityType.COW, start.offset(-15, 0, 8));
        var right = h.spawn(EntityType.COW, start.offset(-12, 0, 8));
        // Keep the herd on the meadow until the fence is complete. Free movement is tested separately.
        left.setNoAi(true);
        right.setNoAi(true);
        h.spawn(EntityType.VILLAGER, start.offset(-4, 0, 15)).setNoAi(true);
        h.spawn(EntityType.VILLAGER, start.offset(5, 0, 15)).setNoAi(true);
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), start);
        var cookie = profile();
        class Run {
            ServerPlayer player = connect(level, cookie);
            int received;
            long checkAfterLogin = -1;

            void checkRewards() {
                var journal = Dreams.read(player);
                h.assertTrue(journal.received().size() == received && journal.gift() == null, "Lost dream progress");
                h.assertTrue(!player.isCreative() && !player.isSpectator() && player.getMaxHealth() == (received < 3 ? 22 : 24),
                        "Wrong health or game mode after gift " + received);
                for (var dream : journal.received())
                    h.assertTrue(player.getInventory().countItem(DreamArtifacts.item(dream)) == 1, "Wrong gift count for " + dream);
                h.assertTrue(CompanionEvents.getOwnedCompanion(player) == oleg && oleg.isAlive(), "Companion replaced");
            }

            void tick() {
                if (h.getTick() == 47998) h.fail("Stopped after " + received + " gifts: " + Dreams.answer(player, Dreams.QUESTION));
                if (checkAfterLogin >= 0 && h.getTick() >= checkAfterLogin) {
                    checkRewards();
                    checkAfterLogin = -1;
                    if (received == 4) {
                        for (var project : DreamProject.values())
                            h.assertTrue(DreamWorkshop.finished(player, project), "Missing project " + project);
                        h.assertTrue(left.isAlive() && right.isAlive() && !left.isLeashed() && !right.isLeashed(), "Herd lost");
                        h.assertTrue(Dreams.read(player).active() == null && oleg.onGround() && !oleg.isRecoveringSupports(),
                                "Still working after the last gift");
                        oleg.autonomy().setEnabled(false);
                        level.getServer().getPlayerList().remove(player);
                        h.succeed();
                        return;
                    }
                }
                collectGift(level, player);
                if (Dreams.read(player).received().size() <= received) return;
                received++;
                checkRewards();
                if (received == 3) {
                    left.setNoAi(false);
                    right.setNoAi(false);
                }
                if (received == 1 || received == 3 || received == 4) {
                    level.getServer().getPlayerList().remove(player);
                    player = connect(level, cookie);
                    checkAfterLogin = h.getTick() + (received == 4 ? 120 : 10);
                }
            }
        }
        var test = new Run();
        startEmpty(h, oleg, test.player, h.absolutePos(start.offset(0, 0, 3)));
        h.assertTrue(Dreams.read(test.player).received().isEmpty() && test.player.getMaxHealth() == 20, "Not a fresh profile");
        oleg.autonomy().setEnabled(true);
        h.onEachTick(test::tick);
    }

    /** Fresh survival inventory, no board or materials. Select only the project, never a block or a milestone. */
    private static void run(GameTestHelper h, DreamProject project) {
        var level = h.getLevel();
        for (var pos : BlockPos.betweenClosed(1, 0, 1, 30, 12, 30)) {
            h.setBlock(pos, pos.getY() < 3 ? Blocks.DIRT : pos.getY() == 3 ? Blocks.GRASS_BLOCK : Blocks.AIR);
        }
        // The second wood order has to find the trees across the work area from the first grove.
        int[] rows = project == DreamProject.RESERVE ? new int[]{2, 30} : new int[]{23, 28};
        for (int x : rows) for (int z = 3; z <= 28; z += project == DreamProject.RESERVE ? 7 : 5) {
            for (int y = 4; y < 9; y++) h.setBlock(x, y, z, Blocks.OAK_LOG);
            for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++)
                h.setBlock(x + i, 9, z + j, Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, 1));
        }
        if (project == DreamProject.RESERVE) {
            // The only 11 x 11 grassy interior is centred five blocks west and three north of Oleg.
            for (var cell : BlockPos.betweenClosed(1, 3, 1, 30, 3, 30))
                if (Math.abs(cell.getX() - 11) > 5 || Math.abs(cell.getZ() - 13) > 5) h.setBlock(cell, Blocks.STONE);
            h.setBlock(10, 3, 10, Blocks.WATER);
            h.setBlock(11, 3, 10, Blocks.WATER);
            h.spawn(EntityType.COW, 10, 4, 13).setNoAi(true);
            h.spawn(EntityType.COW, 14, 4, 13).setNoAi(true);
        }
        if (project == DreamProject.KINGDOM) {
            h.spawn(EntityType.VILLAGER, 17, 4, 18).setNoAi(true);
            h.spawn(EntityType.VILLAGER, 19, 4, 18).setNoAi(true);
        }
        if (project == DreamProject.CITY) {
            // GameTest seals the test volume with an invisible barrier. The scaffold needs open sky.
            for (int z : new int[]{12, 16}) {
                var roof = h.absolutePos(new BlockPos(12, 4, z));
                for (int y = roof.getY(); y <= 202; y++) {
                    var pos = roof.atY(y);
                    if (level.getBlockState(pos).is(Blocks.BARRIER)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
            }
            // The first open column starts on an inaccessible roof left by an earlier project.
            for (var tile : BlockPos.betweenClosed(11, 7, 11, 13, 7, 13)) h.setBlock(tile, Blocks.OAK_PLANKS);
        }
        var oleg = h.spawn(AICompanionMod.COMPANION.get(), 16, 4, 16);
        var player = connect(level, profile());
        // Stand in the right bookshelf of the first candidate and stay there until the gift lands.
        var feet = h.absolutePos(project == DreamProject.LIBRARY ? new BlockPos(15, 4, 11) : new BlockPos(20, 4, 17));
        startEmpty(h, oleg, player, feet);
        if (project == DreamProject.LIBRARY) {
            h.assertTrue(Dreams.read(player).active() == project.dream && DreamWorkshop.base(player, project) == null
                    && !DreamWorkshop.plan(project).pieces().isEmpty(), "First dream needs a buildable plan and no saved site");
        } else {
            player.getPersistentData().getCompound("aicompanion:dreams").putString("active", project.dream.id());
        }
        oleg.autonomy().setEnabled(true);
        h.onEachTick(() -> {
            collectGift(level, player);
            var journal = Dreams.read(player);
            if (h.getTick() == LIMIT - 2 && !journal.received().contains(project.dream))
                h.fail("Incomplete " + project + ": " + Dreams.answer(player, Dreams.QUESTION) + " " + oleg.autonomy().taskPreview()
                        + ", feet " + h.relativePos(oleg.blockPosition()) + ", heading for " + oleg.getNavigation().getTargetPos()
                        + ", bag " + oleg.getStoredItemsSummary());
            if (!journal.received().contains(project.dream)) return;
            if (project == DreamProject.LIBRARY) {
                var base = DreamWorkshop.base(player, project);
                h.assertTrue(base != null && !base.equals(h.absolutePos(new BlockPos(12, 4, 12))), "Chose the occupied shelf");
                int shelves = 0;
                for (var piece : DreamWorkshop.plan(project).pieces()) {
                    var state = level.getBlockState(base.offset(piece.offset()));
                    h.assertTrue(piece.matches(state), "Missing reading room block at " + piece.offset());
                    if (state.is(Blocks.CHISELED_BOOKSHELF)) {
                        h.assertTrue(state.equals(piece.state()), "The shelf does not face the aisle");
                        shelves++;
                    }
                }
                h.assertTrue(shelves == 12 && Dreams.helpCount(player, project.dream) == 0, "Expected twelve shelves built without help");
            }
            h.assertTrue(DreamWorkshop.finished(player, project) && player.getMaxHealth() == 22, "Missing finished project or first heart");
            h.assertTrue(player.getInventory().countItem(DreamArtifacts.item(project.dream)) == 1, "Missing physical gift");
            h.assertTrue(oleg.isAlive() && !oleg.isRecoveringSupports() && oleg.onGround(), "Did not return safely");
            if (project == DreamProject.CITY) {
                // A new trip must not turn the previous trip's shallow cut into a deeper pit.
                for (var pos : BlockPos.betweenClosed(1, 2, 1, 30, 2, 30))
                    h.assertTrue(h.getBlockState(pos).is(net.minecraft.tags.BlockTags.DIRT), "Dug below the topsoil at " + pos);
            }
            oleg.autonomy().setEnabled(false);
            level.getServer().getPlayerList().remove(player);
            h.succeed();
        });
    }
}
