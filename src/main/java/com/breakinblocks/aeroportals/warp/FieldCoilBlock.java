package com.breakinblocks.aeroportals.warp;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class FieldCoilBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    private static final VoxelShape UP = Shapes.or(box(0, 0, 0, 16, 3, 16), box(1, 3, 1, 15, 16, 15));
    private static final VoxelShape DOWN = Shapes.or(box(0, 13, 0, 16, 16, 16), box(1, 0, 1, 15, 13, 15));
    private static final VoxelShape NORTH = Shapes.or(box(0, 0, 13, 16, 16, 16), box(1, 1, 0, 15, 15, 13));
    private static final VoxelShape SOUTH = Shapes.or(box(0, 0, 0, 16, 16, 3), box(1, 1, 3, 15, 15, 16));
    private static final VoxelShape WEST = Shapes.or(box(13, 0, 0, 16, 16, 16), box(0, 1, 1, 13, 15, 15));
    private static final VoxelShape EAST = Shapes.or(box(0, 0, 0, 3, 16, 16), box(3, 1, 1, 16, 15, 15));

    public FieldCoilBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getClickedFace());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case UP -> UP;
            case DOWN -> DOWN;
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
        };
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
    }
}
