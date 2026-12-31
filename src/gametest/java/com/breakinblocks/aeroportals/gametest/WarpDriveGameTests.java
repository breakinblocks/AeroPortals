package com.breakinblocks.aeroportals.gametest;

import com.breakinblocks.aeroportals.api.SubLevelPreTransferEvent;
import com.breakinblocks.aeroportals.config.AeroPortalsConfig;
import com.breakinblocks.aeroportals.config.WarpDriveConfig;
import com.breakinblocks.aeroportals.registry.ModBlocks;
import com.breakinblocks.aeroportals.util.AabbUtil;
import com.breakinblocks.aeroportals.warp.WarpBeaconBlockEntity;
import com.breakinblocks.aeroportals.warp.WarpBeacons;
import com.breakinblocks.aeroportals.warp.WarpCoreBlock;
import com.breakinblocks.aeroportals.warp.WarpCoreHolder;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.breakinblocks.aeroportals.warp.WarpStructure;
import com.breakinblocks.aeroportals.warp.WarpTrip;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.List;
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

    private static void prepare(GameTestHelper helper, boolean rotation, boolean fuel, boolean energy) {
        GameTestSupport.isolate(helper);
        for (WarpDriveConfig config : List.of(AeroPortalsConfig.DIMENSIONAL_DRIVE, AeroPortalsConfig.INTERDIMENSIONAL_DRIVE)) {
            config.rotationEnabled.set(rotation);
            config.fuelEnabled.set(fuel);
            config.feEnabled.set(energy);
            config.chargeTicks.set(10);
            config.countdownTicks.set(5);
            config.cooldownTicks.set(1200);
        }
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
