package dev.itsrealperson.vision_tactical_eagleeye.entity;

import dev.itsrealperson.vision_tactical_eagleeye.registry.ModItems;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Silent wheeled ground micro-rover UGV (0.65 x 0.55 hitbox, fits through 1-block high tunnels).
 * Extends {@link TacticalDroneEntity} so it seamlessly shares Lattice FPV camera, EO-IR shader,
 * scanner, payloads, dock charging, and UUID controller linking with 3x longer battery life.
 */
public class TacticalUgvEntity extends TacticalDroneEntity {
    public static final float UGV_MAX_SPEED = 0.34f;

    public TacticalUgvEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setNoGravity(false);
        this.setMaxUpStep(1.05f);
    }

    @Override
    protected boolean isGroundVehicle() {
        return true;
    }

    @Override
    protected Item getPackedItem() {
        return ModItems.TACTICAL_UGV.get();
    }

    @Override
    protected float getBatteryDrainPerTick(boolean moving) {
        // 3x longer battery endurance than flying quadcopter
        return moving ? 0.04f : 0.015f;
    }

    @Override
    protected void applyGroundDrivePhysics(boolean activelyPiloted) {
        this.setNoGravity(false);
        this.setMaxUpStep(1.05f);
        Vec3 vel = this.getDeltaMovement();
        double vy = this.onGround() ? Math.max(0.0, vel.y) : Math.max(-0.55, vel.y - 0.08);

        if (activelyPiloted && getBattery() > 0.0f) {
            // W/S drives forward/back, A/D turns or gently strafes
            if (Math.abs(this.inputStrafe) > 0.05f) {
                this.targetYaw -= this.inputStrafe * 3.5f;
            }
            float yaw = this.targetYaw;
            this.setYRot(yaw);
            this.setXRot(Mth.clamp(this.targetPitch, -45.0f, 45.0f));
            this.yRotO = yaw;
            this.xRotO = this.getXRot();
            this.setYHeadRot(yaw);
            this.yBodyRot = yaw;

            double yawRad = Math.toRadians(yaw);
            double fwdX = -Math.sin(yawRad);
            double fwdZ = Math.cos(yawRad);
            double vx = vel.x * 0.72 + fwdX * this.inputForward * 0.11;
            double vz = vel.z * 0.72 + fwdZ * this.inputForward * 0.11;
            double hSpeed = Math.hypot(vx, vz);
            if (hSpeed > UGV_MAX_SPEED) {
                double scale = UGV_MAX_SPEED / hSpeed;
                vx *= scale;
                vz *= scale;
            }
            this.setDeltaMovement(vx, vy, vz);
        } else {
            this.setDeltaMovement(vel.x * 0.65, vy, vel.z * 0.65);
        }
    }

    @Override
    public void travel(Vec3 travelVector) {
        if (this.isEffectiveAi() || this.isControlledByLocalInstance()) {
            this.move(MoverType.SELF, this.getDeltaMovement());
        }
    }
}
