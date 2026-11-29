package dev.itsrealperson.vision_tactical_eagleeye.block;

import dev.itsrealperson.vision_tactical_eagleeye.registry.ModBlocks;
import dev.itsrealperson.vision_tactical_eagleeye.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tactical RF Jammer block: active by default when placed, toggleable via right-click or redstone.
 * Degrades drone RF signal within 48m and severs FPV links inside 16m.
 */
public class RfJammerBlock extends BaseEntityBlock {
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    public static final double INTERFERENCE_RADIUS = 48.0;
    public static final double SEVER_RADIUS = 16.0;

    private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 12.0, 14.0);
    private static final Map<ResourceKey<Level>, Set<BlockPos>> TRACKED_JAMMERS = new ConcurrentHashMap<>();

    public RfJammerBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(ACTIVE, true));
    }

    public static void trackJammer(Level level, BlockPos pos) {
        if (level == null || pos == null) return;
        TRACKED_JAMMERS.computeIfAbsent(level.dimension(), k -> ConcurrentHashMap.newKeySet()).add(pos.immutable());
    }

    public static void untrackJammer(Level level, BlockPos pos) {
        if (level == null || pos == null) return;
        Set<BlockPos> set = TRACKED_JAMMERS.get(level.dimension());
        if (set != null) {
            set.remove(pos);
        }
    }

    /**
     * Returns the distance to the nearest active RF Jammer within {@link #INTERFERENCE_RADIUS},
     * or {@link Double#MAX_VALUE} if none is active in range.
     */
    public static double getNearestActiveJammerDist(Level level, Vec3 targetPos) {
        if (level == null || targetPos == null) {
            return Double.MAX_VALUE;
        }
        Set<BlockPos> set = TRACKED_JAMMERS.get(level.dimension());
        if (set == null || set.isEmpty()) {
            return Double.MAX_VALUE;
        }
        double bestDistSq = INTERFERENCE_RADIUS * INTERFERENCE_RADIUS;
        boolean found = false;
        Iterator<BlockPos> it = set.iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.is(ModBlocks.RF_JAMMER_BLOCK.get())) {
                it.remove();
                continue;
            }
            if (!state.getValue(ACTIVE)) {
                continue;
            }
            double distSq = targetPos.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                found = true;
            }
        }
        return found ? Math.sqrt(bestDistSq) : Double.MAX_VALUE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        trackJammer(level, pos);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            untrackJammer(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean movedByPiston) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, movedByPiston);
        if (!level.isClientSide && level.hasNeighborSignal(pos) && !state.getValue(ACTIVE)) {
            level.setBlock(pos, state.setValue(ACTIVE, true), 3);
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide) {
            boolean next = !state.getValue(ACTIVE);
            level.setBlock(pos, state.setValue(ACTIVE, next), 3);
            level.playSound(null, pos, ModSounds.LATTICE_LINK.get(), SoundSource.BLOCKS, 0.8f, next ? 1.3f : 0.7f);
            player.displayClientMessage(
                    Component.translatable(next
                                    ? "message.vision_tactical_eagleeye.jammer_on"
                                    : "message.vision_tactical_eagleeye.jammer_off")
                            .withStyle(next ? ChatFormatting.RED : ChatFormatting.GRAY),
                    true
            );
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new RfJammerBlockEntity(pos, state);
    }
}
