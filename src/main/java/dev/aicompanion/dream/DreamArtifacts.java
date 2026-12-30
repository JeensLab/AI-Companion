package dev.aicompanion.dream;

import com.mojang.serialization.MapCodec;
import dev.aicompanion.AICompanionMod;
import java.util.EnumMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Each gift is a display piece. Taking it home, placing and recovering it never count as a new gift. */
public final class DreamArtifacts {
    private static final EnumMap<Dream, DeferredItem<BlockItem>> ITEMS = new EnumMap<>(Dream.class);

    private DreamArtifacts() { }

    public static void register(IEventBus bus) {
        var blocks = DeferredRegister.createBlocks(AICompanionMod.MOD_ID);
        for (var dream : Dream.values()) {
            var block = blocks.registerBlock(dream.artifact(), Display::new, BlockBehaviour.Properties.of()
                    .noOcclusion().strength(1.5F, 1200F).sound(SoundType.AMETHYST).lightLevel(state -> 10));
            ITEMS.put(dream, AICompanionMod.ITEMS.registerSimpleBlockItem(block,
                    new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC)));
        }
        blocks.register(bus);
    }

    public static BlockItem item(Dream dream) { return ITEMS.get(dream).get(); }

    public static final class Display extends HorizontalDirectionalBlock {
        private static final MapCodec<Display> CODEC = simpleCodec(Display::new);
        private static final VoxelShape ACROSS = box(1, 0, 3, 15, 16, 13);
        private static final VoxelShape ALONG = box(3, 0, 1, 13, 16, 15);

        private Display(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override protected MapCodec<Display> codec() { return CODEC; }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(FACING).getAxis() == Direction.Axis.Z ? ACROSS : ALONG;
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (random.nextInt(4) == 0) {
                level.addParticle(ParticleTypes.END_ROD, pos.getX() + .2 + random.nextDouble() * .6,
                        pos.getY() + .75, pos.getZ() + .2 + random.nextDouble() * .6, 0, .012, 0);
            }
        }
    }
}
