package com.breakinblocks.aeroportals.portal;

import com.breakinblocks.aeroportals.net.EffectPayloads;
import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.api.AeroPortalsApi;
import com.breakinblocks.aeroportals.api.PortalDestination;
import com.breakinblocks.aeroportals.api.SubLevelPreTransferEvent;
import com.breakinblocks.aeroportals.api.SubLevelTransferEvent;
import com.breakinblocks.aeroportals.compat.AetherCompat;
import com.breakinblocks.aeroportals.compat.ArsNouveauCompat;
import com.breakinblocks.aeroportals.compat.CreateEnderGatewayCompat;
import com.breakinblocks.aeroportals.compat.CreateTeleportersCompat;
import com.breakinblocks.aeroportals.compat.DeeperAndDarkerCompat;
import com.breakinblocks.aeroportals.compat.DeepWatersCompat;
import com.breakinblocks.aeroportals.compat.DraconicEvolutionCompat;
import com.breakinblocks.aeroportals.compat.SimulatedRopeCompat;
import com.breakinblocks.aeroportals.compat.TwilightForestCompat;
import com.breakinblocks.aeroportals.config.AeroPortalsConfig;
import com.breakinblocks.aeroportals.util.AabbUtil;
import com.breakinblocks.aeroportals.util.PortalBuilder;
import com.breakinblocks.aeroportals.util.PortalGeom;
import com.breakinblocks.aeroportals.util.PortalRect;
import com.breakinblocks.aeroportals.util.YawMath;
import com.breakinblocks.aeroportals.warp.WarpJumps;
import com.breakinblocks.aeroportals.warp.WarpTrip;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundFreezePlayerPacket;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.LinkedHashMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;

public final class PortalTeleport {
    private static final int DEST_CHUNK_RADIUS = 2;
    private static final int VANILLA_PORTAL_COOLDOWN_OVERRIDE = 300;
    private static final double MAX_RIDER_OFFSET_SQR = 1024.0 * 1024.0;
    private static final double RIDER_REACQUIRE_MARGIN = 1.0;
    private static final double RIDER_HOLD_LIFT = 0.05;
    private static final int MAX_TWILIGHT_POOL_BLOCKS = 4096;


    private PortalTeleport() {}

    public static void dispatch(ServerLevel srcLevel, ServerSubLevel sub, PortalDestination destination) {
        dispatchResult(srcLevel, sub, destination);
    }

    public static boolean dispatchResult(ServerLevel srcLevel, ServerSubLevel sub, PortalDestination destination) {
        if (destination == null) return false;
        if (destination.construction() != null && !destination.construction().canBuild(destination.level())) return false;
        boolean moved = executeChainMove(srcLevel, sub, destination.level(), destination.subWorldPos(),
                destination.validateLanding(), destination.label(), false, destination.exitVelocity()).moved();
        if (moved && destination.construction() != null && destination.construction().build(destination.level()) == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] ship arrived but destination portal construction was blocked");
        }
        if (moved && destination.arrivalAction() != null) destination.arrivalAction().run();
        return moved;
    }

    public static void teleport(ServerLevel srcLevel, ServerSubLevel sub, PortalRect srcRect) {
        dispatch(srcLevel, sub, resolveNether(srcLevel, sub, srcRect));
    }

    public static boolean jumpOnboardNetherPortal(ServerLevel srcLevel, ServerSubLevel sub, PortalRect plotRect) {
        return dispatchResult(srcLevel, sub, resolveOnboardNetherPortal(srcLevel, sub, plotRect));
    }

    public static PortalDestination resolveNether(ServerLevel srcLevel, ServerSubLevel sub, PortalRect srcRect) {
        MinecraftServer server = srcLevel.getServer();
        ResourceKey<Level> dstKey = (srcLevel.dimension() == Level.NETHER) ? Level.OVERWORLD : Level.NETHER;
        ServerLevel dstLevel = server.getLevel(dstKey);
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] destination dimension {} not loaded; aborting", dstKey.location());
            return null;
        }

        DimensionType srcDim = srcLevel.dimensionType();
        DimensionType dstDim = dstLevel.dimensionType();
        double ratio = srcDim.coordinateScale() / dstDim.coordinateScale();

        Vec3 srcWorld = subWorldPos(sub.logicalPose());
        Vec3 srcPortalCenter = srcRect.centerWorld();
        Vec3 subOffsetFromPortal = srcWorld.subtract(srcPortalCenter);

        Vec3 scaledPortalCenter = clampToWorldBorder(dstLevel,
                new Vec3(srcPortalCenter.x * ratio, srcPortalCenter.y, srcPortalCenter.z * ratio));
        scaledPortalCenter = clampPortalCenterY(dstLevel, scaledPortalCenter, srcRect.height());

        BlockPos searchCenter = BlockPos.containing(scaledPortalCenter);
        ensureChunksLoaded(dstLevel, searchCenter);

        DestinationResolution resolved = resolveDestinationPortal(dstLevel, srcRect, searchCenter);
        if (resolved == null) {
            AeroPortals.LOGGER.error("[AeroPortals] could not resolve destination portal; aborting teleport");
            return null;
        }
        PortalRect dstRect = resolved.rect();

        Vec3 dstPortalCenter = dstRect.centerWorld();
        Vec3 dstWorld = pushClearOfPortalPlane(srcLevel, sub, srcWorld, srcRect, dstRect, dstPortalCenter.add(subOffsetFromPortal));

        AeroPortals.LOGGER.debug("[AeroPortals] nether teleport: src dim={} subPos={} portalCenter={} -> dst dim={} portalCenter={} subPos={} (ratio={}, axis={} {}x{}, generated={})",
                srcLevel.dimension().location(), srcWorld, srcPortalCenter,
                dstKey.location(), dstPortalCenter, dstWorld,
                ratio, dstRect.axis(), dstRect.width(), dstRect.height(), resolved.generated());

        return PortalDestination.of(dstLevel, dstWorld, true, "nether").withConstruction(resolved.construction());
    }

    public static PortalDestination resolveOnboardNetherPortal(ServerLevel srcLevel, ServerSubLevel sub, PortalRect plotRect) {
        MinecraftServer server = srcLevel.getServer();
        ResourceKey<Level> dstKey = (srcLevel.dimension() == Level.NETHER) ? Level.OVERWORLD : Level.NETHER;
        ServerLevel dstLevel = server.getLevel(dstKey);
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] onboard jump: destination dimension {} not loaded; aborting", dstKey.location());
            return null;
        }

        double ratio = srcLevel.dimensionType().coordinateScale() / dstLevel.dimensionType().coordinateScale();

        Vec3 srcWorld = subWorldPos(sub.logicalPose());
        Vec3 localCenter = plotRect.centerWorld();
        Vector3d transformed = sub.logicalPose().transformPosition(new Vector3d(localCenter.x, localCenter.y, localCenter.z));
        Vec3 srcPortalCenter = new Vec3(transformed.x(), transformed.y(), transformed.z());
        Vec3 subOffsetFromPortal = srcWorld.subtract(srcPortalCenter);

        Vec3 scaledPortalCenter = clampToWorldBorder(dstLevel,
                new Vec3(srcPortalCenter.x * ratio, srcPortalCenter.y, srcPortalCenter.z * ratio));
        scaledPortalCenter = clampPortalCenterY(dstLevel, scaledPortalCenter, plotRect.height());
        if (!AeroPortalsConfig.ONBOARD_GENERATE_DESTINATION_PORTAL.get()) {
            return PortalDestination.of(dstLevel,
                    clampToWorldBorder(dstLevel, scaledPortalCenter.add(subOffsetFromPortal)), true, "onboard-portal");
        }

        BlockPos searchCenter = BlockPos.containing(scaledPortalCenter);
        ensureChunksLoaded(dstLevel, searchCenter);

        DestinationResolution resolved = resolveDestinationPortal(dstLevel, plotRect, searchCenter);
        if (resolved == null) {
            AeroPortals.LOGGER.error("[AeroPortals] onboard jump: could not resolve destination portal; aborting");
            return null;
        }
        PortalRect dstRect = resolved.rect();
        Vec3 dstWorld = pushClearOfPortalPlane(srcLevel, sub, srcWorld, null, dstRect, dstRect.centerWorld().add(subOffsetFromPortal));

        AeroPortals.LOGGER.debug("[AeroPortals] onboard jump: src dim={} subPos={} portalWorldCenter={} -> dst dim={} portalCenter={} subPos={} (ratio={}, generated={})",
                srcLevel.dimension().location(), srcWorld, srcPortalCenter,
                dstKey.location(), dstRect.centerWorld(), dstWorld, ratio, resolved.generated());

        return PortalDestination.of(dstLevel, dstWorld, true, "onboard-portal").withConstruction(resolved.construction());
    }

    public static PortalDestination resolveEnd(ServerLevel srcLevel, ServerSubLevel sub, BlockPos srcPortalBlock) {
        MinecraftServer server = srcLevel.getServer();
        boolean goingToEnd = srcLevel.dimension() != Level.END;
        ResourceKey<Level> dstKey = goingToEnd ? Level.END : Level.OVERWORLD;
        ServerLevel dstLevel = server.getLevel(dstKey);
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] end teleport: destination dim {} not loaded; aborting", dstKey.location());
            return null;
        }

        Vec3 srcWorld = subWorldPos(sub.logicalPose());

        Vec3 dstWorld;
        if (goingToEnd) {
            ensureChunksLoaded(dstLevel, EndPortalLanding.PLATFORM_CENTRE);
            dstWorld = clampToWorldBorder(dstLevel, EndPortalLanding.landingPosition(sub));
            AeroPortals.LOGGER.debug("[AeroPortals] end teleport (to End): src dim={} subPos={} portalBlock={} -> dst dim={} landing={} (platform-top y={})",
                    srcLevel.dimension().location(), srcWorld, srcPortalBlock,
                    dstKey.location(), dstWorld, EndPortalLanding.LANDING_Y);
        } else {
            dstWorld = clampToWorldBorder(dstLevel, overworldSpawnLanding(dstLevel, sub));
            AeroPortals.LOGGER.debug("[AeroPortals] end teleport (to Overworld): src dim={} subPos={} portalBlock={} -> dst dim={} landing={} (spawn={})",
                    srcLevel.dimension().location(), srcWorld, srcPortalBlock,
                    dstKey.location(), dstWorld, dstLevel.getSharedSpawnPos());
        }
        ensureChunksLoaded(dstLevel, BlockPos.containing(dstWorld));
        dstWorld = raiseLandingUntilClear(dstLevel, sub, dstWorld);

        PortalDestination destination = PortalDestination.of(dstLevel, dstWorld, true, "end");
        return goingToEnd ? destination.withArrivalAction(() -> EndPortalLanding.ensurePlatform(dstLevel)) : destination;
    }

    public static PortalDestination resolveAether(ServerLevel srcLevel, ServerSubLevel sub, PortalRect srcRect) {
        MinecraftServer server = srcLevel.getServer();
        ResourceKey<Level> destKey = AetherCompat.destinationDimension();
        ResourceKey<Level> returnKey = AetherCompat.returnDimension();
        if (destKey == null || returnKey == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] aether teleport: compat returned null dimension keys; aborting");
            return null;
        }
        ResourceKey<Level> dstKey = srcLevel.dimension().equals(destKey) ? returnKey : destKey;
        ServerLevel dstLevel = server.getLevel(dstKey);
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] aether destination dim {} not loaded; aborting", dstKey.location());
            return null;
        }

        DimensionType srcDim = srcLevel.dimensionType();
        DimensionType dstDim = dstLevel.dimensionType();
        double ratio = srcDim.coordinateScale() / dstDim.coordinateScale();

        Vec3 srcWorld = subWorldPos(sub.logicalPose());
        Vec3 srcPortalCenter = srcRect.centerWorld();
        Vec3 subOffsetFromPortal = srcWorld.subtract(srcPortalCenter);

        Vec3 scaledPortalCenter = clampToWorldBorder(dstLevel,
                new Vec3(srcPortalCenter.x * ratio, srcPortalCenter.y, srcPortalCenter.z * ratio));
        scaledPortalCenter = clampPortalCenterY(dstLevel, scaledPortalCenter, srcRect.height());

        BlockPos searchCenter = BlockPos.containing(scaledPortalCenter);
        ensureChunksLoaded(dstLevel, searchCenter);

        Block aetherPortalBlock = AetherCompat.portalBlock();
        DestinationResolution resolved = resolveAetherDestinationPortal(dstLevel, srcRect, searchCenter, aetherPortalBlock);
        if (resolved == null) {
            AeroPortals.LOGGER.error("[AeroPortals] aether teleport: could not resolve destination portal; aborting");
            return null;
        }
        PortalRect dstRect = resolved.rect();
        Vec3 dstPortalCenter = dstRect.centerWorld();
        Vec3 dstWorld = pushClearOfPortalPlane(srcLevel, sub, srcWorld, srcRect, dstRect, dstPortalCenter.add(subOffsetFromPortal));

        AeroPortals.LOGGER.debug("[AeroPortals] aether teleport: src dim={} subPos={} portalCenter={} -> dst dim={} portalCenter={} subPos={} (ratio={}, axis={} {}x{}, generated={})",
                srcLevel.dimension().location(), srcWorld, srcPortalCenter,
                dstKey.location(), dstPortalCenter, dstWorld,
                ratio, dstRect.axis(), dstRect.width(), dstRect.height(), resolved.generated());

        return PortalDestination.of(dstLevel, dstWorld, true, "aether").withConstruction(resolved.construction());
    }

    private static DestinationResolution resolveAetherDestinationPortal(
            ServerLevel dstLevel, PortalRect srcRect, BlockPos searchCenter, Block aetherPortalBlock) {
        int radius = AeroPortalsConfig.DEST_PORTAL_SEARCH_RADIUS.get();
        Optional<PortalRect> existing = Optional.empty();
        if (radius > 0) {
            Optional<BlockPos> pos = AetherCompat.findClosestPortalPosition(dstLevel, searchCenter);
            existing = pos.map(p -> PortalGeom.measureFromBlock(dstLevel, p, aetherPortalBlock));
        }

        if (existing.isPresent()) {
            PortalRect rect = existing.get();
            boolean axisMatch = rect.axis() == srcRect.axis();
            boolean bigEnough = rect.width() >= srcRect.width() && rect.height() >= srcRect.height();
            boolean withinRadius = rect.minCorner().distSqr(searchCenter) <= (long) radius * radius;

            if (axisMatch && bigEnough && withinRadius) {
                AeroPortals.LOGGER.debug("[AeroPortals] linking to existing aether portal at {} (axis={} {}x{})",
                        rect.minCorner(), rect.axis(), rect.width(), rect.height());
                return new DestinationResolution(rect, false);
            }
            AeroPortals.LOGGER.debug("[AeroPortals] existing aether portal at {} unsuitable (axisMatch={}, bigEnough={}, withinRadius={}); will generate",
                    rect.minCorner(), axisMatch, bigEnough, withinRadius);
        }

        if (!AeroPortalsConfig.GENERATE_MATCHING_PORTAL.get()) {
            AeroPortals.LOGGER.warn("[AeroPortals] no suitable aether destination portal and generation disabled; cannot resolve");
            return null;
        }

        BlockPos buildPos = chooseBuildOrigin(searchCenter, srcRect);
        BlockState portalState = aetherPortalBlock.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_AXIS, srcRect.axis());
        AeroPortals.LOGGER.debug("[AeroPortals] generating matching aether portal at {} (axis={} {}x{})",
                buildPos, srcRect.axis(), srcRect.width(), srcRect.height());
        PortalBuilder.Plan generated = PortalBuilder.plan(
                dstLevel, buildPos, srcRect.axis(), srcRect.width(), srcRect.height(),
                Blocks.GLOWSTONE, portalState);
        return new DestinationResolution(generated.rect(), true, generated);
    }

    public static PortalDestination resolveDeeperDarker(ServerLevel srcLevel, ServerSubLevel sub, PortalRect srcRect) {
        ResourceKey<Level> destKey = DeeperAndDarkerCompat.destinationDimension();
        if (destKey == null) return null;
        return resolveFramedPortal(srcLevel, sub, srcRect, destKey, DeeperAndDarkerCompat.portalBlock(),
                Blocks.REINFORCED_DEEPSLATE, DeeperAndDarkerCompat::findClosestPortalPosition, "deeperdarker");
    }

    public static PortalDestination resolveDeepWaters(ServerLevel srcLevel, ServerSubLevel sub, PortalRect srcRect) {
        Block portal = DeepWatersCompat.portalBlock();
        if (portal == null) return null;
        return resolveFramedPortal(srcLevel, sub, srcRect, DeepWatersCompat.DIMENSION, portal,
                Blocks.COBBLED_DEEPSLATE, DeepWatersCompat::findClosestPortalPosition, "deep_waters");
    }

    private static PortalDestination resolveFramedPortal(ServerLevel srcLevel, ServerSubLevel sub, PortalRect srcRect,
            ResourceKey<Level> dimension, Block portal, Block frame,
            BiFunction<ServerLevel, BlockPos, Optional<BlockPos>> findPortal, String label) {
        ResourceKey<Level> dstKey = srcLevel.dimension().equals(dimension) ? Level.OVERWORLD : dimension;
        ServerLevel dstLevel = srcLevel.getServer().getLevel(dstKey);
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] {} destination dim {} not loaded; aborting", label, dstKey.location());
            return null;
        }

        DimensionType srcDim = srcLevel.dimensionType();
        DimensionType dstDim = dstLevel.dimensionType();
        double ratio = srcDim.coordinateScale() / dstDim.coordinateScale();

        Vec3 srcWorld = subWorldPos(sub.logicalPose());
        Vec3 srcPortalCenter = srcRect.centerWorld();
        Vec3 subOffsetFromPortal = srcWorld.subtract(srcPortalCenter);

        Vec3 scaledPortalCenter = clampToWorldBorder(dstLevel,
                new Vec3(srcPortalCenter.x * ratio, srcPortalCenter.y, srcPortalCenter.z * ratio));
        scaledPortalCenter = clampPortalCenterY(dstLevel, scaledPortalCenter, srcRect.height());

        BlockPos searchCenter = BlockPos.containing(scaledPortalCenter);
        ensureChunksLoaded(dstLevel, searchCenter);

        DestinationResolution resolved = resolveFramedDestinationPortal(dstLevel, srcRect, searchCenter,
                portal, frame, findPortal, label);
        if (resolved == null) {
            AeroPortals.LOGGER.debug("[AeroPortals] {} teleport: could not resolve destination portal", label);
            return null;
        }
        PortalRect dstRect = resolved.rect();
        Vec3 dstPortalCenter = dstRect.centerWorld();
        Vec3 dstWorld = pushClearOfPortalPlane(srcLevel, sub, srcWorld, srcRect, dstRect, dstPortalCenter.add(subOffsetFromPortal));

        AeroPortals.LOGGER.debug("[AeroPortals] {} teleport: src dim={} subPos={} portalCenter={} -> dst dim={} portalCenter={} subPos={} (ratio={}, axis={} {}x{}, generated={})",
                label, srcLevel.dimension().location(), srcWorld, srcPortalCenter,
                dstKey.location(), dstPortalCenter, dstWorld,
                ratio, dstRect.axis(), dstRect.width(), dstRect.height(), resolved.generated());

        return PortalDestination.of(dstLevel, dstWorld, true, label).withConstruction(resolved.construction());
    }

    private static DestinationResolution resolveFramedDestinationPortal(
            ServerLevel dstLevel, PortalRect srcRect, BlockPos searchCenter, Block portal, Block frame,
            BiFunction<ServerLevel, BlockPos, Optional<BlockPos>> findPortal, String label) {
        int radius = AeroPortalsConfig.DEST_PORTAL_SEARCH_RADIUS.get();
        Optional<PortalRect> existing = Optional.empty();
        if (radius > 0) {
            existing = findPortal.apply(dstLevel, searchCenter)
                    .map(p -> PortalGeom.measureFromBlock(dstLevel, p, portal));
        }

        if (existing.isPresent()) {
            PortalRect rect = existing.get();
            boolean axisMatch = rect.axis() == srcRect.axis();
            boolean bigEnough = rect.width() >= srcRect.width() && rect.height() >= srcRect.height();
            boolean withinRadius = rect.minCorner().distSqr(searchCenter) <= (long) radius * radius;

            if (axisMatch && bigEnough && withinRadius) {
                AeroPortals.LOGGER.debug("[AeroPortals] linking to existing {} portal at {} (axis={} {}x{})",
                        label, rect.minCorner(), rect.axis(), rect.width(), rect.height());
                return new DestinationResolution(rect, false);
            }
            AeroPortals.LOGGER.debug("[AeroPortals] existing {} portal at {} unsuitable (axisMatch={}, bigEnough={}, withinRadius={}); will generate",
                    label, rect.minCorner(), axisMatch, bigEnough, withinRadius);
        }

        if (!AeroPortalsConfig.GENERATE_MATCHING_PORTAL.get()) {
            AeroPortals.LOGGER.warn("[AeroPortals] no suitable {} destination portal and generation disabled; cannot resolve", label);
            return null;
        }

        BlockPos buildPos = chooseBuildOrigin(searchCenter, srcRect);
        BlockState portalState = portal.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_AXIS, srcRect.axis());
        AeroPortals.LOGGER.debug("[AeroPortals] generating matching {} portal at {} (axis={} {}x{})",
                label, buildPos, srcRect.axis(), srcRect.width(), srcRect.height());
        PortalBuilder.Plan generated = PortalBuilder.plan(
                dstLevel, buildPos, srcRect.axis(), srcRect.width(), srcRect.height(),
                frame, portalState);
        return new DestinationResolution(generated.rect(), true, generated);
    }

    public static PortalDestination resolveArsNouveau(ServerLevel srcLevel, ServerSubLevel sub, BlockPos srcPortalBlock) {
        MinecraftServer server = srcLevel.getServer();
        Optional<ArsNouveauCompat.Destination> destOpt = ArsNouveauCompat.readDestination(srcLevel, srcPortalBlock);
        if (destOpt.isEmpty()) {
            AeroPortals.LOGGER.debug("[AeroPortals] ars-nouveau portal at {} has no readable destination; skipping", srcPortalBlock);
            return null;
        }
        ArsNouveauCompat.Destination dest = destOpt.get();
        ServerLevel dstLevel = server.getLevel(dest.dim());
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] ars-nouveau dest dim {} not loaded; aborting", dest.dim().location());
            return null;
        }

        ensureChunksLoaded(dstLevel, dest.warpPos());
        Vec3 dstWorld = clampToWorldBorder(dstLevel, landingAboveBlock(sub, dest.warpPos()));

        AeroPortals.LOGGER.debug("[AeroPortals] ars-nouveau teleport: src dim={} portalBlock={} -> dst dim={} warpPos={} landing={}",
                srcLevel.dimension().location(), srcPortalBlock, dest.dim().location(), dest.warpPos(), dstWorld);

        return PortalDestination.of(dstLevel, dstWorld, true, "ars_nouveau");
    }

    public static PortalDestination resolveDraconic(ServerLevel srcLevel, ServerSubLevel sub, BlockPos srcPortalBlock) {
        MinecraftServer server = srcLevel.getServer();
        Optional<DraconicEvolutionCompat.Destination> destOpt = DraconicEvolutionCompat.readDestination(srcLevel, srcPortalBlock);
        if (destOpt.isEmpty()) {
            AeroPortals.LOGGER.debug("[AeroPortals] draconic portal at {} has no readable destination; skipping", srcPortalBlock);
            return null;
        }
        DraconicEvolutionCompat.Destination dest = destOpt.get();
        ServerLevel dstLevel = server.getLevel(dest.dim());
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] draconic dest dim {} not loaded; aborting", dest.dim().location());
            return null;
        }

        ensureChunksLoaded(dstLevel, dest.pos());
        Vec3 dstWorld = clampToWorldBorder(dstLevel, landingAboveBlock(sub, dest.pos()));

        AeroPortals.LOGGER.debug("[AeroPortals] draconic teleport: src dim={} portalBlock={} -> dst dim={} targetPos={} landing={}",
                srcLevel.dimension().location(), srcPortalBlock, dest.dim().location(), dest.pos(), dstWorld);

        return PortalDestination.of(dstLevel, dstWorld, true, "draconic");
    }

    public static PortalDestination resolveTwilight(ServerLevel srcLevel, ServerSubLevel sub, BlockPos srcPortalBlock) {
        for (ServerPlayer rider : ridersOfChain(srcLevel, transferGroup(srcLevel, sub))) {
            if (TwilightForestCompat.isLockedOutOfPortal(rider)) {
                rider.displayClientMessage(TwilightForestCompat.UNWORTHY, true);
                AeroPortals.LOGGER.debug("[AeroPortals] twilight teleport: rider {} has not unlocked the Twilight portal; ship stays",
                        rider.getGameProfile().getName());
                return null;
            }
        }

        DimensionTransition transition = TwilightForestCompat.destination(srcLevel, srcPortalBlock);
        if (transition == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] twilight teleport: Twilight Forest gave no destination for the portal at {}; aborting",
                    srcPortalBlock);
            return null;
        }
        ServerLevel dstLevel = transition.newLevel();
        BlockPos exit = BlockPos.containing(transition.pos());
        ensureChunksLoaded(dstLevel, exit);
        Vec3 dstWorld = clampToWorldBorder(dstLevel, twilightLanding(dstLevel, sub, transition.pos()));

        AeroPortals.LOGGER.debug("[AeroPortals] twilight teleport: src dim={} portalBlock={} -> dst dim={} exit={} landing={}",
                srcLevel.dimension().location(), srcPortalBlock, dstLevel.dimension().location(), transition.pos(), dstWorld);

        return PortalDestination.of(dstLevel, dstWorld, true, "twilight_forest")
                .withExitVelocity(PortalDestination.UPWARD_EXIT);
    }

    private static Vec3 twilightLanding(ServerLevel level, ServerSubLevel sub, Vec3 exit) {
        BlockPos exitPos = BlockPos.containing(exit);
        BlockPos pool = null;
        double best = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(exitPos.offset(-2, -2, -2), exitPos.offset(2, 0, 2))) {
            if (!TwilightForestCompat.isAnyPortalBlock(level.getBlockState(pos))) continue;
            double distance = pos.distSqr(exitPos);
            if (distance < best) {
                best = distance;
                pool = pos.immutable();
            }
        }

        double centreX = exit.x;
        double centreZ = exit.z;
        double bottomY = exit.y;
        if (pool != null) {
            int minX = pool.getX();
            int maxX = pool.getX();
            int minZ = pool.getZ();
            int maxZ = pool.getZ();
            Set<BlockPos> seen = new HashSet<>();
            ArrayDeque<BlockPos> queue = new ArrayDeque<>();
            seen.add(pool);
            queue.add(pool);
            while (!queue.isEmpty() && seen.size() < MAX_TWILIGHT_POOL_BLOCKS) {
                BlockPos pos = queue.poll();
                minX = Math.min(minX, pos.getX());
                maxX = Math.max(maxX, pos.getX());
                minZ = Math.min(minZ, pos.getZ());
                maxZ = Math.max(maxZ, pos.getZ());
                for (Direction direction : Direction.Plane.HORIZONTAL) {
                    BlockPos next = pos.relative(direction);
                    if (!seen.contains(next) && TwilightForestCompat.isAnyPortalBlock(level.getBlockState(next))) {
                        seen.add(next);
                        queue.add(next);
                    }
                }
            }
            centreX = (minX + maxX + 1) / 2.0;
            centreZ = (minZ + maxZ + 1) / 2.0;
            bottomY = pool.getY() + 1;
        }

        AABB aabb = AabbUtil.worldAabb(sub);
        Vec3 subPos = subWorldPos(sub.logicalPose());
        Vec3 aabbCentre = aabb.getCenter();
        return new Vec3(centreX + (subPos.x - aabbCentre.x), bottomY + (subPos.y - aabb.minY),
                centreZ + (subPos.z - aabbCentre.z));
    }

    public static PortalDestination resolveEnderGateway(ServerLevel srcLevel, ServerSubLevel sub, PortalRect srcRect, BlockPos hitPos) {
        MinecraftServer server = srcLevel.getServer();
        ResourceKey<Level> dstKey = (srcLevel.dimension() == Level.END) ? Level.OVERWORLD : Level.END;
        ServerLevel dstLevel = server.getLevel(dstKey);
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] ender gateway: destination dimension {} not loaded; aborting", dstKey.location());
            return null;
        }

        Optional<BlockPos> linked = CreateEnderGatewayCompat.readLinkedPos(srcLevel, hitPos);
        if (linked.isEmpty()) {
            BlockPos min = srcRect.minCorner();
            outer:
            for (int w = 0; w < srcRect.width() && linked.isEmpty(); w++) {
                for (int h = 0; h < srcRect.height(); h++) {
                    BlockPos candidate = srcRect.axis() == Direction.Axis.X
                            ? min.offset(w, h, 0)
                            : min.offset(0, h, w);
                    linked = CreateEnderGatewayCompat.readLinkedPos(srcLevel, candidate);
                    if (linked.isPresent()) break outer;
                }
            }
        }
        if (linked.isEmpty()) {
            AeroPortals.LOGGER.debug("[AeroPortals] ender gateway at {} is not linked; skipping", hitPos);
            return null;
        }

        BlockPos linkedPos = linked.get();
        ensureChunksLoaded(dstLevel, linkedPos);
        if (!CreateEnderGatewayCompat.isPortalBlock(dstLevel.getBlockState(linkedPos))) {
            AeroPortals.LOGGER.warn("[AeroPortals] ender gateway at {} links to {} in {} but no gateway exists there; skipping",
                    hitPos, linkedPos, dstKey.location());
            return null;
        }
        PortalRect dstRect = PortalGeom.measureFromBlock(dstLevel, linkedPos, CreateEnderGatewayCompat.portalBlock());
        if (dstRect == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] destination ender gateway at {} failed rect measurement; skipping", linkedPos);
            return null;
        }

        Vec3 srcWorld = subWorldPos(sub.logicalPose());
        Vec3 subOffsetFromPortal = srcWorld.subtract(srcRect.centerWorld());
        Vec3 dstWorld = pushClearOfPortalPlane(srcLevel, sub, srcWorld, srcRect, dstRect,
                clampToWorldBorder(dstLevel, dstRect.centerWorld().add(subOffsetFromPortal)));

        AeroPortals.LOGGER.debug("[AeroPortals] ender gateway teleport: src dim={} subPos={} portalCenter={} -> dst dim={} portalCenter={} subPos={}",
                srcLevel.dimension().location(), srcWorld, srcRect.centerWorld(),
                dstKey.location(), dstRect.centerWorld(), dstWorld);

        return PortalDestination.of(dstLevel, dstWorld, true, "ender-gateway");
    }

    public static PortalDestination resolveCreateTeleporters(ServerLevel srcLevel, ServerSubLevel sub, BlockPos srcPortalBlock) {
        MinecraftServer server = srcLevel.getServer();
        Optional<CreateTeleportersCompat.Destination> destOpt = CreateTeleportersCompat.readDestination(srcLevel, srcPortalBlock);
        if (destOpt.isEmpty()) {
            AeroPortals.LOGGER.debug("[AeroPortals] create-teleporters portal at {} has no readable destination; skipping", srcPortalBlock);
            return null;
        }
        CreateTeleportersCompat.Destination dest = destOpt.get();
        ServerLevel dstLevel = server.getLevel(dest.dim());
        if (dstLevel == null) {
            AeroPortals.LOGGER.warn("[AeroPortals] create-teleporters dest dim {} not loaded; aborting", dest.dim().location());
            return null;
        }

        ensureChunksLoaded(dstLevel, dest.pos());
        Vec3 dstWorld = clampToWorldBorder(dstLevel, landingAboveBlock(sub, dest.pos()));

        AABB aabb = AabbUtil.worldAabb(sub).inflate(1.0);
        for (ServerPlayer p : srcLevel.players()) {
            if (Sable.HELPER.getTrackingSubLevel(p) == sub) {
                p.getPersistentData().putInt("PortalTeleportCooldown", VANILLA_PORTAL_COOLDOWN_OVERRIDE);
            }
        }
        for (Entity e : srcLevel.getEntities((Entity) null, aabb)) {
            e.getPersistentData().putInt("PortalTeleportCooldown", VANILLA_PORTAL_COOLDOWN_OVERRIDE);
        }

        AeroPortals.LOGGER.debug("[AeroPortals] create-teleporters teleport: src dim={} portalBlock={} -> dst dim={} targetPos={} landing={}",
                srcLevel.dimension().location(), srcPortalBlock, dest.dim().location(), dest.pos(), dstWorld);

        return PortalDestination.of(dstLevel, dstWorld, true, "create_teleporters");
    }

    private static final double PORTAL_EXIT_CLEARANCE = 1.5;

    private static final double EXIT_DIRECTION_MIN_SPEED = 0.05;

    private static Vec3 portalNormal(PortalRect rect) {
        return rect.axis() == Direction.Axis.X ? new Vec3(0.0, 0.0, 1.0) : new Vec3(1.0, 0.0, 0.0);
    }

    static double exitSide(ServerLevel srcLevel, ServerSubLevel sub, PortalRect srcRect, PortalRect dstRect) {
        if (srcRect == null) return 0.0;
        Vec3 dstNormal = portalNormal(dstRect);
        ServerSubLevelContainer container = SubLevelContainer.getContainer(srcLevel);
        if (container != null) {
            Vector3d velocity = container.physicsSystem().getPipeline().getLinearVelocity(sub, new Vector3d());
            double along = velocity.x * dstNormal.x + velocity.z * dstNormal.z;
            if (Math.abs(along) >= EXIT_DIRECTION_MIN_SPEED) return Math.signum(along);
        }
        Vec3 srcNormal = portalNormal(srcRect);
        Vec3 toPortal = srcRect.centerWorld().subtract(AabbUtil.worldAabb(sub).getCenter());
        Vec3 approach = srcNormal.scale(toPortal.dot(srcNormal));
        double along = approach.dot(dstNormal);
        if (Math.abs(along) < 1.0e-6) return 0.0;
        return Math.signum(along);
    }

    private static Vec3 pushClearOfPortalPlane(ServerLevel srcLevel, ServerSubLevel sub, Vec3 srcWorld,
                                               PortalRect srcRect, PortalRect dstRect, Vec3 dstWorld) {
        AABB aabb = AabbUtil.worldAabb(sub);
        boolean normalIsZ = dstRect.axis() == Direction.Axis.X;
        Vec3 dstPortalCenter = dstRect.centerWorld();
        double plane = normalIsZ ? dstPortalCenter.z : dstPortalCenter.x;
        double subCoord = normalIsZ ? dstWorld.z : dstWorld.x;
        double offMin = (normalIsZ ? aabb.minZ : aabb.minX) - (normalIsZ ? srcWorld.z : srcWorld.x);
        double offMax = (normalIsZ ? aabb.maxZ : aabb.maxX) - (normalIsZ ? srcWorld.z : srcWorld.x);
        double sign = exitSide(srcLevel, sub, srcRect, dstRect);
        if (sign == 0) sign = Math.signum(subCoord - plane);
        if (sign == 0) sign = 1;

        double adjusted;
        if (sign > 0) {
            adjusted = Math.max(subCoord, plane + PORTAL_EXIT_CLEARANCE - offMin);
        } else {
            adjusted = Math.min(subCoord, plane - PORTAL_EXIT_CLEARANCE - offMax);
        }
        if (adjusted == subCoord) return dstWorld;

        AeroPortals.LOGGER.debug("[AeroPortals] pushed sub {} clear of destination portal plane along {} ({} -> {})",
                sub.getUniqueId(), normalIsZ ? "Z" : "X", subCoord, adjusted);
        return normalIsZ
                ? new Vec3(dstWorld.x, dstWorld.y, adjusted)
                : new Vec3(adjusted, dstWorld.y, dstWorld.z);
    }

    private static Vec3 landingAboveBlock(ServerSubLevel sub, BlockPos warpPos) {
        int targetMinY = warpPos.getY() + 1;
        AABB aabb = AabbUtil.worldAabb(sub);
        Vec3 subPos = subWorldPos(sub.logicalPose());
        double dstY = targetMinY - (aabb.minY - subPos.y);
        return new Vec3(warpPos.getX() + 0.5, dstY, warpPos.getZ() + 0.5);
    }

    public static int loadedSurfaceY(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4);
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    private static Vec3 overworldSpawnLanding(ServerLevel overworld, ServerSubLevel sub) {
        BlockPos spawn = overworld.getSharedSpawnPos();
        int safeY = loadedSurfaceY(overworld, spawn.getX(), spawn.getZ());
        AABB aabb = AabbUtil.worldAabb(sub);
        Vec3 subPos = subWorldPos(sub.logicalPose());
        double dstY = (safeY + 1) - (aabb.minY - subPos.y);
        return new Vec3(spawn.getX() + 0.5, dstY, spawn.getZ() + 0.5);
    }

    public static void teleportToDimension(
            ServerLevel srcLevel,
            ServerSubLevel sub,
            ServerLevel dstLevel,
            Vec3 dstWorld,
            boolean validateLanding,
            String contextLabel) {
        executeChainMove(srcLevel, sub, dstLevel, dstWorld, validateLanding, contextLabel);
    }

    public static List<ServerSubLevel> transferGroup(ServerLevel source, ServerSubLevel root) {
        Map<UUID, ServerSubLevel> group = new LinkedHashMap<>();
        Set<UUID> followed = new HashSet<>();
        Collection<ServerSubLevel> found = List.of(root);
        boolean grew = true;
        while (grew) {
            grew = false;
            for (ServerSubLevel member : found) {
                if (!followed.add(member.getUniqueId())) continue;
                grew = true;
                for (ServerSubLevel linked : SubLevelHelper.getLoadingDependencyChain(member)) {
                    group.putIfAbsent(linked.getUniqueId(), linked);
                }
            }
            if (grew) found = SimulatedRopeCompat.withRopePartners(source, List.copyOf(group.values()));
        }
        return List.copyOf(group.values());
    }

    public static boolean teleportSpatial(ServerLevel source, ServerSubLevel sub, ServerLevel destination, Vec3 position, String label) {
        return executeChainMove(source, sub, destination, position, false, label, true, null).moved();
    }

    public static TransferResult warp(ServerLevel source, ServerSubLevel sub, ServerLevel destination, Vec3 position, String label) {
        return executeChainMove(source, sub, destination, position, true, label, true, null);
    }

    private static TransferResult executeChainMove(
            ServerLevel srcLevel,
            ServerSubLevel sub,
            ServerLevel dstLevel,
            Vec3 dstWorld,
            boolean validateLanding,
            String contextLabel) {
        return executeChainMove(srcLevel, sub, dstLevel, dstWorld, validateLanding, contextLabel, false, null);
    }

    private static TransferResult executeChainMove(ServerLevel srcLevel, ServerSubLevel sub, ServerLevel dstLevel,
                                            Vec3 dstWorld, boolean validateLanding, String contextLabel,
                                            boolean bypassPortalCooldown, UnaryOperator<Vec3> exitVelocity) {
        MinecraftServer server = srcLevel.getServer();
        Vec3 srcWorld = subWorldPos(sub.logicalPose());

        AabbUtil.ensureBoundsCurrent(sub);
        Collection<ServerSubLevel> chainRaw = transferGroup(srcLevel, sub);
        long currentTick = server.getTickCount();
        List<ServerSubLevel> chain = new ArrayList<>(chainRaw.size());
        for (ServerSubLevel s : chainRaw) {
            if (s.isRemoved() || (!bypassPortalCooldown && PortalCooldown.isOnCooldown(s.getUniqueId(), currentTick))) {
                AeroPortals.LOGGER.debug("[AeroPortals] group transfer rejected: member {} unavailable or on cooldown", s.getUniqueId());
                return TransferResult.of(s.isRemoved() ? TransferResult.Status.REJECTED : TransferResult.Status.ON_COOLDOWN);
            }
            chain.add(s);
        }
        if (chain.isEmpty()) {
            AeroPortals.LOGGER.warn("[AeroPortals] {} teleport: chain empty after cooldown filter; aborting", contextLabel);
            return TransferResult.of(TransferResult.Status.REJECTED);
        }
        if (chain.size() > 1) {
            AeroPortals.LOGGER.debug("[AeroPortals] {} teleport: dependency chain after filter: {} SubLevels will travel together: {}",
                    contextLabel, chain.size(),
                    chain.stream().map(s -> s.getUniqueId() + "@" + subWorldPos(s.logicalPose())).toList());
        }

        if (!SableBridge.canMoveGroup(srcLevel, dstLevel, chain)) return TransferResult.of(TransferResult.Status.REJECTED);

        SubLevelPreTransferEvent preEvent = new SubLevelPreTransferEvent(sub, srcLevel, dstLevel, chain, dstWorld, contextLabel);
        if (NeoForge.EVENT_BUS.post(preEvent).isCanceled()) {
            AeroPortals.LOGGER.debug("[AeroPortals] {} teleport cancelled by a listener{}",
                    contextLabel, preEvent.cancelReason() == null ? "" : ": " + preEvent.cancelReason());
            boolean redirectedJump = contextLabel.equals(WarpJumps.LABEL) && !preEvent.destination().equals(dstWorld);
            return TransferResult.cancelled(redirectedJump ? null : preEvent.cancelReason());
        }
        if (!preEvent.destination().equals(dstWorld)) {
            AeroPortals.LOGGER.debug("[AeroPortals] {} teleport destination changed by a listener: {} -> {}",
                    contextLabel, dstWorld, preEvent.destination());
            dstWorld = preEvent.destination();
        }
        if (contextLabel.equals(WarpJumps.LABEL) && WarpTrip.hasLockedOutRider(srcLevel, chain, dstLevel.dimension())) {
            return TransferResult.of(TransferResult.Status.REJECTED);
        }
        Vec3 translation = dstWorld.subtract(srcWorld);

        List<PendingMove> pending = new ArrayList<>(chain.size());
        for (ServerSubLevel chainedSub : chain) {
            if (chainedSub.isRemoved()) continue;
            Vec3 chainedSrcPos = subWorldPos(chainedSub.logicalPose());
            Vec3 chainedDstPos = clampToWorldBorder(dstLevel, chainedSrcPos.add(translation));
            pending.add(new PendingMove(chainedSub, chainedSrcPos, chainedDstPos));
        }

        for (PendingMove pm : pending) {
            holdDestinationChunks(dstLevel, pm.dstPos, holdRadiusFor(pm.sub));
        }

        if (validateLanding) {
            boolean clearBlocks = AeroPortalsConfig.CLEAR_DESTINATION_BLOCKS.get();
            if (clearBlocks) {
                for (PendingMove pm : pending) {
                    AABB box = AabbUtil.worldAabb(pm.sub).move(pm.dstPos.subtract(pm.srcPos));
                    for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY, box.minZ),
                            BlockPos.containing(box.maxX - 1e-6, box.maxY - 1e-6, box.maxZ - 1e-6))) {
                        BlockState state = dstLevel.getBlockState(pos);
                        if (state.getDestroySpeed(dstLevel, pos) < 0 && !isPortalRelated(dstLevel, pos)) {
                            if (!contextLabel.equals(WarpJumps.LABEL)) messageAbort(srcLevel, dstLevel, chain, pos, state);
                            return TransferResult.blocked(pos);
                        }
                    }
                }
            } else {
                double lift = 0.0;
                for (PendingMove pm : pending) {
                    Vec3 raised = raiseLandingUntilClear(dstLevel, pm.sub, pm.dstPos);
                    lift = Math.max(lift, raised.y - pm.dstPos.y);
                }
                if (lift > 0.0) {
                    AeroPortals.LOGGER.debug("[AeroPortals] {} teleport: lifting the arrival by {} block(s) to clear the ground at the destination",
                            contextLabel, lift);
                    translation = translation.add(0.0, lift, 0.0);
                    dstWorld = dstWorld.add(0.0, lift, 0.0);
                    List<PendingMove> lifted = new ArrayList<>(pending.size());
                    for (PendingMove pm : pending) {
                        lifted.add(new PendingMove(pm.sub, pm.srcPos, pm.dstPos.add(0.0, lift, 0.0)));
                    }
                    pending = lifted;
                    messageLift(srcLevel, chain, lift);
                }

                for (PendingMove pm : pending) {
                    Optional<BlockPos> blocker = validateLandingSpace(dstLevel, pm.sub, pm.srcPos, pm.dstPos);
                    if (blocker.isPresent()) {
                        BlockPos blockerPos = blocker.get();
                        BlockState blockerState = dstLevel.getBlockState(blockerPos);
                        AeroPortals.LOGGER.warn("[AeroPortals] {} teleport aborted: landing for sub {} blocked at {} by {} (dstAabb origin {})",
                                contextLabel, pm.sub.getUniqueId(), blockerPos,
                                blockerState.getBlock(), pm.dstPos);
                        if (!contextLabel.equals(WarpJumps.LABEL)) messageAbort(srcLevel, dstLevel, chain, blockerPos, blockerState);
                        return TransferResult.blocked(blockerPos);
                    }
                }
            }
        }

        List<SubMovePlan> plans = new ArrayList<>(pending.size());
        for (PendingMove pm : pending) {
            List<RiderBinding> chainRiders = captureRiders(srcLevel, pm.sub);
            List<EntityRiderBinding> chainEntities = captureEntityRiders(srcLevel, pm.sub);
            AeroPortals.LOGGER.debug("[AeroPortals] sub {} in chain: captured {} player(s), {} entity rider(s); dst={}",
                    pm.sub.getUniqueId(), chainRiders.size(), chainEntities.size(), pm.dstPos);
            plans.add(new SubMovePlan(pm.sub, pm.srcPos, pm.dstPos, chainRiders, chainEntities));
        }

        for (PendingMove pm : pending) {
            if (pm.sub == sub) WarpJumps.landingChosen(sub, pm.dstPos);
        }
        Map<UUID, SableBridge.Moved> results = SableBridge.moveGroup(srcLevel, dstLevel,
                plans.stream().map(plan -> new SableBridge.Request(plan.srcSub, plan.dstPos)).toList());
        if (results.size() != plans.size()) return TransferResult.of(TransferResult.Status.FAILED);
        if (validateLanding && AeroPortalsConfig.CLEAR_DESTINATION_BLOCKS.get()) {
            for (PendingMove pm : pending) clearLandingSpace(dstLevel, results.get(pm.sub.getUniqueId()).sub(), pm.dstPos, pm.dstPos);
        }
        Map<SubMovePlan, SableBridge.Moved> moved = new IdentityHashMap<>();
        for (SubMovePlan plan : plans) moved.put(plan, results.get(plan.srcSub.getUniqueId()));

        List<SubLevelTransferEvent.PlotMove> chainPlotMoves = new ArrayList<>(moved.size());
        for (SableBridge.Moved move : moved.values()) {
            chainPlotMoves.add(new SubLevelTransferEvent.PlotMove(
                    move.sub().getUniqueId(), move.oldRegionMin(), move.regionBlocks(), move.shift()));
        }

        for (Map.Entry<SubMovePlan, SableBridge.Moved> e : moved.entrySet()) {
            SubMovePlan plan = e.getKey();
            ServerSubLevel newSub = e.getValue().sub();
            if (AeroPortalsConfig.CLEAR_VELOCITY_ON_ARRIVAL.get()) {
                forceClientSync(dstLevel, newSub, true);
            } else {
                DeferredVelocityRestores.holdStill(server.getTickCount(), dstLevel, newSub, exitVelocity);
                forceClientSync(dstLevel, newSub, false);
            }

            Pose3dc newPose = newSub.logicalPose();
            float newYawBase = (float) YawMath.yawFromOrientation(newPose.orientation());
            Vec3 newSubPos = subWorldPos(newPose);

            for (RiderBinding rb : plan.riders) {
                ServerPlayer p = server.getPlayerList().getPlayer(rb.playerUuid());
                if (p == null) {
                    AeroPortals.LOGGER.warn("[AeroPortals] rider {} not online post-teleport; skipping", rb.playerUuid());
                    continue;
                }
                if (p.isPassenger()) {
                    p.stopRiding();
                }
                Vec3 worldFinal = newSubPos.add(rb.localOffset());
                float yaw = rb.yawDelta() + newYawBase;
                TransferTravelScope.allow(p, () -> p.teleportTo(dstLevel, worldFinal.x, worldFinal.y, worldFinal.z,
                        Collections.<RelativeMovement>emptySet(), yaw, rb.pitch()));
                if (p.serverLevel() != dstLevel) {
                    AeroPortals.LOGGER.warn("[AeroPortals] rider {} transfer to {} was rejected",
                            p.getUUID(), dstLevel.dimension().location());
                    continue;
                }
                p.setDeltaMovement(Vec3.ZERO);
                p.hurtMarked = true;
                p.fallDistance = 0.0f;
                holdUntilShipLoads(p, newSub);
                AeroPortals.LOGGER.debug("[AeroPortals] moved rider {} -> {} yaw={} pitch={}",
                        p.getGameProfile().getName(), worldFinal, yaw, rb.pitch());
            }

            replayEntityRiders(srcLevel, dstLevel, newSub, plan.entityRiders);
            DeferredClientSyncs.scheduleRetries(server.getTickCount(), dstLevel, newSub);
            DeferredRiderSettles.schedule(server.getTickCount(), dstLevel, newSub, plan.riders, plan.entityRiders);
            PortalCooldown.mark(newSub.getUniqueId(), server.getTickCount());
            PortalCooldown.suppressUntilLeftPortal(newSub.getUniqueId(), AabbUtil.worldAabb(newSub).getCenter());
            NeoForge.EVENT_BUS.post(new SubLevelTransferEvent(
                    newSub.getUniqueId(), newSub, srcLevel, dstLevel, translation,
                    e.getValue().shift(), chainPlotMoves));
        }

        AeroPortals.LOGGER.debug("[AeroPortals] {} teleport complete; moved {}/{} sub(s) from chain",
                contextLabel, moved.size(), plans.size());
        TeleportJournal.completeGroup(server, results.keySet(), srcLevel, dstLevel);
        return TransferResult.of(moved.size() == plans.size() && !moved.isEmpty()
                ? TransferResult.Status.MOVED : TransferResult.Status.FAILED);
    }

    private static void holdUntilShipLoads(ServerPlayer player, ServerSubLevel sub) {
        if (player.isSpectator() || player.isFallFlying() || player.getAbilities().flying) return;
        if (!player.connection.hasChannel(ClientboundFreezePlayerPacket.TYPE)) return;
        Vector3d deckSpot = sub.logicalPose().transformPositionInverse(
                new Vector3d(player.getX(), player.getY() + RIDER_HOLD_LIFT, player.getZ()));
        player.connection.send(new ClientboundCustomPayloadPacket(new ClientboundFreezePlayerPacket(sub.getUniqueId(), deckSpot)));
        if (player.connection.hasChannel(EffectPayloads.HoldRider.TYPE)) {
            PacketDistributor.sendToPlayer(player, new EffectPayloads.HoldRider(sub.getUniqueId(), new Vec3(deckSpot.x, deckSpot.y, deckSpot.z)));
        }
    }

    private record PendingMove(ServerSubLevel sub, Vec3 srcPos, Vec3 dstPos) {}

    private record SubMovePlan(
            ServerSubLevel srcSub,
            Vec3 srcPos,
            Vec3 dstPos,
            List<RiderBinding> riders,
            List<EntityRiderBinding> entityRiders) {}

    static void forceClientSync(ServerLevel dstLevel, ServerSubLevel sub, boolean clearVelocity) {
        ServerSubLevelContainer dstContainer = SubLevelContainer.getContainer(dstLevel);
        if (dstContainer == null) return;
        PhysicsPipeline pipeline = dstContainer.physicsSystem().getPipeline();
        Pose3dc pose = sub.logicalPose();
        if (clearVelocity) {
            pipeline.resetVelocity(sub);
        }
        pipeline.teleport(sub, pose.position(), pose.orientation());
        AeroPortals.LOGGER.debug("[AeroPortals] forced client-sync for sub {} at {} (clearVelocity={})",
                sub.getUniqueId(), pose.position(), clearVelocity);
    }

    public static final class DeferredClientSyncs {
        private static final Set<Long> DELAYS_TICKS = new LinkedHashSet<>(List.of(10L, 30L));
        private static final List<Pending> pending = Collections.synchronizedList(new ArrayList<>());
        public static AtomicInteger fireCount = new AtomicInteger(0);

        private record Pending(long targetTick, ServerLevel level, ServerSubLevel sub) {}

        public static void scheduleRetries(long currentTick, ServerLevel level, ServerSubLevel sub) {
            for (long delay : DELAYS_TICKS) {
                pending.add(new Pending(currentTick + delay, level, sub));
            }
        }

        public static void tick(long currentTick) {
            synchronized (pending) {
                Iterator<Pending> it = pending.iterator();
                while (it.hasNext()) {
                    Pending p = it.next();
                    if (p.targetTick > currentTick) continue;
                    if (!p.sub.isRemoved()) {
                        forceClientSync(p.level, p.sub, false);
                        fireCount.incrementAndGet();
                    }
                    it.remove();
                }
            }
        }
    }

    public static final class DeferredVelocityRestores {
        private static final long HOLD_TICKS = 20L;
        private static final double MIN_RESTORE_SQR = 1.0e-6;
        private static final List<Pending> pending = Collections.synchronizedList(new ArrayList<>());
        public static final AtomicInteger heldCount = new AtomicInteger(0);
        public static final AtomicInteger restoredCount = new AtomicInteger(0);
        public static final AtomicInteger skippedCount = new AtomicInteger(0);

        private record Pending(long targetTick, ServerLevel level, ServerSubLevel sub,
                               Vector3dc linear, Vector3dc angular) {}

        public static void holdStill(long currentTick, ServerLevel level, ServerSubLevel sub, UnaryOperator<Vec3> exitVelocity) {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
            if (container == null) return;
            PhysicsPipeline pipeline = container.physicsSystem().getPipeline();
            Vector3d linear = pipeline.getLinearVelocity(sub, new Vector3d());
            Vector3d angular = pipeline.getAngularVelocity(sub, new Vector3d());
            pipeline.resetVelocity(sub);
            if (exitVelocity != null) {
                Vec3 shaped = exitVelocity.apply(new Vec3(linear.x, linear.y, linear.z));
                if (shaped != null) linear.set(shaped.x, shaped.y, shaped.z);
            }
            if (linear.lengthSquared() < MIN_RESTORE_SQR && angular.lengthSquared() < MIN_RESTORE_SQR) return;
            pending.add(new Pending(currentTick + HOLD_TICKS, level, sub, linear, angular));
            heldCount.incrementAndGet();
            AeroPortals.LOGGER.debug("[AeroPortals] holding sub {} still for {} ticks so riders can regain footing; momentum to restore linear={} angular={}",
                    sub.getUniqueId(), HOLD_TICKS, linear, angular);
        }

        public static void tick(long currentTick) {
            synchronized (pending) {
                Iterator<Pending> it = pending.iterator();
                while (it.hasNext()) {
                    Pending p = it.next();
                    if (p.targetTick > currentTick) continue;
                    if (p.sub.isRemoved()) {
                        skippedCount.incrementAndGet();
                        AeroPortals.LOGGER.debug("[AeroPortals] sub {} no longer loaded at restore time; momentum {} dropped",
                                p.sub.getUniqueId(), p.linear);
                    } else {
                        restore(p);
                    }
                    it.remove();
                }
            }
        }

        private static void restore(Pending p) {
            ServerSubLevelContainer container = SubLevelContainer.getContainer(p.level);
            if (container == null) return;
            container.physicsSystem().getPipeline().addLinearAndAngularVelocity(p.sub, p.linear, p.angular);
            restoredCount.incrementAndGet();
            AeroPortals.LOGGER.debug("[AeroPortals] restored momentum to sub {}: linear={} angular={}",
                    p.sub.getUniqueId(), p.linear, p.angular);
        }
    }

    public static final class DeferredRiderSettles {
        private static final long WINDOW_TICKS = 60L;
        private static final double DRIFT_THRESHOLD_SQR = 1.0;
        private static final List<PendingSettle> pending = Collections.synchronizedList(new ArrayList<>());

        private record PendingSettle(long expiryTick, ServerLevel level, ServerSubLevel sub,
                                     List<RiderBinding> riders, List<EntityRiderBinding> entityRiders) {}

        public static void schedule(long currentTick, ServerLevel level, ServerSubLevel sub,
                                    List<RiderBinding> riders, List<EntityRiderBinding> entityRiders) {
            if (riders.isEmpty() && entityRiders.isEmpty()) return;
            pending.add(new PendingSettle(currentTick + WINDOW_TICKS, level, sub, riders, entityRiders));
        }

        public static void tick(long currentTick) {
            synchronized (pending) {
                Iterator<PendingSettle> it = pending.iterator();
                while (it.hasNext()) {
                    PendingSettle p = it.next();
                    if (p.sub.isRemoved()) {
                        it.remove();
                        continue;
                    }
                    settle(p);
                    if (currentTick >= p.expiryTick) {
                        it.remove();
                    }
                }
            }
        }

        private static void settle(PendingSettle p) {
            Vec3 subPos = subWorldPos(p.sub.logicalPose());
            AABB subBox = AabbUtil.worldAabb(p.sub).inflate(RIDER_REACQUIRE_MARGIN);
            MinecraftServer server = p.level.getServer();

            for (RiderBinding rb : p.riders) {
                ServerPlayer player = server.getPlayerList().getPlayer(rb.playerUuid());
                if (player == null || player.serverLevel() != p.level) continue;
                if (player.isSpectator() || player.isFallFlying() || player.getAbilities().flying) continue;
                Vec3 expected = subPos.add(rb.localOffset());
                Vec3 before = player.position();
                if (!driftedOff(before, expected, player.getBoundingBox(), subBox)) continue;
                player.teleportTo(p.level, expected.x, expected.y, expected.z,
                        Collections.<RelativeMovement>emptySet(), player.getYRot(), player.getXRot());
                player.setDeltaMovement(Vec3.ZERO);
                player.hurtMarked = true;
                player.fallDistance = 0.0f;
                AeroPortals.LOGGER.debug("[AeroPortals] settle correction: rider {} drifted off sub {} by {} (was at {}); moved back to {}",
                        player.getGameProfile().getName(), p.sub.getUniqueId(),
                        String.format("%.2f", before.distanceTo(expected)), before, expected);
            }

            for (EntityRiderBinding b : p.entityRiders) {
                Entity e = p.level.getEntity(b.entityUuid());
                if (e == null || !e.isAlive()) continue;
                Vec3 expected = subPos.add(b.localOffset());
                Vec3 before = e.position();
                if (!driftedOff(before, expected, e.getBoundingBox(), subBox)) continue;
                e.teleportTo(expected.x, expected.y, expected.z);
                e.setDeltaMovement(Vec3.ZERO);
                e.hurtMarked = true;
                e.fallDistance = 0.0f;
                AeroPortals.LOGGER.debug("[AeroPortals] settle correction: entity {} ({}) drifted off sub {} (was at {}); moved back to {}",
                        e.getType(), b.entityUuid(), p.sub.getUniqueId(), before, expected);
            }
        }

        private static boolean driftedOff(Vec3 actual, Vec3 expected, AABB riderBox, AABB subBox) {
            if (actual.distanceToSqr(expected) <= DRIFT_THRESHOLD_SQR) return false;
            return !subBox.intersects(riderBox);
        }
    }

    private static final int DESTINATION_HOLD_CHUNK_RADIUS = 2;
    private static final int MAX_HOLD_CHUNK_RADIUS = 8;
    private static final TicketType<ChunkPos> ARRIVAL_TICKET =
            TicketType.create("aeroportals_arrival", Comparator.comparingLong(ChunkPos::toLong), 60);

    public static void holdDestinationChunks(ServerLevel dstLevel, Vec3 dstPos) {
        holdDestinationChunks(dstLevel, dstPos, DESTINATION_HOLD_CHUNK_RADIUS);
    }

    public static void holdDestinationChunks(ServerLevel dstLevel, Vec3 dstPos, int chunkRadius) {
        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(dstPos));
        int radius = Math.min(MAX_HOLD_CHUNK_RADIUS, Math.max(DESTINATION_HOLD_CHUNK_RADIUS, chunkRadius));
        dstLevel.getChunkSource().addRegionTicket(ARRIVAL_TICKET, chunkPos, radius, chunkPos);
        AeroPortals.LOGGER.debug("[AeroPortals] holding destination chunks within {} chunk(s) of {} in {} while the ship arrives",
                radius, chunkPos, dstLevel.dimension().location());
    }

    private static int holdRadiusFor(ServerSubLevel sub) {
        return holdRadiusFor(AabbUtil.worldAabb(sub));
    }

    public static int holdRadiusFor(AABB box) {
        double halfSpan = Math.max(box.getXsize(), box.getZsize()) / 2.0;
        return (int) Math.ceil((halfSpan + 16.0) / 16.0);
    }

    private record DestinationResolution(PortalRect rect, boolean generated, PortalBuilder.Plan construction) {
        DestinationResolution(PortalRect rect, boolean generated) { this(rect, generated, null); }
    }

    private static DestinationResolution resolveDestinationPortal(ServerLevel dstLevel, PortalRect srcRect, BlockPos searchCenter) {
        int radius = AeroPortalsConfig.DEST_PORTAL_SEARCH_RADIUS.get();
        Optional<PortalRect> existing = radius > 0
                ? PortalGeom.findExistingPortal(dstLevel, searchCenter)
                : Optional.empty();

        if (existing.isPresent()) {
            PortalRect rect = existing.get();
            boolean axisMatch = rect.axis() == srcRect.axis();
            boolean bigEnough = rect.width() >= srcRect.width() && rect.height() >= srcRect.height();
            boolean withinRadius = rect.minCorner().distSqr(searchCenter) <= (long) radius * radius;

            if (axisMatch && bigEnough && withinRadius) {
                AeroPortals.LOGGER.debug("[AeroPortals] linking to existing destination portal at {} (axis={} {}x{})",
                        rect.minCorner(), rect.axis(), rect.width(), rect.height());
                return new DestinationResolution(rect, false);
            }
            AeroPortals.LOGGER.debug("[AeroPortals] existing dest portal at {} unsuitable (axisMatch={}, bigEnough={}, withinRadius={}); will generate",
                    rect.minCorner(), axisMatch, bigEnough, withinRadius);
        }

        if (!AeroPortalsConfig.GENERATE_MATCHING_PORTAL.get()) {
            AeroPortals.LOGGER.warn("[AeroPortals] no suitable destination portal and generation disabled; cannot resolve");
            return null;
        }

        BlockPos buildPos = chooseBuildOrigin(searchCenter, srcRect);
        AeroPortals.LOGGER.debug("[AeroPortals] generating matching portal at {} (axis={} {}x{})",
                buildPos, srcRect.axis(), srcRect.width(), srcRect.height());
        PortalBuilder.Plan generated = PortalBuilder.plan(dstLevel, buildPos, srcRect.axis(), srcRect.width(), srcRect.height());
        return new DestinationResolution(generated.rect(), true, generated);
    }

    private static BlockPos chooseBuildOrigin(BlockPos searchCenter, PortalRect srcRect) {
        int halfW = srcRect.width() / 2;
        int halfH = srcRect.height() / 2;
        if (srcRect.axis() == Direction.Axis.X) {
            return new BlockPos(searchCenter.getX() - halfW, searchCenter.getY() - halfH, searchCenter.getZ());
        }
        return new BlockPos(searchCenter.getX(), searchCenter.getY() - halfH, searchCenter.getZ() - halfW);
    }

    private static final int MAX_RAISE_ATTEMPTS = 64;

    public static Vec3 raiseLandingUntilClear(ServerLevel dstLevel, ServerSubLevel sub, Vec3 dstWorld) {
        Vec3 srcWorld = subWorldPos(sub.logicalPose());
        AABB srcAabb = AabbUtil.worldAabb(sub);
        double subHeight = srcAabb.getYsize();
        double ceiling = dstLevel.getMaxBuildHeight();
        if (dstLevel.dimensionType().hasCeiling()) {
            ceiling = Math.min(ceiling, dstLevel.getMinBuildHeight() + dstLevel.dimensionType().logicalHeight());
        }
        double maxBottom = ceiling - subHeight - 1;

        Vec3 candidate = dstWorld;
        for (int i = 0; i < MAX_RAISE_ATTEMPTS; i++) {
            Optional<BlockPos> blocker = validateLandingSpace(dstLevel, sub, srcWorld, candidate);
            if (blocker.isEmpty()) {
                if (candidate.y != dstWorld.y) {
                    AeroPortals.LOGGER.debug("[AeroPortals] raised landing for sub {} from y={} to y={} to clear destination terrain",
                            sub.getUniqueId(), dstWorld.y, candidate.y);
                }
                return candidate;
            }
            double curBottom = srcAabb.minY + (candidate.y - srcWorld.y);
            double step = Math.max(1.0, blocker.get().getY() + 1 - curBottom);
            double nextBottom = curBottom + step;
            if (nextBottom > maxBottom) break;
            candidate = new Vec3(candidate.x, candidate.y + step, candidate.z);
        }
        AeroPortals.LOGGER.debug("[AeroPortals] could not find a clear landing above y={} for sub {}; leaving landing unchanged",
                dstWorld.y, sub.getUniqueId());
        return dstWorld;
    }

    private static Optional<BlockPos> validateLandingSpace(ServerLevel dstLevel, ServerSubLevel sub, Vec3 srcWorld, Vec3 dstWorld) {
        AABB srcAabb = AabbUtil.worldAabb(sub);
        Vec3 translation = dstWorld.subtract(srcWorld);
        return firstBlocker(dstLevel, srcAabb.move(translation));
    }

    public static Optional<BlockPos> firstBlocker(ServerLevel dstLevel, AABB dstAabb) {
        int x0 = (int) Math.floor(dstAabb.minX);
        int y0 = (int) Math.floor(dstAabb.minY);
        int z0 = (int) Math.floor(dstAabb.minZ);
        int x1 = (int) Math.floor(dstAabb.maxX - 1.0e-6);
        int y1 = (int) Math.floor(dstAabb.maxY - 1.0e-6);
        int z1 = (int) Math.floor(dstAabb.maxZ - 1.0e-6);

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    cursor.set(x, y, z);
                    BlockState s = dstLevel.getBlockState(cursor);
                    if (s.isAir()) continue;
                    if (s.canBeReplaced()) continue;
                    if (s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) continue;
                    if (s.is(Blocks.END_GATEWAY)) continue;
                    if (isPortalRelated(dstLevel, cursor)) continue;
                    return Optional.of(cursor.immutable());
                }
            }
        }
        return Optional.empty();
    }

    private static int clearLandingSpace(ServerLevel dstLevel, ServerSubLevel sub, Vec3 srcWorld, Vec3 dstWorld) {
        AABB srcAabb = AabbUtil.worldAabb(sub);
        Vec3 translation = dstWorld.subtract(srcWorld);
        AABB dstAabb = srcAabb.move(translation);

        int x0 = (int) Math.floor(dstAabb.minX);
        int y0 = (int) Math.floor(dstAabb.minY);
        int z0 = (int) Math.floor(dstAabb.minZ);
        int x1 = (int) Math.floor(dstAabb.maxX - 1.0e-6);
        int y1 = (int) Math.floor(dstAabb.maxY - 1.0e-6);
        int z1 = (int) Math.floor(dstAabb.maxZ - 1.0e-6);

        int cleared = 0;
        int unbreakable = 0;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    cursor.set(x, y, z);
                    BlockState s = dstLevel.getBlockState(cursor);
                    if (s.isAir()) continue;
                    if (s.canBeReplaced()) continue;
                    if (s.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) continue;
                    if (s.is(Blocks.END_GATEWAY)) continue;
                    if (isPortalRelated(dstLevel, cursor)) continue;
                    if (s.getDestroySpeed(dstLevel, cursor) < 0) {
                        unbreakable++;
                        continue;
                    }
                    dstLevel.setBlock(cursor, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                    cleared++;
                }
            }
        }
        if (unbreakable > 0) {
            AeroPortals.LOGGER.warn("[AeroPortals] {} unbreakable block(s) inside the landing area for sub {} could not be cleared",
                    unbreakable, sub.getUniqueId());
        }
        return cleared;
    }

    private static boolean isPortalRelated(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (AeroPortalsApi.isPortalBlock(state)) return true;
        boolean deepWatersFrame = state.is(Blocks.COBBLED_DEEPSLATE);
        if (!deepWatersFrame && !isPortalFrameMaterial(state)) return false;
        for (Direction d : Direction.values()) {
            BlockState neighbor = level.getBlockState(pos.relative(d));
            if (deepWatersFrame ? DeepWatersCompat.isPortalBlock(neighbor) : AeroPortalsApi.isPortalBlock(neighbor)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isPortalFrameMaterial(BlockState state) {
        return state.is(Blocks.OBSIDIAN)
                || state.is(Blocks.GLOWSTONE)
                || state.is(Blocks.REINFORCED_DEEPSLATE);
    }

    private static Vec3 clampPortalCenterY(ServerLevel dstLevel, Vec3 portalCenter, int portalHeight) {
        DimensionType dim = dstLevel.dimensionType();
        int dimMinY = dim.minY();
        int playableMaxY = dimMinY + dim.logicalHeight() - 1;
        boolean hasRoofBedrock = dim.hasCeiling();
        int floorBuffer = hasRoofBedrock ? 6 : 1;
        int roofBuffer = hasRoofBedrock ? (5 + Math.max(1, portalHeight)) : 1;
        int safeMinY = dimMinY + floorBuffer;
        int safeMaxY = playableMaxY - roofBuffer;
        if (safeMaxY < safeMinY) safeMaxY = safeMinY;
        double clampedY = Math.max(safeMinY, Math.min(safeMaxY, portalCenter.y));
        if (clampedY != portalCenter.y) {
            AeroPortals.LOGGER.debug("[AeroPortals] clamped destination portal centre Y in {} from {} to {} (safe range [{}, {}])",
                    dstLevel.dimension().location(), portalCenter.y, clampedY, safeMinY, safeMaxY);
        }
        return new Vec3(portalCenter.x, clampedY, portalCenter.z);
    }

    public static Set<ServerPlayer> ridersOfChain(ServerLevel srcLevel, Collection<ServerSubLevel> chain) {
        Set<ServerPlayer> result = new HashSet<>();
        for (ServerSubLevel s : chain) {
            AABB subBox = AabbUtil.worldAabb(s).inflate(RIDER_REACQUIRE_MARGIN);
            for (ServerPlayer p : srcLevel.players()) {
                if (isAboard(p, s, subBox)) result.add(p);
            }
        }
        return result;
    }

    private static void messageLift(ServerLevel srcLevel, Collection<ServerSubLevel> chain, double lift) {
        Component msg = Component.literal(
                "AeroPortals: the ground was in the way on the other side, so you arrive "
                        + Math.round(lift) + " block(s) higher.")
                .withStyle(ChatFormatting.GRAY);
        for (ServerPlayer p : ridersOfChain(srcLevel, chain)) {
            p.sendSystemMessage(msg);
        }
    }

    private static void messageAbort(ServerLevel srcLevel, ServerLevel dstLevel, Collection<ServerSubLevel> chain,
                                     BlockPos blockerPos, BlockState blockerState) {
        String blockName = blockerState.getBlock().getName().getString();
        Component msg = Component.literal(
                "AeroPortals: teleport cancelled - landing in " + dstLevel.dimension().location()
                        + " is blocked by " + blockName
                        + " at " + blockerPos.getX() + ", " + blockerPos.getY() + ", " + blockerPos.getZ()
                        + ". Clear that area on the destination side and try again.")
                .withStyle(ChatFormatting.YELLOW);
        Set<ServerPlayer> riders = ridersOfChain(srcLevel, chain);
        for (ServerPlayer p : riders) {
            p.sendSystemMessage(msg);
        }
    }

    private static List<EntityRiderBinding> captureEntityRiders(ServerLevel srcLevel, ServerSubLevel sub) {
        List<EntityRiderBinding> out = new ArrayList<>();
        Pose3dc pose = sub.logicalPose();
        float subYawNow = (float) YawMath.yawFromOrientation(pose.orientation());
        Vec3 subPos = subWorldPos(pose);
        AABB aabb = AabbUtil.worldAabb(sub).inflate(1.0);
        for (Entity e : srcLevel.getEntities((Entity) null, aabb)) {
            if (e instanceof Player) continue;
            if (EntitySubLevelUtil.shouldKick(e)) continue;
            Vec3 offset = e.position().subtract(subPos);
            if (offset.lengthSqr() > MAX_RIDER_OFFSET_SQR) {
                AeroPortals.LOGGER.debug("[AeroPortals] skipping entity {} ({}) - lives in SubLevel-local space, not a world rider (offset {})",
                        e.getType(), e.getUUID(), offset);
                continue;
            }
            float yawDelta = e.getYRot() - subYawNow;
            out.add(new EntityRiderBinding(e.getUUID(), offset, yawDelta, e.getXRot()));
            e.setPortalCooldown(VANILLA_PORTAL_COOLDOWN_OVERRIDE);
            AeroPortals.LOGGER.debug("[AeroPortals] capture entity {} ({}) offset-from-sub={}",
                    e.getType(), e.getUUID(), offset);
        }
        return out;
    }

    private static void replayEntityRiders(ServerLevel srcLevel, ServerLevel dstLevel, ServerSubLevel newSub,
                                           List<EntityRiderBinding> bindings) {
        if (bindings.isEmpty()) return;
        Pose3dc newPose = newSub.logicalPose();
        float newYawBase = (float) YawMath.yawFromOrientation(newPose.orientation());
        Vec3 newSubPos = subWorldPos(newPose);
        for (EntityRiderBinding b : bindings) {
            Entity e = srcLevel.getEntity(b.entityUuid());
            if (e == null) {
                AeroPortals.LOGGER.warn("[AeroPortals] entity rider {} no longer in source dim; skipping", b.entityUuid());
                continue;
            }
            Vec3 worldFinal = newSubPos.add(b.localOffset());
            float yaw = b.yawDelta() + newYawBase;
            DimensionTransition transition = new DimensionTransition(
                    dstLevel, worldFinal, Vec3.ZERO, yaw, b.pitch(), DimensionTransition.DO_NOTHING);
            Entity newEntity = TransferTravelScope.allow(e, () -> e.changeDimension(transition));
            if (newEntity != null) {
                newEntity.fallDistance = 0.0f;
                AeroPortals.LOGGER.debug("[AeroPortals] moved entity {} ({}) -> {} yaw={}",
                        newEntity.getType(), b.entityUuid(), worldFinal, yaw);
            } else {
                AeroPortals.LOGGER.warn("[AeroPortals] entity {} ({}) changeDimension returned null", e.getType(), b.entityUuid());
            }
        }
    }

    private static Vec3 subWorldPos(Pose3dc pose) {
        Vector3dc p = pose.position();
        return new Vec3(p.x(), p.y(), p.z());
    }

    static boolean isAboard(ServerPlayer player, ServerSubLevel sub, AABB subBox) {
        if (Sable.HELPER.getTrackingSubLevel(player) == sub && !player.isSpectator()) return true;
        return Sable.HELPER.getLastTrackingSubLevel(player) == sub
                && subBox.intersects(player.getBoundingBox());
    }

    private static List<RiderBinding> captureRiders(ServerLevel srcLevel, ServerSubLevel sub) {
        List<RiderBinding> out = new ArrayList<>();
        Pose3dc pose = sub.logicalPose();
        float subYawNow = (float) YawMath.yawFromOrientation(pose.orientation());
        Vec3 subPos = subWorldPos(pose);
        AABB subBox = AabbUtil.worldAabb(sub).inflate(RIDER_REACQUIRE_MARGIN);
        for (ServerPlayer p : srcLevel.players()) {
            if (!isAboard(p, sub, subBox)) continue;
            Vec3 offset = p.position().subtract(subPos);
            float yawDelta = p.getYRot() - subYawNow;
            out.add(new RiderBinding(p.getUUID(), offset, yawDelta, p.getXRot()));
            p.setPortalCooldown(VANILLA_PORTAL_COOLDOWN_OVERRIDE);
            AeroPortals.LOGGER.debug("[AeroPortals] capture rider {} offset-from-sub={} yawDelta={}, suppressed vanilla portal travel",
                    p.getGameProfile().getName(), offset, yawDelta);
        }
        return out;
    }

    private static Vec3 clampToWorldBorder(ServerLevel level, Vec3 pos) {
        var border = level.getWorldBorder();
        double half = border.getSize() / 2.0;
        double cx = border.getCenterX();
        double cz = border.getCenterZ();
        double x = Math.max(cx - half, Math.min(cx + half, pos.x));
        double z = Math.max(cz - half, Math.min(cz + half, pos.z));
        return new Vec3(x, pos.y, z);
    }

    private static void ensureChunksLoaded(ServerLevel level, BlockPos center) {
        int cx = SectionPos.blockToSectionCoord(center.getX());
        int cz = SectionPos.blockToSectionCoord(center.getZ());
        for (int dx = -DEST_CHUNK_RADIUS; dx <= DEST_CHUNK_RADIUS; dx++) {
            for (int dz = -DEST_CHUNK_RADIUS; dz <= DEST_CHUNK_RADIUS; dz++) {
                level.getChunk(cx + dx, cz + dz);
            }
        }
    }
}
