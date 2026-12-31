package com.breakinblocks.aeroportals.gametest;

import com.breakinblocks.aeroportals.api.SubLevelPreTransferEvent;
import com.breakinblocks.aeroportals.api.SubLevelTransferEvent;
import com.breakinblocks.aeroportals.api.WarpCostEvent;
import com.breakinblocks.aeroportals.compat.SimulatedRopeCompat;
import com.breakinblocks.aeroportals.compat.TwilightForestCompat;
import com.breakinblocks.aeroportals.config.AeroPortalsConfig;
import com.breakinblocks.aeroportals.config.WarpDriveConfig;
import com.breakinblocks.aeroportals.net.EffectPayloads;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.registry.ModBlocks;
import com.breakinblocks.aeroportals.registry.ModDataComponents;
import com.breakinblocks.aeroportals.util.AabbUtil;
import com.breakinblocks.aeroportals.warp.DimensionArtifacts;
import com.breakinblocks.aeroportals.warp.PortalPresets;
import com.breakinblocks.aeroportals.warp.ViewSnapshot;
import com.breakinblocks.aeroportals.warp.WarpBeaconBlockEntity;
import com.breakinblocks.aeroportals.warp.WarpBeacons;
import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpCoreHolder;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.breakinblocks.aeroportals.warp.WarpFuelRecipe;
import com.breakinblocks.aeroportals.warp.WarpSounds;
import com.breakinblocks.aeroportals.warp.WarpStructure;
import com.breakinblocks.aeroportals.warp.WarpTier;
import com.breakinblocks.aeroportals.warp.WarpTrip;
import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

@GameTestHolder("aeroportals")
@PrefixGameTestTemplate(false)
public final class WarpDriveGameTests {
    private static final BlockPos CORE = new BlockPos(7, 5, 7);

    @GameTest(batch = "warpDrive_formsAndKeepsContents", template = "empty", timeoutTicks = 100)
    public static void warpDrive_formsAndKeepsContents(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.EAST);
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    helper.assertTrue(WarpStructure.intact(level, core), "The drive must form when its last part is placed");
                    WarpDrive drive = drive(level, core);
                    drive.artifacts().setStackInSlot(3, new ItemStack(Items.ENDER_EYE));
                    IItemHandler input = level.getCapability(Capabilities.ItemHandler.BLOCK, core.offset(1, 0, 1), Direction.UP);
                    helper.assertTrue(input != null, "A casing must accept items for the drive");
                    helper.assertTrue(input.insertItem(0, new ItemStack(Items.ENDER_PEARL, 2), false).isEmpty(), "Pearls must be accepted as fuel");
                    helper.assertTrue(input.insertItem(0, new ItemStack(Items.DIRT), true).getCount() == 1, "Dirt must not be accepted as fuel");
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(drive(level, core).fuel() == 200, "Two pearls must give 200 units, was " + drive(level, core).fuel());
                    level.destroyBlock(core.offset(-1, 0, 0), true);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    assertUnformed(helper, level, core, 7);
                    WarpDrive drive = drive(level, core);
                    helper.assertTrue(drive.fuel() == 200 && drive.artifacts().getStackInSlot(3).is(Items.ENDER_EYE),
                            "Fuel and artifacts must stay in the core");
                    helper.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, core.offset(1, 0, 1), Direction.UP) == null,
                            "A loose casing must not accept items");
                    level.setBlockAndUpdate(core.offset(-1, 0, 0), ModBlocks.CASING.get().defaultBlockState());
                })
                .thenIdle(4)
                .thenExecute(() -> {
                    helper.assertTrue(WarpStructure.intact(level, core), "Replacing the casing must form the drive again");
                    level.destroyBlock(core, true);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(core).inflate(6));
                    helper.assertTrue(drops.stream().filter(drop -> drop.getItem().is(Items.ENDER_EYE)).count() == 1,
                            "Breaking the core must drop its artifact once");
                    ItemStack dropped = drops.stream().map(ItemEntity::getItem)
                            .filter(stack -> stack.is(ModBlocks.DIMENSIONAL_CORE.get().asItem())).findFirst().orElse(ItemStack.EMPTY);
                    helper.assertTrue(!dropped.isEmpty() && dropped.toString().length() > 0, "Breaking the core must drop it");
                    helper.assertTrue(dropped.getComponentsPatch().toString().contains("200"), "The dropped core must keep its fuel");
                    assertNoFormedParts(helper, level, core);
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_staysFormedOnShips", template = "empty", timeoutTicks = 100)
    public static void warpDrive_staysFormedOnShips(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        build(level, core, ModBlocks.INTERDIMENSIONAL_CORE.get(), Direction.NORTH);
        BlockPos[] at = new BlockPos[1];
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    helper.assertTrue(WarpStructure.intact(level, core), "Fixture drive must form");
                    fill(drive(level, core), 3);
                    drive(level, core).artifacts().setStackInSlot(0, new ItemStack(Items.ENDER_EYE));
                })
                .thenIdle(5)
                .thenExecute(() -> at[0] = coreOn(level, assemble(level, core)))
                .thenIdle(8)
                .thenExecute(() -> {
                    assertCarried(helper, level, at[0], Direction.NORTH);
                    helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, new AABB(core).inflate(6)).isEmpty(),
                            "Assembling a ship must not drop the drive's contents");
                    assertNoFormedParts(helper, level, core);
                    SubLevelAssemblyHelper.moveBlocks(level, new SubLevelAssemblyHelper.AssemblyTransform(at[0], core, 1,
                            Rotation.COUNTERCLOCKWISE_90, level), parts(at[0]));
                })
                .thenIdle(8)
                .thenExecute(() -> assertCarried(helper, level, core, Direction.WEST))
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_splitUnforms", template = "empty", timeoutTicks = 100)
    public static void warpDrive_splitUnforms(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        BlockPos[] at = new BlockPos[1];
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    helper.assertTrue(WarpStructure.intact(level, core), "Fixture drive must form");
                    drive(level, core).artifacts().setStackInSlot(0, new ItemStack(Items.ENDER_EYE));
                    List<BlockPos> half = parts(core).stream().filter(pos -> pos.getX() >= core.getX()).toList();
                    ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(level, core, half, bounds(core));
                    at[0] = coreOn(level, ship);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(!WarpStructure.isFormed(level.getBlockState(at[0])), "Half a drive must not stay formed");
                    helper.assertTrue(drive(level, at[0]).artifacts().getStackInSlot(0).is(Items.ENDER_EYE), "The core must keep its artifact");
                    assertNoFormedParts(helper, level, at[0]);
                    assertNoFormedParts(helper, level, core);
                    for (int dz = -1; dz <= 1; dz++) {
                        helper.assertTrue(level.getBlockState(core.offset(-1, 0, dz)).is(ModBlocks.CASING.get()), "The casings left behind must survive");
                    }
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_sameDimensionTripPaysOnce", template = "empty", timeoutTicks = 900)
    public static void warpDrive_sameDimensionTripPaysOnce(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos beacon = helper.absolutePos(CORE).atY(120).offset(700, 0, 300);
        trip(helper, ModBlocks.DIMENSIONAL_CORE.get(), level, beacon, true);
    }

    @GameTest(batch = "warpDrive_crossDimensionTripPaysOnce", template = "empty", timeoutTicks = 1800)
    public static void warpDrive_crossDimensionTripPaysOnce(GameTestHelper helper) {
        prepare(helper, false, true, true);
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        BlockPos start = helper.absolutePos(CORE);
        BlockPos beacon = new BlockPos(start.getX() / 8 + 60, 60, start.getZ() / 8 + 60);
        for (BlockPos pos : BlockPos.betweenClosed(beacon.offset(-5, 0, -5), beacon.offset(5, 12, 5))) {
            nether.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        trip(helper, ModBlocks.INTERDIMENSIONAL_CORE.get(), nether, beacon, false);
    }

    private static void trip(GameTestHelper helper, Block block, ServerLevel destination, BlockPos beaconPos, boolean repeat) {
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID beacon = beacon(destination, beaconPos, pilot);
        build(level, core, block, Direction.NORTH);
        UUID[] id = new UUID[1];
        int[] cost = new int[2];
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    fill(drive(level, core), 16);
                    drive(level, core).artifacts().setStackInSlot(2, new ItemStack(Items.ENDER_EYE));
                    if (AeroPortalsConfig.INTERDIMENSIONAL_DRIVE.feEnabled.get()) {
                        IEnergyStorage power = level.getCapability(Capabilities.EnergyStorage.BLOCK, core.offset(0, 1, 1), Direction.UP);
                        for (int i = 0; i < 40; i++) power.receiveEnergy(50_000, false);
                    }
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    ServerSubLevel ship = assemble(level, core);
                    id[0] = ship.getUniqueId();
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    helper.assertTrue(drive.fuel() == 1600, "Fixture fuel must survive assembly, was " + drive.fuel());
                    drive.select(pilot, beacon);
                    drive.charge(pilot);
                    helper.assertTrue(drive.state() == WarpDrive.State.CHARGING, "Charging must start, refused with " + drive.notice());
                    helper.assertTrue(drive.display().is(Items.ENDER_PEARL), "An ender pearl must be shown when no artifact is needed");
                    helper.assertTrue(level.getBlockState(drive.owner().getBlockPos()).getValue(WarpCoreBlock.ACTIVE), "A charging drive must look active");
                })
                .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0]).state() == WarpDrive.State.READY,
                        "Drive is " + driveOf(level, id[0]).state() + " " + driveOf(level, id[0]).notice()))
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    WarpTrip.Plan plan = WarpTrip.plan(level, drive.owner().getBlockPos(), drive.tier(), beacon, pilot.getUUID());
                    helper.assertTrue(plan.trip() != null, "The trip must still be possible");
                    cost[0] = (int) plan.trip().fuel();
                    cost[1] = (int) plan.trip().energy();
                    helper.assertTrue(cost[0] > 0, "The trip must cost fuel");
                    drive.jump();
                    helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, "The countdown must start, refused with " + drive.notice());
                })
                .thenWaitUntil(() -> helper.assertTrue(ship(destination, id[0]) != null
                        && driveOf(destination, id[0]).state() == WarpDrive.State.COOLDOWN, "The ship has not arrived"))
                .thenIdle(5)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(destination, id[0]);
                    helper.assertTrue(destination == level || ship(level, id[0]) == null, "The ship must not exist in both dimensions");
                    helper.assertTrue(Math.abs(drive.fuel() - (1600 - cost[0])) <= 2, "The trip must be paid once: had 1600, cost " + cost[0] + ", left " + drive.fuel());
                    if (cost[1] > 0) {
                        helper.assertTrue(Math.abs(drive.energy() - (2_000_000 - cost[1])) <= 2000, "FE must be paid once: cost " + cost[1] + ", left " + drive.energy());
                    }
                    helper.assertTrue(WarpStructure.intact(destination, drive.owner().getBlockPos()), "The drive must arrive formed");
                    helper.assertTrue(drive.artifacts().getStackInSlot(2).is(Items.ENDER_EYE), "The artifact must make the trip");
                    helper.assertTrue(drive.display().isEmpty(), "The display must be empty after the trip");
                    AABB box = AabbUtil.worldAabb(ship(destination, id[0]));
                    helper.assertTrue(Math.abs(box.getCenter().x - beaconPos.getCenter().x) < 2 && Math.abs(box.getCenter().z - beaconPos.getCenter().z) < 2,
                            "The ship must arrive over the beacon, was at " + box.getCenter());
                    if (repeat) assertStacksAbove(helper, destination, beaconPos, id[0], pilot, beacon);
                })
                .thenSucceed();
    }

    private static void assertStacksAbove(GameTestHelper helper, ServerLevel level, BlockPos beaconPos, UUID parked, ServerPlayer pilot, UUID beacon) {
        BlockPos other = helper.absolutePos(CORE);
        build(level, other, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        WarpStructure.tryForm(level, other);
        BlockPos otherCore = coreOn(level, assemble(level, other));
        WarpTrip.Plan plan = WarpTrip.plan(level, otherCore, drive(level, otherCore).tier(), beacon, pilot.getUUID());
        helper.assertTrue(plan.trip() != null, "A second ship must be able to plan the trip");
        WarpTrip.Arrival arrival = plan.trip().findArrival();
        helper.assertTrue(arrival.position() != null, "A second ship must find room, blocked at " + arrival.blocker());
        AABB landed = plan.trip().box().move(arrival.position().subtract(position(plan.trip().ship())));
        helper.assertTrue(!landed.intersects(AabbUtil.worldAabb(ship(level, parked))), "A second ship must not arrive inside the parked one");
    }

    @GameTest(batch = "warpDrive_refusalsCostNothing", template = "empty", timeoutTicks = 900)
    public static void warpDrive_refusalsCostNothing(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        ServerPlayer stranger = FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(UUID.randomUUID(), "stranger"));
        BlockPos here = core.atY(120).offset(-600, 0, 0);
        UUID far = beacon(level, here, pilot);
        UUID other = beacon(nether, new BlockPos(-80, 60, -80), pilot);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[1];
        Consumer<SubLevelPreTransferEvent> refuse = event -> {
            if (event.sub().getUniqueId().equals(id[0])) event.cancel("not today");
        };
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    drive(level, core).select(pilot, far);
                    drive(level, core).charge(pilot);
                    helper.assertTrue(drive(level, core).state() == WarpDrive.State.IDLE && drive(level, core).notice() != null,
                            "A drive on the ground must refuse to charge");
                    id[0] = assemble(level, core).getUniqueId();
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    drive.select(pilot, far);
                    drive.charge(pilot);
                    helper.assertTrue(drive.state() == WarpDrive.State.IDLE, "An empty drive must refuse to charge");
                    fill(drive, 16);
                    ((WarpBeaconBlockEntity) level.getBlockEntity(here)).edit(pilot, "Home", false);
                    drive.charge(stranger);
                    helper.assertTrue(drive.state() == WarpDrive.State.IDLE, "A stranger must not use a private beacon");
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    drive.select(pilot, other);
                    drive.charge(pilot);
                    helper.assertTrue(drive.state() == WarpDrive.State.IDLE, "The dimensional tier must refuse another dimension");
                    drive.select(pilot, far);
                    drive.charge(pilot);
                    helper.assertTrue(drive.state() == WarpDrive.State.CHARGING, "Charging must start, refused with " + drive.notice());
                })
                .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0]).state() == WarpDrive.State.READY,
                        "Drive is " + driveOf(level, id[0]).state() + " " + driveOf(level, id[0]).notice()))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, SubLevelPreTransferEvent.class, refuse);
                    driveOf(level, id[0]).jump();
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(refuse);
                    WarpDrive drive = driveOf(level, id[0]);
                    helper.assertTrue(drive.state() == WarpDrive.State.READY && drive.fuel() == 1600,
                            "A cancelled jump must cost nothing, state " + drive.state() + " fuel " + drive.fuel());
                    helper.assertTrue(drive.notice() != null && drive.notice().getString().contains("not today"), "The reason must be shown");
                    level.destroyBlock(here, false);
                    drive.jump();
                })
                .thenIdle(12)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    helper.assertTrue(drive.state() != WarpDrive.State.COUNTDOWN && drive.fuel() == 1600, "Removing the beacon must stop the trip for free");
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_unfinishedTripSettles", template = "empty", timeoutTicks = 200)
    public static void warpDrive_unfinishedTripSettles(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[1];
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> fill(drive(level, core), 5))
                .thenIdle(10)
                .thenExecute(() -> id[0] = assemble(level, core).getUniqueId())
                .thenIdle(5)
                .thenExecute(() -> loadPending(level, id[0], new Vec3(5000, 0, 0), Vec3.ZERO))
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(driveOf(level, id[0]).fuel() == 500, "A ship still at its start must not pay, left " + driveOf(level, id[0]).fuel());
                    loadPending(level, id[0], Vec3.ZERO, new Vec3(-5000, 0, 0));
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(driveOf(level, id[0]).fuel() == 380, "A ship at its destination must pay, left " + driveOf(level, id[0]).fuel());
                    helper.assertTrue(driveOf(level, id[0]).state() == WarpDrive.State.COOLDOWN, "A finished trip must start the cooldown");
                })
                .thenIdle(3)
                .thenExecute(() -> helper.assertTrue(driveOf(level, id[0]).fuel() == 380, "The trip must be paid only once"))
                .thenSucceed();
    }

    private static void loadPending(ServerLevel level, UUID id, Vec3 to, Vec3 from) {
        WarpDrive drive = driveOf(level, id);
        Vec3 now = position(ship(level, id));
        CompoundTag root = new CompoundTag();
        drive.save(root, level.registryAccess(), false);
        CompoundTag pending = new CompoundTag();
        String dimension = level.dimension().location().toString();
        pending.putString("from_dimension", dimension);
        pending.putString("to_dimension", dimension);
        for (String end : new String[]{"from", "to"}) {
            Vec3 pos = now.add(end.equals("from") ? from : to);
            pending.putDouble(end + "_x", pos.x);
            pending.putDouble(end + "_y", pos.y);
            pending.putDouble(end + "_z", pos.z);
        }
        pending.putInt("fuel", 120);
        root.getCompound("WarpDrive").put("pending", pending);
        drive.load(root, level.registryAccess(), false);
    }

    @GameTest(batch = "warpDrive_rotationChargesThroughCasing", template = "empty", timeoutTicks = 900)
    public static void warpDrive_rotationChargesThroughCasing(GameTestHelper helper) {
        prepare(helper, true, true, false);
        AeroPortalsConfig.DIMENSIONAL_DRIVE.chargeTicks.set(400);
        AeroPortalsConfig.DIMENSIONAL_DRIVE.failureMode.set(WarpDriveConfig.FailureMode.NONE);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        BlockPos motor = core.offset(2, 0, 0);
        ServerPlayer pilot = pilot(level);
        UUID beacon = beacon(level, core.atY(120).offset(0, 0, 500), pilot);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        Block motorBlock = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:creative_motor"));
        helper.assertTrue(motorBlock != Blocks.AIR, "Create must be present");
        level.setBlockAndUpdate(motor, motorBlock.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
        setMotor(level, motor, 16);
        UUID[] id = new UUID[1];
        double[] progress = new double[1];
        helper.startSequence()
                .thenIdle(10)
                .thenExecute(() -> {
                    fill(drive(level, core), 16);
                    helper.assertTrue(speed(level, core) == 16, "Rotation must reach the core through the casing, was " + speed(level, core));
                    helper.assertTrue(drive(level, core).stressPerRpm() == 0, "An idle drive must not use stress");
                    List<BlockPos> blocks = new ArrayList<>(parts(core));
                    blocks.add(motor);
                    id[0] = SubLevelAssemblyHelper.assembleBlocks(level, core, blocks, bounds(core)).getUniqueId();
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    BlockPos at = driveOf(level, id[0]).owner().getBlockPos();
                    helper.assertTrue(speed(level, at) == 16, "Rotation must still arrive on a ship, was " + speed(level, at));
                    WarpDrive drive = driveOf(level, id[0]);
                    drive.select(pilot, beacon);
                    drive.charge(pilot);
                    helper.assertTrue(drive.state() == WarpDrive.State.CHARGING, "Charging must start, refused with " + drive.notice());
                    helper.assertTrue(drive.stressPerRpm() >= 4, "A charging drive must use stress");
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    helper.assertTrue(drive.progress() == 0, "16 RPM is too slow to charge, progress was " + drive.progress());
                    setMotor(level, drive.owner().getBlockPos().offset(2, 0, 0), 128);
                })
                .thenIdle(10)
                .thenExecute(() -> progress[0] = driveOf(level, id[0]).progress())
                .thenIdle(20)
                .thenExecute(() -> {
                    double gained = driveOf(level, id[0]).progress() - progress[0];
                    helper.assertTrue(Math.abs(gained - 0.1) < 0.011, "128 RPM must charge twice as fast as 64, gained " + gained + " in 20 ticks");
                })
                .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0]).state() == WarpDrive.State.READY,
                        "Drive is " + driveOf(level, id[0]).state() + " " + driveOf(level, id[0]).notice()))
                .thenExecute(() -> {
                    AeroPortalsConfig.DIMENSIONAL_DRIVE.countdownTicks.set(60);
                    WarpDrive drive = driveOf(level, id[0]);
                    drive.jump();
                    helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, "The countdown must start");
                    setMotor(level, drive.owner().getBlockPos().offset(2, 0, 0), 0);
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    BlockPos at = driveOf(level, id[0]).owner().getBlockPos();
                    helper.assertTrue(speed(level, at) == 0, "Fixture rotation must drop, was " + speed(level, at));
                    setMotor(level, at.offset(2, 0, 0), 128);
                })
                .thenIdle(8)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, "A two tick drop must not stop the countdown, state " + drive.state());
                    level.destroyBlock(drive.owner().getBlockPos().offset(2, 0, 0), false);
                })
                .thenIdle(8)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    helper.assertTrue(drive.state() == WarpDrive.State.READY && drive.fuel() == 1600,
                            "Losing rotation must stop the countdown, state " + drive.state() + " fuel " + drive.fuel());
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_coilsSetTheMassLimit", template = "empty", timeoutTicks = 400)
    public static void warpDrive_coilsSetTheMassLimit(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 0), pilot);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[2];
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    fill(drive(level, core), 16);
                    id[0] = assemble(level, core).getUniqueId();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    double mass = WarpTrip.mass(List.of(ship(level, id[0])));
                    helper.assertTrue(mass > 2, "Fixture ship needs mass, was " + mass);
                    drive.tier().config().baseMass.set(mass - 1);
                    drive.tier().config().massPerCoil.set(mass);
                    drive.select(pilot, far);
                    drive.charge(pilot);
                    helper.assertTrue(drive.state() == WarpDrive.State.IDLE && drive.notice() != null, "A ship over the limit must not charge");
                    helper.assertTrue(drive.status(pilot).rows().stream().anyMatch(row -> !row.met()
                            && row.text().getString().contains("Mass")), "The checklist must show the mass as not met");
                    level.setBlockAndUpdate(drive.owner().getBlockPos().offset(2, 0, 0), ModBlocks.FIELD_COIL.get().defaultBlockState());
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    drive.charge(pilot);
                    helper.assertTrue(drive.state() == WarpDrive.State.CHARGING, "One Field Coil must be enough, refused with " + drive.notice());
                    helper.assertTrue(drive.coils().equals(List.of(new BlockPos(2, 0, 0))), "The drive must know its coil, knew " + drive.coils());
                })
                .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0]).state() == WarpDrive.State.READY,
                        "Drive is " + driveOf(level, id[0]).state() + " " + driveOf(level, id[0]).notice()))
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    drive.tier().config().countdownTicks.set(60);
                    drive.jump();
                    helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, "The countdown must start, refused with " + drive.notice());
                    level.setBlockAndUpdate(drive.owner().getBlockPos().offset(2, 0, 0), Blocks.AIR.defaultBlockState());
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    helper.assertTrue(drive.state() == WarpDrive.State.COOLDOWN && drive.fuel() < 1600 && drive.fuel() > 1500,
                            "Breaking a needed coil must fizzle, state " + drive.state() + " fuel " + drive.fuel());
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_failureModes", template = "empty", timeoutTicks = 600)
    public static void warpDrive_failureModes(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 300), pilot);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[1];
        int[] cost = new int[1];
        int[] blasts = new int[1];
        Consumer<ExplosionEvent.Start> count = event -> {
            blasts[0]++;
            event.setCanceled(true);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, ExplosionEvent.Start.class, count);
        var sequence = helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    fill(drive(level, core), 16);
                    id[0] = assemble(level, core).getUniqueId();
                    drive(level, coreOn(level, ship(level, id[0]))).tier().config().cooldownTicks.set(0);
                    drive(level, coreOn(level, ship(level, id[0]))).tier().config().countdownTicks.set(60);
                })
                .thenIdle(20);
        for (WarpDriveConfig.FailureMode mode : WarpDriveConfig.FailureMode.values()) {
            sequence.thenExecute(() -> {
                        WarpDrive drive = driveOf(level, id[0]);
                        drive.setStored(1600, 0);
                        blasts[0] = 0;
                        drive.tier().config().failureMode.set(mode);
                        WarpStructure.tryForm(level, drive.owner().getBlockPos());
                        drive.select(pilot, far);
                        drive.charge(pilot);
                        helper.assertTrue(drive.state() == WarpDrive.State.CHARGING, mode + ": charging must start, refused with " + drive.notice());
                    })
                    .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0]).state() == WarpDrive.State.READY, mode + ": not ready"))
                    .thenExecute(() -> {
                        WarpDrive drive = driveOf(level, id[0]);
                        BlockPos at = drive.owner().getBlockPos();
                        cost[0] = (int) WarpTrip.plan(level, at, drive.tier(), far, pilot.getUUID()).trip().fuel();
                        drive.jump();
                        helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, mode + ": the countdown must start");
                        level.setBlockAndUpdate(at.offset(1, 0, 1), Blocks.AIR.defaultBlockState());
                    })
                    .thenIdle(4)
                    .thenExecute(() -> {
                        WarpDrive drive = driveOf(level, id[0]);
                        BlockPos at = drive.owner().getBlockPos();
                        int lost = mode == WarpDriveConfig.FailureMode.NONE ? 0 : (int) Math.ceil(cost[0] * 0.25);
                        helper.assertTrue(!drive.state().active(), mode + ": a broken controller must stop, was " + drive.state());
                        helper.assertTrue(Math.abs(drive.fuel() - (1600 - lost)) <= 1, mode + ": expected to lose " + lost + " fuel, had " + drive.fuel());
                        helper.assertTrue(blasts[0] == (mode == WarpDriveConfig.FailureMode.EXPLODE ? 1 : 0), mode + ": saw " + blasts[0] + " explosions");
                        level.setBlockAndUpdate(at.offset(1, 0, 1), ModBlocks.CASING.get().defaultBlockState());
                    })
                    .thenIdle(4);
        }
        sequence.thenExecute(() -> NeoForge.EVENT_BUS.unregister(count)).thenSucceed();
    }

    @GameTest(batch = "warpDrive_redstoneAndComparator", template = "empty", timeoutTicks = 400)
    public static void warpDrive_redstoneAndComparator(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(900, 0, 0), pilot);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[1];
        BlockPos lever = new BlockPos(2, 0, 1);
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    fill(drive(level, core), 16);
                    id[0] = assemble(level, core).getUniqueId();
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    drive.tier().config().countdownTicks.set(60);
                    BlockPos at = drive.owner().getBlockPos();
                    helper.assertTrue(signal(level, at.offset(1, 0, 1)) == 0, "An idle controller must give no signal");
                    level.setBlockAndUpdate(at.offset(lever), Blocks.REDSTONE_BLOCK.defaultBlockState());
                    drive.select(pilot, far);
                    drive.charge(pilot);
                    helper.assertTrue(signal(level, at.offset(1, 1, 1)) >= 1, "A charging controller must give a signal");
                })
                .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0]).state() == WarpDrive.State.READY, "not ready"))
                .thenIdle(10)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    BlockPos at = drive.owner().getBlockPos();
                    helper.assertTrue(drive.state() == WarpDrive.State.READY, "Power that was already on must not launch the ship");
                    helper.assertTrue(signal(level, at) == 15 && signal(level, at.offset(-1, 0, 0)) == 15, "A ready controller must give 15");
                    level.setBlockAndUpdate(at.offset(lever), Blocks.AIR.defaultBlockState());
                    helper.assertTrue(drive.state() == WarpDrive.State.READY, "Losing power must not launch the ship");
                    level.setBlockAndUpdate(at.offset(lever), Blocks.REDSTONE_BLOCK.defaultBlockState());
                    helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, "A redstone pulse must launch the ship, state " + drive.state());
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_artifactsOpenDimensions", template = "empty", timeoutTicks = 1200)
    public static void warpDrive_artifactsOpenDimensions(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID[] beacons = {beacon(level, core.atY(120).offset(-900, 0, -400), pilot), beacon(level, core.atY(120).offset(-900, 0, -900), pilot)};
        keepLoaded(level, core.offset(-900, 0, -400), true);
        keepLoaded(level, core.offset(-900, 0, -900), true);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[1];
        ResourceLocation here = level.dimension().location();
        ResourceLocation end = Level.END.location();
        var sequence = helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    fill(drive(level, core), 16);
                    id[0] = assemble(level, core).getUniqueId();
                    AeroPortalsConfig.DIMENSIONAL_DRIVE.cooldownTicks.set(0);
                })
                .thenIdle(20);
        for (DimensionArtifacts.Use use : DimensionArtifacts.Use.values()) {
            sequence.thenExecute(() -> {
                        WarpDrive drive = driveOf(level, id[0]);
                        drive.setStored(1600, 0);
                        DimensionArtifacts.replace(List.of(
                                new DimensionArtifacts.Rule(List.of(end), Optional.empty(), Ingredient.of(Items.ENDER_EYE), DimensionArtifacts.Use.KEEP, 1),
                                new DimensionArtifacts.Rule(List.of(here), Optional.of(end), Ingredient.of(Items.STICK), DimensionArtifacts.Use.KEEP, 1),
                                new DimensionArtifacts.Rule(List.of(here), Optional.empty(), Ingredient.of(Items.FLINT_AND_STEEL), use, 3),
                                new DimensionArtifacts.Rule(List.of(here), Optional.of(here), Ingredient.of(Items.NETHER_STAR), DimensionArtifacts.Use.KEEP, 1)));
                        drive.artifacts().setStackInSlot(0, new ItemStack(Items.ENDER_EYE));
                        drive.artifacts().setStackInSlot(1, new ItemStack(Items.STICK));
                        drive.artifacts().setStackInSlot(4, ItemStack.EMPTY);
                        drive.select(pilot, beacons[use.ordinal() % 2]);
                        drive.charge(pilot);
                        helper.assertTrue(drive.state() == WarpDrive.State.IDLE && drive.notice() != null, use + ": the wrong artifacts must not be enough");
                        helper.assertTrue(drive.status(pilot).rows().stream().anyMatch(row -> !row.met() && row.text().getString().contains("Flint")),
                                use + ": the checklist must name the artifact");
                        drive.artifacts().setStackInSlot(4, new ItemStack(Items.FLINT_AND_STEEL));
                        drive.charge(pilot);
                        helper.assertTrue(drive.state() == WarpDrive.State.CHARGING, use + ": refused with " + drive.notice());
                        helper.assertTrue(drive.display().is(Items.FLINT_AND_STEEL), use + ": the chosen artifact must be shown, was " + drive.display());
                    })
                    .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0]).state() == WarpDrive.State.READY, use + ": not ready, " + driveOf(level, id[0]).state() + " " + driveOf(level, id[0]).notice()))
                    .thenExecute(() -> {
                        WarpDrive drive = driveOf(level, id[0]);
                        drive.jump();
                        drive.cancel();
                        ItemStack held = drive.artifacts().getStackInSlot(4);
                        helper.assertTrue(held.is(Items.FLINT_AND_STEEL) && held.getDamageValue() == 0, use + ": a cancelled trip must not use the artifact");
                        drive.artifacts().setStackInSlot(4, ItemStack.EMPTY);
                        drive.jump();
                        helper.assertTrue(drive.state() == WarpDrive.State.READY && drive.fuel() == 1600, use + ": removing the artifact must stop the launch, was " + drive.state() + " " + drive.notice());
                        drive.artifacts().setStackInSlot(4, held);
                        drive.jump();
                        helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, use + ": refused with " + drive.notice());
                    })
                    .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0]).fuel() < 1600, use + ": has not arrived, " + driveOf(level, id[0]).state() + " " + driveOf(level, id[0]).notice()))
                    .thenExecute(() -> {
                        ItemStack left = driveOf(level, id[0]).artifacts().getStackInSlot(4);
                        boolean right = switch (use) {
                            case KEEP -> left.is(Items.FLINT_AND_STEEL) && left.getDamageValue() == 0;
                            case DAMAGE -> left.is(Items.FLINT_AND_STEEL) && left.getDamageValue() == 3;
                            case CONSUME -> left.isEmpty();
                        };
                        helper.assertTrue(right, use + ": left with " + left + " damage " + left.getDamageValue());
                        helper.assertTrue(driveOf(level, id[0]).artifacts().getStackInSlot(0).is(Items.ENDER_EYE)
                                && driveOf(level, id[0]).artifacts().getStackInSlot(1).is(Items.STICK), use + ": other artifacts must stay");
                    })
                    .thenIdle(25);
        }
        sequence.thenExecute(() -> {
            DimensionArtifacts.replace(List.of());
            keepLoaded(level, core.offset(-900, 0, -400), false);
            keepLoaded(level, core.offset(-900, 0, -900), false);
        }).thenSucceed();
    }

    @GameTest(batch = "warpDrive_packsChangeTheTrip", template = "empty", timeoutTicks = 200)
    public static void warpDrive_packsChangeTheTrip(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 500), pilot);
        build(level, core, ModBlocks.INTERDIMENSIONAL_CORE.get(), Direction.NORTH);
        helper.assertTrue(WarpFuelRecipe.unitsFor(level, new ItemStack(Items.BLAZE_ROD)) == 500, "A script must be able to add an item fuel");
        WarpFuelRecipe.Portion water = WarpFuelRecipe.portionFor(level, new FluidStack(Fluids.WATER, 1000));
        helper.assertTrue(water != null && water.amount() == 250 && water.units() == 50, "A script must be able to add a fluid fuel, was " + water);
        for (WarpSounds.Phase phase : WarpSounds.Phase.values()) {
            helper.assertTrue(WarpSounds.find(PortalPresets.DEFAULT_STYLE, phase).isPresent(), "No default sound for " + phase);
            helper.assertTrue(WarpSounds.find(ResourceLocation.parse("nobody:nothing"), phase).isPresent(), "An unknown set must use the default for " + phase);
        }
        helper.assertTrue(WarpSounds.find(ResourceLocation.parse("aeroportals:ember_maw"), WarpSounds.Phase.OPEN).orElseThrow().sound().getPath().contains("ember_maw"),
                "A style must use its own sounds");
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    ServerSubLevel ship = assemble(level, core);
                    BlockPos at = coreOn(level, ship);
                    Consumer<WarpCostEvent> style = event -> event.setStyle(ResourceLocation.parse("aeroportals:kube_probe"));
                    Consumer<WarpCostEvent> refuse = event -> event.refuse(net.minecraft.network.chat.Component.literal("closed"));
                    NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, false, WarpCostEvent.class, style);
                    try {
                        WarpTrip trip = WarpTrip.plan(level, at, WarpTier.INTERDIMENSIONAL, far, pilot.getUUID()).trip();
                        helper.assertTrue(trip != null && trip.fuel() == 3, "A script must be able to set the fuel, was " + (trip == null ? null : trip.fuel()));
                        helper.assertTrue(Math.abs(trip.massLimit() - trip.mass() * 2) < 1, "A script must be able to set the mass limit");
                        helper.assertTrue(trip.look().style().getPath().equals("ember_maw"), "A script must be able to set the style, was " + trip.look());
                        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, WarpCostEvent.class, refuse);
                        WarpTrip.Plan refused = WarpTrip.plan(level, at, WarpTier.INTERDIMENSIONAL, far, pilot.getUUID());
                        helper.assertTrue(refused.trip() == null && refused.problem().getString().equals("closed"), "A listener must be able to refuse the trip");
                    } finally {
                        NeoForge.EVENT_BUS.unregister(style);
                        NeoForge.EVENT_BUS.unregister(refuse);
                    }
                    helper.assertTrue(WarpTrip.unmarkedDestinations(level, WarpTier.INTERDIMENSIONAL).isEmpty(), "Beacons must be needed by default");
                    AeroPortalsConfig.INTERDIMENSIONAL_DRIVE.jumpWithoutBeacon.set(true);
                    helper.assertTrue(WarpTrip.unmarkedDestinations(level, WarpTier.DIMENSIONAL).isEmpty(), "The lower tier must always need a beacon");
                    WarpBeacons.Beacon nether = WarpTrip.unmarkedDestinations(level, WarpTier.INTERDIMENSIONAL).stream()
                            .filter(place -> place.dimension() == Level.NETHER).findFirst().orElseThrow();
                    WarpTrip trip = WarpTrip.plan(level, at, WarpTier.INTERDIMENSIONAL, nether.id(), pilot.getUUID()).trip();
                    AABB box = AabbUtil.worldAabb(ship);
                    helper.assertTrue(trip != null && !trip.marked() && trip.destination().dimension() == Level.NETHER, "The Nether must be reachable without a beacon");
                    helper.assertTrue(Math.abs(trip.beacon().getX() - box.getCenter().x / 8) < 2 && Math.abs(trip.beacon().getZ() - box.getCenter().z / 8) < 2,
                            "The arrival must match the ship's position, was " + trip.beacon());
                    AeroPortalsConfig.INTERDIMENSIONAL_DRIVE.jumpWithoutBeacon.set(false);
                    helper.assertTrue(WarpTrip.plan(level, at, WarpTier.INTERDIMENSIONAL, nether.id(), pilot.getUUID()).trip() == null,
                            "Turning the option off must close those trips");
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_ropedShipsCountTogether", template = "empty", timeoutTicks = 200)
    public static void warpDrive_ropedShipsCountTogether(GameTestHelper helper) {
        prepare(helper, false, true, false);
        helper.assertTrue(SimulatedRopeCompat.isAvailable(), "This test needs Simulated's ropes");
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        BlockPos other = core.offset(0, 0, 6);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 1200), pilot);
        Block connector = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:rope_connector"));
        UUID[] id = new UUID[2];
        for (BlockPos start : List.of(core, other)) {
            build(level, start, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        }
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    id[0] = assemble(level, core).getUniqueId();
                    id[1] = assemble(level, other).getUniqueId();
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    BlockPos[] ends = new BlockPos[2];
                    for (int i = 0; i < 2; i++) {
                        ends[i] = coreOn(level, ship(level, id[i])).offset(0, 0, 2);
                        level.setBlockAndUpdate(ends[i], connector.defaultBlockState());
                    }
                    helper.assertTrue(GroupTransferGameTests.connectRope(level, ends[0], ends[1]), "Fixture must create a real rope");
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    BlockPos at = drive.owner().getBlockPos();
                    double alone = WarpTrip.mass(List.of(ship(level, id[0])));
                    double both = WarpTrip.mass(List.of(ship(level, id[0]), ship(level, id[1])));
                    drive.tier().config().baseMass.set((alone + both) / 2);
                    drive.tier().config().massPerCoil.set(both);
                    WarpTrip trip = WarpTrip.plan(level, at, drive.tier(), far, pilot.getUUID()).trip();
                    helper.assertTrue(trip != null && trip.group().size() == 2, "The roped ship must be part of the trip");
                    helper.assertTrue(Math.abs(trip.mass() - both) < 0.5 && trip.tooHeavy(), "The roped ship must count towards the limit, mass " + trip.mass());
                    level.setBlockAndUpdate(coreOn(level, ship(level, id[1])).offset(2, 0, 0), ModBlocks.FIELD_COIL.get().defaultBlockState());
                    helper.assertTrue(WarpTrip.plan(level, at, drive.tier(), far, pilot.getUUID()).trip().tooHeavy(),
                            "A coil on the other ship must not raise the limit");
                    level.setBlockAndUpdate(at.offset(2, 0, 0), ModBlocks.FIELD_COIL.get().defaultBlockState());
                    helper.assertTrue(!WarpTrip.plan(level, at, drive.tier(), far, pilot.getUUID()).trip().tooHeavy(),
                            "A coil on the controller's ship must raise the limit");
                    fill(drive, 16);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    WarpDrive first = driveOf(level, id[0]);
                    WarpDrive second = driveOf(level, id[1]);
                    for (WarpDrive drive : List.of(first, second)) {
                        drive.setStored(1600, 0);
                        drive.select(pilot, far);
                        drive.charge(pilot);
                    }
                    helper.assertTrue(first.state() == WarpDrive.State.CHARGING, "The first controller must charge, refused with " + first.notice());
                    helper.assertTrue(second.state() == WarpDrive.State.IDLE && second.notice() != null, "Only one controller in a group may run");
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_everyRequirementCombination", template = "empty", timeoutTicks = 700)
    public static void warpDrive_everyRequirementCombination(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 1500), pilot);
        build(level, core, ModBlocks.INTERDIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[1];
        var sequence = helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> id[0] = assemble(level, core).getUniqueId())
                .thenIdle(10);
        for (int mix = 0; mix < 8; mix++) {
            boolean rotation = (mix & 1) != 0;
            boolean fuel = (mix & 2) != 0;
            boolean energy = (mix & 4) != 0;
            String label = "rotation=" + rotation + " fuel=" + fuel + " fe=" + energy + ": ";
            sequence.thenExecute(() -> {
                WarpDriveConfig config = AeroPortalsConfig.INTERDIMENSIONAL_DRIVE;
                config.rotationEnabled.set(rotation);
                config.fuelEnabled.set(fuel);
                config.feEnabled.set(energy);
                WarpDrive drive = driveOf(level, id[0]);
                drive.select(pilot, far);
                for (int[] stock : new int[][]{{0, 0}, {1000, 0}, {0, 1_000_000}, {1000, 1_000_000}}) {
                    drive.setStored(stock[0], stock[1]);
                    drive.charge(pilot);
                    boolean enough = (!fuel || stock[0] > 0) && (!energy || stock[1] > 0);
                    helper.assertTrue((drive.state() == WarpDrive.State.CHARGING) == enough,
                            label + "with " + stock[0] + " fuel and " + stock[1] + " FE the drive was " + drive.state() + ", " + drive.notice());
                    if (stock[0] == 0 || stock[1] == 0) drive.cancel();
                }
            }).thenIdle(60).thenExecute(() -> {
                WarpDrive drive = driveOf(level, id[0]);
                WarpDrive.State expected = rotation ? WarpDrive.State.CHARGING : WarpDrive.State.READY;
                helper.assertTrue(drive.state() == expected && (drive.progress() == 0) == rotation,
                        label + "without a shaft the drive was " + drive.state() + " at " + drive.progress());
                helper.assertTrue(drive.fuel() == 1000 && drive.energy() == 1_000_000, label + "charging must not take fuel or FE");
                drive.cancel();
            });
        }
        sequence.thenSucceed();
    }

    @GameTest(batch = "warpDrive_beaconLostWhileCharging", template = "empty", timeoutTicks = 900)
    public static void warpDrive_beaconLostWhileCharging(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        BlockPos place = core.atY(120).offset(-900, 0, 1800);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, place, pilot);
        WarpBeacons beacons = WarpBeacons.get(level.getServer());
        WarpBeacons.Beacon listed = beacons.find(far);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[1];
        Runnable charge = () -> {
            WarpDrive drive = driveOf(level, id[0]);
            drive.select(pilot, far);
            drive.charge(pilot);
            helper.assertTrue(drive.state() == WarpDrive.State.CHARGING, "Charging must start, refused with " + drive.notice());
        };
        Runnable stopped = () -> {
            WarpDrive drive = driveOf(level, id[0]);
            helper.assertTrue(drive.state() == WarpDrive.State.IDLE && drive.notice() != null, "Losing the beacon must stop the drive, was " + drive.state());
            helper.assertTrue(drive.fuel() == 1000, "Losing the beacon must cost nothing, left " + drive.fuel());
        };
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    id[0] = assemble(level, core).getUniqueId();
                    driveOf(level, id[0]).setStored(1000, 0);
                })
                .thenIdle(5)
                .thenExecute(charge)
                .thenIdle(5)
                .thenExecute(() -> beacons.put(new WarpBeacons.Beacon(far, listed.name(), new UUID(1, 2), false, listed.dimension(), listed.pos())))
                .thenIdle(25)
                .thenExecute(stopped)
                .thenExecute(() -> beacons.put(listed))
                .thenExecute(charge)
                .thenIdle(5)
                .thenExecute(() -> level.destroyBlock(place, false))
                .thenIdle(25)
                .thenExecute(stopped)
                .thenWaitUntil(() -> helper.assertTrue(level.getChunkSource().getChunkNow(place.getX() >> 4, place.getZ() >> 4) == null,
                        "The arrival area must be released after the trip was stopped"))
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_viewCopyMatches", template = "empty", timeoutTicks = 100)
    public static void warpDrive_viewCopyMatches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(CORE);
        for (BlockPos pos : BlockPos.betweenClosed(centre.offset(-1, -1, -1), centre.offset(1, 1, 1))) {
            level.setBlockAndUpdate(pos, Blocks.COBBLESTONE.defaultBlockState());
        }
        BlockPos shown = centre.above();
        level.setBlockAndUpdate(centre, Blocks.DIAMOND_ORE.defaultBlockState());
        level.setBlockAndUpdate(shown, Blocks.GOLD_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(centre.offset(4, 0, 0), Blocks.EMERALD_ORE.defaultBlockState());
        var biomes = ViewSnapshot.biomes(level.registryAccess());
        ViewSnapshot view = ViewSnapshot.read(ViewSnapshot.compress(ViewSnapshot.hideBuried(
                ViewSnapshot.capture(level, centre, 1, 1, 1), biomes)), biomes);
        helper.assertTrue(copied(view, shown).is(Blocks.GOLD_BLOCK), "A visible block must be copied, was " + copied(view, shown));
        helper.assertTrue(copied(view, centre.offset(4, 0, 0)).is(Blocks.EMERALD_ORE), "An ore in the open must be copied");
        helper.assertTrue(copied(view, centre).is(Blocks.STONE), "A buried ore must not be sent, was " + copied(view, centre));
        helper.assertTrue(copied(view, centre.above(3)).isAir(), "Air must be copied");
        ViewSnapshot high = ViewSnapshot.read(ViewSnapshot.compress(ViewSnapshot.hideBuried(
                ViewSnapshot.capture(level, centre.atY(level.getMaxBuildHeight() + 400), 1, 3, 3), biomes)), biomes);
        helper.assertTrue(high.height > 0, "A ship above the build limit must still get a view");
        helper.succeed();
    }

    private static UUID[] readyShips(GameTestHelper helper, GameTestSequence sequence, Block block, List<BlockPos> cores, UUID target, ServerPlayer pilot) {
        ServerLevel level = helper.getLevel();
        UUID[] ids = new UUID[cores.size()];
        for (BlockPos core : cores) build(level, core, block, Direction.NORTH);
        sequence.thenIdle(4)
                .thenExecute(() -> {
                    for (int i = 0; i < ids.length; i++) ids[i] = assemble(level, cores.get(i)).getUniqueId();
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    for (UUID id : ids) {
                        WarpDrive drive = driveOf(level, id);
                        drive.setStored(1600, 0);
                        drive.select(pilot, target);
                        drive.charge(pilot);
                        helper.assertTrue(drive.state() == WarpDrive.State.CHARGING, "Charging must start, refused with " + drive.notice());
                    }
                })
                .thenWaitUntil(() -> {
                    for (UUID id : ids) {
                        helper.assertTrue(driveOf(level, id).state() == WarpDrive.State.READY, "Not ready: " + driveOf(level, id).state() + " " + driveOf(level, id).notice());
                    }
                });
        return ids;
    }

    @GameTest(batch = "warpDrive_privateBeaconNeedsItsOwner", template = "empty", timeoutTicks = 900)
    public static void warpDrive_privateBeaconNeedsItsOwner(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        ServerPlayer stranger = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "stranger"));
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 1800), pilot);
        makePrivate(level, far, pilot);
        var sequence = helper.startSequence();
        UUID[] id = readyShips(helper, sequence, ModBlocks.DIMENSIONAL_CORE.get(), List.of(core), far, pilot);
        sequence.thenExecute(() -> {
            WarpDrive drive = driveOf(level, id[0]);
            helper.assertTrue(drive.status(stranger).rows().getFirst().text().getString().contains("private")
                    && drive.status(stranger).rows().size() < drive.status(pilot).rows().size(), "A stranger must not see details of the private trip");
            drive.jump(stranger);
            helper.assertTrue(drive.state() == WarpDrive.State.READY, "A stranger must not launch towards a private beacon, was " + drive.state());
            drive.jump(pilot);
            helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, "The owner must be able to launch, refused with " + drive.notice());
            drive.cancel();
            drive.jump();
            helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, "Redstone must use the charging player's access, refused with " + drive.notice());
            drive.cancel();
        }).thenSucceed();
    }

    @GameTest(batch = "warpDrive_joinedShipsCannotBothLaunch", template = "empty", timeoutTicks = 900)
    public static void warpDrive_joinedShipsCannotBothLaunch(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 2100), pilot);
        Block connector = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:rope_connector"));
        AeroPortalsConfig.DIMENSIONAL_DRIVE.countdownTicks.set(60);
        Vec3[] before = new Vec3[2];
        var sequence = helper.startSequence();
        UUID[] id = readyShips(helper, sequence, ModBlocks.DIMENSIONAL_CORE.get(), List.of(core, core.offset(0, 0, 6)), far, pilot);
        sequence.thenExecute(() -> {
                    for (UUID ship : id) {
                        driveOf(level, ship).jump();
                        helper.assertTrue(driveOf(level, ship).state() == WarpDrive.State.COUNTDOWN, "Ships that are apart must each be able to launch");
                    }
                    BlockPos[] ends = new BlockPos[2];
                    for (int i = 0; i < 2; i++) {
                        before[i] = position(ship(level, id[i]));
                        ends[i] = coreOn(level, ship(level, id[i])).offset(0, 0, 2);
                        level.setBlockAndUpdate(ends[i], connector.defaultBlockState());
                    }
                    helper.assertTrue(GroupTransferGameTests.connectRope(level, ends[0], ends[1]), "Fixture must create a real rope");
                })
                .thenIdle(50)
                .thenExecute(() -> {
                    List<WarpDrive> active = new ArrayList<>();
                    for (int i = 0; i < 2; i++) {
                        WarpDrive drive = driveOf(level, id[i]);
                        helper.assertTrue(position(ship(level, id[i])).distanceTo(before[i]) < 50, "Joined ships with two charged controllers must stay");
                        helper.assertTrue(drive.state() != WarpDrive.State.COUNTDOWN && drive.fuel() == 1600,
                                "Nothing must be paid, was " + drive.state() + " " + drive.fuel());
                        if (drive.state().active()) active.add(drive);
                    }
                    helper.assertTrue(active.size() == 1, "Joined ships must be left with one charged controller, had " + active.size());
                    active.getFirst().jump();
                    helper.assertTrue(active.getFirst().state() == WarpDrive.State.COUNTDOWN,
                            "The remaining controller must launch, refused with " + active.getFirst().notice());
                    active.getFirst().cancel();
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_lateDamageStopsTheJump", template = "empty", timeoutTicks = 900)
    public static void warpDrive_lateDamageStopsTheJump(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 2400), pilot);
        Vec3[] before = new Vec3[1];
        AeroPortalsConfig.DIMENSIONAL_DRIVE.countdownTicks.set(3);
        var sequence = helper.startSequence();
        UUID[] id = readyShips(helper, sequence, ModBlocks.DIMENSIONAL_CORE.get(), List.of(core), far, pilot);
        sequence.thenExecute(() -> {
                    WarpDrive drive = driveOf(level, id[0]);
                    before[0] = position(ship(level, id[0]));
                    drive.jump();
                    helper.assertTrue(drive.state() == WarpDrive.State.COUNTDOWN, "The countdown must start, refused with " + drive.notice());
                    BlockPos casing = drive.owner().getBlockPos().offset(1, 0, 1);
                    level.getChunkAt(casing).getSection(level.getSectionIndex(casing.getY()))
                            .setBlockState(casing.getX() & 15, casing.getY() & 15, casing.getZ() & 15, Blocks.AIR.defaultBlockState());
                    helper.assertTrue(drive.isLive(), "The fixture must remove the casing before the controller has noticed");
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    helper.assertTrue(position(ship(level, id[0])).distanceTo(before[0]) < 50, "A damaged controller must not move the ship");
                    WarpDrive drive = driveOf(level, id[0]);
                    helper.assertTrue(!drive.isLive() && !drive.state().active(), "A damaged controller must stop, was " + drive.state());
                    helper.assertTrue(drive.fuel() < 1600 && drive.fuel() > 1000, "Only the failure cost must be paid, left " + drive.fuel());
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_redirectedTripIsStillPaid", template = "empty", timeoutTicks = 900)
    public static void warpDrive_redirectedTripIsStillPaid(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 2700), pilot);
        CompoundTag saved = new CompoundTag();
        Vec3[] stop = new Vec3[1];
        UUID[][] id = new UUID[1][];
        Consumer<SubLevelPreTransferEvent> redirect = event -> {
            if (!event.sub().getUniqueId().equals(id[0][0])) return;
            stop[0] = position(event.sub()).add(60, 40, 0);
            event.setDestination(stop[0]);
        };
        Consumer<SubLevelTransferEvent> save = event -> {
            if (event.subUuid().equals(id[0][0])) driveOf(level, id[0][0]).save(saved, level.registryAccess(), false);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, SubLevelPreTransferEvent.class, redirect);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, SubLevelTransferEvent.class, save);
        var sequence = helper.startSequence();
        id[0] = readyShips(helper, sequence, ModBlocks.DIMENSIONAL_CORE.get(), List.of(core), far, pilot);
        sequence.thenExecute(() -> driveOf(level, id[0][0]).jump())
                .thenWaitUntil(() -> helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.COOLDOWN, "The ship has not arrived"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(redirect);
                    NeoForge.EVENT_BUS.unregister(save);
                    WarpDrive drive = driveOf(level, id[0][0]);
                    helper.assertTrue(position(ship(level, id[0][0])).distanceTo(stop[0]) < 5, "The ship must stop where the listener sent it");
                    int paid = drive.fuel();
                    helper.assertTrue(paid < 1600, "A redirected trip must be paid");
                    helper.assertTrue(saved.getCompound("WarpDrive").contains("pending"), "The save must hold the unfinished trip, was " + saved);
                    drive.load(saved, level.registryAccess(), false);
                    helper.assertTrue(drive.fuel() == 1600, "The save must be from before the payment");
                    drive.tick();
                    helper.assertTrue(drive.fuel() == paid, "A restart after a redirected trip must take the cost, left " + drive.fuel() + " instead of " + paid);
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_redirectedPlaceStaysPrivate", template = "empty", timeoutTicks = 900)
    public static void warpDrive_redirectedPlaceStaysPrivate(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 3900), pilot);
        makePrivate(level, far, pilot);
        AeroPortalsConfig.DIMENSIONAL_DRIVE.countdownTicks.set(20);
        Vec3 planned = WarpBeacons.get(level.getServer()).find(far).pos().getCenter();
        BlockPos wall = core.offset(700, 0, 1300);
        for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++) level.setBlockAndUpdate(wall.atY(y), Blocks.STONE.defaultBlockState());
        Vec3[] stop = {wall.getCenter()};
        UUID[][] id = new UUID[1][];
        ServerPlayer[] players = new ServerPlayer[2];
        Consumer<SubLevelPreTransferEvent> redirect = event -> {
            if (event.sub().getUniqueId().equals(id[0][0])) event.setDestination(stop[0]);
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, SubLevelPreTransferEvent.class, redirect);
        var sequence = helper.startSequence();
        id[0] = readyShips(helper, sequence, ModBlocks.DIMENSIONAL_CORE.get(), List.of(core), far, pilot);
        sequence.thenExecute(() -> {
                    for (int i = 0; i < 2; i++) players[i] = SameDimensionTransferGameTests.rider(helper, ship(level, id[0][0]));
                    driveOf(level, id[0][0]).jump();
                })
                .thenWaitUntil(() -> {
                    board(players[0], ship(level, id[0][0]));
                    board(players[1], ship(level, id[0][0]));
                    helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.READY, "The blocked trip has not stopped");
                })
                .thenExecute(() -> {
                    List<Object> sent = sent(players[0]);
                    assertNotPlaced(helper, sent, planned);
                    List<String> texts = sent.stream().filter(ClientboundSystemChatPacket.class::isInstance)
                            .map(message -> ((ClientboundSystemChatPacket) message).content().getString()).toList();
                    helper.assertTrue(texts.contains("Arrival blocked"), "The rider must be told why the trip stopped, was told " + texts);
                    helper.assertTrue(texts.stream().noneMatch(text -> text.contains(String.valueOf(wall.getX())) || text.contains(String.valueOf(wall.getZ()))),
                            "A rider without access must not be told where the arrival is, was told " + texts);
                    assertNotPlaced(helper, sent(players[1]), planned);
                    stop[0] = wall.getCenter().add(0, 0, 400);
                    driveOf(level, id[0][0]).jump();
                    helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.COUNTDOWN, "The second trip must start");
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    ((EntityMovementExtension) players[1]).sable$setTrackingSubLevel(null);
                    players[1].moveTo(core.getX() + 40, core.getY(), core.getZ(), 0, 0);
                })
                .thenWaitUntil(() -> {
                    ServerSubLevel ship = ship(level, id[0][0]);
                    if (driveOf(level, id[0][0]).state() == WarpDrive.State.COUNTDOWN) board(players[0], ship);
                    helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.COOLDOWN, "The ship has not arrived");
                })
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(redirect);
                    helper.assertTrue(position(ship(level, id[0][0])).distanceTo(stop[0]) < 5, "The ship must stop where the listener sent it");
                    helper.assertTrue(arrivals(sent(players[0])) == 1, "The rider must see the arrival");
                    List<Object> left = sent(players[1]);
                    helper.assertTrue(arrivals(left) == 0, "A player who stepped off must not be sent the new arrival");
                    assertNotPlaced(helper, left, planned);
                    assertNotPlaced(helper, left, stop[0]);
                    for (ServerPlayer player : players) level.getServer().getPlayerList().remove(player);
                })
                .thenSucceed();
    }

    private static void board(ServerPlayer player, ServerSubLevel ship) {
        Vec3 deck = position(ship).add(0, 0.5, 0);
        player.moveTo(deck.x, deck.y, deck.z, 0, 0);
        ((EntityMovementExtension) player).sable$setTrackingSubLevel(ship);
    }

    @GameTest(batch = "warpDrive_failureMessagesHidePlaces", template = "empty", timeoutTicks = 900)
    public static void warpDrive_failureMessagesHidePlaces(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 4200), pilot);
        BlockPos beaconPos = WarpBeacons.get(level.getServer()).find(far).pos();
        BlockPos wall = core.offset(700, 0, 1600);
        for (int y = level.getMinBuildHeight(); y < level.getMaxBuildHeight(); y++) level.setBlockAndUpdate(wall.atY(y), Blocks.STONE.defaultBlockState());
        String place = String.valueOf(wall.getX());
        UUID[][] id = new UUID[1][];
        ServerPlayer[] rider = new ServerPlayer[1];
        boolean[] veto = new boolean[1];
        boolean[] redirectFirst = new boolean[1];
        Consumer<SubLevelPreTransferEvent> listener = event -> {
            if (!event.sub().getUniqueId().equals(id[0][0])) return;
            if (!veto[0] || redirectFirst[0]) event.setDestination(wall.getCenter());
            if (veto[0]) event.cancel("Landing inside a claim at " + place);
        };
        Consumer<WarpCostEvent> refuse = event -> {
            if (event.ship().getUniqueId().equals(id[0][0])) event.refuse(Component.translatable("message.aeroportals.drive.arrival_blocked", place)
                    .withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(place)))));
        };
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, SubLevelPreTransferEvent.class, listener);
        var sequence = helper.startSequence();
        id[0] = readyShips(helper, sequence, ModBlocks.DIMENSIONAL_CORE.get(), List.of(core), far, pilot);
        sequence.thenExecute(() -> {
                    rider[0] = SameDimensionTransferGameTests.rider(helper, ship(level, id[0][0]));
                    driveOf(level, id[0][0]).jump();
                })
                .thenWaitUntil(() -> {
                    board(rider[0], ship(level, id[0][0]));
                    helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.READY, "The blocked trip has not stopped");
                })
                .thenExecute(() -> {
                    List<String> texts = texts(sent(rider[0]));
                    helper.assertTrue(texts.contains("Arrival blocked"), "The rider must be told why the trip stopped, was told " + texts);
                    helper.assertTrue(texts.stream().noneMatch(text -> text.contains(place)), "A redirected place must not be told, was told " + texts);
                    assertUntold(helper, driveOf(level, id[0][0]), rider[0], place);
                    veto[0] = true;
                    redirectFirst[0] = true;
                    driveOf(level, id[0][0]).jump();
                    helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.COUNTDOWN, "The redirected trip must start");
                })
                .thenWaitUntil(() -> {
                    board(rider[0], ship(level, id[0][0]));
                    helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.READY, "The redirected trip has not stopped");
                })
                .thenExecute(() -> {
                    List<String> texts = texts(sent(rider[0]));
                    helper.assertTrue(texts.stream().noneMatch(text -> text.contains(place)), "A refused redirect must not tell the place, was told " + texts);
                    assertUntold(helper, driveOf(level, id[0][0]), rider[0], place);
                    redirectFirst[0] = false;
                    makePrivate(level, far, pilot);
                    driveOf(level, id[0][0]).jump();
                    helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.COUNTDOWN, "The second trip must start");
                })
                .thenWaitUntil(() -> {
                    board(rider[0], ship(level, id[0][0]));
                    helper.assertTrue(driveOf(level, id[0][0]).state() == WarpDrive.State.READY, "The refused trip has not stopped");
                })
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(listener);
                    WarpDrive drive = driveOf(level, id[0][0]);
                    List<String> texts = texts(sent(rider[0]));
                    helper.assertTrue(texts.contains(Component.translatable("message.aeroportals.drive.stopped").getString()),
                            "The rider must be told the trip stopped, was told " + texts);
                    helper.assertTrue(texts.stream().noneMatch(text -> text.contains(place)), "The reason must not reach a rider without access, was told " + texts);
                    helper.assertTrue(drive.status(pilot).notice().orElseThrow().getString().contains(place), "The owner must see the full reason");
                    assertUntold(helper, drive, rider[0], place);
                    NeoForge.EVENT_BUS.addListener(EventPriority.NORMAL, false, WarpCostEvent.class, refuse);
                    drive.jump();
                    NeoForge.EVENT_BUS.unregister(refuse);
                    helper.assertTrue(drive.notice().getString().contains(place), "The listener must have refused the trip, said " + drive.notice());
                    assertUntold(helper, drive, rider[0], place);
                    level.removeBlock(beaconPos, false);
                    helper.assertTrue(WarpBeacons.get(level.getServer()).find(far) == null, "The beacon must be gone");
                    assertUntold(helper, drive, rider[0], place);
                    level.getServer().getPlayerList().remove(rider[0]);
                })
                .thenSucceed();
    }

    private static List<String> texts(List<Object> sent) {
        return sent.stream().filter(ClientboundSystemChatPacket.class::isInstance)
                .map(message -> ((ClientboundSystemChatPacket) message).content().getString()).toList();
    }

    private static void assertUntold(GameTestHelper helper, WarpDrive drive, ServerPlayer viewer, String place) {
        var status = drive.status(viewer);
        List<String> shown = new ArrayList<>(status.rows().stream().map(row -> row.text().toString()).toList());
        status.notice().ifPresent(notice -> shown.add(notice.toString()));
        helper.assertTrue(status.notice().isPresent(), "The screen must say why the trip stopped");
        helper.assertTrue(shown.stream().noneMatch(text -> text.contains(place)), "The screen must not show the place, showed " + shown);
    }

    private static void assertNotPlaced(GameTestHelper helper, List<Object> sent, Vec3 secret) {
        int portals = 0;
        for (Object message : sent) {
            if (!(message instanceof ClientboundCustomPayloadPacket packet)) continue;
            List<Vec3> places = switch (packet.payload()) {
                case EffectPayloads.OpenPortal open -> List.of(open.anchor(), open.centre(), open.shift(), open.anchor().add(open.shift()), open.centre().add(open.shift()));
                case EffectPayloads.PortalStage stage -> List.of(stage.centre());
                default -> List.of();
            };
            if (!places.isEmpty()) portals++;
            for (Vec3 place : places) {
                helper.assertTrue(place.multiply(1, 0, 1).distanceTo(secret.multiply(1, 0, 1)) > 256, "A rider without access was sent the arrival in " + packet.payload());
            }
        }
        helper.assertTrue(portals >= 3, "Both portals must be opened and closed for a rider, saw " + portals);
    }

    private static long arrivals(List<Object> sent) {
        return sent.stream().filter(message -> message instanceof ClientboundCustomPayloadPacket packet
                && packet.payload() instanceof EffectPayloads.PortalStage stage && stage.stage() == EffectPayloads.Stage.ARRIVE).count();
    }

    private static List<Object> sent(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        List<Object> sent = new ArrayList<>();
        for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) sent.add(message);
        return sent;
    }

    @GameTest(batch = "warpDrive_twilightLockHoldsTheShip", template = "empty", timeoutTicks = 300)
    public static void warpDrive_twilightLockHoldsTheShip(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        helper.assertTrue(TwilightForestCompat.isAvailable(), "This test needs the Twilight Forest");
        BlockPos core = helper.absolutePos(CORE);
        build(level, core, ModBlocks.INTERDIMENSIONAL_CORE.get(), Direction.NORTH);
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    ServerSubLevel ship = assemble(level, core);
                    ServerPlayer rider = SameDimensionTransferGameTests.rider(helper, ship);
                    rider.setGameMode(GameType.SURVIVAL);
                    try {
                        List<ServerSubLevel> group = PortalTeleport.transferGroup(level, ship);
                        helper.assertFalse(WarpTrip.hasLockedOutRider(level, group, TwilightForestCompat.DIMENSION), "Without a lock the trip must be possible");
                        lockTwilight(ResourceLocation.withDefaultNamespace("story/root"));
                        helper.assertTrue(TwilightForestCompat.isLockedOutOfPortal(rider), "The fixture must lock the passenger out");
                        helper.assertTrue(WarpTrip.hasLockedOutRider(level, group, TwilightForestCompat.DIMENSION), "A passenger who is locked out must hold the ship back");
                        helper.assertFalse(WarpTrip.hasLockedOutRider(level, group, Level.NETHER), "The lock must only apply to the Twilight Forest");
                    } finally {
                        lockTwilight(null);
                        level.getServer().getPlayerList().remove(rider);
                    }
                })
                .thenSucceed();
    }

    private static void lockTwilight(ResourceLocation advancement) {
        try {
            java.lang.reflect.Field lock = Class.forName("twilightforest.config.TFConfig").getDeclaredField("portalLockingAdvancement");
            lock.setAccessible(true);
            lock.set(null, advancement);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Could not set the Twilight Forest lock", ex);
        }
    }

    @GameTest(batch = "warpDrive_upgradeKeepsStoredPower", template = "empty", timeoutTicks = 100)
    public static void warpDrive_upgradeKeepsStoredPower(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Item upgraded = ModBlocks.INTERDIMENSIONAL_CORE.get().asItem();
        List<ShapedRecipe> found = new ArrayList<>();
        for (var holder : level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (holder.value() instanceof ShapedRecipe recipe && recipe.getResultItem(level.registryAccess()).is(upgraded)) found.add(recipe);
        }
        helper.assertTrue(!found.isEmpty(), "The upgrade must be craftable");
        var stored = new ModDataComponents.StoredPower(700, 1234);
        for (ShapedRecipe recipe : found) {
            List<ItemStack> grid = new ArrayList<>();
            for (Ingredient ingredient : recipe.getIngredients()) {
                ItemStack stack = ingredient.isEmpty() ? ItemStack.EMPTY : ingredient.getItems()[0].copy();
                if (stack.is(ModBlocks.DIMENSIONAL_CORE.get().asItem())) stack.set(ModDataComponents.STORED_POWER.get(), stored);
                grid.add(stack);
            }
            CraftingInput input = CraftingInput.of(recipe.getWidth(), recipe.getHeight(), grid);
            helper.assertTrue(recipe.matches(input, level), "The fixture must match the recipe");
            ItemStack result = recipe.assemble(input, level.registryAccess());
            helper.assertTrue(result.is(upgraded) && stored.equals(result.get(ModDataComponents.STORED_POWER.get())),
                    "Upgrading must keep the stored power, had " + result.getComponentsPatch());
        }
        helper.succeed();
    }

    @GameTest(batch = "warpDrive_wideGroupsLoadTheirArrival", template = "empty", timeoutTicks = 2400)
    public static void warpDrive_wideGroupsLoadTheirArrival(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(200).offset(-1500, 0, 3300), pilot);
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        WarpTrip[] wide = new WarpTrip[1];
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    ServerSubLevel ship = assemble(level, core);
                    WarpTrip trip = WarpTrip.plan(level, coreOn(level, ship), WarpTier.DIMENSIONAL, far, pilot.getUUID()).trip();
                    helper.assertTrue(trip != null, "The trip must be possible");
                    wide[0] = new WarpTrip(trip.source(), trip.ship(), trip.group(), trip.box().inflate(200, 0, 4), trip.destination(),
                            trip.beacon(), trip.distance(), trip.load(), trip.fuel(), trip.energy(), trip.mass(), trip.coils(),
                            trip.massLimit(), trip.stress(), trip.look(), trip.artifacts(), trip.marked());
                })
                .thenWaitUntil(() -> {
                    wide[0].holdArrivalChunks();
                    helper.assertTrue(wide[0].findArrival().loaded(), "A group 400 blocks wide must get its arrival area loaded");
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_dockedToRopedShipsTravelToo", template = "empty", timeoutTicks = 600)
    public static void warpDrive_dockedToRopedShipsTravelToo(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        Block dock = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:docking_connector"));
        Block connector = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:rope_connector"));
        for (int x = 0; x <= 13; x++) {
            for (int z = 4; z <= 10; z++) helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
        }
        BlockPos core = helper.absolutePos(new BlockPos(3, 9, 7));
        build(level, core, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID a = SameDimensionTransferGameTests.assembleDock(helper, dock, new BlockPos(5, 5, 7), Direction.EAST).getUniqueId();
        UUID b = SameDimensionTransferGameTests.assembleDock(helper, dock, new BlockPos(8, 5, 7), Direction.WEST).getUniqueId();
        UUID[] top = new UUID[1];
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    SameDimensionTransferGameTests.powerDock(level, ship(level, a));
                    SameDimensionTransferGameTests.powerDock(level, ship(level, b));
                    top[0] = assemble(level, core).getUniqueId();
                })
                .thenWaitUntil(() -> SameDimensionTransferGameTests.dock(helper, ship(level, a), ship(level, b)))
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(PortalTeleport.transferGroup(level, ship(level, a)).size() == 2, "The fixture must dock two ships");
                    BlockPos on = coreOn(level, ship(level, top[0])).offset(0, 0, 2);
                    BlockPos off = null;
                    var box = ship(level, a).getPlot().getBoundingBox();
                    for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                        if (level.getBlockState(pos).is(Blocks.OAK_PLANKS) && level.getBlockState(pos.above()).isAir()) off = pos.above().immutable();
                    }
                    level.setBlockAndUpdate(on, connector.defaultBlockState());
                    level.setBlockAndUpdate(off, connector.defaultBlockState());
                    helper.assertTrue(GroupTransferGameTests.connectRope(level, on, off), "Fixture must create a real rope");
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    for (UUID id : List.of(top[0], a, b)) {
                        int size = PortalTeleport.transferGroup(level, ship(level, id)).size();
                        helper.assertTrue(size == 3, "All three joined ships must travel together, group was " + size);
                    }
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_unloadedRopeEndHoldsTheShip", template = "empty", timeoutTicks = 300)
    public static void warpDrive_unloadedRopeEndHoldsTheShip(GameTestHelper helper) {
        prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = pilot(level);
        UUID far = beacon(level, core.atY(120).offset(-900, 0, 3600), pilot);
        Block connector = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:rope_connector"));
        List<BlockPos> cores = List.of(core, core.offset(0, 0, 6));
        for (BlockPos start : cores) build(level, start, ModBlocks.DIMENSIONAL_CORE.get(), Direction.NORTH);
        UUID[] id = new UUID[2];
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    for (int i = 0; i < 2; i++) id[i] = assemble(level, cores.get(i)).getUniqueId();
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    BlockPos[] ends = new BlockPos[2];
                    for (int i = 0; i < 2; i++) {
                        ends[i] = coreOn(level, ship(level, id[i])).offset(0, 0, 2);
                        level.setBlockAndUpdate(ends[i], connector.defaultBlockState());
                    }
                    helper.assertTrue(GroupTransferGameTests.connectRope(level, ends[0], ends[1]), "Fixture must create a real rope");
                })
                .thenIdle(3)
                .thenExecute(() -> {
                    BlockPos at = coreOn(level, ship(level, id[1]));
                    helper.assertTrue(WarpTrip.plan(level, at, WarpTier.DIMENSIONAL, far, pilot.getUUID()).trip() != null, "Loaded roped ships must be able to travel");
                    SubLevelContainer.getContainer(level).removeSubLevel(ship(level, id[0]), SubLevelRemovalReason.UNLOADED);
                    WarpTrip.Plan plan = WarpTrip.plan(level, at, WarpTier.DIMENSIONAL, far, pilot.getUUID());
                    helper.assertTrue(plan.trip() == null && plan.problem().getString().contains("rope"),
                            "A ship must not leave without a roped partner that is not loaded, said " + plan.problem());
                })
                .thenSucceed();
    }

    @GameTest(batch = "warpDrive_viewsHideOreAndPlace", template = "empty", timeoutTicks = 100)
    public static void warpDrive_viewsHideOreAndPlace(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos centre = helper.absolutePos(CORE);
        var biomes = ViewSnapshot.biomes(level.registryAccess());
        BlockPos low = new BlockPos(centre.getX() >> 4 << 4, centre.getY() >> 4 << 4, centre.getZ() >> 4 << 4);
        LevelChunkSection section = level.getChunkAt(low).getSection(level.getSectionIndex(low.getY()));
        BlockState[] before = new BlockState[4096];
        for (int i = 0; i < 4096; i++) {
            before[i] = section.getBlockState(i & 15, i >> 8, i >> 4 & 15);
            section.setBlockState(i & 15, i >> 8, i >> 4 & 15, Blocks.DIAMOND_ORE.defaultBlockState());
        }
        try {
            byte[] raw = ViewSnapshot.capture(level, centre, 0, 0, 0);
            ViewSnapshot view = ViewSnapshot.read(ViewSnapshot.compress(ViewSnapshot.hideBuried(raw, biomes, ViewSnapshot.origin(centre.getCenter()))), biomes);
            for (int i = 0; i < 4096; i++) {
                helper.assertTrue(view.sections[0].getBlockState(i & 15, i >> 8, i >> 4 & 15).is(Blocks.STONE),
                        "Ore at the rim of a view must be hidden: " + (i & 15) + " " + (i >> 8) + " " + (i >> 4 & 15));
            }
            helper.assertTrue(view.chunkX == 0 && view.sectionY == 0 && view.chunkZ == 0, "A view must not say where it was taken");
            FriendlyByteBuf palette = new FriendlyByteBuf(Unpooled.buffer());
            view.sections[0].getStates().write(palette);
            palette.readByte();
            List<BlockState> named = new ArrayList<>();
            for (int left = palette.readVarInt(); left > 0; left--) named.add(Block.stateById(palette.readVarInt()));
            helper.assertTrue(named.contains(Blocks.STONE.defaultBlockState()) && named.stream().noneMatch(state -> state.is(Blocks.DIAMOND_ORE)),
                    "The palette must not name hidden ore, had " + named);
        } finally {
            for (int i = 0; i < 4096; i++) section.setBlockState(i & 15, i >> 8, i >> 4 & 15, before[i]);
        }
        for (int[] size : new int[][]{{1 << 20, 1}, {-1, 1}, {1, 1 << 28}, {13, 7}, {14, 1}, {1, 8}, {0, 1}}) {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            for (int value : new int[]{0, 0, 0, size[0], size[1]}) buffer.writeVarInt(value);
            buffer.writeZero(64);
            byte[] raw = new byte[buffer.readableBytes()];
            buffer.readBytes(raw);
            boolean refused = false;
            try {
                ViewSnapshot.read(ViewSnapshot.compress(raw), biomes);
            } catch (IllegalStateException ex) {
                refused = ex.getMessage().contains("bad size");
            }
            helper.assertTrue(refused, "A view claiming " + size[0] + " x " + size[1] + " must be refused");
        }
        helper.succeed();
    }

    private static BlockState copied(ViewSnapshot view, BlockPos pos) {
        int section = view.index((pos.getX() >> 4) - view.chunkX, (pos.getY() >> 4) - view.sectionY, (pos.getZ() >> 4) - view.chunkZ);
        return view.sections[section].getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
    }

    @GameTest(batch = "warpDrive_presetsPickTheLook",template = "empty", timeoutTicks = 100)
    public static void warpDrive_presetsPickTheLook(GameTestHelper helper) {
        ResourceLocation end = ResourceLocation.parse("minecraft:the_end");
        ResourceLocation nether = ResourceLocation.parse("minecraft:the_nether");
        ResourceLocation overworld = ResourceLocation.parse("minecraft:overworld");
        ResourceLocation any = ResourceLocation.parse("a:any");
        ResourceLocation exact = ResourceLocation.parse("a:exact");
        ResourceLocation sounds = ResourceLocation.parse("a:sounds");
        Map<ResourceLocation, PortalPresets.Preset> presets = Map.of(
                ResourceLocation.parse("a:1"), new PortalPresets.Preset(end, Optional.empty(), ResourceLocation.parse("a:low"), Optional.empty(), 0),
                ResourceLocation.parse("a:2"), new PortalPresets.Preset(end, Optional.empty(), any, Optional.of(sounds), 5),
                ResourceLocation.parse("a:3"), new PortalPresets.Preset(end, Optional.of(nether), exact, Optional.empty(), 0));
        helper.assertTrue(PortalPresets.choose(presets, nether, end).equals(new PortalPresets.Look(exact, exact)), "An exact route must win");
        helper.assertTrue(PortalPresets.choose(presets, overworld, end).equals(new PortalPresets.Look(any, sounds)), "The highest priority must win");
        helper.assertTrue(PortalPresets.choose(presets, end, overworld).equals(PortalPresets.DEFAULT), "Other trips must use the default");
        helper.assertTrue(PortalPresets.find(overworld, nether).style().getPath().equals("ember_maw"), "The Nether must have its own look");
        helper.assertTrue(PortalPresets.find(overworld, end).style().getPath().equals("ender_veil"), "The End must have its own look");
        helper.succeed();
    }

    private static int signal(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getAnalogOutputSignal(level, pos);
    }

    private static void prepare(GameTestHelper helper, boolean rotation, boolean fuel, boolean energy) {
        GameTestSupport.isolate(helper);
        GameTestSupport.runAtGameSpeed();
        for (WarpDriveConfig config : List.of(AeroPortalsConfig.DIMENSIONAL_DRIVE, AeroPortalsConfig.INTERDIMENSIONAL_DRIVE)) {
            config.rotationEnabled.set(rotation);
            config.fuelEnabled.set(fuel);
            config.feEnabled.set(energy);
            config.chargeTicks.set(10);
            config.countdownTicks.set(5);
            config.cooldownTicks.set(1200);
            config.coilsEnabled.set(true);
            config.baseMass.set(2000.0);
            config.massPerCoil.set(1000.0);
            config.failureMode.set(WarpDriveConfig.FailureMode.FIZZLE);
        }
        AeroPortalsConfig.INTERDIMENSIONAL_DRIVE.jumpWithoutBeacon.set(false);
        DimensionArtifacts.replace(List.of());
    }

    private static void keepLoaded(ServerLevel level, BlockPos centre, boolean loaded) {
        ChunkPos.rangeClosed(new ChunkPos(centre), 1).forEach(chunk -> level.setChunkForced(chunk.x, chunk.z, loaded));
    }

    private static ServerPlayer pilot(ServerLevel level) {
        return FakePlayerFactory.getMinecraft(level);
    }

    private static UUID beacon(ServerLevel level, BlockPos pos, ServerPlayer owner) {
        level.setBlockAndUpdate(pos, ModBlocks.BEACON.get().defaultBlockState());
        WarpBeaconBlockEntity beacon = (WarpBeaconBlockEntity) level.getBlockEntity(pos);
        beacon.placedBy(owner, null);
        if (WarpBeacons.get(level.getServer()).find(beacon.id()) == null) throw new IllegalStateException("Beacon was not recorded");
        return beacon.id();
    }

    private static void makePrivate(ServerLevel level, UUID id, ServerPlayer owner) {
        ((WarpBeaconBlockEntity) level.getBlockEntity(WarpBeacons.get(level.getServer()).find(id).pos())).edit(owner, "", false);
        if (WarpBeacons.get(level.getServer()).find(id).open()) throw new IllegalStateException("Beacon was not made private");
    }

    private static void build(ServerLevel level, BlockPos core, Block block, Direction facing) {
        level.setBlockAndUpdate(core, block.defaultBlockState().setValue(WarpCoreBlock.FACING, facing));
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx != 0 || dz != 0) level.setBlockAndUpdate(core.offset(dx, 0, dz), ModBlocks.CASING.get().defaultBlockState());
            }
        }
    }

    private static List<BlockPos> parts(BlockPos core) {
        List<BlockPos> parts = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(core.offset(-1, 0, -1), core.offset(1, 1, 1))) parts.add(pos.immutable());
        return parts;
    }

    private static BoundingBox3i bounds(BlockPos core) {
        return new BoundingBox3i(core.getX() - 3, core.getY() - 1, core.getZ() - 3, core.getX() + 3, core.getY() + 3, core.getZ() + 3);
    }

    private static ServerSubLevel assemble(ServerLevel level, BlockPos core) {
        return SubLevelAssemblyHelper.assembleBlocks(level, core, parts(core), bounds(core));
    }

    private static BlockPos coreOn(ServerLevel level, ServerSubLevel ship) {
        var box = ship.getPlot().getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (level.getBlockState(pos).getBlock() instanceof WarpCoreBlock) return pos.immutable();
        }
        throw new IllegalStateException("No core on ship " + ship.getUniqueId());
    }

    private static WarpDrive drive(ServerLevel level, BlockPos core) {
        return ((WarpCoreHolder) level.getBlockEntity(core)).drive();
    }

    private static WarpDrive driveOf(ServerLevel level, UUID ship) {
        return drive(level, coreOn(level, ship(level, ship)));
    }

    private static float speed(ServerLevel level, BlockPos core) {
        return Math.abs(((WarpCoreHolder) level.getBlockEntity(core)).rotationSpeed());
    }

    private static void setMotor(ServerLevel level, BlockPos pos, int rpm) {
        try {
            Object motor = level.getBlockEntity(pos);
            java.lang.reflect.Field field = motor.getClass().getDeclaredField("generatedSpeed");
            field.setAccessible(true);
            Object behaviour = field.get(motor);
            behaviour.getClass().getMethod("setValue", int.class).invoke(behaviour, rpm);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Could not set the motor speed", ex);
        }
    }

    private static void fill(WarpDrive drive, int pearls) {
        drive.fuelSlots().setStackInSlot(WarpDrive.FUEL_SLOT, new ItemStack((Item) Items.ENDER_PEARL, pearls));
    }

    private static ServerSubLevel ship(ServerLevel level, UUID id) {
        return (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(id);
    }

    private static Vec3 position(ServerSubLevel ship) {
        var position = ship.logicalPose().position();
        return new Vec3(position.x(), position.y(), position.z());
    }

    private static void assertCarried(GameTestHelper helper, ServerLevel level, BlockPos core, Direction facing) {
        helper.assertTrue(WarpStructure.intact(level, core), "The drive must stay formed when it is moved");
        helper.assertTrue(level.getBlockState(core).getValue(WarpCoreBlock.FACING) == facing,
                "The drive must face " + facing + ", was " + level.getBlockState(core).getValue(WarpCoreBlock.FACING));
        WarpDrive drive = drive(level, core);
        helper.assertTrue(drive.fuel() == 300 && drive.artifacts().getStackInSlot(0).is(Items.ENDER_EYE),
                "The drive must keep its contents, fuel was " + drive.fuel());
    }

    private static void assertUnformed(GameTestHelper helper, ServerLevel level, BlockPos core, int casings) {
        helper.assertTrue(!WarpStructure.isFormed(level.getBlockState(core)), "The core must unform");
        assertNoFormedParts(helper, level, core);
        long left = parts(core).stream().filter(pos -> level.getBlockState(pos).is(ModBlocks.CASING.get())).count();
        helper.assertTrue(left == casings, "Expected " + casings + " casings to remain, found " + left);
    }

    private static void assertNoFormedParts(GameTestHelper helper, ServerLevel level, BlockPos core) {
        for (BlockPos pos : parts(core)) {
            BlockState state = level.getBlockState(pos);
            helper.assertTrue(!state.is(ModBlocks.DRIVE_PART.get()), "A leftover drive part is at " + pos);
            helper.assertTrue(!state.is(ModBlocks.CASING.get()) || state == ModBlocks.CASING.get().defaultBlockState(),
                    "A casing at " + pos + " still thinks it is part of a drive");
        }
    }
}
