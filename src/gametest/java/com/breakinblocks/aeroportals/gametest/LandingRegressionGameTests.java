package com.breakinblocks.aeroportals.gametest;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.api.*;
import com.breakinblocks.aeroportals.config.AeroPortalsConfig;
import com.breakinblocks.aeroportals.portal.*;
import com.breakinblocks.aeroportals.util.*;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.nio.file.Files;
import java.util.List;
import java.util.Optional;

@GameTestHolder("aeroportals")
@PrefixGameTestTemplate(false)
public class LandingRegressionGameTests {
    private static ServerSubLevel ship(GameTestHelper helper) {
        GameTestSupport.isolate(helper);
        BlockPos pos = helper.absolutePos(new BlockPos(7, 4, 7));
        helper.getLevel().setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), 3);
        return SubLevelAssemblyHelper.assembleBlocks(helper.getLevel(), pos, List.of(pos),
                new BoundingBox3i(pos.getX()-1, pos.getY()-1, pos.getZ()-1,
                        pos.getX()+1, pos.getY()+1, pos.getZ()+1));
    }

    @GameTest(batch="review_waterlogged", template="empty")
    public static void waterloggedSolidMustBlockLanding(GameTestHelper helper) throws Exception {
        ServerSubLevel sub = ship(helper);
        Vec3 src = new Vec3(sub.logicalPose().position().x(), sub.logicalPose().position().y(), sub.logicalPose().position().z());
        Vec3 dst = src.add(30, 20, 0);
        var box = AabbUtil.worldAabb(sub).move(dst.subtract(src));
        BlockPos obstacle = BlockPos.containing(box.minX, box.minY, box.minZ);
        helper.getLevel().setBlock(obstacle, Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true), 3);
        var method = PortalTeleport.class.getDeclaredMethod("validateLandingSpace", ServerLevel.class, ServerSubLevel.class, Vec3.class, Vec3.class);
        method.setAccessible(true);
        Optional<?> blocked = (Optional<?>) method.invoke(null, helper.getLevel(), sub, src, dst);
        helper.assertTrue(blocked.isPresent(), "Waterlogged solid slab was accepted as clear landing space");
        helper.succeed();
    }

    private static void assertArrivesPastPortal(GameTestHelper helper, ServerSubLevel sub, int portalOffsetZ) {
        BlockPos ship = helper.absolutePos(new BlockPos(7, 4, 7));
        PortalRect rect = new PortalRect(new BlockPos(ship.getX() - 1, ship.getY() - 1, ship.getZ() + portalOffsetZ),
                Direction.Axis.X, 2, 3);
        PortalDestination destination = PortalTeleport.resolveNether(helper.getLevel(), sub, rect);
        helper.assertTrue(destination != null && destination.construction() != null,
                "Nether destination was not resolved with a generated portal");
        double plane = destination.construction().rect().centerWorld().z;
        Vec3 src = new Vec3(sub.logicalPose().position().x(), sub.logicalPose().position().y(), sub.logicalPose().position().z());
        var arrival = AabbUtil.worldAabb(sub).move(destination.subWorldPos().subtract(src));
        if (portalOffsetZ < 0) {
            helper.assertTrue(arrival.maxZ < plane,
                    "Ship flying north arrived on the south side of the portal (maxZ=" + arrival.maxZ + ", plane=" + plane + ")");
        } else {
            helper.assertTrue(arrival.minZ > plane,
                    "Ship flying south arrived on the north side of the portal (minZ=" + arrival.minZ + ", plane=" + plane + ")");
        }
    }

    @GameTest(batch="review_exit_side", template="empty")
    public static void shipArrivesOnFarSideOfNetherPortal(GameTestHelper helper) {
        ServerSubLevel sub = ship(helper);
        int oldRadius = AeroPortalsConfig.DEST_PORTAL_SEARCH_RADIUS.get();
        AeroPortalsConfig.DEST_PORTAL_SEARCH_RADIUS.set(0);
        try {
            assertArrivesPastPortal(helper, sub, -3);
            assertArrivesPastPortal(helper, sub, 3);
        } finally {
            AeroPortalsConfig.DEST_PORTAL_SEARCH_RADIUS.set(oldRadius);
        }
        helper.succeed();
    }

    @GameTest(batch="review_nether_roof", template="empty")
    public static void blockedNetherLandingIsNotRaisedAboveRoof(GameTestHelper helper) {
        ServerSubLevel sub = ship(helper);
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "Nether not loaded");
        int x = 13000;
        int z = 13000;
        int roof = nether.getMinBuildHeight() + nether.dimensionType().logicalHeight() - 1;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -4; dx <= 4; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                for (int y = 100; y <= roof + 6; y++) {
                    cursor.set(x + dx, y, z + dz);
                    BlockState state = y < roof ? Blocks.NETHERRACK.defaultBlockState()
                            : y == roof ? Blocks.BEDROCK.defaultBlockState() : Blocks.AIR.defaultBlockState();
                    nether.setBlock(cursor, state, 3);
                }
            }
        }
        Vec3 landing = new Vec3(x + 0.5, 110.5, z + 0.5);
        Vec3 raised = PortalTeleport.raiseLandingUntilClear(nether, sub, landing);
        Vec3 src = new Vec3(sub.logicalPose().position().x(), sub.logicalPose().position().y(), sub.logicalPose().position().z());
        double top = AabbUtil.worldAabb(sub).move(raised.subtract(src)).maxY;
        helper.assertTrue(top <= roof,
                "Blocked Nether landing was raised to y=" + raised.y + ", putting the ship above the bedrock roof");
        helper.succeed();
    }

}
