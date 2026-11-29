package dev.itsrealperson.vision_tactical_eagleeye.item;

import dev.itsrealperson.vision_tactical_eagleeye.entity.TacticalDroneEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Reusable tactical drop-bay payload module capable of holding and dropping 1 throwable
 * (IR Flashbang, IR Smoke Grenade, Splash/Lingering Potion, Snowball, Egg, Ender Pearl, etc.)
 * straight down from a deployed drone without destroying the drone.
 */
public class DropPayloadItem extends DronePayloadItem {
    public static final String TAG_LOADED_ITEM = "LoadedDropItem";

    public DropPayloadItem(Properties properties) {
        super(TacticalDroneEntity.PAYLOAD_DROP, properties);
    }

    public static boolean isSupportedThrowable(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof ThrowablePotionItem
                || item instanceof SnowballItem
                || item instanceof EggItem
                || item instanceof EnderpearlItem
                || item instanceof ExperienceBottleItem) {
            return true;
        }
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
        if (key != null) {
            String path = key.getPath().toLowerCase(Locale.ROOT);
            return path.contains("flashbang")
                    || path.contains("smoke_grenade")
                    || path.contains("grenade")
                    || path.contains("molotov")
                    || path.contains("bomb");
        }
        return false;
    }

    public static ItemStack getLoadedItem(ItemStack payloadStack) {
        if (payloadStack == null || payloadStack.isEmpty() || !payloadStack.hasTag()
                || !payloadStack.getTag().contains(TAG_LOADED_ITEM)) {
            return ItemStack.EMPTY;
        }
        return ItemStack.of(payloadStack.getTag().getCompound(TAG_LOADED_ITEM));
    }

    public static void setLoadedItem(ItemStack payloadStack, ItemStack throwable) {
        if (payloadStack == null || payloadStack.isEmpty()) {
            return;
        }
        if (throwable == null || throwable.isEmpty()) {
            if (payloadStack.hasTag()) {
                payloadStack.getTag().remove(TAG_LOADED_ITEM);
            }
            return;
        }
        payloadStack.getOrCreateTag().put(TAG_LOADED_ITEM, throwable.copyWithCount(1).save(new CompoundTag()));
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack payloadStack, ItemStack otherStack, Slot slot, ClickAction action,
                                            Player player, SlotAccess access) {
        if (action == ClickAction.SECONDARY && getLoadedItem(payloadStack).isEmpty() && isSupportedThrowable(otherStack)) {
            setLoadedItem(payloadStack, otherStack);
            if (!player.getAbilities().instabuild) {
                otherStack.shrink(1);
            }
            player.playSound(SoundEvents.DISPENSER_DISPENSE, 0.7f, 1.3f);
            return true;
        }
        return super.overrideOtherStackedOnMe(payloadStack, otherStack, slot, action, player, access);
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack payloadStack, Slot slot, ClickAction action, Player player) {
        ItemStack otherStack = slot.getItem();
        if (action == ClickAction.SECONDARY && getLoadedItem(payloadStack).isEmpty() && isSupportedThrowable(otherStack)) {
            setLoadedItem(payloadStack, otherStack);
            if (!player.getAbilities().instabuild) {
                otherStack.shrink(1);
            }
            player.playSound(SoundEvents.DISPENSER_DISPENSE, 0.7f, 1.3f);
            return true;
        }
        return super.overrideStackedOnOther(payloadStack, slot, action, player);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.vision_tactical_eagleeye.drop_payload.desc")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.vision_tactical_eagleeye.drop_payload.desc2")
                .withStyle(ChatFormatting.DARK_GRAY));
        ItemStack loaded = getLoadedItem(stack);
        if (!loaded.isEmpty()) {
            tooltip.add(Component.translatable("item.vision_tactical_eagleeye.drop_payload.loaded", loaded.getHoverName())
                    .withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(Component.translatable("item.vision_tactical_eagleeye.drop_payload.empty")
                    .withStyle(ChatFormatting.YELLOW));
        }
    }
}
