package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.compat.TwilightForestCompat;
import com.breakinblocks.aeroportals.compat.SimulatedRopeCompat;
import com.breakinblocks.aeroportals.api.WarpCostEvent;
import com.breakinblocks.aeroportals.config.TravelMethods;
import com.breakinblocks.aeroportals.config.WarpDriveConfig;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.util.AabbUtil;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public record WarpTrip(ServerLevel source, ServerSubLevel ship, List<ServerSubLevel> group, AABB box,
                       ServerLevel destination, BlockPos beacon, double distance, double load, long fuel, long energy,
                       double mass, List<BlockPos> coils, double massLimit, double stress, PortalPresets.Look look,
                       List<DimensionArtifacts.Rule> artifacts, boolean marked) {
    private static final int ARRIVAL_HEIGHT = 2;
    private static final int MAX_RAISES = 64;
    private static final int MAX_FOOTPRINT = 512;
    private static final int HOLD_STEP = 224;

    public record Plan(WarpTrip trip, Component problem) {
        static Plan refuse(String key, Object... args) {
            return new Plan(null, Component.translatable("message.aeroportals.drive." + key, args));
        }
    }

    public record Arrival(boolean loaded, Vec3 position, BlockPos blocker) {}

    public static ServerSubLevel shipAt(ServerLevel level, BlockPos core) {
        return Sable.HELPER.getContaining(level, core) instanceof ServerSubLevel ship && !ship.isRemoved() ? ship : null;
    }

    public static double mass(List<ServerSubLevel> group) {
        double mass = 0;
        for (ServerSubLevel ship : group) mass += Math.max(0, ship.getMassTracker().getMass());
        return mass;
    }

    public static Component dimensionName(ResourceKey<Level> dimension) {
        String path = dimension.location().getPath();
        return Component.translatableWithFallback(dimension.location().toLanguageKey("dimension"), path.replace('_', ' '));
    }

    private static UUID idFor(ResourceKey<Level> dimension) {
        return UUID.nameUUIDFromBytes(("aeroportals/dimension/" + dimension.location()).getBytes(StandardCharsets.UTF_8));
    }

    public static boolean isMarked(WarpBeacons.Beacon beacon) {
        return !beacon.id().equals(idFor(beacon.dimension()));
    }

    public static List<WarpBeacons.Beacon> unmarkedDestinations(ServerLevel source, WarpTier tier) {
        WarpDriveConfig config = tier.config();
        if (!config.beaconOptional()) return List.of();
        List<WarpBeacons.Beacon> found = new ArrayList<>();
        for (ServerLevel level : source.getServer().getAllLevels()) {
            ResourceKey<Level> dimension = level.dimension();
            if (level == source || config.isBlocked(dimension.location())) continue;
            UUID id = idFor(dimension);
            found.add(new WarpBeacons.Beacon(id, dimensionName(dimension).getString(), id, true, dimension, BlockPos.ZERO));
        }
        return found;
    }

    public static WarpBeacons.Beacon findTarget(ServerLevel source, WarpTier tier, UUID target) {
        WarpBeacons.Beacon beacon = WarpBeacons.get(source.getServer()).find(target);
        if (beacon != null) return beacon;
        return unmarkedDestinations(source, tier).stream().filter(entry -> entry.id().equals(target)).findFirst().orElse(null);
    }

    private static BlockPos matchingPosition(AABB box, double scale, ServerLevel destination) {
        double top = ceilingOf(destination) - box.getYsize() - 8;
        double bottom = destination.getMinBuildHeight() + 8;
        double y = Math.max(bottom, Math.min(top, box.minY)) - ARRIVAL_HEIGHT;
        return destination.getWorldBorder().clampToBounds(box.getCenter().x * scale, y, box.getCenter().z * scale);
    }

    private static double ceilingOf(ServerLevel level) {
        double ceiling = level.getMaxBuildHeight();
        return level.dimensionType().hasCeiling()
                ? Math.min(ceiling, level.getMinBuildHeight() + level.dimensionType().logicalHeight()) : ceiling;
    }

    public static boolean hasLockedOutRider(ServerLevel source, List<ServerSubLevel> group, ResourceKey<Level> destination) {
        return destination == TwilightForestCompat.DIMENSION
                && PortalTeleport.ridersOfChain(source, group).stream().anyMatch(TwilightForestCompat::isLockedOutOfPortal);
    }

    public static Plan plan(ServerLevel source, BlockPos core, WarpTier tier, UUID target, UUID pilot) {
        WarpDriveConfig config = tier.config();
        if (!config.enabled.get() || !TravelMethods.isEnabled(TravelMethods.WARP_DRIVE)) return Plan.refuse("disabled");
        ServerSubLevel ship = shipAt(source, core);
        if (ship == null) return Plan.refuse("not_aboard");
        if (target == null) return Plan.refuse("no_beacon");
        WarpBeacons.Beacon beacon = findTarget(source, tier, target);
        if (beacon == null) return Plan.refuse("beacon_gone");
        if (!beacon.usableBy(pilot)) return Plan.refuse("beacon_private");
        ServerLevel destination = source.getServer().getLevel(beacon.dimension());
        if (destination == null) return Plan.refuse("beacon_gone");
        boolean crossing = destination != source;
        if (crossing && tier == WarpTier.DIMENSIONAL) return Plan.refuse("needs_interdimensional");
        if (!crossing && !config.sameDimensionAllowed()) return Plan.refuse("needs_dimensional");
        if (config.isBlocked(beacon.dimension().location())) return Plan.refuse("dimension_blocked", dimensionName(beacon.dimension()));

        List<ServerSubLevel> group = PortalTeleport.transferGroup(source, ship);
        if (SimulatedRopeCompat.hasMissingPartner(source, group)) return Plan.refuse("rope_unloaded");
        if (hasLockedOutRider(source, group, destination.dimension())) {
            return Plan.refuse("rider_locked", dimensionName(destination.dimension()));
        }
        AABB box = null;
        for (ServerSubLevel member : group) {
            AabbUtil.ensureBoundsCurrent(member);
            AABB memberBox = AabbUtil.worldAabb(member);
            box = box == null ? memberBox : box.minmax(memberBox);
        }
        if (box == null) return Plan.refuse("not_aboard");
        if (Math.max(box.getXsize(), box.getZsize()) > MAX_FOOTPRINT) return Plan.refuse("too_wide", MAX_FOOTPRINT);

        boolean marked = isMarked(beacon);
        double scale = DimensionType.getTeleportationScale(source.dimensionType(), destination.dimensionType());
        BlockPos place = marked ? beacon.pos() : matchingPosition(box, scale, destination);
        Vec3 from = box.getCenter();
        Vec3 to = place.getCenter();
        double distance;
        if (crossing) {
            distance = Math.hypot(to.x - from.x * scale, to.z - from.z * scale);
        } else {
            distance = to.distanceTo(from);
        }
        int limit = config.maxDistance.get();
        if (limit > 0 && distance > limit) return Plan.refuse("too_far", Math.round(distance), limit);

        double mass = mass(group);
        double load = (0.5 + mass / 1000.0) * (1.0 + distance / config.distanceReference.get())
                * (crossing ? config.dimensionMultiplier.get() : 1.0);
        long fuel = config.fuelEnabled.get() ? (long) Math.ceil(config.fuelPerLoad.get() * load) : 0;
        long energy = config.feEnabled.get() ? (long) Math.ceil(config.feCostPerLoad.get() * load) : 0;
        double stress = config.rotationEnabled.get()
                ? config.baseStress.get() + config.stressPerThousandMass.get() * mass / 1000.0 : 0;
        List<BlockPos> coils = config.coilsEnabled.get() ? FieldCoils.on(ship) : List.of();
        PortalPresets.Look look = PortalPresets.find(source.dimension().location(), destination.dimension().location());
        WarpCostEvent cost = NeoForge.EVENT_BUS.post(new WarpCostEvent(source, destination, ship, List.copyOf(group), place, pilot,
                tier == WarpTier.INTERDIMENSIONAL, distance, mass, coils.size(), fuel, energy, stress, config.massLimit(coils.size()),
                look.style(), look.sounds()));
        if (cost.refusal() != null) return new Plan(null, Component.empty().append(cost.refusal()));
        if (cost.fuel() > config.fuelCapacity.get() || cost.energy() > config.feCapacity.get()) return Plan.refuse("too_heavy_or_far");
        return new Plan(new WarpTrip(source, ship, group, box, destination, place, distance, load, cost.fuel(), cost.energy(),
                mass, coils, cost.massLimit(), cost.stress(), new PortalPresets.Look(cost.style(), cost.sounds()),
                DimensionArtifacts.matching(source.dimension().location(), destination.dimension().location()), marked), null);
    }

    public boolean tooHeavy() {
        return this.mass > this.massLimit;
    }

    private AABB arrivalBox() {
        Vec3 centre = this.beacon.getCenter();
        return this.box.move(centre.x - this.box.getCenter().x, this.beacon.getY() + ARRIVAL_HEIGHT - this.box.minY,
                centre.z - this.box.getCenter().z);
    }

    public void holdArrivalChunks() {
        AABB target = arrivalBox();
        if (Math.max(target.getXsize(), target.getZsize()) <= HOLD_STEP) {
            PortalTeleport.holdDestinationChunks(this.destination, target.getCenter(), PortalTeleport.holdRadiusFor(target));
            return;
        }
        int columns = (int) Math.ceil(target.getXsize() / HOLD_STEP);
        int rows = (int) Math.ceil(target.getZsize() / HOLD_STEP);
        for (int column = 0; column < columns; column++) {
            for (int row = 0; row < rows; row++) {
                Vec3 at = new Vec3(target.minX + target.getXsize() * (column + 0.5) / columns, target.minY,
                        target.minZ + target.getZsize() * (row + 0.5) / rows);
                PortalTeleport.holdDestinationChunks(this.destination, at, HOLD_STEP / 32 + 1);
            }
        }
    }

    public Arrival findArrival() {
        AABB target = arrivalBox();
        for (int x = SectionPos.blockToSectionCoord(target.minX); x <= SectionPos.blockToSectionCoord(target.maxX); x++) {
            for (int z = SectionPos.blockToSectionCoord(target.minZ); z <= SectionPos.blockToSectionCoord(target.maxZ); z++) {
                if (this.destination.getChunkSource().getChunkNow(x, z) == null) return new Arrival(false, null, null);
            }
        }
        if (this.marked && !this.destination.getBlockState(this.beacon).is(com.breakinblocks.aeroportals.registry.ModBlocks.BEACON.get())) {
            return new Arrival(true, null, this.beacon);
        }
        Arrival found = search(target);
        if (found.position() != null || this.marked) return found;
        double low = this.destination.getMinBuildHeight() + 8;
        return target.minY <= low ? found : search(target.move(0, low - target.minY, 0));
    }

    private Arrival search(AABB target) {
        double ceiling = ceilingOf(this.destination);
        BlockPos blocker = this.beacon;
        for (int attempt = 0; attempt < MAX_RAISES && target.maxY < ceiling; attempt++) {
            Optional<BlockPos> block = PortalTeleport.firstBlocker(this.destination, target);
            double clearAbove;
            if (block.isPresent()) {
                blocker = block.get();
                clearAbove = blocker.getY() + 1;
            } else {
                AABB other = shipInTheWay(target);
                if (other == null) {
                    if (!this.destination.getWorldBorder().isWithinBounds(target)) return new Arrival(true, null, this.beacon);
                    var pose = this.ship.logicalPose().position();
                    return new Arrival(true, new Vec3(pose.x(), pose.y(), pose.z())
                            .add(target.getCenter().subtract(this.box.getCenter())), null);
                }
                blocker = BlockPos.containing(other.getCenter());
                clearAbove = other.maxY + 1;
            }
            target = target.move(0, Math.max(1, clearAbove - target.minY), 0);
        }
        return new Arrival(true, null, blocker);
    }

    private AABB shipInTheWay(AABB target) {
        for (SubLevel other : Sable.HELPER.getAllIntersecting(this.destination, new BoundingBox3d(target))) {
            if (other instanceof ServerSubLevel found && !found.isRemoved() && !this.group.contains(found)) {
                return AabbUtil.worldAabb(found);
            }
        }
        return null;
    }
}
