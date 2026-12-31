package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.api.SubLevelTransferEvent;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.portal.TransferResult;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(modid = AeroPortals.MOD_ID)
public final class WarpJumps {
    public static final String LABEL = "warp_drive";
    private static final Set<WarpDrive> QUEUED = new LinkedHashSet<>();
    private static final List<Runnable> BLASTS = new ArrayList<>();

    private static UUID movingShip;
    private static BlockPos movingCore;
    private static WarpDrive movingDrive;

    private WarpJumps() {}

    static void queue(WarpDrive drive) {
        QUEUED.add(drive);
    }

    static void explode(ServerLevel level, Vec3 centre, float power) {
        BLASTS.add(() -> level.explode(null, centre.x, centre.y, centre.z, power, Level.ExplosionInteraction.BLOCK));
    }

    static boolean isMoving() {
        return movingShip != null;
    }

    static void move(WarpDrive drive, WarpTrip trip, Vec3 arrival) {
        BlockPos oldCore = drive.owner().getBlockPos();
        movingShip = trip.ship().getUniqueId();
        movingCore = oldCore;
        movingDrive = drive;
        TransferResult result;
        try {
            result = PortalTeleport.warp(trip.source(), trip.ship(), trip.destination(), arrival, LABEL);
            ServerLevel level = result.moved() ? trip.destination() : trip.source();
            if (level.getBlockEntity(movingCore) instanceof WarpCoreHolder holder) {
                holder.drive().finishJump(result);
            } else {
                AeroPortals.LOGGER.warn("[AeroPortals] warp drive from {} not found at {} after its jump ({})",
                        oldCore, movingCore, result.status());
            }
        } finally {
            movingShip = null;
            movingCore = null;
            movingDrive = null;
        }
    }

    public static void landingChosen(ServerSubLevel ship, Vec3 landing) {
        if (movingDrive != null && ship.getUniqueId().equals(movingShip)) movingDrive.redirect(landing);
    }

    @SubscribeEvent
    public static void onTransfer(SubLevelTransferEvent event) {
        if (event.subUuid().equals(movingShip)) movingCore = event.remapPlotPos(movingCore);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!BLASTS.isEmpty()) {
            List<Runnable> blasts = List.copyOf(BLASTS);
            BLASTS.clear();
            blasts.forEach(Runnable::run);
        }
        if (QUEUED.isEmpty()) return;
        List<WarpDrive> due = List.copyOf(QUEUED);
        QUEUED.clear();
        for (WarpDrive drive : due) drive.performJump();
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        BLASTS.clear();
        QUEUED.clear();
    }
}
