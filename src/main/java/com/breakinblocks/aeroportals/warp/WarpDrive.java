package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.client.WarpSoundPlayer;
import com.breakinblocks.aeroportals.config.WarpDriveConfig;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.portal.TransferResult;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

public final class WarpDrive {
    public static final int ARTIFACT_SLOTS = 9;
    public static final int FUEL_SLOT = 0;
    public static final int RESIDUE_SLOT = 1;
    private static final int ROTATION_GRACE = 5;
    private static final String TAG = "WarpDrive";
    private static final int CHECK_INTERVAL = 20;
    private static final int HOLD_INTERVAL = 40;
    private static final int HOLD_VIEW_WHEN_READY = 1200;
    private static final double FIZZLE_SHARE = 0.25;
    private static final int COILS_SHOWN = 64;
    private static final int COILS_COOL = 80;
    private static final double REFERENCE_RPM = 64.0;

    public enum State {
        IDLE,
        CHARGING,
        READY,
        COUNTDOWN,
        COOLDOWN;

        public boolean active() {
            return this == CHARGING || this == READY || this == COUNTDOWN;
        }
    }

    private record Toll(int slot, DimensionArtifacts.Use use, int amount) {
        static final Toll NONE = new Toll(-1, DimensionArtifacts.Use.KEEP, 0);
    }

    private record Pending(ResourceKey<Level> fromDimension, Vec3 from, ResourceKey<Level> toDimension, Vec3 to, int fuel, int energy, Toll toll) {}

    private final BlockEntity owner;
    private final WarpCoreHolder holder;
    private final WarpTier tier;

    private final ItemStackHandler artifacts = new ItemStackHandler(ARTIFACT_SLOTS) {
        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot < tier.config().artifactSlots.get();
        }

        @Override
        protected void onContentsChanged(int slot) {
            owner.setChanged();
        }
    };
    private final ItemStackHandler fuelSlots = new ItemStackHandler(2) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return slot == FUEL_SLOT && WarpFuelRecipe.unitsFor(owner.getLevel(), stack) > 0;
        }

        @Override
        protected void onContentsChanged(int slot) {
            owner.setChanged();
        }
    };

    private final List<Runnable> stateListeners = new CopyOnWriteArrayList<>();

    private State state = State.IDLE;
    private double progress;
    private int timer;
    private int fuel;
    private int energy;
    private UUID target;
    private UUID pilot;
    private ItemStack display = ItemStack.EMPTY;
    private double stress;
    private WarpSounds.Cue chargeCue;
    private Pending pending;
    private Component notice;
    private boolean arrivalLoaded;
    private Vec3 arrival;
    private BlockPos arrivalBlocker;
    private int clock;
    private int readySince;

    private float spin;
    private float lastSpin;
    private float spinSpeed;
    private float lift;
    private float lastLift;

    private int ticksWithoutRotation;
    private boolean powered;
    private int signal;
    private int countdownCoils;
    private long countdownFuel;
    private double countdownLoad;
    private List<BlockPos> coils = List.of();
    private float heat;
    private float lastHeat;

    public WarpDrive(BlockEntity owner, WarpCoreHolder holder, WarpTier tier) {
        this.owner = owner;
        this.holder = holder;
        this.tier = tier;
    }

    public WarpTier tier() {
        return this.tier;
    }

    public State state() {
        return this.state;
    }

    public double progress() {
        return this.progress;
    }

    public int fuel() {
        return this.fuel;
    }

    public int energy() {
        return this.energy;
    }

    public UUID target() {
        return this.target;
    }

    public ItemStack display() {
        return this.display;
    }

    public Component notice() {
        return this.notice;
    }

    public ItemStackHandler artifacts() {
        return this.artifacts;
    }

    public ItemStackHandler fuelSlots() {
        return this.fuelSlots;
    }

    public List<BlockPos> coils() {
        return this.coils;
    }

    public int signal() {
        return switch (this.state) {
            case CHARGING -> 1 + (int) (this.progress * 13);
            case READY, COUNTDOWN -> 15;
            default -> 0;
        };
    }

    public WarpSounds.Cue chargeCue() {
        return this.chargeCue;
    }

    public BlockEntity owner() {
        return this.owner;
    }

    private ServerLevel level() {
        return (ServerLevel) this.owner.getLevel();
    }

    public boolean isLive() {
        return !this.owner.isRemoved() && this.owner.getLevel() instanceof ServerLevel level
                && level.getBlockEntity(this.owner.getBlockPos()) == this.owner
                && WarpStructure.isFormed(level.getBlockState(this.owner.getBlockPos()));
    }

    private boolean needsRotation() {
        return this.holder.usesRotation() && this.tier.config().rotationEnabled.get();
    }

    private boolean hasRotation() {
        return !needsRotation() || Math.abs(this.holder.rotationSpeed()) >= this.tier.config().minRpm.get();
    }

    public double stressPerRpm() {
        return this.state.active() && needsRotation() ? this.stress : 0;
    }

    public void tick() {
        Level level = this.owner.getLevel();
        if (level == null) return;
        if (level.isClientSide) {
            clientTick();
            return;
        }
        this.clock++;
        if (this.clock % CHECK_INTERVAL == 0 && WarpStructure.isFormed(this.owner.getBlockState())
                && !WarpStructure.intact(level, this.owner.getBlockPos())) {
            WarpStructure.unform(level(), this.owner.getBlockPos());
            return;
        }
        if (this.pending != null && !WarpJumps.isMoving()) settleByLocation();
        burnFuelItem();
        switch (this.state) {
            case CHARGING, READY -> tickCharge();
            case COUNTDOWN -> tickCountdown();
            case COOLDOWN -> {
                if (--this.timer <= 0) setState(State.IDLE);
                else if (this.timer % CHECK_INTERVAL == 0) this.owner.setChanged();
            }
            default -> {}
        }
        if (signal() != this.signal) {
            this.signal = signal();
            WarpStructure.updateComparators(level, this.owner.getBlockPos());
        }
    }

    void onRedstone() {
        boolean now = WarpStructure.hasSignal(this.owner.getLevel(), this.owner.getBlockPos());
        if (now == this.powered) return;
        this.powered = now;
        this.owner.setChanged();
        if (now && this.state == State.READY) jump();
    }

    private WarpTrip.Plan plan() {
        return WarpTrip.plan(level(), this.owner.getBlockPos(), this.tier, this.target, this.pilot);
    }

    private static Component overweight(WarpTrip trip) {
        return Component.translatable("message.aeroportals.drive.too_heavy", Math.round(trip.mass()), Math.round(trip.massLimit()));
    }

    private Optional<DimensionArtifacts.Choice> artifactFor(WarpTrip trip) {
        return DimensionArtifacts.choose(trip.artifacts(), this.artifacts, this.tier.config().artifactSlots.get());
    }

    private boolean lacksArtifact(WarpTrip trip) {
        return !trip.artifacts().isEmpty() && artifactFor(trip).isEmpty();
    }

    private static Component artifactNames(WarpTrip trip) {
        List<Component> names = new ArrayList<>();
        for (DimensionArtifacts.Rule rule : trip.artifacts()) {
            ItemStack[] items = rule.artifact().getItems();
            if (items.length > 0 && names.stream().noneMatch(items[0].getHoverName()::equals)) names.add(items[0].getHoverName());
        }
        return ComponentUtils.formatList(names, Component.translatable("gui.aeroportals.drive.or"));
    }

    private void showArtifact(WarpTrip trip) {
        this.display = trip.artifacts().isEmpty() ? new ItemStack(this.tier.config().displayItem())
                : artifactFor(trip).map(choice -> this.artifacts.getStackInSlot(choice.slot()).copy()).orElse(ItemStack.EMPTY);
    }

    private Component shortage(WarpTrip trip) {
        if (trip.tooHeavy()) return overweight(trip);
        if (lacksArtifact(trip)) {
            return Component.translatable("message.aeroportals.drive.need_artifact", artifactNames(trip),
                    WarpTrip.dimensionName(trip.destination().dimension()));
        }
        if (this.fuel < trip.fuel()) return Component.translatable("message.aeroportals.drive.need_fuel", this.fuel, trip.fuel());
        if (this.energy < trip.energy()) return Component.translatable("message.aeroportals.drive.need_energy", this.energy, trip.energy());
        return null;
    }

    private void tickCharge() {
        if (this.clock % CHECK_INTERVAL == 0) {
            WarpTrip.Plan plan = plan();
            if (plan.trip() == null) {
                stop(plan.problem());
                return;
            }
            if (plan.trip().tooHeavy()) {
                stop(overweight(plan.trip()));
                return;
            }
            if (otherDriveActive(plan.trip().group())) {
                stop(Component.translatable("message.aeroportals.drive.other_drive"));
                return;
            }
            updateStress(plan.trip());
            showArtifact(plan.trip());
            showCoils(plan.trip());
            if (this.clock % HOLD_INTERVAL == 0) {
                if (this.state == State.CHARGING || this.clock - this.readySince < HOLD_VIEW_WHEN_READY) holdArrival(plan.trip());
                else plan.trip().holdArrivalChunks();
            }
            checkArrival(plan.trip());
            this.holder.syncDrive();
        }
        if (this.state != State.CHARGING) return;
        if (hasRotation()) {
            double speed = needsRotation() ? Math.abs(this.holder.rotationSpeed()) / REFERENCE_RPM : 1.0;
            this.progress = Math.min(1.0, this.progress + speed / this.tier.config().chargeTicks.get());
            this.owner.setChanged();
        }
        if (this.progress >= 1.0 && this.arrival != null) {
            setState(State.READY);
            this.readySince = this.clock;
            play(plan().trip(), WarpSounds.Phase.READY);
            tellRiders(Component.translatable("message.aeroportals.drive.ready"));
        }
    }

    private void tickCountdown() {
        this.ticksWithoutRotation = hasRotation() ? 0 : this.ticksWithoutRotation + 1;
        if (this.ticksWithoutRotation > ROTATION_GRACE) {
            fail(Component.translatable("message.aeroportals.drive.lost_power"));
            return;
        }
        if (this.timer % 20 == 0 && this.timer > 0) {
            WarpTrip.Plan plan = plan();
            if (plan.trip() == null) {
                backToReady(plan.problem());
                return;
            }
            if (stoppedByWeight(plan.trip())) return;
            if (otherDriveActive(plan.trip().group())) {
                backToReady(Component.translatable("message.aeroportals.drive.other_drive"));
                return;
            }
            holdArrival(plan.trip());
            play(plan.trip(), WarpSounds.Phase.COUNTDOWN);
            tellRiders(Component.translatable("message.aeroportals.drive.countdown", this.timer / 20));
        }
        if (this.timer-- <= 0) WarpJumps.queue(this);
    }

    private boolean stoppedByWeight(WarpTrip trip) {
        if (!trip.tooHeavy()) return false;
        if (trip.coils().size() < this.countdownCoils) fail(Component.translatable("message.aeroportals.drive.lost_coil"));
        else backToReady(overweight(trip));
        return true;
    }

    private void showCoils(WarpTrip trip) {
        BlockPos core = this.owner.getBlockPos();
        this.coils = trip.coils().stream().limit(COILS_SHOWN).map(coil -> coil.subtract(core)).toList();
    }

    private static void holdArrival(WarpTrip trip) {
        trip.holdArrivalChunks();
        WarpEffects.holdViewChunks(trip);
    }

    private void checkArrival(WarpTrip trip) {
        WarpTrip.Arrival found = trip.findArrival();
        this.arrivalLoaded = found.loaded();
        this.arrival = found.position();
        this.arrivalBlocker = found.blocker();
    }

    private void updateStress(WarpTrip trip) {
        if (Math.abs(trip.stress() - this.stress) < 0.01) return;
        this.stress = trip.stress();
        this.holder.rotationDemandChanged();
    }

    private void play(WarpTrip trip, WarpSounds.Phase phase) {
        if (trip == null) return;
        Vec3 at = trip.ship().logicalPose().transformPosition(this.owner.getBlockPos().getBottomCenter().add(0, 1, 0));
        WarpEffects.play(trip.source(), at, trip.look().sounds(), phase);
    }

    public void select(ServerPlayer player, UUID beacon) {
        if (this.state.active()) return;
        WarpBeacons.Beacon found = WarpTrip.findTarget(level(), this.tier, beacon);
        if (found == null || !found.usableBy(player.getUUID())) return;
        choose(beacon, player.getUUID());
    }

    public Component selectPublic(UUID beacon) {
        if (this.state.active()) return Component.translatable("message.aeroportals.drive.already_running");
        WarpBeacons.Beacon found = WarpTrip.findTarget(level(), this.tier, beacon);
        if (found == null || !found.open()) return Component.translatable("message.aeroportals.drive.beacon_gone");
        choose(beacon, null);
        return null;
    }

    private void choose(UUID beacon, UUID player) {
        this.target = beacon;
        this.arrival = null;
        this.arrivalBlocker = null;
        this.arrivalLoaded = false;
        this.pilot = player;
        this.notice = null;
        this.owner.setChanged();
    }

    public void charge(ServerPlayer player) {
        if (this.state != State.IDLE || !isLive()) return;
        this.pilot = player.getUUID();
        charge();
    }

    public void charge() {
        if (this.state != State.IDLE || !isLive()) return;
        WarpTrip.Plan plan = plan();
        Component problem = plan.problem();
        if (problem == null) problem = shortage(plan.trip());
        if (problem == null && otherDriveActive(plan.trip().group())) {
            problem = Component.translatable("message.aeroportals.drive.other_drive");
        }
        this.notice = problem;
        if (problem != null) return;
        this.progress = 0;
        this.arrival = null;
        this.arrivalBlocker = null;
        this.arrivalLoaded = false;
        this.stress = plan.trip().stress();
        this.chargeCue = WarpSounds.find(plan.trip().look().sounds(), WarpSounds.Phase.CHARGE_LOOP).orElse(null);
        showArtifact(plan.trip());
        showCoils(plan.trip());
        holdArrival(plan.trip());
        setState(State.CHARGING);
    }

    private boolean otherDriveActive(List<ServerSubLevel> group) {
        for (ServerSubLevel ship : group) {
            for (var chunk : ship.getPlot().getLoadedChunks()) {
                for (BlockEntity be : chunk.getChunk().getBlockEntities().values()) {
                    if (be != this.owner && be instanceof WarpCoreHolder other && other.drive().state.active()) return true;
                }
            }
        }
        return false;
    }

    public void jump(ServerPlayer player) {
        if (this.state != State.READY || !isLive()) return;
        WarpBeacons.Beacon beacon = this.target == null ? null : WarpTrip.findTarget(level(), this.tier, this.target);
        if (beacon != null && !beacon.usableBy(player.getUUID())) {
            player.displayClientMessage(Component.translatable("message.aeroportals.drive.beacon_private").withStyle(ChatFormatting.RED), true);
            return;
        }
        jump();
    }

    public void jump() {
        if (this.state != State.READY || !isLive() || stoppedByDamage()) return;
        WarpTrip.Plan plan = plan();
        Component problem = plan.problem();
        if (problem == null) problem = shortage(plan.trip());
        if (problem == null && !hasRotation()) problem = Component.translatable("message.aeroportals.drive.need_rotation");
        if (problem == null && otherDriveActive(plan.trip().group())) problem = Component.translatable("message.aeroportals.drive.other_drive");
        this.notice = problem;
        if (problem != null) return;
        this.timer = this.tier.config().countdownTicks.get();
        this.ticksWithoutRotation = 0;
        this.countdownCoils = plan.trip().coils().size();
        this.countdownFuel = plan.trip().fuel();
        this.countdownLoad = plan.trip().load();
        showArtifact(plan.trip());
        setState(State.COUNTDOWN);
        tellBeacon(WarpBeaconBlockEntity.Traffic.INCOMING);
        if (this.arrival != null) {
            WarpTrip trip = plan.trip();
            WarpEffects.begin(trip, this.arrival, this.owner.getBlockState().getValue(WarpCoreBlock.FACING), this.timer, trip.look(), this::mayKnowTarget);
        }
    }

    public void cancel() {
        if (this.state == State.COUNTDOWN) backToReady(Component.translatable("message.aeroportals.drive.cancelled"));
        else if (this.state.active()) stop(null);
    }

    void performJump() {
        if (this.state != State.COUNTDOWN || !isLive() || stoppedByDamage()) return;
        WarpTrip.Plan plan = plan();
        if (plan.trip() == null) {
            backToReady(plan.problem());
            return;
        }
        WarpTrip trip = plan.trip();
        if (stoppedByWeight(trip)) return;
        Component shortage = shortage(trip);
        if (shortage != null) {
            backToReady(shortage);
            return;
        }
        if (otherDriveActive(trip.group())) {
            backToReady(Component.translatable("message.aeroportals.drive.other_drive"));
            return;
        }
        checkArrival(trip);
        if (this.arrival == null) {
            backToReady(this.arrivalLoaded ? Component.translatable("message.aeroportals.drive.arrival_blocked_private") : arrivalStatus());
            return;
        }
        var pose = trip.ship().logicalPose().position();
        this.pending = new Pending(trip.source().dimension(), new Vec3(pose.x(), pose.y(), pose.z()),
                trip.destination().dimension(), this.arrival, (int) trip.fuel(), (int) trip.energy(),
                artifactFor(trip).map(choice -> new Toll(choice.slot(), choice.rule().use(), choice.rule().amount())).orElse(Toll.NONE));
        this.state = State.READY;
        this.owner.setChanged();
        WarpJumps.move(this, trip, this.arrival);
    }

    private boolean stoppedByDamage() {
        if (WarpStructure.intact(level(), this.owner.getBlockPos())) return false;
        WarpStructure.unform(level(), this.owner.getBlockPos());
        return true;
    }

    void redirect(Vec3 destination) {
        if (this.pending == null || this.pending.to().equals(destination)) return;
        this.pending = new Pending(this.pending.fromDimension(), this.pending.from(), this.pending.toDimension(), destination,
                this.pending.fuel(), this.pending.energy(), this.pending.toll());
        this.owner.setChanged();
    }

    void finishJump(TransferResult result) {
        if (result.moved()) {
            Vec3 arrivedAt = this.pending.to();
            pay();
            tellBeacon(WarpBeaconBlockEntity.Traffic.ARRIVED);
            ServerSubLevel ship = WarpTrip.shipAt(level(), this.owner.getBlockPos());
            if (ship != null) WarpEffects.arrive(ship.getUniqueId(), arrivedAt);
            return;
        }
        this.pending = null;
        Component reason = switch (result.status()) {
            case CANCELLED -> result.reason() == null
                    ? Component.translatable("message.aeroportals.drive.stopped")
                    : Component.literal(result.reason());
            case BLOCKED -> Component.translatable("message.aeroportals.drive.arrival_blocked_private");
            case REJECTED, ON_COOLDOWN -> Component.translatable("message.aeroportals.drive.rejected");
            default -> Component.translatable("message.aeroportals.drive.failed");
        };
        backToReady(reason);
    }

    private void pay() {
        this.fuel = Math.max(0, this.fuel - this.pending.fuel());
        this.energy = Math.max(0, this.energy - this.pending.energy());
        payArtifact(this.pending.toll());
        this.pending = null;
        this.progress = 0;
        this.notice = null;
        this.timer = this.tier.config().cooldownTicks.get();
        setState(this.timer > 0 ? State.COOLDOWN : State.IDLE);
    }

    private void payArtifact(Toll toll) {
        if (toll.slot() < 0 || toll.slot() >= this.artifacts.getSlots()) return;
        ItemStack stack = this.artifacts.getStackInSlot(toll.slot()).copy();
        switch (toll.use()) {
            case DAMAGE -> stack.hurtAndBreak(toll.amount(), level(), null, item -> {});
            case CONSUME -> stack.shrink(1);
            default -> {}
        }
        this.artifacts.setStackInSlot(toll.slot(), stack);
    }

    private void settleByLocation() {
        ServerSubLevel ship = WarpTrip.shipAt(level(), this.owner.getBlockPos());
        boolean arrived = false;
        if (ship != null && level().dimension().equals(this.pending.toDimension())) {
            var pose = ship.logicalPose().position();
            Vec3 now = new Vec3(pose.x(), pose.y(), pose.z());
            arrived = !this.pending.fromDimension().equals(this.pending.toDimension())
                    || now.distanceToSqr(this.pending.to()) < now.distanceToSqr(this.pending.from());
        }
        AeroPortals.LOGGER.info("[AeroPortals] warp drive at {} had an unfinished trip, ship {}",
                this.owner.getBlockPos(), arrived ? "had arrived, cost taken" : "had not left, cost dropped");
        if (arrived) {
            pay();
        } else {
            this.pending = null;
            this.owner.setChanged();
        }
    }

    private void tellBeacon(WarpBeaconBlockEntity.Traffic traffic) {
        WarpBeacons.Beacon beacon = WarpBeacons.get(level().getServer()).find(this.target);
        ServerLevel there = beacon == null ? null : level().getServer().getLevel(beacon.dimension());
        ServerSubLevel ship = WarpTrip.shipAt(level(), this.owner.getBlockPos());
        if (there == null || ship == null || !there.isLoaded(beacon.pos())) return;
        if (there.getBlockEntity(beacon.pos()) instanceof WarpBeaconBlockEntity block) {
            block.report(traffic, ship.getUniqueId(), ship.getName(), this.timer / 20.0);
        }
    }

    private void closePortal() {
        tellBeacon(WarpBeaconBlockEntity.Traffic.CANCELLED);
        ServerSubLevel ship = WarpTrip.shipAt(level(), this.owner.getBlockPos());
        if (ship != null) WarpEffects.cancel(ship.getUniqueId());
    }

    private void backToReady(Component reason) {
        closePortal();
        this.notice = reason;
        setState(State.READY);
        tellRiders(reason.copy().withStyle(ChatFormatting.RED));
    }

    private void fail(Component reason) {
        if (this.tier.config().failureMode.get() == WarpDriveConfig.FailureMode.NONE) {
            backToReady(reason);
            return;
        }
        play(plan().trip(), WarpSounds.Phase.FIZZLE);
        closePortal();
        payForFailure();
        this.notice = reason;
        this.progress = 0;
        this.timer = this.tier.config().cooldownTicks.get();
        tellRiders(reason.copy().withStyle(ChatFormatting.RED));
        setState(this.timer > 0 ? State.COOLDOWN : State.IDLE);
    }

    private void payForFailure() {
        this.fuel = Math.max(0, this.fuel - (int) Math.ceil(this.countdownFuel * FIZZLE_SHARE));
        if (this.tier.config().failureMode.get() != WarpDriveConfig.FailureMode.EXPLODE) return;
        ServerLevel level = level();
        ServerSubLevel ship = WarpTrip.shipAt(level, this.owner.getBlockPos());
        if (ship == null) return;
        Vec3 centre = ship.logicalPose().transformPosition(this.owner.getBlockPos().getBottomCenter().add(0, 2.5, 0));
        WarpJumps.explode(level, centre, (float) Math.min(12.0, 2.0 + 1.5 * Math.sqrt(this.countdownLoad)));
    }

    void onBroken() {
        if (this.state != State.COUNTDOWN) return;
        closePortal();
        if (this.tier.config().failureMode.get() != WarpDriveConfig.FailureMode.NONE) payForFailure();
        tellRiders(Component.translatable("message.aeroportals.drive.broken").withStyle(ChatFormatting.RED));
        this.state = State.IDLE;
        this.progress = 0;
    }

    private void stop(Component reason) {
        if (this.state == State.COUNTDOWN) closePortal();
        this.notice = reason;
        if (reason != null) tellRiders(reason.copy().withStyle(ChatFormatting.RED));
        this.progress = 0;
        setState(State.IDLE);
    }

    void onUnformed() {
        Component broken = Component.translatable("message.aeroportals.drive.broken");
        if (this.state == State.COUNTDOWN && this.tier.config().failureMode.get() != WarpDriveConfig.FailureMode.NONE) fail(broken);
        else if (this.state.active()) stop(broken);
    }

    private void setState(State next) {
        this.state = next;
        if (!next.active()) this.display = ItemStack.EMPTY;
        if (next == State.IDLE) this.coils = List.of();
        if (!next.active()) this.chargeCue = null;
        this.owner.setChanged();
        BlockState block = this.owner.getBlockState();
        if (this.owner.getLevel() instanceof ServerLevel level && block.getValue(WarpCoreBlock.FORMED)
                && block.getValue(WarpCoreBlock.ACTIVE) != next.active()) {
            level.setBlock(this.owner.getBlockPos(), block.setValue(WarpCoreBlock.ACTIVE, next.active()), 3);
        }
        this.holder.rotationDemandChanged();
        this.holder.syncDrive();
        this.stateListeners.forEach(Runnable::run);
    }

    public void addStateListener(Runnable listener) {
        this.stateListeners.add(listener);
    }

    public void removeStateListener(Runnable listener) {
        this.stateListeners.remove(listener);
    }

    public WarpBeacons.Beacon targetBeacon() {
        return this.target == null ? null : WarpTrip.findTarget(level(), this.tier, this.target);
    }

    public Component publicNotice() {
        if (this.notice == null || this.target == null) return this.notice;
        WarpBeacons.Beacon beacon = targetBeacon();
        return beacon != null && beacon.open() ? this.notice : withoutDetails(this.notice);
    }

    public WarpTrip.Plan publicPlan() {
        WarpBeacons.Beacon beacon = targetBeacon();
        return beacon != null && !beacon.open() ? WarpTrip.Plan.refuse("beacon_private") : plan();
    }

    public Component missingFor(WarpTrip trip) {
        Component missing = shortage(trip);
        if (missing != null) return missing;
        return hasRotation() ? null : Component.translatable("message.aeroportals.drive.need_rotation");
    }

    public String arrivalState() {
        return this.arrival != null ? "clear" : this.arrivalLoaded ? "blocked" : "loading";
    }

    public int secondsLeft() {
        return this.state == State.COUNTDOWN || this.state == State.COOLDOWN ? (int) Math.ceil(Math.max(0, this.timer) / 20.0) : 0;
    }

    public boolean rotationRequired() {
        return needsRotation();
    }

    public float rotationSpeed() {
        return Math.abs(this.holder.rotationSpeed());
    }

    private void tellRiders(Component message) {
        ServerSubLevel ship = WarpTrip.shipAt(level(), this.owner.getBlockPos());
        if (ship == null) return;
        for (ServerPlayer rider : PortalTeleport.ridersOfChain(level(), PortalTeleport.transferGroup(level(), ship))) {
            rider.displayClientMessage(mayKnowTarget(rider) ? message : withoutDetails(message), true);
        }
    }

    private boolean mayKnowTarget(ServerPlayer player) {
        if (this.target == null) return true;
        WarpBeacons.Beacon beacon = WarpTrip.findTarget(level(), this.tier, this.target);
        return beacon != null && beacon.usableBy(player.getUUID());
    }

    private static Component withoutDetails(Component message) {
        if (message.getContents() instanceof TranslatableContents text
                && (text.getKey().startsWith("message.aeroportals.") || text.getKey().startsWith("gui.aeroportals."))) return message;
        return Component.translatable("message.aeroportals.drive.stopped").withStyle(ChatFormatting.RED);
    }

    private void burnFuelItem() {
        ItemStack stack = this.fuelSlots.getStackInSlot(FUEL_SLOT);
        if (stack.isEmpty()) return;
        int units = WarpFuelRecipe.unitsFor(this.owner.getLevel(), stack);
        if (units <= 0 || this.fuel + (long) units > this.tier.config().fuelCapacity.get()) return;
        ItemStack residue = stack.getCraftingRemainingItem();
        if (!residue.isEmpty()) {
            ItemStack held = this.fuelSlots.getStackInSlot(RESIDUE_SLOT);
            if (!held.isEmpty() && (!ItemStack.isSameItemSameComponents(held, residue)
                    || held.getCount() + residue.getCount() > held.getMaxStackSize())) return;
            this.fuelSlots.setStackInSlot(RESIDUE_SLOT, held.isEmpty() ? residue.copy() : held.copyWithCount(held.getCount() + residue.getCount()));
        }
        this.fuelSlots.setStackInSlot(FUEL_SLOT, stack.copyWithCount(stack.getCount() - 1));
        this.fuel += units;
        this.owner.setChanged();
    }

    public DriveStatus status(ServerPlayer viewer) {
        WarpDriveConfig config = this.tier.config();
        List<DriveStatus.Row> rows = new ArrayList<>();
        UUID planPilot = this.pilot;
        if (this.pilot == null) this.pilot = viewer.getUUID();
        WarpTrip.Plan plan = plan();
        this.pilot = planPilot;
        boolean mayKnow = mayKnowTarget(viewer);
        WarpTrip trip = mayKnow ? plan.trip() : null;
        if (!mayKnow) plan = WarpTrip.Plan.refuse(WarpTrip.findTarget(level(), this.tier, this.target) == null ? "beacon_gone" : "beacon_private");
        rows.add(trip == null
                ? new DriveStatus.Row(plan.problem(), false)
                : new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.trip", Math.round(trip.distance()),
                        WarpTrip.dimensionName(trip.destination().dimension())), true));
        if (needsRotation()) {
            rows.add(new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.rotation",
                    Math.round(Math.abs(this.holder.rotationSpeed())), Math.round(config.minRpm.get())), hasRotation()));
        }
        if (config.coilsEnabled.get() && trip != null) {
            rows.add(new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.mass",
                    Math.round(trip.mass()), Math.round(trip.massLimit()), trip.coils().size()), !trip.tooHeavy()));
        }
        if (trip != null && !trip.artifacts().isEmpty()) {
            rows.add(new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.artifact", artifactNames(trip)), !lacksArtifact(trip)));
        }
        if (trip != null && (config.fuelEnabled.get() || trip.fuel() > 0)) {
            rows.add(new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.fuel_cost", trip.fuel()), this.fuel >= trip.fuel()));
        }
        if (trip != null && (config.feEnabled.get() || trip.energy() > 0)) {
            rows.add(new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.energy_cost", trip.energy()), this.energy >= trip.energy()));
        }
        if (mayKnow && (this.state == State.CHARGING || this.state == State.READY)) {
            rows.add(new DriveStatus.Row(arrivalStatus(), this.arrival != null));
        }
        return new DriveStatus(this.state, (float) this.progress, this.timer,
                this.fuel, config.fuelEnabled.get() ? config.fuelCapacity.get() : -1,
                this.energy, config.feEnabled.get() ? config.feCapacity.get() : -1,
                config.artifactSlots.get(), Optional.ofNullable(this.target),
                Optional.ofNullable(this.notice).map(text -> mayKnow ? text : withoutDetails(text)),
                rows, destinations(viewer));
    }

    private List<WarpBeacons.Beacon> destinations(ServerPlayer viewer) {
        List<WarpBeacons.Beacon> all = new ArrayList<>(WarpBeacons.get(viewer.server).usableBy(viewer.getUUID()));
        all.addAll(WarpTrip.unmarkedDestinations(level(), this.tier));
        return all;
    }

    private Component arrivalStatus() {
        if (this.arrival != null) return Component.translatable("gui.aeroportals.drive.arrival_clear");
        if (!this.arrivalLoaded) return Component.translatable("gui.aeroportals.drive.arrival_loading");
        return Component.translatable("message.aeroportals.drive.arrival_blocked",
                this.arrivalBlocker == null ? "?" : this.arrivalBlocker.toShortString());
    }

    void writeMenuData(RegistryFriendlyByteBuf buffer) {
        buffer.writeEnum(this.tier);
    }

    boolean canUse(Player player) {
        return isLive() && player.canInteractWithBlock(this.owner.getBlockPos().above(), 4.0);
    }

    public void clearContents() {
        for (int i = 0; i < this.artifacts.getSlots(); i++) this.artifacts.setStackInSlot(i, ItemStack.EMPTY);
        for (int i = 0; i < this.fuelSlots.getSlots(); i++) this.fuelSlots.setStackInSlot(i, ItemStack.EMPTY);
    }

    void dropContents(Level level, BlockPos pos) {
        for (ItemStackHandler handler : List.of(this.artifacts, this.fuelSlots)) {
            for (int i = 0; i < handler.getSlots(); i++) {
                Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), handler.getStackInSlot(i).copy());
            }
        }
        clearContents();
    }

    public void setStored(int fuel, int energy) {
        this.fuel = Math.max(0, fuel);
        this.energy = Math.max(0, energy);
    }

    public void save(CompoundTag root, HolderLookup.Provider registries, boolean client) {
        CompoundTag tag = new CompoundTag();
        tag.putString("state", this.state.name());
        tag.putDouble("progress", this.progress);
        tag.putDouble("stress", this.stress);
        if (this.chargeCue != null) {
            WarpSounds.Cue.CODEC.encodeStart(NbtOps.INSTANCE, this.chargeCue).ifSuccess(cue -> tag.put("charge_sound", cue));
        }
        if (!this.display.isEmpty()) tag.put("display", this.display.save(registries));
        if (!this.coils.isEmpty()) tag.putLongArray("coils", this.coils.stream().mapToLong(BlockPos::asLong).toArray());
        if (client) {
            tag.putBoolean("hot", this.state == State.COOLDOWN && this.tier.config().cooldownTicks.get() - this.timer < COILS_COOL);
        } else {
            tag.putBoolean("powered", this.powered);
            tag.putInt("timer", this.timer);
            tag.putInt("fuel", this.fuel);
            tag.putInt("energy", this.energy);
            if (this.target != null) tag.putUUID("target", this.target);
            if (this.pilot != null) tag.putUUID("pilot", this.pilot);
            tag.put("artifacts", this.artifacts.serializeNBT(registries));
            tag.put("fuel_slots", this.fuelSlots.serializeNBT(registries));
            if (this.pending != null) tag.put("pending", writePending(this.pending));
        }
        root.put(TAG, tag);
    }

    public void load(CompoundTag root, HolderLookup.Provider registries, boolean client) {
        if (!root.contains(TAG, Tag.TAG_COMPOUND)) return;
        CompoundTag tag = root.getCompound(TAG);
        this.state = State.IDLE;
        for (State known : State.values()) {
            if (known.name().equals(tag.getString("state"))) this.state = known;
        }
        this.progress = tag.getDouble("progress");
        this.stress = tag.getDouble("stress");
        this.chargeCue = tag.contains("charge_sound")
                ? WarpSounds.Cue.CODEC.parse(NbtOps.INSTANCE, tag.get("charge_sound")).result().orElse(null) : null;
        this.display = tag.contains("display") ? ItemStack.parseOptional(registries, tag.getCompound("display")) : ItemStack.EMPTY;
        this.coils = Arrays.stream(tag.getLongArray("coils")).mapToObj(BlockPos::of).toList();
        if (client) {
            if (tag.getBoolean("hot") && this.heat == 0) this.heat = this.lastHeat = 1;
            return;
        }
        this.powered = tag.getBoolean("powered");
        if (this.state == State.COUNTDOWN) this.state = State.READY;
        this.timer = tag.getInt("timer");
        this.fuel = tag.getInt("fuel");
        this.energy = tag.getInt("energy");
        this.target = tag.hasUUID("target") ? tag.getUUID("target") : null;
        this.pilot = tag.hasUUID("pilot") ? tag.getUUID("pilot") : null;
        if (tag.contains("artifacts")) this.artifacts.deserializeNBT(registries, tag.getCompound("artifacts"));
        if (tag.contains("fuel_slots")) this.fuelSlots.deserializeNBT(registries, tag.getCompound("fuel_slots"));
        this.pending = tag.contains("pending") ? readPending(tag.getCompound("pending")) : null;
    }

    private static CompoundTag writePending(Pending pending) {
        CompoundTag tag = new CompoundTag();
        tag.putString("from_dimension", pending.fromDimension().location().toString());
        tag.putString("to_dimension", pending.toDimension().location().toString());
        putVec(tag, "from", pending.from());
        putVec(tag, "to", pending.to());
        tag.putInt("fuel", pending.fuel());
        tag.putInt("energy", pending.energy());
        tag.putInt("artifact_slot", pending.toll().slot());
        tag.putString("artifact_use", pending.toll().use().name());
        tag.putInt("artifact_amount", pending.toll().amount());
        return tag;
    }

    private static Pending readPending(CompoundTag tag) {
        ResourceLocation from = ResourceLocation.tryParse(tag.getString("from_dimension"));
        ResourceLocation to = ResourceLocation.tryParse(tag.getString("to_dimension"));
        if (from == null || to == null) return null;
        return new Pending(ResourceKey.create(Registries.DIMENSION, from), getVec(tag, "from"),
                ResourceKey.create(Registries.DIMENSION, to), getVec(tag, "to"), tag.getInt("fuel"), tag.getInt("energy"), readToll(tag));
    }

    private static Toll readToll(CompoundTag tag) {
        for (DimensionArtifacts.Use use : DimensionArtifacts.Use.values()) {
            if (use.name().equals(tag.getString("artifact_use"))) return new Toll(tag.getInt("artifact_slot"), use, tag.getInt("artifact_amount"));
        }
        return Toll.NONE;
    }

    private static void putVec(CompoundTag tag, String key, Vec3 vec) {
        tag.putDouble(key + "_x", vec.x);
        tag.putDouble(key + "_y", vec.y);
        tag.putDouble(key + "_z", vec.z);
    }

    private static Vec3 getVec(CompoundTag tag, String key) {
        return new Vec3(tag.getDouble(key + "_x"), tag.getDouble(key + "_y"), tag.getDouble(key + "_z"));
    }

    private void clientTick() {
        if (this.state == State.CHARGING && this.chargeCue != null) WarpSoundPlayer.charging(this);
        float wanted = this.state.active() ? 3.0f + 15.0f * (float) this.progress : 0.0f;
        this.spinSpeed += (wanted - this.spinSpeed) * 0.05f;
        this.lastSpin = this.spin;
        this.spin += this.spinSpeed;
        if (this.spin >= 360.0f) {
            this.spin -= 360.0f;
            this.lastSpin -= 360.0f;
        }
        this.lastHeat = this.heat;
        this.heat += ((this.state.active() ? 1.0f : 0.0f) - this.heat) * (this.state.active() ? 0.1f : 0.04f);
        if (this.heat < 0.01f) this.heat = 0;
        this.lastLift = this.lift;
        this.lift += ((this.display.isEmpty() ? 0.0f : 1.0f) - this.lift) * 0.1f;
    }

    public float spin(float partialTick) {
        return this.lastSpin + (this.spin - this.lastSpin) * partialTick;
    }

    public float heat(float partialTick) {
        return this.lastHeat + (this.heat - this.lastHeat) * partialTick;
    }

    public float lift(float partialTick) {
        return this.lastLift + (this.lift - this.lastLift) * partialTick;
    }

    public final IItemHandler itemInput = new IItemHandler() {
        @Override
        public int getSlots() {
            return fuelSlots.getSlots();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return fuelSlots.getStackInSlot(slot);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return slot == FUEL_SLOT ? fuelSlots.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return slot == RESIDUE_SLOT ? fuelSlots.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
        }

        @Override
        public int getSlotLimit(int slot) {
            return fuelSlots.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return fuelSlots.isItemValid(slot, stack);
        }
    };

    public final IFluidHandler fluidInput = new IFluidHandler() {
        @Override
        public int getTanks() {
            return 1;
        }

        @Override
        public FluidStack getFluidInTank(int tank) {
            return FluidStack.EMPTY;
        }

        @Override
        public int getTankCapacity(int tank) {
            return 1000;
        }

        @Override
        public boolean isFluidValid(int tank, FluidStack stack) {
            return WarpFuelRecipe.portionFor(owner.getLevel(), stack) != null;
        }

        @Override
        public int fill(FluidStack resource, FluidAction action) {
            WarpFuelRecipe.Portion portion = WarpFuelRecipe.portionFor(owner.getLevel(), resource);
            if (portion == null) return 0;
            int room = Math.max(0, tier.config().fuelCapacity.get() - fuel);
            int portions = Math.min(resource.getAmount() / portion.amount(), room / portion.units());
            if (portions <= 0) return 0;
            if (action.execute()) {
                fuel += portions * portion.units();
                owner.setChanged();
            }
            return portions * portion.amount();
        }

        @Override
        public FluidStack drain(FluidStack resource, FluidAction action) {
            return FluidStack.EMPTY;
        }

        @Override
        public FluidStack drain(int maxDrain, FluidAction action) {
            return FluidStack.EMPTY;
        }
    };

    public final IEnergyStorage energyInput = new IEnergyStorage() {
        @Override
        public int receiveEnergy(int amount, boolean simulate) {
            if (!canReceive()) return 0;
            WarpDriveConfig config = tier.config();
            int accepted = Math.max(0, Math.min(Math.min(amount, config.feMaxInput.get()), config.feCapacity.get() - energy));
            if (!simulate && accepted > 0) {
                energy += accepted;
                owner.setChanged();
            }
            return accepted;
        }

        @Override
        public int extractEnergy(int amount, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return energy;
        }

        @Override
        public int getMaxEnergyStored() {
            return tier.config().feCapacity.get();
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return tier.config().feEnabled.get();
        }
    };
}
