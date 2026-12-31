package com.breakinblocks.aeroportals.compat;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.api.SubLevelTransferEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

@EventBusSubscriber(modid = AeroPortals.MOD_ID)
public final class SimulatedDockingFixup {
    private static final String SIMULATED_MOD_ID = "simulated";
    private static final String DOCKING_BE_CLASS_NAME = "dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity";
    private static final String OTHER_POS_FIELD = "otherConnectorPosition";
    private static final String MAGNETS_FIELD = "MAGNET_CONTROLLER";
    private static final String PAIRS_FIELD = "pairMap";

    private static volatile boolean attempted = false;
    private static volatile Class<?> dockingClass = null;
    private static volatile Field otherPosField = null;
    private static volatile Object magnets = null;
    private static volatile Field pairsField = null;
    private static volatile Method getPairMethod = null;

    private SimulatedDockingFixup() {}

    @SubscribeEvent
    public static void onSubLevelTransfer(SubLevelTransferEvent event) {
        if (!ModList.get().isLoaded(SIMULATED_MOD_ID)) return;
        if (!resolveReflectionTargets()) return;

        ServerSubLevel sub = event.newSub();
        int updated = remapDockingPositions(sub, event);
        if (updated > 0) {
            AeroPortals.LOGGER.debug("[AeroPortals] remapped {} Simulated docking-connector position(s) on sub {}",
                    updated, event.subUuid());
        }
    }

    private static boolean resolveReflectionTargets() {
        if (attempted) return dockingClass != null && otherPosField != null;
        synchronized (SimulatedDockingFixup.class) {
            if (attempted) return dockingClass != null && otherPosField != null;
            attempted = true;
            try {
                Class<?> cls = Class.forName(DOCKING_BE_CLASS_NAME);
                Field field = cls.getField(OTHER_POS_FIELD);
                dockingClass = cls;
                otherPosField = field;
                resolvePairLookup(cls);
                return true;
            } catch (ClassNotFoundException e) {
                AeroPortals.LOGGER.debug("[AeroPortals] Simulated docking-connector class not present; skipping fixup");
                return false;
            } catch (NoSuchFieldException e) {
                AeroPortals.LOGGER.warn("[AeroPortals] Simulated docking-connector field '{}' not found on {} (Simulated API changed?)",
                        OTHER_POS_FIELD, DOCKING_BE_CLASS_NAME);
                return false;
            }
        }
    }

    private static void resolvePairLookup(Class<?> docking) {
        try {
            Object controller = docking.getField(MAGNETS_FIELD).get(null);
            Field pairs = controller.getClass().getField(PAIRS_FIELD);
            getPairMethod = controller.getClass().getMethod("getPair", Level.class, BlockPos.class, BlockPos.class);
            pairsField = pairs;
            magnets = controller;
        } catch (ReflectiveOperationException e) {
            AeroPortals.LOGGER.warn("[AeroPortals] Simulated docking pairs are not accessible (Simulated API changed?); "
                    + "docked ships may need re-docking after same-dimension trips", e);
        }
    }

    private static void forgetStalePair(Level level, BlockPos pos, BlockPos other) {
        if (magnets == null) return;
        try {
            Object pair = getPairMethod.invoke(magnets, level, pos, other);
            if (pair == null) return;
            Map<?, ?> pairs = (Map<?, ?>) ((Map<?, ?>) pairsField.get(magnets)).get(level);
            pairs.values().remove(pair);
        } catch (ReflectiveOperationException ex) {
            AeroPortals.LOGGER.error("[AeroPortals] could not clear the old docking pair at {}", pos, ex);
        }
    }

    private static int remapDockingPositions(ServerSubLevel sub, SubLevelTransferEvent event) {
        int updated = 0;
        for (var chunkHolder : sub.getPlot().getLoadedChunks()) {
            LevelChunk chunk = chunkHolder.getChunk();
            for (BlockEntity be : chunk.getBlockEntities().values()) {
                if (!dockingClass.isInstance(be)) continue;
                try {
                    BlockPos current = (BlockPos) otherPosField.get(be);
                    if (current == null) continue;
                    BlockPos remapped = event.remapPlotPos(current);
                    forgetStalePair(sub.getLevel(), be.getBlockPos(), remapped);
                    if (remapped.equals(current)) continue;
                    otherPosField.set(be, remapped);
                    be.setChanged();
                    AeroPortals.LOGGER.debug("[AeroPortals] DockingConnectorBlockEntity @ {} otherConnectorPosition: {} -> {}",
                            be.getBlockPos(), current, remapped);
                    updated++;
                } catch (IllegalAccessException ex) {
                    AeroPortals.LOGGER.error("[AeroPortals] failed to access {}: {}", OTHER_POS_FIELD, ex.getMessage());
                }
            }
        }
        return updated;
    }
}
