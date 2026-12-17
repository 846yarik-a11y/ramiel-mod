package com.example.ramiel;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Ramiel, the 5th Angel.
 *
 * The entity's position is the bottom point of its bounding box. The octahedron's centre is R blocks above it.
 *
 * Behaviour:
 *  - IDLE:     hovers high above the nearest player, then starts charging.
 *  - CHARGING: shapeshifts (panels split apart and spike), locks onto the player.
 *  - FIRING:   giant beam + giant explosions at the impact point.
 *  - DRILLING: if the player is deep underground, Ramiel morphs into a drill shape, flies over them
 *              and bores straight down / tunnels towards them.
 */
public class RamielEntity extends Monster {

    // ---------- Tuning knobs ----------
    public static final float R = 8.0F;                // half-size of the octahedron
    public static final float DRILL_EXT = 10.0F;       // how far the drill tip extends below the base
    private static final double TARGET_RANGE = 160.0;
    private static final double BEAM_RANGE = 128.0;
    private static final float BEAM_DAMAGE = 40.0F;
    private static final float MAIN_EXPLOSION_POWER = 16.0F;   // TNT is 4.0
    private static final float RING_EXPLOSION_POWER = 7.0F;
    private static final int CHARGE_TIME = 90;             // ticks
    private static final int FIRE_TIME = 20;               // ticks
    private static final int DEEP_THRESHOLD = 10;          // blocks under the surface before Ramiel drills
    private static final double HOVER_DIST = 30.0;
    private static final double HOVER_HEIGHT = 20.0;
    private static final double SPEED = 0.4;

    // ---------- States ----------
    public static final int STATE_IDLE = 0;
    public static final int STATE_CHARGING = 1;
    public static final int STATE_FIRING = 2;
    public static final int STATE_DRILLING = 3;

    private static final EntityDataAccessor<Integer> STATE =
            SynchedEntityData.defineId(RamielEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> MORPH =
            SynchedEntityData.defineId(RamielEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DRILL =
            SynchedEntityData.defineId(RamielEntity.class, EntityDataSerializers.FLOAT);

    private final ServerBossEvent bossEvent = new ServerBossEvent(
            Component.translatable("entity.ramiel.ramiel"),
            BossEvent.BossBarColor.BLUE, BossEvent.BossBarOverlay.PROGRESS);

    // client-side render interpolation
    public float morphO, morphC, drillO, drillC, spinO, spinC;

    // server-side AI memory
    private Player target;
    private int chargeTicks, fireTicks, cooldown = 60;
    private Vec3 beamTarget, beamEnd;

    public RamielEntity(EntityType<? extends Monster> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.xpReward = 500;
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createRamielAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 600.0)
                .add(Attributes.ARMOR, 20.0)
                .add(Attributes.ARMOR_TOUGHNESS, 10.0)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 160.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STATE, STATE_IDLE);
        builder.define(MORPH, 0.0F);
        builder.define(DRILL, 0.0F);
    }

    public int getRamielState() { return this.entityData.get(STATE); }
    public float getMorph() { return this.entityData.get(MORPH); }
    public float getDrill() { return this.entityData.get(DRILL); }

    private void setRamielState(int s) { if (getRamielState() != s) this.entityData.set(STATE, s); }
    private void setMorph(float v) { if (v != getMorph()) this.entityData.set(MORPH, v); }
    private void setDrill(float v) { if (v != getDrill()) this.entityData.set(DRILL, v); }

    /** Y of the lowest visible point (the drill tip when drilling). */
    private double tipY() { return getY() - DRILL_EXT * getDrill(); }

    private static float approach(float cur, float tgt, float step) {
        return cur < tgt ? Math.min(cur + step, tgt) : Math.max(cur - step, tgt);
    }

    private int surfaceAt(double x, double z) {
        return level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
    }

    // =====================================================================
    // Ticking
    // =====================================================================

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            morphO = morphC; drillO = drillC; spinO = spinC;
            morphC = getMorph(); drillC = getDrill();
            spinC += 1.2F + 6.0F * morphC + 14.0F * drillC;
        }
    }

    @Override
    public void travel(Vec3 travelVector) {
        // movement is handled manually in customServerAiStep
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        ServerLevel sl = (ServerLevel) level();
        bossEvent.setProgress(getHealth() / getMaxHealth());

        if (target == null || !target.isAlive() || tickCount % 20 == 0) {
            target = sl.getNearestPlayer(getX(), getY() + R, getZ(), TARGET_RANGE,
                    e -> e.isAlive() && !e.isSpectator());
        }

        int st = getRamielState();
        float mT = (st == STATE_CHARGING || st == STATE_FIRING) ? 1.0F : 0.0F;
        float dT = (st == STATE_DRILLING) ? 1.0F : 0.0F;
        setMorph(approach(getMorph(), mT, 0.04F));
        setDrill(approach(getDrill(), dT, 0.04F));

        if (target == null) {
            if (st != STATE_IDLE) setRamielState(STATE_IDLE);
            return;
        }
        Player t = target;
        boolean deep = isTooDeep(t, st == STATE_DRILLING);

        if (st == STATE_DRILLING) {
            if (deep) {
                drillTick(sl, t);
                return;
            }
            setRamielState(STATE_IDLE);
            cooldown = 40;
            st = STATE_IDLE;
        } else if (deep && st != STATE_FIRING) {
            setRamielState(STATE_DRILLING);
            chargeTicks = 0;
            beamTarget = null;
            sl.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 20.0F, 0.5F);
            return;
        }

        switch (st) {
            case STATE_CHARGING -> chargeTick(sl, t);
            case STATE_FIRING -> firingTick(sl);
            default -> hoverTick(sl, t);
        }
    }

    private boolean isTooDeep(Player p, boolean alreadyDrilling) {
        int depth = surfaceAt(p.getX(), p.getZ()) - p.getBlockY();
        return depth >= (alreadyDrilling ? 5 : DEEP_THRESHOLD);
    }

    // ---------- Hovering ----------
    private void hoverTick(ServerLevel sl, Player t) {
        if (cooldown > 0) cooldown--;

        double dx = t.getX() - getX(), dz = t.getZ() - getZ();
        double h = Math.sqrt(dx * dx + dz * dz);
        double vx = 0, vz = 0;
        if (h > HOVER_DIST + 6) {
            double s = Math.min(SPEED, h - HOVER_DIST);
            vx = dx / h * s; vz = dz / h * s;
        } else if (h < HOVER_DIST - 12 && h > 1e-3) {
            vx = -dx / h * SPEED * 0.5; vz = -dz / h * SPEED * 0.5;
        }
        double desiredTip = Math.max(t.getY() + HOVER_HEIGHT, surfaceAt(getX(), getZ()) + HOVER_HEIGHT * 0.6);
        double vy = Mth.clamp(desiredTip - tipY(), -0.5, 0.5);
        setPos(getX() + vx, getY() + vy, getZ() + vz);

        if (cooldown <= 0 && h < BEAM_RANGE - 20 && getMorph() < 0.1F && getDrill() < 0.1F) {
            setRamielState(STATE_CHARGING);
            chargeTicks = 0;
            beamTarget = null;
        }
    }

    // ---------- Charging / firing ----------
    private void chargeTick(ServerLevel sl, Player t) {
        chargeTicks++;
        Vec3 origin = position().add(0, R, 0);

        if (chargeTicks == 1) {
            sl.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BEACON_ACTIVATE, SoundSource.HOSTILE, 30.0F, 0.5F);
        }
        if (chargeTicks == CHARGE_TIME - 30) {
            // lock on - the player gets ~1.5 s to run
            beamTarget = t.position().add(0, t.getBbHeight() * 0.5, 0);
            sl.playSound(null, origin.x, origin.y, origin.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 30.0F, 0.6F);
        }
        if (chargeTicks % 2 == 0) {
            fx(sl, ParticleTypes.END_ROD, origin.x, origin.y, origin.z, 10, 6, 6, 6, 0.15);
        }
        if (beamTarget != null && chargeTicks % 3 == 0) {
            Vec3 dir = beamTarget.subtract(origin);
            double len = Math.min(dir.length(), BEAM_RANGE);
            dir = dir.normalize();
            for (double d = 0; d < len; d += 4) {
                Vec3 p = origin.add(dir.scale(d));
                fx(sl, ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 1, 0.3, 0.3, 0.3, 0.0);
            }
        }
        if (chargeTicks >= CHARGE_TIME) {
            setRamielState(STATE_FIRING);
            fireTicks = 0;
            fireBeam(sl);
        }
    }

    private void fireBeam(ServerLevel sl) {
        Vec3 origin = position().add(0, R, 0);
        Vec3 aim = beamTarget != null ? beamTarget : origin.add(0, -1, 0);
        Vec3 dir = aim.subtract(origin).normalize();
        Vec3 end = origin.add(dir.scale(BEAM_RANGE));

        BlockHitResult hit = sl.clip(new ClipContext(origin, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        beamEnd = hit.getLocation();

        sl.playSound(null, origin.x, origin.y, origin.z, SoundEvents.LIGHTNING_BOLT_THUNDER, SoundSource.HOSTILE, 40.0F, 0.5F);
        sl.playSound(null, beamEnd.x, beamEnd.y, beamEnd.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 40.0F, 0.4F);

        // damage everything along the beam
        DamageSource ds = damageSources().mobAttack(this);
        Set<LivingEntity> hitSet = new HashSet<>();
        double len = origin.distanceTo(beamEnd);
        for (double d = 0; d <= len; d += 3) {
            Vec3 p = origin.add(dir.scale(d));
            for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, new AABB(p, p).inflate(4), e -> e != this)) {
                if (hitSet.add(le)) le.hurt(ds, BEAM_DAMAGE);
            }
        }

        // giant explosions (respect the mobGriefing gamerule via ExplosionInteraction.MOB)
        sl.explode(this, beamEnd.x, beamEnd.y, beamEnd.z, MAIN_EXPLOSION_POWER, Level.ExplosionInteraction.MOB);
        double off = random.nextDouble() * Math.PI;
        for (int i = 0; i < 4; i++) {
            double a = off + i * Math.PI / 2.0;
            sl.explode(this, beamEnd.x + Math.cos(a) * 14, beamEnd.y + 2, beamEnd.z + Math.sin(a) * 14,
                    RING_EXPLOSION_POWER, Level.ExplosionInteraction.MOB);
        }
        fx(sl, ParticleTypes.FLASH, beamEnd.x, beamEnd.y + 2, beamEnd.z, 3, 4, 2, 4, 0);
        fx(sl, ParticleTypes.EXPLOSION_EMITTER, beamEnd.x, beamEnd.y + 2, beamEnd.z, 6, 8, 3, 8, 0);
    }

    private void firingTick(ServerLevel sl) {
        fireTicks++;
        if (beamEnd != null) {
            Vec3 origin = position().add(0, R, 0);
            Vec3 dir = beamEnd.subtract(origin);
            double len = dir.length();
            dir = dir.normalize();
            for (double d = 0; d < len; d += 3) {
                Vec3 p = origin.add(dir.scale(d));
                fx(sl, ParticleTypes.END_ROD, p.x, p.y, p.z, 2, 0.8, 0.8, 0.8, 0.02);
            }
        }
        if (fireTicks >= FIRE_TIME) {
            setRamielState(STATE_IDLE);
            cooldown = 200 + random.nextInt(100);
            beamTarget = null;
            beamEnd = null;
        }
    }

    // ---------- Drilling ----------
    private void drillTick(ServerLevel sl, Player t) {
        double tip = tipY();
        double dx = t.getX() - getX(), dz = t.getZ() - getZ();
        double h = Math.sqrt(dx * dx + dz * dz);
        double vx = 0, vy = 0, vz = 0;

        if (getDrill() >= 0.8F) {
            boolean underground = tip < surfaceAt(getX(), getZ()) - 2;
            if (h > 4.0 && !(underground && h < 40)) {
                // cruise over to the player's column
                double s = Math.min(0.9, h);
                vx = dx / h * s; vz = dz / h * s;
                int gs = Math.max(surfaceAt(getX(), getZ()), surfaceAt(t.getX(), t.getZ()));
                vy = Mth.clamp((gs + 8) - tip, -0.6, 0.6);
            } else if (h > 4.0) {
                // already underground: tunnel straight towards the player
                double s = Math.min(0.5, h);
                vx = dx / h * s; vz = dz / h * s;
                vy = Mth.clamp((t.getY() - 0.5) - tip, -0.4, 0.4);
            } else {
                // drill straight down onto them
                double s = Math.min(0.4, h);
                if (h > 1e-3) { vx = dx / h * s; vz = dz / h * s; }
                vy = Mth.clamp((t.getY() - 0.5) - tip, -0.5, 0.5);
            }
            setPos(getX() + vx, getY() + vy, getZ() + vz);
        }

        double nt = tipY();
        if (getDrill() > 0.5F) {
            carve(sl, getX(), nt + 2.0, getZ(), 3.6);
            carve(sl, getX(), nt + 6.5, getZ(), 3.6);

            if (tickCount % 4 == 0) {
                sl.playSound(null, getX(), nt, getZ(), SoundEvents.GRINDSTONE_USE, SoundSource.HOSTILE, 8.0F, 0.4F);
                sl.playSound(null, getX(), nt, getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 2.0F, 1.5F);
                fx(sl, ParticleTypes.LARGE_SMOKE, getX(), nt + 1, getZ(), 10, 1.8, 1.0, 1.8, 0.05);
                fx(sl, ParticleTypes.ELECTRIC_SPARK, getX(), nt + 1, getZ(), 10, 2.0, 1.0, 2.0, 0.3);
            }
            if (tickCount % 5 == 0) {
                DamageSource ds = damageSources().mobAttack(this);
                AABB box = new AABB(getX() - 5, nt - 1, getZ() - 5, getX() + 5, nt + 8, getZ() + 5);
                for (LivingEntity le : sl.getEntitiesOfClass(LivingEntity.class, box, e -> e != this)) {
                    le.hurt(ds, 10.0F);
                }
            }
        }
    }

    private void carve(ServerLevel sl, double cx, double cy, double cz, double r) {
        if (!sl.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return;
        int ir = (int) Math.ceil(r);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = -ir; x <= ir; x++) {
            for (int y = -ir; y <= ir; y++) {
                for (int z = -ir; z <= ir; z++) {
                    if (x * x + y * y + z * z > r * r) continue;
                    p.set(Mth.floor(cx) + x, Mth.floor(cy) + y, Mth.floor(cz) + z);
                    BlockState bs = sl.getBlockState(p);
                    if (!bs.isAir() && bs.getDestroySpeed(sl, p) >= 0) {
                        sl.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
                    }
                }
            }
        }
    }

    /** Sends particles to every player within 256 blocks (normal sendParticles only reaches ~32). */
    private static void fx(ServerLevel sl, ParticleOptions type, double x, double y, double z,
                           int n, double dx, double dy, double dz, double speed) {
        for (ServerPlayer pl : sl.players()) {
            if (pl.distanceToSqr(x, y, z) < 256.0 * 256.0) {
                sl.sendParticles(pl, type, true, x, y, z, n, dx, dy, dz, speed);
            }
        }
    }

    // =====================================================================
    // Boss behaviour / immunities
    // =====================================================================

    @Override
    public boolean isInvulnerableTo(DamageSource s) {
        return super.isInvulnerableTo(s)
                || s.is(DamageTypeTags.IS_EXPLOSION)
                || s.is(DamageTypeTags.IS_FIRE)
                || s.is(DamageTypeTags.IS_DROWNING)
                || s.is(DamageTypeTags.IS_FALL)
                || s.is(DamageTypes.IN_WALL);
    }

    @Override public boolean canBeAffected(MobEffectInstance effect) { return false; }
    @Override public void knockback(double strength, double x, double z) { }
    @Override protected void pushEntities() { }
    @Override public boolean isPushable() { return false; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean causeFallDamage(float dist, float mult, DamageSource src) { return false; }
    @Override public boolean removeWhenFarAway(double d) { return false; }
    @Override protected boolean shouldDespawnInPeaceful() { return false; }

    @Override
    public AABB getBoundingBoxForCulling() {
        // the shapeshifted form sticks out of the hitbox
        return getBoundingBox().inflate(14.0);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide) {
            level().explode(this, getX(), getY() + R, getZ(), 12.0F, Level.ExplosionInteraction.MOB);
        }
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossEvent.removePlayer(player);
    }

    @Override
    public void remove(RemovalReason reason) {
        super.remove(reason);
        bossEvent.removeAllPlayers();
    }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.BEACON_AMBIENT; }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return SoundEvents.AMETHYST_BLOCK_RESONATE; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.BEACON_DEACTIVATE; }
    @Override protected float getSoundVolume() { return 6.0F; }
}
