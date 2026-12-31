package com.breakinblocks.aeroportals.compat.ponder;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.registry.ModBlocks;
import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpPart;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.foundation.PonderIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

public final class AeroPortalsPonder implements PonderPlugin {
    private static final BlockPos CORE = new BlockPos(3, 1, 3);

    public static void register() {
        PonderIndex.addPlugin(new AeroPortalsPonder());
    }

    @Override
    public String getModId() {
        return AeroPortals.MOD_ID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        helper.forComponents(ModBlocks.DIMENSIONAL_CORE.getId(), ModBlocks.INTERDIMENSIONAL_CORE.getId(), ModBlocks.CASING.getId())
                .addStoryBoard("portal_controller", AeroPortalsPonder::building)
                .addStoryBoard("portal_controller", AeroPortalsPonder::travelling);
        helper.forComponents(ModBlocks.FIELD_COIL.getId(), ModBlocks.BEACON.getId())
                .addStoryBoard("portal_controller", AeroPortalsPonder::travelling);
    }

    private static void form(SceneBuilder scene) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x != 0 || z != 0) {
                    scene.world().setBlock(CORE.offset(x, 0, z), place(ModBlocks.CASING.get().defaultBlockState(), x, z), false);
                }
                scene.world().setBlock(CORE.offset(x, 1, z), place(ModBlocks.DRIVE_PART.get().defaultBlockState(), x, z), false);
            }
        }
        scene.world().modifyBlock(CORE, state -> state.setValue(WarpCoreBlock.FORMED, true), false);
    }

    private static BlockState place(BlockState part, int x, int z) {
        return part.setValue(WarpPart.DX, x + 1).setValue(WarpPart.DZ, z + 1);
    }

    private static void building(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("portal_controller", "Building a Portal Controller");
        scene.configureBasePlate(0, 0, 7);
        scene.showBasePlate();
        scene.idle(15);
        scene.world().showSection(util.select().position(CORE), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(70).text("Place a Portal Controller on your airship")
                .pointAt(util.vector().topOf(CORE)).placeNearTarget().attachKeyFrame();
        scene.idle(80);
        for (int[] at : new int[][]{{-1, -1}, {0, -1}, {1, -1}, {1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}}) {
            scene.world().showSection(util.select().position(CORE.offset(at[0], 0, at[1])), Direction.DOWN);
            scene.idle(3);
        }
        scene.overlay().showText(60).text("Put 8 Portal Casings around it, and leave the layer above empty")
                .pointAt(util.vector().topOf(CORE.offset(-1, 0, -1))).placeNearTarget().attachKeyFrame();
        scene.idle(70);
        form(scene);
        scene.world().showSection(util.select().fromTo(2, 2, 2, 4, 2, 4), Direction.DOWN);
        scene.effects().indicateSuccess(CORE.above());
        scene.idle(20);
        scene.overlay().showText(80).text("Rotation, fuel, fluids and FE can go in through any casing")
                .pointAt(util.vector().blockSurface(CORE.offset(-1, 0, 0), Direction.WEST)).placeNearTarget().attachKeyFrame();
        scene.idle(90);
        scene.overlay().showControls(util.vector().topOf(CORE.above()), Pointing.DOWN, 60).rightClick().withItem(new ItemStack(Items.ENDER_PEARL));
        scene.overlay().showText(70).text("Right-click it to add fuel and choose where to go")
                .pointAt(util.vector().topOf(CORE.above())).placeNearTarget().attachKeyFrame();
        scene.idle(80);
        scene.markAsFinished();
    }

    private static void travelling(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("portal_travel", "Travelling with a Portal Controller");
        scene.configureBasePlate(0, 0, 7);
        scene.showBasePlate();
        form(scene);
        scene.idle(10);
        scene.world().showSection(util.select().fromTo(2, 1, 2, 4, 2, 4), Direction.DOWN);
        scene.idle(20);
        BlockPos beacon = util.grid().at(6, 1, 0);
        scene.world().showSection(util.select().position(beacon), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(80).text("Place a Portal Beacon where the ship should arrive. It can be in another dimension")
                .pointAt(util.vector().topOf(beacon)).placeNearTarget().attachKeyFrame();
        scene.idle(90);
        scene.world().showSection(util.select().position(0, 1, 3), Direction.DOWN);
        scene.idle(5);
        scene.world().showSection(util.select().position(6, 1, 3), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showText(80).text("Heavy ships need Field Coils. Put them anywhere on the ship that has the controller")
                .pointAt(util.vector().topOf(0, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(90);
        scene.world().modifyBlock(CORE, state -> state.setValue(WarpCoreBlock.ACTIVE, true), false);
        scene.effects().indicateSuccess(CORE.above());
        scene.overlay().showText(80).colored(PonderPalette.GREEN).text("Once charged, jump from the screen or with a redstone pulse")
                .pointAt(util.vector().topOf(CORE.above())).placeNearTarget().attachKeyFrame();
        scene.idle(90);
        scene.overlay().showText(80).colored(PonderPalette.RED)
                .text("Losing rotation, a casing or a needed coil during the countdown stops the jump and uses some fuel")
                .pointAt(util.vector().blockSurface(CORE.offset(-1, 0, 0), Direction.WEST)).placeNearTarget().attachKeyFrame();
        scene.idle(90);
        scene.markAsFinished();
    }
}
