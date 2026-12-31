package com.breakinblocks.aeroportals.prototype;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.portal.PortalCooldown;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.util.AabbUtil;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@EventBusSubscriber(modid = AeroPortals.MOD_ID)
public final class PrototypeWarp {
    private static final Vec3 FORWARD = new Vec3(1, 0, 0);
    private static final float PORTAL_HEIGHT = 27f;
    private static final int VIEW_RADIUS = 4;
    private static final int VIEW_BELOW = 3;
    private static final int VIEW_ABOVE = 3;
    private static final double SPEED = 5.0;
    private static final double GAP = 14.0;
    private static final int PART_BYTES = 200_000;
    private static final int SETTLE_TICKS = 24;

    private static UUID shipId;
    private static ServerLevel shipLevel;
    private static Trip trip;
    private static int nextId = 1;

    private PrototypeWarp() {}

    private static final class Trip {
        ServerLevel source;
        ServerLevel destination;
        Vec3 sourcePlane;
        Vec3 destinationPlane;
        int waited;
        int moving = -1;
        boolean crossed;
        int after;
    }

    @SubscribeEvent
    public static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("warpproto").requires(source -> source.hasPermission(2))
                .then(Commands.literal("ship").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(ctx -> build(ctx.getSource(), BlockPosArgument.getBlockPos(ctx, "pos")))))
                .then(Commands.literal("board").executes(ctx -> board(ctx.getSource())))
                .then(Commands.literal("clear").executes(ctx -> clear(ctx.getSource())))
                .then(Commands.literal("trip").then(Commands.argument("dimension", DimensionArgument.dimension())
                        .then(Commands.argument("to", Vec3Argument.vec3(false))
                                .executes(ctx -> start(ctx.getSource(), DimensionArgument.getDimension(ctx, "dimension"),
                                        Vec3Argument.getVec3(ctx, "to"))))))
                .then(Commands.literal("record").then(Commands.argument("name", StringArgumentType.word())
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(1, 1200))
                                .executes(ctx -> {
                                    PacketDistributor.sendToAllPlayers(new PrototypePayloads.ClientAction("record",
                                            StringArgumentType.getString(ctx, "name"), IntegerArgumentType.getInteger(ctx, "ticks")));
                                    return 1;
                                })))));
    }

    private static int build(CommandSourceStack source, BlockPos base) {
        clear(source);
        ServerLevel level = source.getLevel();
        List<BlockPos> placed = new ArrayList<>();
        for (int x = -6; x <= 6; x++) {
            int half = x >= 5 ? 1 : x <= -5 ? 1 : 2;
            for (int z = -half; z <= half; z++) {
                place(level, base.offset(x, 0, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), placed);
                if (Math.abs(z) == half || x == -6 || x == 6) {
                    place(level, base.offset(x, 1, z), Blocks.SPRUCE_FENCE.defaultBlockState(), placed);
                }
            }
            if (Math.abs(x) <= 4) {
                for (int z = -1; z <= 1; z++) place(level, base.offset(x, -1, z), Blocks.DARK_OAK_PLANKS.defaultBlockState(), placed);
            }
        }
        for (int x : new int[]{-3, 3}) {
            for (int z : new int[]{-2, 2}) {
                for (int y = 2; y <= 5; y++) place(level, base.offset(x, y, z), Blocks.SPRUCE_FENCE.defaultBlockState(), placed);
            }
        }
        for (int x = -8; x <= 8; x++) {
            for (int y = -3; y <= 3; y++) {
                for (int z = -3; z <= 3; z++) {
                    double inside = x * x / 72.0 + y * y / 11.0 + z * z / 11.0;
                    if (inside > 1 || inside < 0.45) continue;
                    place(level, base.offset(x, y + 8, z), (Math.floorDiv(x + 8, 3) % 2 == 0 ? Blocks.RED_WOOL : Blocks.WHITE_WOOL)
                            .defaultBlockState(), placed);
                }
            }
        }
        place(level, base.offset(5, 1, 0), Blocks.LANTERN.defaultBlockState(), placed);
        place(level, base.offset(-5, 1, 0), Blocks.LANTERN.defaultBlockState(), placed);
        ServerSubLevel ship = SubLevelAssemblyHelper.assembleBlocks(level, base, placed,
                new BoundingBox3i(base.getX() - 9, base.getY() - 2, base.getZ() - 4, base.getX() + 9, base.getY() + 12, base.getZ() + 4));
        if (ship == null) {
            source.sendFailure(Component.literal("Could not assemble the test ship"));
            return 0;
        }
        shipId = ship.getUniqueId();
        shipLevel = level;
        source.sendSuccess(() -> Component.literal("Test ship ready with " + placed.size() + " blocks"), false);
        return 1;
    }

    private static void place(ServerLevel level, BlockPos pos, BlockState state, List<BlockPos> placed) {
        level.setBlock(pos, state, 3);
        placed.add(pos.immutable());
    }

    private static int board(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerSubLevel ship = ship();
        if (ship == null) return 0;
        ServerPlayer player = source.getPlayerOrException();
        var bounds = ship.getPlot().getBoundingBox();
        Vector3d deck = ship.logicalPose().transformPosition(new Vector3d(bounds.minX() + 4.5, bounds.minY() + 2.05,
                (bounds.minZ() + bounds.maxZ() + 1) / 2.0));
        player.teleportTo(shipLevel, deck.x, deck.y, deck.z, -90, 0);
        return 1;
    }

    private static int clear(CommandSourceStack source) {
        ServerSubLevel ship = ship();
        if (ship != null) SubLevelContainer.getContainer(shipLevel).removeSubLevel(ship, SubLevelRemovalReason.REMOVED);
        shipId = null;
        trip = null;
        PortalCooldown.clear();
        PacketDistributor.sendToAllPlayers(new PrototypePayloads.ClientAction("clear", "", 0));
        return 1;
    }

    private static int start(CommandSourceStack source, ServerLevel destination, Vec3 target) {
        ServerSubLevel ship = ship();
        if (ship == null || trip != null) {
            source.sendFailure(Component.literal(ship == null ? "Build a ship first" : "A trip is already running"));
            return 0;
        }
        AABB box = AabbUtil.worldAabb(ship);
        trip = new Trip();
        trip.source = shipLevel;
        trip.destination = destination;
        trip.sourcePlane = box.getCenter().add(box.getXsize() / 2 + GAP, 0, 0);
        trip.destinationPlane = target;
        AeroPortals.LOGGER.info("[AeroPortals/prototype] trip {} {} -> {} {}", shipLevel.dimension().location(),
                trip.sourcePlane, destination.dimension().location(), target);
        return 1;
    }

    private static ServerSubLevel ship() {
        if (shipId == null || shipLevel == null) return null;
        return SubLevelContainer.getContainer(shipLevel).getSubLevel(shipId) instanceof ServerSubLevel sub && !sub.isRemoved() ? sub : null;
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        ServerSubLevel ship = ship();
        if (ship == null) return;
        if (trip != null) advance(event.getServer(), ship);
        ship = ship();
        if (ship == null) return;
        double speed = 0;
        if (trip != null && trip.moving >= 0) {
            int ramp = trip.crossed ? trip.after - SETTLE_TICKS : trip.moving;
            speed = SPEED * Math.clamp(ramp / 20.0, 0.0, 1.0);
        }
        var pipeline = SubLevelContainer.getContainer(shipLevel).physicsSystem().getPipeline();
        pipeline.resetVelocity(ship);
        pipeline.addLinearAndAngularVelocity(ship, new Vector3d(speed, 0.27, 0), new Vector3d());
    }

    private static void advance(MinecraftServer server, ServerSubLevel ship) {
        Trip t = trip;
        if (t.waited++ % 20 == 0 && !t.crossed) {
            PortalTeleport.holdDestinationChunks(t.destination, t.destinationPlane, VIEW_RADIUS + 1);
        }
        if (t.moving < 0) {
            if (!loaded(t.destination, t.destinationPlane)) return;
            AeroPortals.LOGGER.info("[AeroPortals/prototype] destination chunks ready after {} ticks, average tick {} ms",
                    t.waited, server.getAverageTickTimeNanos() / 1_000_000.0);
            Vec3 shift = t.destinationPlane.subtract(t.sourcePlane);
            open(t.source, t.sourcePlane, FORWARD, shift, t.destination, t.destinationPlane);
            open(t.destination, t.destinationPlane, FORWARD.reverse(), shift.reverse(), t.source, t.sourcePlane);
            t.moving = 0;
            return;
        }
        t.moving++;
        Vec3 centre = AabbUtil.worldAabb(ship).getCenter();
        if (!t.crossed) {
            double left = t.sourcePlane.x - centre.x;
            if (left > SPEED * 0.4 && left - SPEED / 20 <= SPEED * 0.4) {
                AABB aboard = AabbUtil.worldAabb(ship).inflate(1);
                for (ServerPlayer player : t.source.players()) {
                    if (player.getBoundingBox().intersects(aboard)) {
                        PacketDistributor.sendToPlayer(player, new PrototypePayloads.ClientAction("tunnel", "", 50));
                    }
                }
            }
            if (left > 0) return;
            var pose = ship.logicalPose().position();
            Vec3 target = new Vec3(pose.x(), pose.y(), pose.z()).add(t.destinationPlane.subtract(t.sourcePlane));
            AABB deck = AabbUtil.worldAabb(ship).inflate(1);
            List<ServerPlayer> riders = t.source.players().stream()
                    .filter(player -> !player.isSpectator() && player.getBoundingBox().intersects(deck)).toList();
            long started = System.nanoTime();
            PortalTeleport.teleportToDimension(t.source, ship, t.destination, target, false, "prototype");
            t.crossed = SubLevelContainer.getContainer(t.destination).getSubLevel(shipId) != null;
            AeroPortals.LOGGER.info("[AeroPortals/prototype] crossed={} in {} ms", t.crossed, (System.nanoTime() - started) / 1_000_000);
            if (t.crossed) {
                shipLevel = t.destination;
            }
            else trip = null;
            for (ServerPlayer player : riders) {
                PacketDistributor.sendToPlayer(player, new PrototypePayloads.ClientAction("arrived", "", 0));
            }
        } else if (++t.after > 110) {
            trip = null;
        }
    }

    private static boolean loaded(ServerLevel level, Vec3 centre) {
        int cx = SectionPos.blockToSectionCoord(centre.x);
        int cz = SectionPos.blockToSectionCoord(centre.z);
        for (int x = -VIEW_RADIUS; x <= VIEW_RADIUS; x++) {
            for (int z = -VIEW_RADIUS; z <= VIEW_RADIUS; z++) {
                if (level.getChunkSource().getChunkNow(cx + x, cz + z) == null) return false;
            }
        }
        return true;
    }

    private static void open(ServerLevel level, Vec3 centre, Vec3 facing, Vec3 shift, ServerLevel other, Vec3 otherCentre) {
        int id = nextId++;
        PacketDistributor.sendToAllPlayers(new PrototypePayloads.OpenPortal(id, level.dimension(), centre, facing,
                PORTAL_HEIGHT, 260, shift));
        byte[] data = ViewSnapshot.capture(other, BlockPos.containing(otherCentre), VIEW_RADIUS, VIEW_BELOW, VIEW_ABOVE);
        int parts = (data.length + PART_BYTES - 1) / PART_BYTES;
        for (int part = 0; part < parts; part++) {
            PacketDistributor.sendToAllPlayers(new PrototypePayloads.ViewPart(id, part, parts,
                    Arrays.copyOfRange(data, part * PART_BYTES, Math.min(data.length, (part + 1) * PART_BYTES))));
        }
    }
}
