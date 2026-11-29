package dev.itsrealperson.vision_tactical_eagleeye.entity;

import dev.itsrealperson.vision_tactical_eagleeye.block.RfJammerBlock;
import dev.itsrealperson.vision_tactical_eagleeye.item.DropPayloadItem;
import dev.itsrealperson.vision_tactical_eagleeye.item.DronePayloadItem;
import dev.itsrealperson.vision_tactical_eagleeye.item.LatticeControllerItem;
import dev.itsrealperson.vision_tactical_eagleeye.item.TacticalDroneItem;
import dev.itsrealperson.vision_tactical_eagleeye.network.LatticeTrackManager;
import dev.itsrealperson.vision_tactical_eagleeye.network.ModNetworking;
import dev.itsrealperson.vision_tactical_eagleeye.registry.ModItems;
import dev.itsrealperson.vision_tactical_eagleeye.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Autonomous FPV tactical quadcopter drone integrated with Anduril Lattice OS.
 */
public class TacticalDroneEntity extends PathfinderMob implements GeoEntity {
    public static final float MAX_BATTERY = 1000.0f;
    public static final double MAX_RANGE = 128.0;
    public static final double SCAN_RANGE = 48.0;
    public static final double RECON_PULSE_RANGE = 64.0;
    public static final double EMP_RADIUS = 10.0;
    public static final float MAX_FLIGHT_SPEED = 0.55f;

    public static final int PAYLOAD_RECON = 0;
    public static final int PAYLOAD_EMP = 1;
    public static final int PAYLOAD_HE = 2;
    public static final int PAYLOAD_DROP = 3;

    private static final EntityDataAccessor<Optional<UUID>> OWNER_UUID =
            SynchedEntityData.defineId(TacticalDroneEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Float> BATTERY =
            SynchedEntityData.defineId(TacticalDroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> AUTO_HOVER =
            SynchedEntityData.defineId(TacticalDroneEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> PAYLOAD_TYPE =
            SynchedEntityData.defineId(TacticalDroneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> LOADED_DROP_ITEM =
            SynchedEntityData.defineId(TacticalDroneEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Float> SIGNAL_QUALITY =
            SynchedEntityData.defineId(TacticalDroneEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> FPV_LINKED =
            SynchedEntityData.defineId(TacticalDroneEntity.class, EntityDataSerializers.BOOLEAN);

    private static final RawAnimation ANIM_FLY = RawAnimation.begin().thenLoop("fly");
    private static final RawAnimation ANIM_HOVER = RawAnimation.begin().thenLoop("hover");
    private static final RawAnimation ANIM_IDLE = RawAnimation.begin().thenLoop("idle");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    // Server-side FPV input state
    public float inputForward;
    public float inputStrafe;
    public float inputVertical;
    public float targetYaw;
    public float targetPitch;
    private int fpvInputTimeout;
    @Nullable
    private net.minecraft.core.BlockPos homeDockPos;

    // Client-side smoothed inertial animation state
    public float clientTiltPitch;
    public float clientTiltRoll;
    public float rotorAngle;

    @Nullable
    public net.minecraft.core.BlockPos getHomeDockPos() {
        return this.homeDockPos;
    }

    public void setHomeDockPos(@Nullable net.minecraft.core.BlockPos pos) {
        this.homeDockPos = pos != null ? pos.immutable() : null;
    }

    protected boolean isGroundVehicle() {
        return false;
    }

    protected net.minecraft.world.item.Item getPackedItem() {
        return ModItems.TACTICAL_DRONE.get();
    }

    protected float getBatteryDrainPerTick(boolean moving) {
        return moving ? 0.12f : 0.05f;
    }

    protected void applyGroundDrivePhysics(boolean activelyPiloted) {
    }

    public TacticalDroneEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.setNoGravity(true);
        this.noCulling = true;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.4)
                .add(Attributes.FLYING_SPEED, 0.55)
                .add(Attributes.ARMOR, 4.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.4);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(OWNER_UUID, Optional.empty());
        this.entityData.define(BATTERY, MAX_BATTERY);
        this.entityData.define(AUTO_HOVER, true);
        this.entityData.define(PAYLOAD_TYPE, PAYLOAD_RECON);
        this.entityData.define(LOADED_DROP_ITEM, ItemStack.EMPTY);
        this.entityData.define(SIGNAL_QUALITY, 1.0f);
        this.entityData.define(FPV_LINKED, false);
    }

    @Override
    protected void registerGoals() {
        // Controlled purely by Lattice OS Auto-Hover & FPV inertial flight physics.
    }

    @Nullable
    public UUID getOwnerUUID() {
        return this.entityData.get(OWNER_UUID).orElse(null);
    }

    public void setOwnerUUID(@Nullable UUID uuid) {
        this.entityData.set(OWNER_UUID, Optional.ofNullable(uuid));
    }

    @Nullable
    public Player getOwnerPlayer() {
        UUID id = getOwnerUUID();
        return id == null ? null : this.level().getPlayerByUUID(id);
    }

    public boolean isOwnedBy(Player player) {
        if (player == null) return false;
        UUID owner = getOwnerUUID();
        return owner == null || owner.equals(player.getUUID());
    }

    public float getBattery() {
        return this.entityData.get(BATTERY);
    }

    public void setBattery(float battery) {
        this.entityData.set(BATTERY, Mth.clamp(battery, 0.0f, MAX_BATTERY));
    }

    public float getBatteryPct() {
        return Mth.clamp(getBattery() / MAX_BATTERY, 0.0f, 1.0f);
    }

    public boolean isAutoHover() {
        return this.entityData.get(AUTO_HOVER);
    }

    public void setAutoHover(boolean autoHover) {
        this.entityData.set(AUTO_HOVER, autoHover);
    }

    public int getPayloadType() {
        return this.entityData.get(PAYLOAD_TYPE);
    }

    public void setPayloadType(int payloadType) {
        this.entityData.set(PAYLOAD_TYPE, Mth.clamp(payloadType, PAYLOAD_RECON, PAYLOAD_DROP));
    }

    public ItemStack getLoadedDropItem() {
        return this.entityData.get(LOADED_DROP_ITEM);
    }

    public void setLoadedDropItem(ItemStack stack) {
        this.entityData.set(LOADED_DROP_ITEM, stack == null || stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1));
    }

    public float getSignalQuality() {
        return this.entityData.get(SIGNAL_QUALITY);
    }

    public void setSignalQuality(float signal) {
        this.entityData.set(SIGNAL_QUALITY, Mth.clamp(signal, 0.0f, 1.0f));
    }

    public boolean isFpvLinked() {
        return this.entityData.get(FPV_LINKED);
    }

    public void setFpvLinked(boolean linked) {
        this.entityData.set(FPV_LINKED, linked);
        if (!linked) {
            this.inputForward = 0.0f;
            this.inputStrafe = 0.0f;
            this.inputVertical = 0.0f;
            this.fpvInputTimeout = 0;
        }
    }

    /**
     * Applies operator FPV flight input received on the server.
     */
    public void applyFpvInput(float forward, float strafe, float vertical, float yaw, float pitch) {
        this.inputForward = Mth.clamp(forward, -1.0f, 1.0f);
        this.inputStrafe = Mth.clamp(strafe, -1.0f, 1.0f);
        this.inputVertical = Mth.clamp(vertical, -1.0f, 1.0f);
        this.targetYaw = yaw;
        this.targetPitch = Mth.clamp(pitch, -80.0f, 80.0f);
        this.fpvInputTimeout = 10;
        if (!isFpvLinked()) {
            setFpvLinked(true);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!isGroundVehicle()) {
            this.setNoGravity(true);
        }
        this.fallDistance = 0.0f;

        if (this.level().isClientSide) {
            updateClientVisuals();
            return;
        }

        if (this.fpvInputTimeout > 0) {
            this.fpvInputTimeout--;
            if (this.fpvInputTimeout == 0) {
                this.inputForward = 0.0f;
                this.inputStrafe = 0.0f;
                this.inputVertical = 0.0f;
            }
        }

        float battery = getBattery();
        if (battery > 0.0f) {
            boolean activelyPiloted = isFpvLinked() && this.fpvInputTimeout > 0;
            if (isGroundVehicle()) {
                applyGroundDrivePhysics(activelyPiloted);
            } else {
                if (activelyPiloted) {
                    this.setYRot(this.targetYaw);
                    this.setXRot(this.targetPitch);
                    this.yRotO = this.targetYaw;
                    this.xRotO = this.targetPitch;
                    this.setYHeadRot(this.targetYaw);
                    this.yBodyRot = this.targetYaw;
                }

                Vec3 vel = this.getDeltaMovement();
                boolean rthActive = !activelyPiloted && this.homeDockPos != null
                        && (getBatteryPct() < 0.10f || getSignalQuality() <= 0.05f);
                if (activelyPiloted) {
                    double yawRad = Math.toRadians(this.getYRot());
                    double fwdX = -Math.sin(yawRad);
                    double fwdZ = Math.cos(yawRad);
                    double leftX = Math.cos(yawRad);
                    double leftZ = Math.sin(yawRad);

                    double accelH = 0.095;
                    double accelV = 0.085;
                    double vx = vel.x * 0.84 + (fwdX * inputForward + leftX * inputStrafe) * accelH;
                    double vz = vel.z * 0.84 + (fwdZ * inputForward + leftZ * inputStrafe) * accelH;
                    double vy = vel.y * 0.80 + inputVertical * accelV;

                    double hSpeed = Math.hypot(vx, vz);
                    if (hSpeed > MAX_FLIGHT_SPEED) {
                        double scale = MAX_FLIGHT_SPEED / hSpeed;
                        vx *= scale;
                        vz *= scale;
                    }
                    vy = Mth.clamp(vy, -MAX_FLIGHT_SPEED * 0.85, MAX_FLIGHT_SPEED * 0.85);
                    this.setDeltaMovement(vx, vy, vz);
                } else if (rthActive) {
                    // Return-to-Home (RTH) autopilot toward registered Drone Dock Pad
                    Vec3 dockCenter = Vec3.atCenterOf(this.homeDockPos).add(0.0, 0.45, 0.0);
                    Vec3 toDock = dockCenter.subtract(this.position());
                    double dist = toDock.length();
                    if (dist > 0.35) {
                        Vec3 dir = toDock.scale(1.0 / dist);
                        double speed = Math.min(0.28, dist * 0.25);
                        double vy = dist > 2.5 && this.getY() < dockCenter.y + 1.5 ? 0.14 : dir.y * speed;
                        this.setDeltaMovement(dir.x * speed, Mth.clamp(vy, -0.22, 0.22), dir.z * speed);
                        float rthYaw = (float) (Mth.atan2(-dir.x, dir.z) * Mth.RAD_TO_DEG);
                        this.setYRot(rthYaw);
                        this.setYHeadRot(rthYaw);
                        this.yBodyRot = rthYaw;
                    } else {
                        this.setDeltaMovement(vel.x * 0.6, -0.02, vel.z * 0.6);
                    }
                } else if (isAutoHover()) {
                    double hoverOsc = Math.sin(this.tickCount * 0.12) * 0.008;
                    this.setDeltaMovement(vel.x * 0.84, vel.y * 0.80 + hoverOsc, vel.z * 0.84);
                } else {
                    this.setDeltaMovement(vel.x * 0.84, Math.max(-0.18, vel.y * 0.80 - 0.04), vel.z * 0.84);
                }
            }

            boolean moving = activelyPiloted || this.getDeltaMovement().horizontalDistanceSqr() > 0.0025;
            setBattery(battery - getBatteryDrainPerTick(moving));

            if (!isGroundVehicle() && this.tickCount % 40 == 0) {
                this.level().playSound(null, this.getX(), this.getY(), this.getZ(),
                        ModSounds.DRONE_HUM.get(), SoundSource.NEUTRAL, 0.22f, moving ? 1.15f : 0.95f);
            }
        } else {
            // Battery depleted: gentle controlled descent
            Vec3 vel = this.getDeltaMovement();
            this.setDeltaMovement(vel.x * 0.84, Math.max(-0.35, vel.y * 0.85 - 0.08), vel.z * 0.84);
            if (isFpvLinked()) {
                setFpvLinked(false);
                if (getOwnerPlayer() instanceof ServerPlayer sp) {
                    ModNetworking.sendFpvLinkPacket(sp, this.getId(), false, 0.0f);
                }
            }
        }

        if (this.tickCount % 5 == 0) {
            updateSignalQuality();
        }

        if (this.tickCount % 5 == 0 && getBattery() > 0.0f && (isAutoHover() || isFpvLinked())) {
            performLatticeScan();
        }
    }

    private void updateClientVisuals() {
        float battery = getBattery();
        Vec3 vel = this.getDeltaMovement();
        float speed = (float) vel.horizontalDistance();

        if (battery > 0.0f) {
            float spinRate = (isFpvLinked() || speed > 0.04f) ? 54.0f : (isAutoHover() ? 36.0f : 18.0f);
            this.rotorAngle = (this.rotorAngle + spinRate) % 360.0f;
        }

        double yawRad = Math.toRadians(this.getYRot());
        double fwdX = -Math.sin(yawRad);
        double fwdZ = Math.cos(yawRad);
        double leftX = Math.cos(yawRad);
        double leftZ = Math.sin(yawRad);

        float localFwd = (float) (vel.x * fwdX + vel.z * fwdZ);
        float localLeft = (float) (vel.x * leftX + vel.z * leftZ);

        float desiredPitch = Mth.clamp(localFwd * 48.0f, -24.0f, 24.0f);
        float desiredRoll = Mth.clamp(-localLeft * 48.0f, -24.0f, 24.0f);
        this.clientTiltPitch = Mth.lerp(0.22f, this.clientTiltPitch, desiredPitch);
        this.clientTiltRoll = Mth.lerp(0.22f, this.clientTiltRoll, desiredRoll);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int lerpSteps, boolean teleport) {
        if (this.level().isClientSide
                && dev.itsrealperson.vision_tactical_eagleeye.client.DroneFpvClientController.isFpvActive()
                && dev.itsrealperson.vision_tactical_eagleeye.client.DroneFpvClientController.getActiveDroneId() == this.getId()) {
            // Keep FPV camera rotation client-authoritative so server sync packets never fight mouse look
            float yaw = dev.itsrealperson.vision_tactical_eagleeye.client.DroneFpvClientController.getFpvYaw();
            float pitch = dev.itsrealperson.vision_tactical_eagleeye.client.DroneFpvClientController.getFpvPitch();
            super.lerpTo(x, y, z, yaw, pitch, lerpSteps, teleport);
            this.setYRot(yaw);
            this.setXRot(pitch);
            this.yRotO = yaw;
            this.xRotO = pitch;
            return;
        }
        super.lerpTo(x, y, z, yRot, xRot, lerpSteps, teleport);
    }

    @Override
    public void travel(Vec3 travelVector) {
        if (this.isEffectiveAi() || this.isControlledByLocalInstance()) {
            this.move(MoverType.SELF, this.getDeltaMovement());
        }
    }

    private void updateSignalQuality() {
        Player owner = getOwnerPlayer();
        if (owner == null || owner.level() != this.level()) {
            setSignalQuality(0.0f);
            if (isFpvLinked()) {
                setFpvLinked(false);
            }
            return;
        }

        double dist = this.distanceTo(owner);
        if (dist >= MAX_RANGE) {
            setSignalQuality(0.0f);
            if (isFpvLinked() && owner instanceof ServerPlayer sp) {
                setFpvLinked(false);
                ModNetworking.sendFpvLinkPacket(sp, this.getId(), false, 0.0f);
                sp.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.signal_lost")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }

        double jamDist = RfJammerBlock.getNearestActiveJammerDist(this.level(), this.position());
        if (jamDist < RfJammerBlock.SEVER_RADIUS) {
            setSignalQuality(0.0f);
            if (isFpvLinked() && owner instanceof ServerPlayer sp) {
                setFpvLinked(false);
                ModNetworking.sendFpvLinkPacket(sp, this.getId(), false, 0.0f);
                sp.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.signal_jammed")
                        .withStyle(ChatFormatting.RED), true);
            }
            return;
        }

        float baseSignal = (float) (1.0 - Math.pow(dist / MAX_RANGE, 1.35));
        HitResult clip = this.level().clip(new ClipContext(
                owner.getEyePosition(),
                this.getEyePosition(),
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                this
        ));
        if (clip.getType() == HitResult.Type.BLOCK) {
            baseSignal *= 0.62f;
        }
        if (jamDist <= RfJammerBlock.INTERFERENCE_RADIUS) {
            float jamRatio = (float) Mth.clamp((jamDist - RfJammerBlock.SEVER_RADIUS)
                    / (RfJammerBlock.INTERFERENCE_RADIUS - RfJammerBlock.SEVER_RADIUS), 0.0, 1.0);
            baseSignal = Math.min(baseSignal, 0.08f + 0.68f * jamRatio);
        }
        setSignalQuality(Mth.clamp(baseSignal, 0.02f, 1.0f));
    }

    private void performLatticeScan() {
        Player owner = getOwnerPlayer();
        if (!(owner instanceof ServerPlayer serverOwner) || owner.level() != this.level()) {
            return;
        }

        AABB box = this.getBoundingBox().inflate(SCAN_RANGE);
        List<LivingEntity> candidates = this.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && e != this && !e.getUUID().equals(serverOwner.getUUID()));

        List<LivingEntity> detected = new ArrayList<>();
        Vec3 droneEye = this.getEyePosition();
        Vec3 droneLook = this.getViewVector(1.0f).normalize();
        for (LivingEntity target : candidates) {
            Vec3 targetCenter = target.getBoundingBox().getCenter();
            Vec3 toTarget = targetCenter.subtract(droneEye);
            if (toTarget.lengthSqr() < 0.25) {
                continue;
            }
            // Require target to be strictly inside the drone's frontal camera cone
            if (droneLook.dot(toTarget.normalize()) <= 0.55) {
                continue;
            }
            // Strict visual block occlusion raycast (no X-Ray through walls/hills)
            HitResult los = this.level().clip(new ClipContext(
                    droneEye,
                    targetCenter,
                    ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE,
                    this
            ));
            if (los.getType() == HitResult.Type.MISS) {
                detected.add(target);
            }
        }

        LatticeTrackManager.updateDroneTracks(serverOwner, this, detected);
    }

    /**
     * Detonates or activates the currently installed payload module on the server.
     */
    public void triggerPayload(@Nullable ServerPlayer operator) {
        if (this.level().isClientSide || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (getBattery() <= 0.0f) {
            return;
        }

        int payload = getPayloadType();
        if (payload == PAYLOAD_RECON) {
            AABB scanBox = this.getBoundingBox().inflate(RECON_PULSE_RANGE);
            List<LivingEntity> targets = serverLevel.getEntitiesOfClass(LivingEntity.class, scanBox,
                    e -> e.isAlive() && e != this && (operator == null || !e.getUUID().equals(operator.getUUID())));

            ServerPlayer owner = operator != null ? operator
                    : (getOwnerPlayer() instanceof ServerPlayer sp ? sp : null);
            if (owner != null) {
                LatticeTrackManager.updateDroneTracks(owner, this, targets, 300);
                owner.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.payload_triggered")
                        .withStyle(ChatFormatting.AQUA), true);
            }
            serverLevel.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 0.2, getZ(), 32, 2.5, 1.0, 2.5, 0.08);
            serverLevel.playSound(null, getX(), getY(), getZ(), ModSounds.LATTICE_SCAN.get(), SoundSource.NEUTRAL, 1.2f, 1.15f);
            setBattery(getBattery() - 35.0f);
        } else if (payload == PAYLOAD_EMP) {
            AABB empBox = this.getBoundingBox().inflate(EMP_RADIUS);
            List<LivingEntity> affected = serverLevel.getEntitiesOfClass(LivingEntity.class, empBox,
                    e -> e.isAlive() && e != this);

            for (LivingEntity entity : affected) {
                if (entity instanceof Enemy || (entity instanceof Player p && !isOwnedBy(p))) {
                    entity.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 120, 3));
                    entity.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 120, 1));
                }
                if (entity instanceof ServerPlayer nearbyPlayer) {
                    ModNetworking.sendEmpFlash(nearbyPlayer, 1.5f);
                }
            }

            serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.2, getZ(), 64, 3.0, 1.8, 3.0, 0.25);
            serverLevel.playSound(null, getX(), getY(), getZ(), ModSounds.EMP_BLAST.get(), SoundSource.NEUTRAL, 1.5f, 0.9f);
            setBattery(getBattery() - 150.0f);
            setPayloadType(PAYLOAD_RECON);
            if (operator != null) {
                operator.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.payload_triggered")
                        .withStyle(ChatFormatting.AQUA), true);
            }
        } else if (payload == PAYLOAD_HE) {
            if (isFpvLinked() && getOwnerPlayer() instanceof ServerPlayer sp) {
                setFpvLinked(false);
                ModNetworking.sendFpvLinkPacket(sp, this.getId(), false, 0.0f);
            }
            // Calibrated anti-gear tactical HE blast:
            // Keeps 13.5 HP max at feet (~6.75 hearts unarmored, ~1.5-2 hearts Prot IV Netherite)
            // paired with heavy armor & goggles durability shred (up to 45 durability points per piece).
            final double blastRadius = 4.5;
            final float maxDamage = 13.5f;
            final float maxGearShred = 45.0f;
            Vec3 center = this.position().add(0.0, 0.25, 0.0);
            serverLevel.sendParticles(ParticleTypes.EXPLOSION_EMITTER, center.x, center.y, center.z, 1, 0.0, 0.0, 0.0, 0.0);
            serverLevel.sendParticles(ParticleTypes.FLAME, center.x, center.y, center.z, 18, 0.6, 0.4, 0.6, 0.08);
            serverLevel.playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 2.2f, 1.05f);

            AABB blastBox = this.getBoundingBox().inflate(blastRadius);
            List<LivingEntity> victims = serverLevel.getEntitiesOfClass(LivingEntity.class, blastBox,
                    e -> e.isAlive() && e != this);
            DamageSource blastSource = this.damageSources().explosion(this, operator != null ? operator : getOwnerPlayer());
            net.minecraft.world.entity.EquipmentSlot[] armorSlots = {
                    net.minecraft.world.entity.EquipmentSlot.HEAD,
                    net.minecraft.world.entity.EquipmentSlot.CHEST,
                    net.minecraft.world.entity.EquipmentSlot.LEGS,
                    net.minecraft.world.entity.EquipmentSlot.FEET
            };
            for (LivingEntity victim : victims) {
                double dist = victim.position().distanceTo(center);
                if (dist >= blastRadius) {
                    continue;
                }
                float exposure = net.minecraft.world.level.Explosion.getSeenPercent(center, victim);
                if (exposure <= 0.0f) {
                    continue;
                }
                float falloff = (float) Math.pow(1.0 - (dist / blastRadius), 1.35);
                float impact = falloff * exposure;
                float dmg = maxDamage * impact;
                if (dmg >= 0.5f) {
                    victim.hurt(blastSource, dmg);
                }

                // Direct anti-armor / anti-gear durability shred (respects Unbreaking & Unbreakable via hurtAndBreak)
                int shred = Math.round(maxGearShred * impact);
                boolean isCreative = victim instanceof Player p && p.getAbilities().instabuild;
                if (shred > 0 && !isCreative) {
                    ItemStack headStack = victim.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD);
                    for (net.minecraft.world.entity.EquipmentSlot slot : armorSlots) {
                        ItemStack piece = victim.getItemBySlot(slot);
                        if (!piece.isEmpty() && piece.isDamageableItem()) {
                            piece.hurtAndBreak(shred, victim, e -> e.broadcastBreakEvent(slot));
                        }
                    }
                    if (victim instanceof Player player) {
                        try {
                            ItemStack goggles = dev.itsrealperson.vision_goggles.api.VisionGogglesAPI.getEquippedGoggles(player);
                            if (!goggles.isEmpty() && goggles != headStack && goggles.isDamageableItem()) {
                                goggles.hurtAndBreak(shred, player, e -> e.broadcastBreakEvent(net.minecraft.world.entity.EquipmentSlot.HEAD));
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                }

                Vec3 push = victim.position().subtract(center);
                double len = push.length();
                if (len > 1.0e-4) {
                    double kb = 0.65 * impact;
                    victim.push((push.x / len) * kb, 0.28 * impact, (push.z / len) * kb);
                    victim.hurtMarked = true;
                }
            }
            this.discard();
        } else if (payload == PAYLOAD_DROP) {
            ItemStack loaded = getLoadedDropItem();
            if (loaded.isEmpty()) {
                if (operator != null) {
                    operator.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.drop_bay_empty")
                            .withStyle(ChatFormatting.YELLOW), true);
                }
                return;
            }
            spawnDroppedThrowable(serverLevel, operator != null ? operator : getOwnerPlayer(), loaded);
            setLoadedDropItem(ItemStack.EMPTY);
            setBattery(getBattery() - 15.0f);
            serverLevel.playSound(null, getX(), getY(), getZ(), SoundEvents.DISPENSER_DISPENSE, SoundSource.NEUTRAL, 1.0f, 1.15f);
            if (operator != null) {
                operator.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.drop_released", loaded.getHoverName())
                        .withStyle(ChatFormatting.AQUA), true);
            }
        }
    }

    private void spawnDroppedThrowable(ServerLevel serverLevel, @Nullable Player owner, ItemStack stack) {
        double sx = getX();
        double sy = getY() - 0.30;
        double sz = getZ();
        net.minecraft.world.item.Item item = stack.getItem();
        net.minecraft.world.entity.projectile.Projectile proj = null;

        if (item instanceof net.minecraft.world.item.ThrowablePotionItem) {
            net.minecraft.world.entity.projectile.ThrownPotion potion = new net.minecraft.world.entity.projectile.ThrownPotion(serverLevel, sx, sy, sz);
            potion.setItem(stack.copyWithCount(1));
            proj = potion;
        } else if (item instanceof net.minecraft.world.item.SnowballItem) {
            net.minecraft.world.entity.projectile.Snowball sb = new net.minecraft.world.entity.projectile.Snowball(serverLevel, sx, sy, sz);
            sb.setItem(stack.copyWithCount(1));
            proj = sb;
        } else if (item instanceof net.minecraft.world.item.EggItem) {
            net.minecraft.world.entity.projectile.ThrownEgg egg = new net.minecraft.world.entity.projectile.ThrownEgg(serverLevel, sx, sy, sz);
            egg.setItem(stack.copyWithCount(1));
            proj = egg;
        } else if (item instanceof net.minecraft.world.item.EnderpearlItem && owner != null) {
            net.minecraft.world.entity.projectile.ThrownEnderpearl pearl = new net.minecraft.world.entity.projectile.ThrownEnderpearl(serverLevel, owner);
            pearl.setPos(sx, sy, sz);
            pearl.setItem(stack.copyWithCount(1));
            proj = pearl;
        } else if (item instanceof net.minecraft.world.item.ExperienceBottleItem) {
            net.minecraft.world.entity.projectile.ThrownExperienceBottle xp = new net.minecraft.world.entity.projectile.ThrownExperienceBottle(serverLevel, sx, sy, sz);
            xp.setItem(stack.copyWithCount(1));
            proj = xp;
        } else {
            // Modded throwables (e.g. vision_tactical:ir_flashbang, vision_tactical:ir_smoke_grenade)
            net.minecraft.resources.ResourceLocation itemKey = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            if (itemKey != null) {
                net.minecraft.resources.ResourceLocation[] candidates = {
                        itemKey,
                        new net.minecraft.resources.ResourceLocation(itemKey.getNamespace(), itemKey.getPath() + "_projectile"),
                        new net.minecraft.resources.ResourceLocation(itemKey.getNamespace(), itemKey.getPath() + "_entity")
                };
                for (net.minecraft.resources.ResourceLocation cand : candidates) {
                    if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(cand)) {
                        net.minecraft.world.entity.Entity created = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.get(cand).create(serverLevel);
                        if (created instanceof net.minecraft.world.entity.projectile.Projectile p) {
                            p.setPos(sx, sy, sz);
                            if (p instanceof net.minecraft.world.entity.projectile.ThrowableItemProjectile tip) {
                                tip.setItem(stack.copyWithCount(1));
                            }
                            proj = p;
                            break;
                        }
                    }
                }
            }
        }

        if (proj != null) {
            if (owner != null && proj.getOwner() == null) {
                proj.setOwner(owner);
            }
            proj.setDeltaMovement(0.0, -0.45, 0.0);
            serverLevel.addFreshEntity(proj);
        } else {
            net.minecraft.world.entity.item.ItemEntity drop = new net.minecraft.world.entity.item.ItemEntity(
                    serverLevel, sx, sy, sz, stack.copyWithCount(1));
            drop.setDeltaMovement(0.0, -0.35, 0.0);
            serverLevel.addFreshEntity(drop);
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isOwnedBy(player)) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);

        if (player.isShiftKeyDown()) {
            if (!this.level().isClientSide) {
                if (isFpvLinked() && player instanceof ServerPlayer sp) {
                    setFpvLinked(false);
                    ModNetworking.sendFpvLinkPacket(sp, this.getId(), false, 0.0f);
                }
                LatticeControllerItem.clearLinkedDroneInInventory(player, this.getUUID());
                ItemStack packed = new ItemStack(getPackedItem());
                TacticalDroneItem.setBattery(packed, getBattery());
                TacticalDroneItem.setPayloadType(packed, getPayloadType());
                TacticalDroneItem.setLoadedDropItem(packed, getLoadedDropItem());
                if (!player.addItem(packed)) {
                    player.drop(packed, false);
                }
                this.level().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.7f, 1.1f);
                this.discard();
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }

        if (TacticalDroneItem.isVisionBattery(held) && getBattery() < MAX_BATTERY) {
            if (!this.level().isClientSide) {
                setBattery(MAX_BATTERY);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                if (this.level() instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.3, getZ(), 14, 0.3, 0.2, 0.3, 0.05);
                }
                this.level().playSound(null, getX(), getY(), getZ(),
                        SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.35f);
                player.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.battery_recharged")
                        .withStyle(ChatFormatting.AQUA), true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }

        if (held.getItem() instanceof LatticeControllerItem) {
            if (!this.level().isClientSide) {
                LatticeControllerItem.setLinkedDrone(held, this);
                this.level().playSound(null, getX(), getY(), getZ(),
                        ModSounds.LATTICE_LINK.get(), SoundSource.PLAYERS, 0.85f, 1.2f);
                player.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.drone_linked", LatticeControllerItem.formatShortId(this.getUUID()))
                        .withStyle(ChatFormatting.GREEN), true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }

        if (held.getItem() instanceof DronePayloadItem payloadItem) {
            if (getPayloadType() == PAYLOAD_RECON) {
                if (!this.level().isClientSide) {
                    setPayloadType(payloadItem.getPayloadType());
                    if (payloadItem instanceof DropPayloadItem) {
                        setLoadedDropItem(DropPayloadItem.getLoadedItem(held));
                    }
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                    }
                    this.level().playSound(null, getX(), getY(), getZ(),
                            ModSounds.PAYLOAD_ARM.get(), SoundSource.PLAYERS, 0.8f, 1.1f);
                    player.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.payload_installed", held.getHoverName())
                            .withStyle(ChatFormatting.GREEN), true);
                }
                return InteractionResult.sidedSuccess(this.level().isClientSide);
            }
            return InteractionResult.PASS;
        }

        if (getPayloadType() == PAYLOAD_DROP && getLoadedDropItem().isEmpty() && DropPayloadItem.isSupportedThrowable(held)) {
            if (!this.level().isClientSide) {
                setLoadedDropItem(held.copyWithCount(1));
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                this.level().playSound(null, getX(), getY(), getZ(),
                        ModSounds.PAYLOAD_ARM.get(), SoundSource.PLAYERS, 0.8f, 1.25f);
                player.displayClientMessage(Component.translatable("message.vision_tactical_eagleeye.drop_loaded", getLoadedDropItem().getHoverName())
                        .withStyle(ChatFormatting.AQUA), true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }

        if (held.isEmpty() && hand == InteractionHand.MAIN_HAND) {
            if (!this.level().isClientSide) {
                boolean nextHover = !isAutoHover();
                setAutoHover(nextHover);
                player.displayClientMessage(Component.translatable(nextHover
                                ? "message.vision_tactical_eagleeye.hover_enabled"
                                : "message.vision_tactical_eagleeye.hover_disabled")
                        .withStyle(nextHover ? ChatFormatting.AQUA : ChatFormatting.YELLOW), true);
            }
            return InteractionResult.sidedSuccess(this.level().isClientSide);
        }

        return super.mobInteract(player, hand);
    }

    @Override
    public void die(DamageSource damageSource) {
        if (!this.level().isClientSide) {
            Player owner = getOwnerPlayer();
            LatticeControllerItem.clearLinkedDroneInInventory(owner, this.getUUID());
            if (isFpvLinked() && owner instanceof ServerPlayer sp) {
                setFpvLinked(false);
                ModNetworking.sendFpvLinkPacket(sp, this.getId(), false, 0.0f);
            }
        }
        super.die(damageSource);
    }

    @Override
    public boolean causeFallDamage(float fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        UUID owner = getOwnerUUID();
        if (owner != null) {
            tag.putUUID("OwnerUUID", owner);
        }
        tag.putFloat("Battery", getBattery());
        tag.putBoolean("AutoHover", isAutoHover());
        tag.putInt("PayloadType", getPayloadType());
        ItemStack loaded = getLoadedDropItem();
        if (!loaded.isEmpty()) {
            tag.put("LoadedDropItem", loaded.save(new CompoundTag()));
        }
        if (this.homeDockPos != null) {
            tag.putInt("HomeDockX", this.homeDockPos.getX());
            tag.putInt("HomeDockY", this.homeDockPos.getY());
            tag.putInt("HomeDockZ", this.homeDockPos.getZ());
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("OwnerUUID")) {
            setOwnerUUID(tag.getUUID("OwnerUUID"));
        }
        if (tag.contains("Battery")) {
            setBattery(tag.getFloat("Battery"));
        }
        if (tag.contains("AutoHover")) {
            setAutoHover(tag.getBoolean("AutoHover"));
        }
        if (tag.contains("PayloadType")) {
            setPayloadType(tag.getInt("PayloadType"));
        }
        if (tag.contains("LoadedDropItem")) {
            setLoadedDropItem(ItemStack.of(tag.getCompound("LoadedDropItem")));
        }
        if (tag.contains("HomeDockX") && tag.contains("HomeDockY") && tag.contains("HomeDockZ")) {
            this.homeDockPos = new net.minecraft.core.BlockPos(
                    tag.getInt("HomeDockX"), tag.getInt("HomeDockY"), tag.getInt("HomeDockZ"));
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, state -> {
            if (getBattery() <= 0.0f) {
                return state.setAndContinue(ANIM_IDLE);
            }
            if (isFpvLinked() || this.getDeltaMovement().horizontalDistanceSqr() > 0.008) {
                return state.setAndContinue(ANIM_FLY);
            }
            return state.setAndContinue(isAutoHover() ? ANIM_HOVER : ANIM_IDLE);
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.cache;
    }
}
