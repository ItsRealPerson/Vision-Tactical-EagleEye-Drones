package dev.itsrealperson.vision_tactical_eagleeye.registry;

import dev.architectury.registry.registries.DeferredRegister;
import dev.architectury.registry.registries.RegistrySupplier;
import dev.itsrealperson.vision_tactical_eagleeye.VisionTacticalEagleEye;
import dev.itsrealperson.vision_tactical_eagleeye.block.DroneDockPadBlock;
import dev.itsrealperson.vision_tactical_eagleeye.block.DroneDockPadBlockEntity;
import dev.itsrealperson.vision_tactical_eagleeye.block.RfJammerBlock;
import dev.itsrealperson.vision_tactical_eagleeye.block.RfJammerBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public final class ModBlocks {
    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(VisionTacticalEagleEye.MOD_ID, Registries.BLOCK);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(VisionTacticalEagleEye.MOD_ID, Registries.BLOCK_ENTITY_TYPE);

    public static final RegistrySupplier<Block> RF_JAMMER_BLOCK = BLOCKS.register("rf_jammer_block",
            () -> new RfJammerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.0f, 6.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(RfJammerBlock.ACTIVE) ? 4 : 0)));

    public static final RegistrySupplier<BlockEntityType<RfJammerBlockEntity>> RF_JAMMER_BE =
            BLOCK_ENTITIES.register("rf_jammer_block",
                    () -> BlockEntityType.Builder.of(RfJammerBlockEntity::new, RF_JAMMER_BLOCK.get()).build(null));

    public static final RegistrySupplier<Block> DRONE_DOCK_PAD = BLOCKS.register("drone_dock_pad",
            () -> new DroneDockPadBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(2.5f, 6.0f)
                    .sound(SoundType.METAL)
                    .noOcclusion()
                    .lightLevel(state -> state.getValue(DroneDockPadBlock.CHARGING) ? 7 : 2)));

    public static final RegistrySupplier<BlockEntityType<DroneDockPadBlockEntity>> DRONE_DOCK_PAD_BE =
            BLOCK_ENTITIES.register("drone_dock_pad",
                    () -> BlockEntityType.Builder.of(DroneDockPadBlockEntity::new, DRONE_DOCK_PAD.get()).build(null));

    private ModBlocks() {
    }

    public static void register() {
        BLOCKS.register();
        BLOCK_ENTITIES.register();
    }
}
