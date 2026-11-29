package dev.itsrealperson.vision_tactical_eagleeye.item;

import dev.itsrealperson.vision_tactical_eagleeye.block.DroneDockPadBlock;
import dev.itsrealperson.vision_tactical_eagleeye.entity.TacticalDroneEntity;
import dev.itsrealperson.vision_tactical_eagleeye.entity.TacticalUgvEntity;
import dev.itsrealperson.vision_tactical_eagleeye.registry.ModEntities;
import dev.itsrealperson.vision_tactical_eagleeye.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Deployable silent wheeled ground micro-rover UGV item.
 */
public class TacticalUgvItem extends Item {
    public TacticalUgvItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }
        BlockPos pos = context.getClickedPos();
        Direction face = context.getClickedFace();
        Vec3 spawnPos = Vec3.atBottomCenterOf(pos.relative(face)).add(0.0, 0.05, 0.0);
        BlockPos dockPos = level.getBlockState(pos).getBlock() instanceof DroneDockPadBlock ? pos : null;
        deployUgv(level, player, context.getItemInHand(), spawnPos, dockPos);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        Vec3 spawnPos = player.position().add(player.getLookAngle().multiply(1.5, 0.0, 1.5)).add(0.0, 0.2, 0.0);
        deployUgv(level, player, stack, spawnPos, null);
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private void deployUgv(Level level, Player player, ItemStack stack, Vec3 spawnPos, @Nullable BlockPos dockPos) {
        if (level.isClientSide) {
            return;
        }
        TacticalUgvEntity ugv = ModEntities.TACTICAL_UGV.get().create(level);
        if (ugv == null) {
            return;
        }
        ugv.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, player.getYRot(), 0.0f);
        ugv.setYHeadRot(player.getYRot());
        ugv.yBodyRot = player.getYRot();
        ugv.setOwnerUUID(player.getUUID());
        ugv.setBattery(TacticalDroneItem.getBattery(stack));
        ugv.setPayloadType(TacticalDroneItem.getPayloadType(stack));
        ugv.setLoadedDropItem(TacticalDroneItem.getLoadedDropItem(stack));
        ugv.setAutoHover(false);
        if (dockPos != null) {
            ugv.setHomeDockPos(dockPos);
        }
        level.addFreshEntity(ugv);

        level.playSound(null, spawnPos.x, spawnPos.y, spawnPos.z,
                ModSounds.DRONE_DEPLOY.get(), SoundSource.PLAYERS, 0.7f, 0.85f);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack ugvStack, ItemStack otherStack, Slot slot, ClickAction action,
                                            Player player, SlotAccess access) {
        if (action == ClickAction.SECONDARY && TacticalDroneItem.isVisionBattery(otherStack)
                && TacticalDroneItem.getBattery(ugvStack) < TacticalDroneEntity.MAX_BATTERY) {
            TacticalDroneItem.setBattery(ugvStack, TacticalDroneEntity.MAX_BATTERY);
            if (!player.getAbilities().instabuild) {
                otherStack.shrink(1);
            }
            player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.7f, 1.35f);
            return true;
        }
        return super.overrideOtherStackedOnMe(ugvStack, otherStack, slot, action, player, access);
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0f * (TacticalDroneItem.getBattery(stack) / TacticalDroneEntity.MAX_BATTERY));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        float ratio = TacticalDroneItem.getBattery(stack) / TacticalDroneEntity.MAX_BATTERY;
        return ratio > 0.5f ? 0x00E5FF : (ratio > 0.2f ? 0xFFBB00 : 0xFF3333);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        int pct = Math.round((TacticalDroneItem.getBattery(stack) / TacticalDroneEntity.MAX_BATTERY) * 100.0f);
        tooltip.add(Component.translatable("item.vision_tactical_eagleeye.tactical_ugv.desc")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.vision_tactical_eagleeye.tactical_ugv.desc2")
                .withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.translatable("item.vision_tactical_eagleeye.tactical_drone.battery", pct)
                .withStyle(pct > 25 ? ChatFormatting.AQUA : ChatFormatting.RED));
    }
}
