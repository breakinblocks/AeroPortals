package com.breakinblocks.aeroportals.gametest;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.net.EffectPayloads;
import com.breakinblocks.aeroportals.api.AeroPortalsApi;
import com.breakinblocks.aeroportals.api.TransferCarrier;
import com.breakinblocks.aeroportals.compat.SimulatedRopeCompat;
import com.breakinblocks.aeroportals.portal.PortalCooldown;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.portal.TeleportJournal;
import com.breakinblocks.aeroportals.util.AabbUtil;
import com.mojang.authlib.GameProfile;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.network.packets.tcp.ClientboundFreezePlayerPacket;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkChannel;
import net.neoforged.neoforge.network.registration.NetworkPayloadSetup;

import org.joml.Vector3d;

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("aeroportals")
@PrefixGameTestTemplate(false)
public final class SameDimensionTransferGameTests {
    private static final double TOLERANCE = 0.01;
    private static final FailOnceCarrier FAIL_ONCE = new FailOnceCarrier();

    @GameTest(batch = "sameDimension_shipCarriesEveryoneAboard", template = "empty", timeoutTicks = 200)
    public static void sameDimension_shipCarriesEveryoneAboard(GameTestHelper helper) {
        GameTestSupport.isolate(helper);
        ServerLevel level = helper.getLevel();
        ServerSubLevel ship = assemble(helper, new BlockPos(7, 4, 7), Blocks.OBSIDIAN);
        UUID id = ship.getUniqueId();
        Vec3 start = position(ship);
        ServerPlayer rider = rider(helper, ship);
        Vec3 riderOffset = rider.position().subtract(start);
        ArmorStand stand = new ArmorStand(level, start.x, start.y + 0.5, start.z);
        level.addFreshEntity(stand);
        ItemFrame frame = new ItemFrame(level, plotBlock(ship), Direction.UP);
        frame.setItem(new ItemStack(Items.DIAMOND));
        level.addFreshEntity(frame);
        Vec3 target = new Vec3(start.x + 3000, 150, start.z - 2000);

        helper.startSequence()
                .thenExecute(() -> {
                    PortalTeleport.teleportToDimension(level, ship, level, target, true, "test:same-dimension");
                    ServerSubLevel arrived = ship(level, id);
                    helper.assertTrue(arrived != null && arrived != ship && ship.isRemoved(),
                            "The ship must be reloaded exactly once in the same dimension");
                    helper.assertTrue(copies(level, id) == 1, "Only one copy of the ship may exist");
                    assertNear(helper, position(arrived), target, "ship");
                    assertNear(helper, rider.position(), target.add(riderOffset), "player");
                    helper.assertTrue(rider.serverLevel() == level, "The player must stay in the dimension");
                    assertNear(helper, stand.position(), target.add(0, 0.5, 0), "armor stand");
                    helper.assertTrue(level.getBlockState(plotBlock(arrived)).is(Blocks.OBSIDIAN), "The ship lost its block");
                    helper.assertTrue(level.getEntity(frame.getUUID()) instanceof ItemFrame moved
                                    && moved.getItem().is(Items.DIAMOND) && moved.getPos().equals(plotBlock(arrived)),
                            "The item frame must stay on the ship with its item");
                    helper.assertTrue(!Files.exists(TeleportJournal.pendingDir(level.getServer()).resolve(id + ".nbt")),
                            "A finished trip must clear its recovery journal");
                })
                .thenIdle(40)
                .thenExecute(() -> {
                    ServerSubLevel arrived = ship(level, id);
                    helper.assertTrue(arrived != null, "The ship must still be loaded after arrival");
                    helper.assertTrue(AabbUtil.worldAabb(arrived).inflate(6).intersects(rider.getBoundingBox()),
                            "The player must still be with the ship, was at " + rider.position() + " with ship at " + position(arrived));
                    level.getServer().getPlayerList().remove(rider);
                })
                .thenSucceed();
    }

    @GameTest(batch = "sameDimension_ropedPairMakesTwoTrips", template = "empty", timeoutTicks = 2400)
    public static void sameDimension_ropedPairMakesTwoTrips(GameTestHelper helper) {
        GameTestSupport.isolate(helper);
        if (!SimulatedRopeCompat.isAvailable()) {
            AeroPortals.LOGGER.info("[AeroPortals/test] SKIP same-dimension rope trip: Simulated rope API absent");
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        Block connector = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:rope_connector"));
        helper.assertTrue(connector != Blocks.AIR, "Simulated rope connector must be registered");
        ServerSubLevel first = assemble(helper, new BlockPos(4, 4, 7), connector);
        ServerSubLevel second = assemble(helper, new BlockPos(10, 4, 7), connector);
        UUID a = first.getUniqueId();
        UUID b = second.getUniqueId();
        ServerPlayer[] riders = new ServerPlayer[2];
        Vec3 firstStop = new Vec3(4000, 180, 4000);
        Vec3 secondStop = new Vec3(-2500, 190, 900);

        helper.startSequence()
                .thenIdle(3)
                .thenWaitUntil(() -> awaitArrivalChunks(helper, level, firstStop))
                .thenExecute(() -> {
                    helper.assertTrue(connectRope(level, plotBlock(first), plotBlock(second)), "Fixture rope must connect");
                    riders[0] = rider(helper, first);
                    riders[1] = rider(helper, second);
                    pairTrip(helper, level, a, b, riders, firstStop);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    assertStillRoped(helper, level, a);
                })
                .thenWaitUntil(() -> awaitArrivalChunks(helper, level, secondStop))
                .thenExecute(() -> {
                    PortalCooldown.clear();
                    pairTrip(helper, level, a, b, riders, secondStop);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    assertStillRoped(helper, level, a);
                    for (ServerPlayer rider : riders) level.getServer().getPlayerList().remove(rider);
                })
                .thenSucceed();
    }

    @GameTest(batch = "sameDimension_dockedPairLocksAgainAfterEachTrip", template = "empty", timeoutTicks = 2400)
    public static void sameDimension_dockedPairLocksAgainAfterEachTrip(GameTestHelper helper) {
        GameTestSupport.isolate(helper);
        Block connector = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:docking_connector"));
        if (connector == Blocks.AIR) {
            AeroPortals.LOGGER.info("[AeroPortals/test] SKIP docked trip: Simulated absent");
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        for (int x = 0; x <= 13; x++) {
            for (int z = 4; z <= 10; z++) helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
        }
        UUID a = assembleDock(helper, connector, new BlockPos(5, 5, 7), Direction.EAST).getUniqueId();
        UUID b = assembleDock(helper, connector, new BlockPos(8, 5, 7), Direction.WEST).getUniqueId();
        Vec3 firstStop = new Vec3(4000, 180, -4000);
        Vec3 secondStop = new Vec3(-2500, 190, -900);

        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    powerDock(level, ship(level, a));
                    powerDock(level, ship(level, b));
                })
                .thenWaitUntil(() -> dock(helper, ship(level, a), ship(level, b)))
                .thenIdle(5)
                .thenExecute(() -> assertDocked(helper, level, "before the first trip", a, b))
                .thenWaitUntil(() -> awaitArrivalChunks(helper, level, firstStop))
                .thenExecute(() -> {
                    PortalCooldown.clear();
                    PortalTeleport.teleportToDimension(level, ship(level, a), level, firstStop, false, "test:docked");
                    assertNear(helper, position(ship(level, a)), firstStop, "first docked ship");
                })
                .thenIdle(10)
                .thenExecute(() -> assertDocked(helper, level, "after the first trip", a, b))
                .thenWaitUntil(() -> awaitArrivalChunks(helper, level, secondStop))
                .thenExecute(() -> {
                    PortalCooldown.clear();
                    PortalTeleport.teleportToDimension(level, ship(level, a), level, secondStop, false, "test:docked");
                    assertNear(helper, position(ship(level, a)), secondStop, "first docked ship on the second trip");
                })
                .thenIdle(10)
                .thenExecute(() -> assertDocked(helper, level, "after the second trip", a, b))
                .thenSucceed();
    }

    static ServerSubLevel assembleDock(GameTestHelper helper, Block connector, BlockPos local, Direction facing) {
        List<BlockPos> blocks = new ArrayList<>();
        blocks.add(helper.absolutePos(local));
        helper.setBlock(local, connector.defaultBlockState().setValue(BlockStateProperties.FACING, facing));
        for (int back = 0; back < 5; back++) {
            for (int side = -2; side <= 2; side++) {
                BlockPos deck = local.below().relative(facing.getOpposite(), back).relative(facing.getClockWise(), side);
                helper.setBlock(deck, Blocks.OAK_PLANKS);
                blocks.add(helper.absolutePos(deck));
            }
        }
        BlockPos min = blocks.getFirst();
        BlockPos max = min;
        for (BlockPos pos : blocks) {
            min = BlockPos.min(min, pos);
            max = BlockPos.max(max, pos);
        }
        ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(helper.getLevel(), blocks.getFirst(), blocks,
                new BoundingBox3i(min.getX() - 1, min.getY() - 1, min.getZ() - 1, max.getX() + 1, max.getY() + 1, max.getZ() + 1));
        helper.assertTrue(ship != null, "Docking fixture assembly must succeed");
        return ship;
    }

    static void powerDock(ServerLevel level, ServerSubLevel ship) {
        for (BlockEntity be : dockingConnectors(ship)) {
            Direction facing = be.getBlockState().getValue(BlockStateProperties.FACING);
            level.setBlockAndUpdate(be.getBlockPos().relative(facing.getOpposite()), Blocks.REDSTONE_BLOCK.defaultBlockState());
        }
    }

    static void dock(GameTestHelper helper, ServerSubLevel first, ServerSubLevel second) {
        BlockEntity a = dockingConnectors(first).getFirst();
        BlockEntity b = dockingConnectors(second).getFirst();
        try {
            for (BlockEntity connector : List.of(a, b)) {
                helper.assertTrue((boolean) connector.getClass().getMethod("isExtended").invoke(connector),
                        "The docking connectors must extend once powered");
            }
            a.getClass().getMethod("pairTo", a.getClass()).invoke(a, b);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static List<BlockEntity> dockingConnectors(ServerSubLevel ship) {
        List<BlockEntity> connectors = new ArrayList<>();
        for (var holder : ship.getPlot().getLoadedChunks()) {
            for (BlockEntity be : holder.getChunk().getBlockEntities().values()) {
                if (be.getClass().getSimpleName().equals("DockingConnectorBlockEntity")) connectors.add(be);
            }
        }
        return connectors;
    }

    private static void assertDocked(GameTestHelper helper, ServerLevel level, String when, UUID... ids) {
        for (UUID id : ids) {
            ServerSubLevel ship = ship(level, id);
            helper.assertTrue(ship != null, "Both docked ships must exist " + when);
            List<BlockEntity> connectors = dockingConnectors(ship);
            helper.assertTrue(connectors.size() == 1, "Each docked ship must keep its connector " + when);
            BlockEntity connector = connectors.getFirst();
            try {
                helper.assertTrue((boolean) connector.getClass().getMethod("isLocked").invoke(connector),
                        "The docking connectors must be locked " + when + ": " + connector.getBlockState()
                                + " " + connector.saveWithoutMetadata(level.registryAccess()));
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(ex);
            }
        }
    }

    @GameTest(batch = "sameDimension_failedTripRestoresTheShip", template = "empty", timeoutTicks = 200)
    public static void sameDimension_failedTripRestoresTheShip(GameTestHelper helper) {
        GameTestSupport.isolate(helper);
        ServerLevel level = helper.getLevel();
        ServerSubLevel ship = assemble(helper, new BlockPos(7, 4, 7), Blocks.OBSIDIAN);
        UUID id = ship.getUniqueId();
        Vec3 start = position(ship);
        ServerPlayer rider = rider(helper, ship);
        Vec3 riderStart = rider.position();
        AeroPortalsApi.registerCarrier(FAIL_ONCE);
        FAIL_ONCE.replays = 0;
        FAIL_ONCE.target = id;
        try {
            PortalTeleport.teleportToDimension(level, ship, level, start.add(500, 100, 500), false, "test:same-dimension-failure");
            helper.assertTrue(FAIL_ONCE.replays == 2, "The fixture must fail the arrival once, then replay at the source");
            ServerSubLevel restored = ship(level, id);
            helper.assertTrue(restored != null && copies(level, id) == 1, "The ship must come back exactly once");
            assertNear(helper, position(restored), start, "restored ship");
            assertNear(helper, rider.position(), riderStart, "player on a failed trip");
            helper.assertTrue(level.getBlockState(plotBlock(restored)).is(Blocks.OBSIDIAN), "The restored ship lost its block");
            helper.assertTrue(!Files.exists(TeleportJournal.pendingDir(level.getServer()).resolve(id + ".nbt")),
                    "A completed rollback must clear its recovery journal");
        } finally {
            FAIL_ONCE.target = null;
            TeleportJournal.delete(level.getServer(), id);
            level.getServer().getPlayerList().remove(rider);
        }
        helper.succeed();
    }

    @GameTest(batch = "sameDimension_shortHopIsNotBlockedByItself", template = "empty", timeoutTicks = 100)
    public static void sameDimension_shortHopIsNotBlockedByItself(GameTestHelper helper) {
        GameTestSupport.isolate(helper);
        ServerLevel level = helper.getLevel();
        ServerSubLevel ship = assemble(helper, new BlockPos(7, 4, 7), Blocks.OBSIDIAN);
        UUID id = ship.getUniqueId();
        Vec3 target = position(ship).add(0.5, 0.5, 0);
        PortalTeleport.teleportToDimension(level, ship, level, target, true, "test:short-hop");
        ServerSubLevel arrived = ship(level, id);
        helper.assertTrue(arrived != null && copies(level, id) == 1, "The ship must exist exactly once after a short hop");
        assertNear(helper, position(arrived), target, "ship after a short hop");
        helper.succeed();
    }

    @GameTest(batch = "sameDimension_repeatTripsWithinOneRegionFinish", template = "empty", timeoutTicks = 200)
    public static void sameDimension_repeatTripsWithinOneRegionFinish(GameTestHelper helper) {
        GameTestSupport.isolate(helper);
        ServerLevel level = helper.getLevel();
        ServerSubLevel ship = assemble(helper, new BlockPos(7, 4, 7), Blocks.OBSIDIAN);
        UUID id = ship.getUniqueId();
        Vec3 east = new Vec3(51600, 180, 51500);
        Vec3 west = new Vec3(51300, 180, 51500);
        for (Vec3 stop : List.of(west, east, west, east)) {
            PortalCooldown.clear();
            PortalTeleport.teleportToDimension(level, ship(level, id), level, stop, false, "test:one-region");
            ServerSubLevel arrived = ship(level, id);
            helper.assertTrue(arrived != null && copies(level, id) == 1, "The ship must exist exactly once after each trip");
            assertNear(helper, position(arrived), stop, "ship after a trip within one region");
            helper.assertFalse(Files.exists(TeleportJournal.pendingDir(level.getServer()).resolve(id + ".nbt")),
                    "A finished trip must not leave recovery data that blocks the next one");
        }
        helper.succeed();
    }

    @GameTest(batch = "arrival_ridersAreHeldUntilTheShipLoads", template = "empty", timeoutTicks = 200)
    public static void arrival_ridersAreHeldUntilTheShipLoads(GameTestHelper helper) {
        GameTestSupport.isolate(helper);
        ServerLevel level = helper.getLevel();
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        ServerSubLevel ship = assemble(helper, new BlockPos(7, 4, 7), Blocks.OBSIDIAN);
        UUID id = ship.getUniqueId();
        ServerPlayer rider = rider(helper, ship);
        ServerPlayer flyer = rider(helper, ship);
        flyer.getAbilities().mayfly = true;
        flyer.getAbilities().flying = true;
        try {
            PortalTeleport.teleportToDimension(level, ship, level, position(ship).add(600, 100, 600), false, "test:hold-riders");
            assertHeld(helper, rider, ship(level, id));
            helper.assertTrue(holds(flyer).isEmpty(), "A flying player must not be pinned to the deck");

            PortalCooldown.clear();
            ServerSubLevel moved = ship(level, id);
            ((EntityMovementExtension) rider).sable$setTrackingSubLevel(moved);
            PortalTeleport.teleportToDimension(level, moved, nether, new Vec3(700, 90, 700), false, "test:hold-riders-nether");
            helper.assertTrue(rider.serverLevel() == nether, "The rider must change dimension with the ship");
            assertHeld(helper, rider, ship(nether, id));
            helper.assertTrue(HOLD_NOTICES.getOrDefault(rider.getUUID(), 0) == 2, "Each arrival must start its own hold, saw " + HOLD_NOTICES);
        } finally {
            level.getServer().getPlayerList().remove(rider);
            level.getServer().getPlayerList().remove(flyer);
        }
        helper.succeed();
    }

    private static void assertHeld(GameTestHelper helper, ServerPlayer rider, ServerSubLevel ship) {
        List<ClientboundFreezePlayerPacket> holds = holds(rider);
        helper.assertTrue(holds.size() == 1, "The rider must be held once, was " + holds.size());
        helper.assertTrue(holds.getFirst().subLevelID().equals(ship.getUniqueId()), "The rider must be held to the ship they rode");
        Vector3d spot = ship.logicalPose().transformPosition(new Vector3d(holds.getFirst().localPosition()));
        double off = new Vec3(spot.x, spot.y, spot.z).distanceTo(rider.position());
        helper.assertTrue(off < 0.1, "The rider must be held where they stood, was " + off + " blocks away");
    }

    private static final Map<UUID, Integer> HOLD_NOTICES = new java.util.HashMap<>();

    private static List<ClientboundFreezePlayerPacket> holds(ServerPlayer player) {
        EmbeddedChannel channel = (EmbeddedChannel) player.connection.getConnection().channel();
        channel.runPendingTasks();
        List<ClientboundFreezePlayerPacket> holds = new ArrayList<>();
        for (Object message = channel.readOutbound(); message != null; message = channel.readOutbound()) {
            if (message instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof ClientboundFreezePlayerPacket hold) {
                holds.add(hold);
            }
            if (message instanceof ClientboundCustomPayloadPacket packet && packet.payload() instanceof EffectPayloads.HoldRider) {
                HOLD_NOTICES.merge(player.getUUID(), 1, Integer::sum);
            }
        }
        return holds;
    }

    private static void pairTrip(GameTestHelper helper, ServerLevel level, UUID a, UUID b, ServerPlayer[] riders, Vec3 target) {
        ServerSubLevel beforeA = ship(level, a);
        ServerSubLevel beforeB = ship(level, b);
        for (int i = 0; i < 2; i++) {
            ((EntityMovementExtension) riders[i]).sable$setTrackingSubLevel(i == 0 ? beforeA : beforeB);
        }
        Vec3 gap = position(beforeB).subtract(position(beforeA));
        Vec3 offsetA = riders[0].position().subtract(position(beforeA));
        Vec3 offsetB = riders[1].position().subtract(position(beforeB));
        Object strand = SimulatedRopeCompat.ownedStrand(level.getBlockEntity(plotBlock(beforeA)));
        helper.assertTrue(strand != null, "The rope must exist before the trip");
        UUID rope = SimulatedRopeCompat.strandId(strand);

        PortalTeleport.teleportToDimension(level, beforeA, level, target, false, "test:same-dimension-rope");

        ServerSubLevel afterA = ship(level, a);
        ServerSubLevel afterB = ship(level, b);
        helper.assertTrue(afterA != null && afterB != null && beforeA.isRemoved() && beforeB.isRemoved(),
                "Both roped ships must move");
        helper.assertTrue(copies(level, a) == 1 && copies(level, b) == 1, "Neither ship may be duplicated");
        assertNear(helper, position(afterA), target, "first ship");
        assertNear(helper, position(afterB), target.add(gap), "second ship");
        assertNear(helper, riders[0].position(), target.add(offsetA), "first player");
        assertNear(helper, riders[1].position(), target.add(gap).add(offsetB), "second player");

        Object moved = SimulatedRopeCompat.ownedStrand(level.getBlockEntity(plotBlock(afterA)));
        helper.assertTrue(moved != null && rope.equals(SimulatedRopeCompat.strandId(moved)), "The same rope must make the trip");
        List<SimulatedRopeCompat.AttachmentView> ends = SimulatedRopeCompat.attachmentsOf(moved);
        helper.assertTrue(ends.size() == 2, "The rope must keep both ends");
        for (SimulatedRopeCompat.AttachmentView end : ends) {
            BlockPos expected = plotBlock(b.equals(end.subLevelId()) ? afterB : afterA);
            helper.assertTrue(end.blockPos().equals(expected), "A rope end points at " + end.blockPos() + ", expected " + expected);
        }
    }

    private static void awaitArrivalChunks(GameTestHelper helper, ServerLevel level, Vec3 target) {
        PortalTeleport.holdDestinationChunks(level, target);
        ChunkPos centre = new ChunkPos(BlockPos.containing(target));
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                helper.assertTrue(level.shouldTickBlocksAt(ChunkPos.asLong(centre.x + x, centre.z + z)),
                        "Arrival chunks around " + target + " are not ticking yet");
            }
        }
    }

    private static void assertStillRoped(GameTestHelper helper, ServerLevel level, UUID a) {
        ServerSubLevel first = ship(level, a);
        helper.assertTrue(first != null, "The first ship must still be loaded");
        UUID rope = SimulatedRopeCompat.strandId(SimulatedRopeCompat.ownedStrand(level.getBlockEntity(plotBlock(first))));
        long registered = SimulatedRopeCompat.strandsIn(level).stream()
                .filter(s -> rope.equals(SimulatedRopeCompat.strandId(s))).count();
        helper.assertTrue(registered == 1, "The rope must be registered once, was " + registered);
        helper.assertTrue(PortalTeleport.transferGroup(level, first).size() == 2, "The ships must still travel as a group");
    }

    private static ServerSubLevel assemble(GameTestHelper helper, BlockPos local, Block block) {
        BlockPos world = helper.absolutePos(local);
        helper.setBlock(local, block.defaultBlockState());
        ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(helper.getLevel(), world, List.of(world),
                new BoundingBox3i(world.getX() - 1, world.getY() - 1, world.getZ() - 1,
                        world.getX() + 1, world.getY() + 1, world.getZ() + 1));
        helper.assertTrue(ship != null, "Fixture ship assembly must succeed");
        return ship;
    }

    static ServerPlayer rider(GameTestHelper helper, ServerSubLevel ship) {
        ServerPlayer player = onlinePlayer(helper.getLevel());
        Vec3 deck = position(ship).add(0, 0.5, 0);
        player.moveTo(deck.x, deck.y, deck.z, 0, 0);
        ((EntityMovementExtension) player).sable$setTrackingSubLevel(ship);
        return player;
    }

    private static ServerPlayer onlinePlayer(ServerLevel level) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "test-rider"), false);
        ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        ChannelAttributes.setPayloadSetup(connection, new NetworkPayloadSetup(Map.of(ConnectionProtocol.PLAY, new EveryChannel())));
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static final class EveryChannel extends AbstractMap<ResourceLocation, NetworkChannel> {
        @Override public NetworkChannel get(Object id) { return new NetworkChannel((ResourceLocation) id, "1"); }
        @Override public boolean containsKey(Object id) { return true; }
        @Override public Set<Entry<ResourceLocation, NetworkChannel>> entrySet() { return Set.of(); }
    }

    private static ServerSubLevel ship(ServerLevel level, UUID id) {
        return (ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(id);
    }

    private static long copies(ServerLevel level, UUID id) {
        return SubLevelContainer.getContainer(level).getAllSubLevels().stream()
                .filter(sub -> !sub.isRemoved() && sub.getUniqueId().equals(id)).count();
    }

    private static Vec3 position(ServerSubLevel ship) {
        var position = ship.logicalPose().position();
        return new Vec3(position.x(), position.y(), position.z());
    }

    private static BlockPos plotBlock(ServerSubLevel ship) {
        var bounds = ship.getPlot().getBoundingBox();
        return new BlockPos(bounds.minX(), bounds.minY(), bounds.minZ());
    }

    private static void assertNear(GameTestHelper helper, Vec3 actual, Vec3 expected, String what) {
        helper.assertTrue(actual.distanceTo(expected) <= TOLERANCE, what + " is at " + actual + ", expected " + expected);
    }

    private static boolean connectRope(ServerLevel level, BlockPos from, BlockPos to) {
        try {
            Method method = PortalGameTests.class.getDeclaredMethod("connectRope", ServerLevel.class, BlockPos.class, BlockPos.class);
            method.setAccessible(true);
            return (Boolean) method.invoke(null, level, from, to);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Could not create the fixture rope", ex);
        }
    }

    private static final class FailOnceCarrier implements TransferCarrier<CompoundTag> {
        private UUID target;
        private int replays;

        @Override public ResourceLocation id() { return AeroPortals.id("test_same_dimension_failure"); }
        @Override public boolean isEnabled() { return target != null; }

        @Override
        public CompoundTag capture(ServerLevel level, ServerSubLevel sub) {
            return sub.getUniqueId().equals(target) ? new CompoundTag() : null;
        }

        @Override
        public void replay(ServerLevel level, ServerSubLevel sub, CompoundTag captured, BlockPos shift) {
            if (replays++ == 0) throw new IllegalStateException("Intentional same-dimension arrival failure");
        }
    }
}
