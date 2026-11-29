package dev.itsrealperson.vision_tactical_eagleeye.block;

import dev.itsrealperson.vision_tactical_eagleeye.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lightweight BlockEntity ensuring {@link RfJammerBlock} positions are tracked across chunk/world reloads.
 */
public class RfJammerBlockEntity extends BlockEntity {
    public RfJammerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.RF_JAMMER_BE.get(), pos, state);
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (level != null) {
            RfJammerBlock.trackJammer(level, this.worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        if (this.level != null) {
            RfJammerBlock.untrackJammer(this.level, this.worldPosition);
        }
        super.setRemoved();
    }
}
