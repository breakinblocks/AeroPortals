package com.breakinblocks.aeroportals.gametest;

import com.breakinblocks.aeroportals.compat.computercraft.ControllerPeripheral;
import com.breakinblocks.aeroportals.config.AeroPortalsConfig;
import com.breakinblocks.aeroportals.registry.ModBlocks;
import com.breakinblocks.aeroportals.warp.WarpBeaconBlockEntity;
import com.breakinblocks.aeroportals.warp.WarpBeacons;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

@GameTestHolder("aeroportals")
@PrefixGameTestTemplate(false)
public final class ComputerCraftGameTests {
    private static final BlockPos CORE = new BlockPos(7, 5, 7);
    private static final int COMPUTER_ID = 4242;
    private static final String PROGRAM = """
            local c = peripheral.find("portal_controller")
            local function say(...)
              local f = fs.open("log.txt", "a")
              f.writeLine(table.concat({...}, " "))
              f.close()
            end
            local state = c.getState()
            say("boot", state)
            if state ~= "idle" then return end
            say("listed", tostring(#c.getBeacons()))
            say("private", tostring(c.selectBeacon("PRIVATE_ID")))
            say("select", tostring(c.selectBeacon("test dock")))
            say("target", c.getTarget().name)
            say("trip", tostring(c.getTrip().canStart), tostring(c.getTrip().fuelNeeded > 0))
            say("charge", tostring(c.charge()))
            while true do
              local _, _, now = os.pullEvent("aeroportals_state")
              say("event", now)
              if now == "ready" then say("jump", tostring(c.jump())) end
            end
            """;

    @GameTest(batch = "computerCraft_programFliesTheShip", template = "empty", timeoutTicks = 1800)
    public static void computerCraft_programFliesTheShip(GameTestHelper helper) {
        WarpDriveGameTests.prepare(helper, false, true, false);
        ServerLevel level = helper.getLevel();
        ServerLevel nether = level.getServer().getLevel(Level.NETHER);
        BlockPos core = helper.absolutePos(CORE);
        BlockPos dock = new BlockPos(core.getX() / 8 + 60, 60, core.getZ() / 8 + 60);
        ServerPlayer pilot = WarpDriveGameTests.pilot(level);
        ChunkPos dockChunk = new ChunkPos(dock);
        nether.setChunkForced(dockChunk.x, dockChunk.z, true);
        for (BlockPos pos : BlockPos.betweenClosed(dock.offset(-5, 0, -5), dock.offset(5, 12, 5))) {
            nether.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        WarpDriveGameTests.beacon(nether, dock, pilot);
        ((WarpBeaconBlockEntity) nether.getBlockEntity(dock)).edit(pilot, "Test Dock", true);
        UUID hidden = WarpDriveGameTests.beacon(level, core.atY(120).offset(900, 0, 0), pilot);
        WarpDriveGameTests.makePrivate(level, hidden, pilot);
        int listed = WarpBeacons.get(level.getServer()).usableBy(null).size();

        List<Object[]> traffic = new CopyOnWriteArrayList<>();
        nether.getCapability(PeripheralCapability.get(), dock, Direction.UP).attach(computer("dock", traffic));

        Path folder = level.getServer().getWorldPath(LevelResource.ROOT).resolve("computercraft/computer/" + COMPUTER_ID);
        write(folder.resolve("startup.lua"), PROGRAM.replace("PRIVATE_ID", hidden.toString()));
        Path log = folder.resolve("log.txt");

        WarpDriveGameTests.build(level, core, ModBlocks.INTERDIMENSIONAL_CORE.get(), Direction.NORTH);
        BlockPos computer = core.offset(2, 0, 0);
        level.setBlockAndUpdate(computer, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("computercraft:computer_advanced")).defaultBlockState());
        call(level.getBlockEntity(computer), "setComputerID", COMPUTER_ID);
        UUID[] id = new UUID[1];
        helper.startSequence()
                .thenIdle(4)
                .thenExecute(() -> {
                    List<BlockPos> blocks = new ArrayList<>(WarpDriveGameTests.parts(core));
                    blocks.add(computer);
                    id[0] = SubLevelAssemblyHelper.assembleBlocks(level, core, blocks, WarpDriveGameTests.bounds(core)).getUniqueId();
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    WarpDrive drive = WarpDriveGameTests.driveOf(level, id[0]);
                    drive.setStored(1600, 0);
                    BlockEntity aboard = level.getBlockEntity(drive.owner().getBlockPos().offset(2, 0, 0));
                    call(call(aboard, "createServerComputer"), "turnOn");
                })
                .thenWaitUntil(() -> {
                    ServerSubLevel arrived = WarpDriveGameTests.ship(nether, id[0]);
                    helper.assertTrue(arrived != null, "The program has not flown the ship, it wrote " + read(log));
                    helper.assertTrue(read(log).contains("boot cooldown"), "The computer has not started again after the trip, it wrote " + read(log));
                })
                .thenExecute(() -> {
                    List<String> lines = read(log);
                    helper.assertTrue(lines.getFirst().equals("boot idle"), "Unexpected log " + lines);
                    for (String wanted : List.of("listed " + listed, "private false", "select true", "target Test Dock", "trip true true",
                            "charge true", "event ready", "jump true")) {
                        helper.assertTrue(lines.contains(wanted), "The program must have written '" + wanted + "', it wrote " + lines);
                    }
                    List<Object> names = traffic.stream().map(event -> event[0]).toList();
                    helper.assertTrue(names.equals(List.of("aeroportals_incoming", "aeroportals_arrived")), "The dock must hear one arrival, heard " + names);
                    helper.assertTrue(traffic.stream().allMatch(event -> event[1].equals("dock") && event[2].equals(id[0].toString())),
                            "The dock must be told which ship is coming");
                    nether.setChunkForced(dockChunk.x, dockChunk.z, false);
                })
                .thenSucceed();
    }

    @GameTest(batch = "computerCraft_privateTripsStayPrivate", template = "empty", timeoutTicks = 900)
    public static void computerCraft_privateTripsStayPrivate(GameTestHelper helper) {
        WarpDriveGameTests.prepare(helper, false, true, false);
        AeroPortalsConfig.DIMENSIONAL_DRIVE.countdownTicks.set(60);
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(CORE);
        ServerPlayer pilot = WarpDriveGameTests.pilot(level);
        BlockPos farPos = core.atY(120).offset(-913, 0, 1811);
        UUID far = WarpDriveGameTests.beacon(level, farPos, pilot);
        WarpDriveGameTests.makePrivate(level, far, pilot);
        List<String> secrets = List.of(far.toString(), farPos.getX() + "", farPos.getZ() + "");
        List<Object[]> events = new CopyOnWriteArrayList<>();
        IComputerAccess computer = computer("left", events);
        var sequence = helper.startSequence();
        UUID[] id = WarpDriveGameTests.readyShips(helper, sequence, ModBlocks.DIMENSIONAL_CORE.get(), List.of(core), far, pilot);
        sequence.thenExecute(() -> {
            WarpDrive drive = WarpDriveGameTests.driveOf(level, id[0]);
            BlockPos at = drive.owner().getBlockPos();
            ControllerPeripheral controller = (ControllerPeripheral) level.getCapability(PeripheralCapability.get(), at.offset(1, 0, 1), Direction.EAST);
            IPeripheral same = level.getCapability(PeripheralCapability.get(), at.offset(-1, 0, 0), Direction.WEST);
            helper.assertTrue(controller != null && controller.equals(same), "Every casing must reach the same controller");
            controller.attach(computer);
            try {
                String seen = controller.getBeacons() + show(controller.getTargetBeacon()) + show(controller.getTrip()) + controller.getStatus();
                helper.assertTrue(secrets.stream().noneMatch(seen::contains), "A computer must not learn about a private beacon, saw " + seen);
                helper.assertTrue(ok(controller.jump()) && drive.state() == WarpDrive.State.COUNTDOWN, "A computer must be able to launch a trip its owner charged");
                helper.assertTrue(!ok(controller.selectBeacon(far.toString())), "A running controller must refuse a new beacon");
                helper.assertTrue(ok(controller.cancel()) && drive.state() == WarpDrive.State.READY, "Cancelling a countdown must go back to ready");
                helper.assertTrue(ok(controller.cancel()) && drive.state() == WarpDrive.State.IDLE, "Cancelling again must stop the controller");
                helper.assertTrue(!ok(controller.charge()) && drive.state() == WarpDrive.State.IDLE, "A computer must not charge for a private beacon");
                helper.assertTrue(!ok(controller.selectBeacon(far.toString())), "A computer must not pick a private beacon by id");
                List<Object> states = events.stream().map(event -> event[2]).toList();
                helper.assertTrue(states.equals(List.of("countdown", "ready", "idle")), "The computer must hear each change once, heard " + states);
                helper.assertTrue(events.stream().noneMatch(event -> secrets.stream().anyMatch(Arrays.toString(event)::contains)), "Events must not tell the place");
                controller.detach(computer);

                AeroPortalsConfig.DIMENSIONAL_DRIVE.computerControl.set(false);
                try {
                    helper.assertTrue(controller.getState().equals("idle"), "Reading must still work");
                    controller.cancel();
                    helper.fail("Computer control is off, so the call must be refused");
                } catch (LuaException expected) {
                    helper.assertTrue(expected.getMessage().contains("cannot control"), "Unexpected refusal: " + expected.getMessage());
                }
            } catch (LuaException ex) {
                throw new IllegalStateException(ex);
            } finally {
                AeroPortalsConfig.DIMENSIONAL_DRIVE.computerControl.set(true);
            }
            drive.charge(pilot);
            helper.assertTrue(drive.state() == WarpDrive.State.CHARGING && events.size() == 3, "A detached computer must hear nothing");
            drive.cancel();
        }).thenSucceed();
    }

    private static boolean ok(MethodResult result) {
        return Boolean.TRUE.equals(result.getResult()[0]);
    }

    private static String show(MethodResult result) {
        return Arrays.toString(result.getResult());
    }

    private static IComputerAccess computer(String side, List<Object[]> events) {
        return (IComputerAccess) Proxy.newProxyInstance(IComputerAccess.class.getClassLoader(), new Class<?>[] {IComputerAccess.class}, (self, method, args) -> {
            switch (method.getName()) {
                case "getAttachmentName" -> {
                    return side;
                }
                case "queueEvent" -> {
                    List<Object> event = new ArrayList<>(List.of(args[0]));
                    event.addAll(Arrays.asList((Object[]) args[1]));
                    events.add(event.toArray());
                    return null;
                }
                case "hashCode" -> {
                    return System.identityHashCode(self);
                }
                case "equals" -> {
                    return self == args[0];
                }
                case "getAvailablePeripherals" -> {
                    return Map.of();
                }
                default -> throw new UnsupportedOperationException(method.getName());
            }
        });
    }

    private static Object call(Object target, String name, Object... args) {
        try {
            for (var method : target.getClass().getMethods()) {
                if (method.getName().equals(name) && method.getParameterCount() == args.length) return method.invoke(target, args);
            }
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("Could not call " + name, ex);
        }
        throw new IllegalStateException("No method " + name + " on " + target.getClass());
    }

    private static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, text);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static List<String> read(Path file) {
        try {
            return Files.exists(file) ? Files.readAllLines(file) : List.of();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
