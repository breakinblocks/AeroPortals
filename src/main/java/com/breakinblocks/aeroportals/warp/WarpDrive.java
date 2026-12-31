package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.config.WarpDriveConfig;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.portal.TransferResult;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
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
import java.util.List;
import java.util.UUID;

public final class WarpDrive {
    public static final int ARTIFACT_SLOTS = 9;
    public static final int FUEL_SLOT = 0;
    public static final int RESIDUE_SLOT = 1;
    private static final int ROTATION_GRACE = 5;
    private static final String TAG = "WarpDrive";
    private static final int CHECK_INTERVAL = 20;
    private static final int HOLD_INTERVAL = 40;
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

    private record Pending(ResourceKey<Level> fromDimension, Vec3 from, ResourceKey<Level> toDimension, Vec3 to, int fuel, int energy) {}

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

    private State state = State.IDLE;
    private double progress;
    private int timer;
    private int fuel;
    private int energy;
    private UUID target;
    private UUID pilot;
    private ItemStack display = ItemStack.EMPTY;
    private double mass;
    private Pending pending;
    private Component notice;
    private boolean arrivalLoaded;
    private Vec3 arrival;
    private BlockPos arrivalBlocker;
    private int clock;

    private float spin;
    private float lastSpin;
    private float spinSpeed;
    private float lift;
    private float lastLift;

    private int ticksWithoutRotation;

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
        if (!this.state.active() || !needsRotation()) return 0;
        WarpDriveConfig config = this.tier.config();
        return config.baseStress.get() + config.stressPerThousandMass.get() * this.mass / 1000.0;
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
    }

    private WarpTrip.Plan plan() {
        return WarpTrip.plan(level(), this.owner.getBlockPos(), this.tier, this.target, this.pilot);
    }

    private Component shortage(WarpTrip trip) {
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
            updateMass(plan.trip());
            if (this.clock % HOLD_INTERVAL == 0) plan.trip().holdArrivalChunks();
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
            tellRiders(Component.translatable("message.aeroportals.drive.ready"));
        }
    }

    private void tickCountdown() {
        this.ticksWithoutRotation = hasRotation() ? 0 : this.ticksWithoutRotation + 1;
        if (this.ticksWithoutRotation > ROTATION_GRACE) {
            backToReady(Component.translatable("message.aeroportals.drive.lost_power"));
            return;
        }
        if (this.timer % 20 == 0 && this.timer > 0) {
            WarpTrip.Plan plan = plan();
            if (plan.trip() == null) {
                backToReady(plan.problem());
                return;
            }
            plan.trip().holdArrivalChunks();
            tellRiders(Component.translatable("message.aeroportals.drive.countdown", this.timer / 20));
        }
        if (this.timer-- <= 0) WarpJumps.queue(this);
    }

    private void checkArrival(WarpTrip trip) {
        WarpTrip.Arrival found = trip.findArrival();
        this.arrivalLoaded = found.loaded();
        this.arrival = found.position();
        this.arrivalBlocker = found.blocker();
    }

    private void updateMass(WarpTrip trip) {
        double now = WarpTrip.mass(trip.group());
        if (Math.abs(now - this.mass) < 0.5) return;
        this.mass = now;
        this.holder.rotationDemandChanged();
    }

    public void select(ServerPlayer player, UUID beacon) {
        if (this.state.active()) return;
        WarpBeacons.Beacon found = WarpBeacons.get(player.server).find(beacon);
        if (found == null || !found.usableBy(player.getUUID())) return;
        this.target = beacon;
        this.pilot = player.getUUID();
        this.notice = null;
        this.owner.setChanged();
    }

    public void charge(ServerPlayer player) {
        if (this.state != State.IDLE || !isLive()) return;
        this.pilot = player.getUUID();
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
        this.mass = WarpTrip.mass(plan.trip().group());
        this.display = new ItemStack(this.tier.config().displayItem());
        plan.trip().holdArrivalChunks();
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

    public void jump() {
        if (this.state != State.READY || !isLive()) return;
        WarpTrip.Plan plan = plan();
        Component problem = plan.problem();
        if (problem == null) problem = shortage(plan.trip());
        if (problem == null && !hasRotation()) problem = Component.translatable("message.aeroportals.drive.need_rotation");
        this.notice = problem;
        if (problem != null) return;
        this.timer = this.tier.config().countdownTicks.get();
        this.ticksWithoutRotation = 0;
        setState(State.COUNTDOWN);
    }

    public void cancel() {
        if (this.state == State.COUNTDOWN) backToReady(Component.translatable("message.aeroportals.drive.cancelled"));
        else if (this.state.active()) stop(null);
    }

    void performJump() {
        if (this.state != State.COUNTDOWN || !isLive()) return;
        WarpTrip.Plan plan = plan();
        if (plan.trip() == null) {
            backToReady(plan.problem());
            return;
        }
        WarpTrip trip = plan.trip();
        Component shortage = shortage(trip);
        if (shortage != null) {
            backToReady(shortage);
            return;
        }
        checkArrival(trip);
        if (this.arrival == null) {
            backToReady(arrivalStatus());
            return;
        }
        var pose = trip.ship().logicalPose().position();
        this.pending = new Pending(trip.source().dimension(), new Vec3(pose.x(), pose.y(), pose.z()),
                trip.destination().dimension(), this.arrival, (int) trip.fuel(), (int) trip.energy());
        this.state = State.READY;
        this.owner.setChanged();
        WarpJumps.move(this, trip, this.arrival);
    }

    void finishJump(TransferResult result) {
        if (result.moved()) {
            pay();
            return;
        }
        this.pending = null;
        Component reason = switch (result.status()) {
            case CANCELLED -> result.reason() == null
                    ? Component.translatable("message.aeroportals.drive.stopped")
                    : Component.literal(result.reason());
            case BLOCKED -> Component.translatable("message.aeroportals.drive.arrival_blocked", result.blocker().toShortString());
            case REJECTED, ON_COOLDOWN -> Component.translatable("message.aeroportals.drive.rejected");
            default -> Component.translatable("message.aeroportals.drive.failed");
        };
        backToReady(reason);
    }

    private void pay() {
        this.fuel = Math.max(0, this.fuel - this.pending.fuel());
        this.energy = Math.max(0, this.energy - this.pending.energy());
        this.pending = null;
        this.progress = 0;
        this.notice = null;
        this.timer = this.tier.config().cooldownTicks.get();
        setState(this.timer > 0 ? State.COOLDOWN : State.IDLE);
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

    private void backToReady(Component reason) {
        this.notice = reason;
        setState(State.READY);
        tellRiders(reason.copy().withStyle(ChatFormatting.RED));
    }

    private void stop(Component reason) {
        this.notice = reason;
        if (reason != null) tellRiders(reason.copy().withStyle(ChatFormatting.RED));
        this.progress = 0;
        setState(State.IDLE);
    }

    void onUnformed() {
        if (this.state.active()) stop(Component.translatable("message.aeroportals.drive.broken"));
    }

    private void setState(State next) {
        this.state = next;
        if (!next.active()) this.display = ItemStack.EMPTY;
        this.owner.setChanged();
        BlockState block = this.owner.getBlockState();
        if (this.owner.getLevel() instanceof ServerLevel level && block.getValue(WarpCoreBlock.FORMED)
                && block.getValue(WarpCoreBlock.ACTIVE) != next.active()) {
            level.setBlock(this.owner.getBlockPos(), block.setValue(WarpCoreBlock.ACTIVE, next.active()), 3);
        }
        this.holder.rotationDemandChanged();
        this.holder.syncDrive();
    }

    private void tellRiders(Component message) {
        ServerSubLevel ship = WarpTrip.shipAt(level(), this.owner.getBlockPos());
        if (ship == null) return;
        for (ServerPlayer rider : PortalTeleport.ridersOfChain(level(), PortalTeleport.transferGroup(level(), ship))) {
            rider.displayClientMessage(message, true);
        }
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
        WarpTrip trip = plan.trip();
        rows.add(trip == null
                ? new DriveStatus.Row(plan.problem(), false)
                : new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.trip", Math.round(trip.distance()),
                        WarpTrip.dimensionName(trip.destination().dimension())), true));
        if (needsRotation()) {
            rows.add(new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.rotation",
                    Math.round(Math.abs(this.holder.rotationSpeed())), Math.round(config.minRpm.get())), hasRotation()));
        }
        if (config.fuelEnabled.get() && trip != null) {
            rows.add(new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.fuel_cost", trip.fuel()), this.fuel >= trip.fuel()));
        }
        if (config.feEnabled.get() && trip != null) {
            rows.add(new DriveStatus.Row(Component.translatable("gui.aeroportals.drive.energy_cost", trip.energy()), this.energy >= trip.energy()));
        }
        if (this.state == State.CHARGING || this.state == State.READY) {
            rows.add(new DriveStatus.Row(arrivalStatus(), this.arrival != null));
        }
        return new DriveStatus(this.state, (float) this.progress, this.timer,
                this.fuel, config.fuelEnabled.get() ? config.fuelCapacity.get() : -1,
                this.energy, config.feEnabled.get() ? config.feCapacity.get() : -1,
                config.artifactSlots.get(), java.util.Optional.ofNullable(this.target), java.util.Optional.ofNullable(this.notice),
                rows, WarpBeacons.get(viewer.server).usableBy(viewer.getUUID()));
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
        tag.putDouble("mass", this.mass);
        if (!this.display.isEmpty()) tag.put("display", this.display.save(registries));
        if (!client) {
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
        this.mass = tag.getDouble("mass");
        this.display = tag.contains("display") ? ItemStack.parseOptional(registries, tag.getCompound("display")) : ItemStack.EMPTY;
        if (client) return;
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
        return tag;
    }

    private static Pending readPending(CompoundTag tag) {
        ResourceLocation from = ResourceLocation.tryParse(tag.getString("from_dimension"));
        ResourceLocation to = ResourceLocation.tryParse(tag.getString("to_dimension"));
        if (from == null || to == null) return null;
        return new Pending(ResourceKey.create(Registries.DIMENSION, from), getVec(tag, "from"),
                ResourceKey.create(Registries.DIMENSION, to), getVec(tag, "to"), tag.getInt("fuel"), tag.getInt("energy"));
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
        float wanted = this.state.active() ? 3.0f + 15.0f * (float) this.progress : 0.0f;
        this.spinSpeed += (wanted - this.spinSpeed) * 0.05f;
        this.lastSpin = this.spin;
        this.spin += this.spinSpeed;
        if (this.spin >= 360.0f) {
            this.spin -= 360.0f;
            this.lastSpin -= 360.0f;
        }
        this.lastLift = this.lift;
        this.lift += ((this.display.isEmpty() ? 0.0f : 1.0f) - this.lift) * 0.1f;
    }

    public float spin(float partialTick) {
        return this.lastSpin + (this.spin - this.lastSpin) * partialTick;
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
