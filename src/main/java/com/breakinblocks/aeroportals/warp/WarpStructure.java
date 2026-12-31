package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public final class WarpStructure {
    private WarpStructure() {}

    @FunctionalInterface
    private interface Visitor {
        boolean visit(BlockPos pos, int dx, int dy, int dz);
    }

    private static boolean all(BlockPos core, Visitor visitor) {
        for (int dy = 0; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dy == 0 && dx == 0 && dz == 0) continue;
                    if (!visitor.visit(core.offset(dx, dy, dz), dx, dy, dz)) return false;
                }
            }
        }
        return true;
    }

    private static boolean isPort(Direction facing, int dx, int dz) {
        return facing.getAxis() == Direction.Axis.Z ? dz == 0 && dx != 0 : dx == 0 && dz != 0;
    }

    private static BlockState expected(Direction facing, int dx, int dy, int dz) {
        if (dy == 1) return WarpPart.withOffset(ModBlocks.DRIVE_PART.get().defaultBlockState(), dx, dz);
        return WarpPart.withOffset(ModBlocks.CASING.get().defaultBlockState(), dx, dz)
                .setValue(WarpCasingBlock.PORT, isPort(facing, dx, dz));
    }

    public static boolean isFormed(BlockState core) {
        return core.getBlock() instanceof WarpCoreBlock && core.getValue(WarpCoreBlock.FORMED);
    }

    public static boolean intact(Level level, BlockPos core) {
        BlockState state = level.getBlockState(core);
        if (!isFormed(state)) return false;
        Direction facing = state.getValue(WarpCoreBlock.FACING);
        return all(core, (pos, dx, dy, dz) -> level.getBlockState(pos) == expected(facing, dx, dy, dz));
    }

    public static Component problem(Level level, BlockPos core) {
        Component[] found = new Component[1];
        all(core, (pos, dx, dy, dz) -> {
            BlockState state = level.getBlockState(pos);
            if (dy == 0) {
                if (state.getBlock() instanceof WarpCasingBlock casing && !casing.isFormed(state)) return true;
                found[0] = Component.translatable("message.aeroportals.drive.missing_casing", describe(dx, dz));
            } else {
                if (!level.isOutsideBuildHeight(pos) && state.canBeReplaced() && state.getFluidState().isEmpty()) return true;
                found[0] = Component.translatable("message.aeroportals.drive.above_blocked", describe(dx, dz), state.getBlock().getName());
            }
            return false;
        });
        return found[0];
    }

    private static Component describe(int dx, int dz) {
        if (dx == 0 && dz == 0) return Component.translatable("message.aeroportals.side.centre");
        String name = (dz < 0 ? "north" : dz > 0 ? "south" : "") + (dx < 0 ? "west" : dx > 0 ? "east" : "");
        return Component.translatable("message.aeroportals.side." + name);
    }

    public static boolean tryForm(ServerLevel level, BlockPos core) {
        BlockState state = level.getBlockState(core);
        if (!(state.getBlock() instanceof WarpCoreBlock) || isFormed(state) || problem(level, core) != null) return false;
        Direction facing = state.getValue(WarpCoreBlock.FACING);
        all(core, (pos, dx, dy, dz) -> {
            level.setBlock(pos, expected(facing, dx, dy, dz), 3);
            return true;
        });
        setCore(level, core, state.setValue(WarpCoreBlock.FORMED, true));
        refreshConnections(level, core);
        return true;
    }

    public static void unform(ServerLevel level, BlockPos core) {
        if (!isFormed(level.getBlockState(core))) return;
        if (level.getBlockEntity(core) instanceof WarpCoreHolder holder) holder.drive().onUnformed();
        setCore(level, core, level.getBlockState(core).setValue(WarpCoreBlock.FORMED, false).setValue(WarpCoreBlock.ACTIVE, false));
        all(core, (pos, dx, dy, dz) -> {
            BlockState part = level.getBlockState(pos);
            if (part.getBlock() instanceof WarpPart warpPart && warpPart.isFormed(part) && warpPart.corePos(part, pos).equals(core)) {
                release(level, pos, part);
            }
            return true;
        });
        refreshConnections(level, core);
    }

    static void release(ServerLevel level, BlockPos pos, BlockState part) {
        if (part.getBlock() instanceof WarpCasingBlock) {
            level.removeBlockEntity(pos);
            level.setBlock(pos, ModBlocks.CASING.get().defaultBlockState(), 3);
        } else {
            level.removeBlock(pos, false);
        }
        level.invalidateCapabilities(pos);
    }

    private static void setCore(ServerLevel level, BlockPos core, BlockState state) {
        if (level.getBlockEntity(core) instanceof WarpCoreHolder holder) holder.detachRotation();
        level.setBlock(core, state, 3);
    }

    private static void refreshConnections(ServerLevel level, BlockPos core) {
        level.invalidateCapabilities(core);
        all(core, (pos, dx, dy, dz) -> {
            level.invalidateCapabilities(pos);
            return true;
        });
    }

    private static WarpDrive driveAt(Level level, BlockPos pos, BlockState state) {
        BlockPos core = pos;
        if (state.getBlock() instanceof WarpPart part) {
            if (!part.isFormed(state)) return null;
            core = part.corePos(state, pos);
        }
        return isFormed(level.getBlockState(core)) && level.getBlockEntity(core) instanceof WarpCoreHolder holder ? holder.drive() : null;
    }

    static int comparatorSignal(Level level, BlockPos pos, BlockState state) {
        WarpDrive drive = driveAt(level, pos, state);
        return drive == null ? 0 : drive.signal();
    }

    static void neighbourChanged(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide) return;
        WarpDrive drive = driveAt(level, pos, state);
        if (drive != null) drive.onRedstone();
    }

    static boolean hasSignal(Level level, BlockPos core) {
        return level.hasNeighborSignal(core) || !all(core, (pos, dx, dy, dz) -> !level.hasNeighborSignal(pos));
    }

    static void updateComparators(Level level, BlockPos core) {
        level.updateNeighbourForOutputSignal(core, level.getBlockState(core).getBlock());
        all(core, (pos, dx, dy, dz) -> {
            level.updateNeighbourForOutputSignal(pos, level.getBlockState(pos).getBlock());
            return true;
        });
    }

    static void checkCoreSoon(ServerLevel level, BlockPos core) {
        BlockState state = level.getBlockState(core);
        if (state.getBlock() instanceof WarpCoreBlock) level.scheduleTick(core, state.getBlock(), 1);
    }

    static void checkPartsSoon(ServerLevel level, BlockPos core) {
        all(core, (pos, dx, dy, dz) -> {
            checkPartSoon(level, pos);
            return true;
        });
    }

    static void checkPartSoon(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof WarpPart part && part.isFormed(state)) level.scheduleTick(pos, state.getBlock(), 2);
    }

    static void checkCoresAround(ServerLevel level, BlockPos casing) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                checkCoreSoon(level, casing.offset(dx, 0, dz));
            }
        }
    }

    static void releaseIfOrphaned(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof WarpPart part && part.isFormed(state)
                && !isFormed(level.getBlockState(part.corePos(state, pos)))) {
            release(level, pos, state);
        }
    }
}
