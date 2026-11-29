package dev.itsrealperson.vision_tactical_eagleeye.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.itsrealperson.vision_tactical_eagleeye.client.DroneFpvClientController;
import dev.itsrealperson.vision_tactical_eagleeye.entity.TacticalUgvEntity;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

@Environment(EnvType.CLIENT)
public class TacticalUgvRenderer extends GeoEntityRenderer<TacticalUgvEntity> {
    public TacticalUgvRenderer(EntityRendererProvider.Context renderManager) {
        super(renderManager, new TacticalUgvModel());
        this.shadowRadius = 0.30f;
    }

    @Override
    public void render(TacticalUgvEntity entity, float entityYaw, float partialTick,
                       PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        Minecraft mc = Minecraft.getInstance();
        if (DroneFpvClientController.isFpvActive()
                && mc.getCameraEntity() == entity
                && mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        super.render(entity, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }
}
