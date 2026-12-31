package com.breakinblocks.aeroportals.compat.computercraft;

import com.breakinblocks.aeroportals.config.WarpDriveConfig;
import com.breakinblocks.aeroportals.warp.DimensionArtifacts;
import com.breakinblocks.aeroportals.warp.WarpBeacons;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.breakinblocks.aeroportals.warp.WarpTier;
import com.breakinblocks.aeroportals.warp.WarpTrip;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class ControllerPeripheral implements IPeripheral {
    private final WarpDrive drive;
    private final Map<IComputerAccess, Runnable> computers = new ConcurrentHashMap<>();

    ControllerPeripheral(WarpDrive drive) {
        this.drive = drive;
    }

    @Override
    public String getType() {
        return "portal_controller";
    }

    @Override
    public Object getTarget() {
        return this.drive.owner();
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof ControllerPeripheral controller && controller.drive == this.drive;
    }

    @Override
    public void attach(IComputerAccess computer) {
        String side = computer.getAttachmentName();
        Runnable listener = () -> computer.queueEvent("aeroportals_state", side, stateName(), text(this.drive.publicNotice()));
        this.computers.put(computer, listener);
        this.drive.addStateListener(listener);
    }

    @Override
    public void detach(IComputerAccess computer) {
        Runnable listener = this.computers.remove(computer);
        if (listener != null) this.drive.removeStateListener(listener);
    }

    @LuaFunction(mainThread = true)
    public final String getState() throws LuaException {
        requireLive();
        return stateName();
    }

    @LuaFunction(mainThread = true)
    public final Map<String, Object> getStatus() throws LuaException {
        requireLive();
        WarpDriveConfig config = this.drive.tier().config();
        Map<String, Object> status = new HashMap<>();
        status.put("state", stateName());
        status.put("message", text(this.drive.publicNotice()));
        status.put("progress", this.drive.progress());
        status.put("secondsLeft", this.drive.secondsLeft());
        status.put("interdimensional", this.drive.tier() == WarpTier.INTERDIMENSIONAL);
        status.put("canControl", config.computerControl.get());
        if (config.fuelEnabled.get()) {
            status.put("fuel", this.drive.fuel());
            status.put("fuelCapacity", config.fuelCapacity.get());
        }
        if (config.feEnabled.get()) {
            status.put("energy", this.drive.energy());
            status.put("energyCapacity", config.feCapacity.get());
        }
        if (this.drive.rotationRequired()) {
            status.put("speed", this.drive.rotationSpeed());
            status.put("speedNeeded", config.minRpm.get());
        }
        return status;
    }

    @LuaFunction(mainThread = true)
    public final List<Map<String, Object>> getBeacons() throws LuaException {
        requireLive();
        return beacons().stream().map(ControllerPeripheral::describe).toList();
    }

    @LuaFunction(value = "getTarget", mainThread = true)
    public final MethodResult getTargetBeacon() throws LuaException {
        requireLive();
        if (this.drive.target() == null) return MethodResult.of(null, message("no_beacon"));
        WarpBeacons.Beacon beacon = this.drive.targetBeacon();
        if (beacon == null) return MethodResult.of(null, message("beacon_gone"));
        return beacon.open() ? MethodResult.of(describe(beacon)) : MethodResult.of(null, message("beacon_private"));
    }

    @LuaFunction(mainThread = true)
    public final MethodResult getTrip() throws LuaException {
        requireLive();
        WarpTrip.Plan plan = this.drive.publicPlan();
        WarpTrip trip = plan.trip();
        if (trip == null) return MethodResult.of(null, text(plan.problem()));
        Component missing = this.drive.missingFor(trip);
        Map<String, Object> result = new HashMap<>();
        result.put("dimension", trip.destination().dimension().location().toString());
        result.put("distance", trip.distance());
        result.put("ships", trip.group().size());
        result.put("mass", trip.mass());
        if (this.drive.tier().config().coilsEnabled.get()) {
            result.put("massLimit", trip.massLimit());
            result.put("coils", trip.coils().size());
        }
        result.put("fuelNeeded", trip.fuel());
        result.put("energyNeeded", trip.energy());
        if (this.drive.rotationRequired()) result.put("stressPerRpm", trip.stress());
        result.put("artifacts", artifacts(trip));
        result.put("canStart", missing == null);
        result.put("missing", text(missing));
        if (this.drive.state().active()) result.put("arrival", this.drive.arrivalState());
        return MethodResult.of(result);
    }

    @LuaFunction(mainThread = true)
    public final MethodResult selectBeacon(String nameOrId) throws LuaException {
        requireControl();
        List<WarpBeacons.Beacon> known = beacons();
        List<WarpBeacons.Beacon> found = known.stream().filter(beacon -> beacon.id().toString().equalsIgnoreCase(nameOrId)).toList();
        if (found.isEmpty()) found = known.stream().filter(beacon -> beacon.name().equalsIgnoreCase(nameOrId)).toList();
        if (found.isEmpty()) return refused("No public beacon has that name or id");
        if (found.size() > 1) return refused("More than one beacon has that name, use its id");
        UUID chosen = found.getFirst().id();
        Component problem = this.drive.selectPublic(chosen);
        return problem == null ? MethodResult.of(true) : refused(text(problem));
    }

    @LuaFunction(mainThread = true)
    public final MethodResult charge() throws LuaException {
        requireControl();
        if (this.drive.state() != WarpDrive.State.IDLE) return refused("The controller is " + stateName());
        WarpBeacons.Beacon beacon = this.drive.targetBeacon();
        if (beacon != null && !beacon.open()) return refused(message("beacon_private"));
        this.drive.charge();
        return outcome(WarpDrive.State.CHARGING);
    }

    @LuaFunction(mainThread = true)
    public final MethodResult jump() throws LuaException {
        requireControl();
        if (this.drive.state() != WarpDrive.State.READY) return refused("The controller is " + stateName());
        this.drive.jump();
        return outcome(WarpDrive.State.COUNTDOWN);
    }

    @LuaFunction(mainThread = true)
    public final MethodResult cancel() throws LuaException {
        requireControl();
        if (!this.drive.state().active()) return refused("The controller is " + stateName());
        this.drive.cancel();
        return MethodResult.of(true);
    }

    private MethodResult outcome(WarpDrive.State wanted) {
        return this.drive.state() == wanted ? MethodResult.of(true) : refused(text(this.drive.publicNotice()));
    }

    private static MethodResult refused(String reason) {
        return MethodResult.of(false, reason);
    }

    private List<WarpBeacons.Beacon> beacons() {
        ServerLevel level = (ServerLevel) this.drive.owner().getLevel();
        List<WarpBeacons.Beacon> found = new ArrayList<>(WarpBeacons.get(level.getServer()).usableBy(null));
        found.addAll(WarpTrip.unmarkedDestinations(level, this.drive.tier()));
        return found;
    }

    private static Map<String, Object> describe(WarpBeacons.Beacon beacon) {
        Map<String, Object> entry = new HashMap<>();
        entry.put("id", beacon.id().toString());
        entry.put("name", beacon.name());
        entry.put("dimension", beacon.dimension().location().toString());
        if (WarpTrip.isMarked(beacon)) {
            entry.put("x", beacon.pos().getX());
            entry.put("y", beacon.pos().getY());
            entry.put("z", beacon.pos().getZ());
        }
        return entry;
    }

    private static List<String> artifacts(WarpTrip trip) {
        return trip.artifacts().stream()
                .map(DimensionArtifacts.Rule::artifact)
                .flatMap(artifact -> Arrays.stream(artifact.getItems()))
                .map(ItemStack::getItem)
                .map(item -> BuiltInRegistries.ITEM.getKey(item).toString())
                .distinct()
                .toList();
    }

    private void requireLive() throws LuaException {
        if (!this.drive.isLive()) throw new LuaException("The Portal Controller is not built");
    }

    private void requireControl() throws LuaException {
        requireLive();
        if (!this.drive.tier().config().computerControl.get()) {
            throw new LuaException("Computers cannot control this Portal Controller on this server");
        }
    }

    private String stateName() {
        return this.drive.state().name().toLowerCase(Locale.ROOT);
    }

    private static String message(String key) {
        return Component.translatable("message.aeroportals.drive." + key).getString();
    }

    private static String text(Component component) {
        return component == null ? null : component.getString();
    }
}
