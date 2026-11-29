package dev.itsrealperson.vision_tactical_eagleeye.block;

import dev.itsrealperson.vision_tactical_eagleeye.entity.TacticalDroneEntity;
import dev.itsrealperson.vision_tactical_eagleeye.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Server-ticking fast-charger & RTH beacon for {@link DroneDockPadBlock}.
 */
public class DroneDockPadBlockEntity extends BlockEntity {
    public DroneDockPadBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.DRONE_DOCK_PAD_BE.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, DroneDockPadBlockEntity be) {
        if (level.isClientSide || level.getGameTime() % 5L != 0L) {
            return;
        }

        AABB dockZone = new AABB(
                pos.getX() - 0.5, pos.getY(), pos.getZ() - 0.5,
                pos.getX() + 1.5, pos.getY() + 1.8, pos.getZ() + 1.5
        );
        List<TacticalDroneEntity> docked = level.getEntitiesOfClass(TacticalDroneEntity.class, dockZone, TacticalDroneEntity::isAlive);
        boolean anyCharging = false;

        for (TacticalDroneEntity drone : docked) {
            drone.setHomeDockPos(pos);
            if (drone.getBattery() < TacticalDroneEntity.MAX_BATTERY) {
                drone.setBattery(Math.min(TacticalDroneEntity.MAX_BATTERY, drone.getBattery() + 25.0f));
                anyCharging = true;
                if (level instanceof ServerLevel sl) {
                    sl.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                            pos.getX() + 0.5, pos.getY() + 0.25, pos.getZ() + 0.5,
                            3, 0.25, 0.1, 0.25, 0.02);
                }
            }
        }

        if (state.hasProperty(DroneDockPadBlock.CHARGING) && state.getValue(DroneDockPadBlock.CHARGING) != anyCharging) {
            level.setBlock(pos, state.setValue(DroneDockPadBlock.CHARGING, anyCharging), 3);
        }
    }
}
