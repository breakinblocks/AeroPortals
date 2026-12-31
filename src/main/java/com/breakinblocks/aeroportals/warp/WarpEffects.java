package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.AeroPortals;
import com.breakinblocks.aeroportals.compat.TwilightForestCompat;
import com.breakinblocks.aeroportals.config.AeroPortalsConfig;
import com.breakinblocks.aeroportals.net.EffectPayloads;
import com.breakinblocks.aeroportals.net.EffectPayloads.OpenPortal;
import com.breakinblocks.aeroportals.net.EffectPayloads.PlayCue;
import com.breakinblocks.aeroportals.net.EffectPayloads.PortalSounds;
import com.breakinblocks.aeroportals.net.EffectPayloads.PortalStage;
import com.breakinblocks.aeroportals.net.EffectPayloads.Stage;
import com.breakinblocks.aeroportals.net.EffectPayloads.Tunnel;
import com.breakinblocks.aeroportals.net.EffectPayloads.TunnelAction;
import com.breakinblocks.aeroportals.net.EffectPayloads.ViewPart;
import com.breakinblocks.aeroportals.portal.PortalTeleport;
import com.breakinblocks.aeroportals.warp.WarpSounds.Phase;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

@EventBusSubscriber(modid = AeroPortals.MOD_ID)
public final class WarpEffects {
    private static final double SEEN_FROM = 256.0;
    private static final Vec3 UNPLACED = new Vec3(0, -1.0e6, 0);
    private static final int TUNNEL_LEAD = 8;
    private static final int LOST_AFTER = 100;
    private static final int KEEP_AFTER_ARRIVAL = 200;
    private static final int VIEW_SECTIONS_UP_AND_DOWN = 3;
    private static final int WAIT_FOR_CHUNKS = 40;

    private static final Map<UUID, Active> ACTIVE = new LinkedHashMap<>();
    private static final Map<UUID, Deque<Sending>> SENDING = new HashMap<>();
    private static int nextId = 1;

    private WarpEffects() {}

    private static final class Active {
        final int entrance = nextId++;
        final int exit = nextId++;
        ServerLevel source;
        ServerLevel destination;
        Vec3 sourceCentre;
        Vec3 exitCentre;
        Vec3 anchor;
        Vec3 sourceView;
        Vec3 exitView;
        PortalPresets.Look look;
        int ticks;
        int age;
        boolean arrived;
        final Set<UUID> atEntrance = new HashSet<>();
        final Set<UUID> atExit = new HashSet<>();
        final Set<UUID> unplaced = new HashSet<>();
        final Set<UUID> tunnelled = new HashSet<>();
        final Map<Integer, CompletableFuture<byte[]>> views = new HashMap<>();
    }

    private static final class Sending {
        final int id;
        final Active active;
        CompletableFuture<byte[]> data;
        int waited;
        int offset;

        Sending(int id, Active active) {
            this.id = id;
            this.active = active;
        }

        boolean prepare() {
            if (data == null) {
                boolean exit = id == active.exit;
                ServerLevel shown = exit ? active.source : active.destination;
                Vec3 centre = exit ? active.sourceView : active.exitView;
                if (!active.views.containsKey(id) && waited++ < WAIT_FOR_CHUNKS && !isLoaded(shown, centre)) return false;
                data = active.views.computeIfAbsent(id, key -> capture(shown, centre));
            }
            return data.isDone();
        }
    }

    public static Vec3 bow(ServerSubLevel ship, Direction front) {
        Vector3d ahead = ship.logicalPose().transformNormal(new Vector3d(-front.getStepX(), 0, -front.getStepZ()));
        double length = Math.hypot(ahead.x, ahead.z);
        return length < 0.1 ? new Vec3(-front.getStepX(), 0, -front.getStepZ()) : new Vec3(ahead.x / length, 0, ahead.z / length);
    }

    static void begin(WarpTrip trip, Vec3 arrival, Direction front, int ticks, PortalPresets.Look look, Predicate<ServerPlayer> mayKnowTarget) {
        UUID ship = trip.ship().getUniqueId();
        cancel(ship);
        Vec3 facing = bow(trip.ship(), front);
        double halfLength = (Math.abs(facing.x) * trip.box().getXsize() + Math.abs(facing.z) * trip.box().getZsize()) / 2;
        double halfWidth = (Math.abs(facing.z) * trip.box().getXsize() + Math.abs(facing.x) * trip.box().getZsize()) / 2;
        double halfHeight = trip.box().getYsize() / 2;
        var pose = trip.ship().logicalPose().position();
        Active active = new Active();
        active.source = trip.source();
        active.destination = trip.destination();
        active.anchor = new Vec3(pose.x(), pose.y(), pose.z());
        active.sourceCentre = trip.box().getCenter();
        Vec3 shift = arrival.subtract(active.anchor);
        active.exitCentre = active.sourceCentre.add(shift);
        active.sourceView = active.sourceCentre;
        active.exitView = active.exitCentre;
        active.look = look;
        active.ticks = ticks;
        Active previous = ACTIVE.put(ship, active);
        if (previous != null) stopSending(previous);

        float travel = (float) (halfLength + Mth.clamp(halfLength * 0.6, 5.0, 14.0));
        Set<ServerPlayer> riders = PortalTeleport.ridersOfChain(trip.source(), trip.group());
        PortalSounds sounds = new PortalSounds(WarpSounds.find(look.sounds(), Phase.OPEN), WarpSounds.find(look.sounds(), Phase.PORTAL_LOOP),
                WarpSounds.find(look.sounds(), Phase.CLOSE), WarpSounds.find(look.sounds(), Phase.ARRIVE));
        for (ServerPlayer player : trip.source().getServer().getPlayerList().getPlayers()) {
            boolean aboard = riders.contains(player);
            if (aboard || sees(player, active.source, active.sourceCentre)) {
                active.atEntrance.add(player.getUUID());
                PacketDistributor.sendToPlayer(player, new OpenPortal(active.entrance, false, aboard, active.source.dimension(), ship,
                        active.anchor, active.sourceCentre, facing, (float) halfWidth, (float) halfHeight, travel, ticks, shift.subtract(ViewSnapshot.origin(active.exitView)), look.style(), sounds));
            }
            if (aboard || sees(player, active.destination, active.exitCentre)) {
                active.atExit.add(player.getUUID());
                boolean placed = mayKnowTarget.test(player) || sees(player, active.destination, active.exitCentre);
                if (!placed) active.unplaced.add(player.getUUID());
                Vec3 centre = placed ? active.exitCentre : UNPLACED;
                PacketDistributor.sendToPlayer(player, new OpenPortal(active.exit, true, aboard, active.destination.dimension(), ship,
                        placed ? arrival : UNPLACED, centre, facing, (float) halfWidth, (float) halfHeight, travel, ticks,
                        active.sourceCentre.subtract(centre).subtract(ViewSnapshot.origin(active.sourceView)), look.style(), sounds));
            }
        }
    }

    static void play(ServerLevel level, Vec3 at, ResourceLocation set, Phase phase) {
        WarpSounds.find(set, phase).ifPresent(cue -> {
            for (ServerPlayer player : level.players()) {
                if (player.position().distanceToSqr(at) < cue.range() * cue.range()) {
                    PacketDistributor.sendToPlayer(player, new PlayCue(cue, at));
                }
            }
        });
    }

    static void holdViewChunks(WarpTrip trip) {
        if (AeroPortalsConfig.DESTINATION_VIEW.get()) {
            PortalTeleport.holdDestinationChunks(trip.destination(), trip.beacon().getCenter(), AeroPortalsConfig.DESTINATION_VIEW_RADIUS.get() + 1);
        }
    }

    private static boolean sees(ServerPlayer player, ServerLevel level, Vec3 centre) {
        return player.level() == level && player.position().distanceToSqr(centre) < SEEN_FROM * SEEN_FROM;
    }

    static void cancel(UUID ship) {
        Active active = ACTIVE.get(ship);
        if (active == null || active.arrived) return;
        ACTIVE.remove(ship);
        stopSending(active);
        MinecraftServer server = active.source.getServer();
        broadcast(active.atEntrance, server, new PortalStage(active.entrance, Stage.CANCEL, active.sourceCentre));
        closeExit(active, active.atExit, server);
        endTunnel(active, server);
    }

    static void arrive(UUID ship, Vec3 position) {
        Active active = ACTIVE.get(ship);
        if (active == null || active.arrived) return;
        active.arrived = true;
        active.age = 0;
        active.exitCentre = position.add(active.sourceCentre.subtract(active.anchor));
        MinecraftServer server = active.source.getServer();
        broadcast(active.atEntrance, server, new PortalStage(active.entrance, Stage.DEPART, active.sourceCentre));
        Set<ServerPlayer> travelled = SubLevelContainer.getContainer(active.destination).getSubLevel(ship) instanceof ServerSubLevel sub
                ? PortalTeleport.ridersOfChain(active.destination, PortalTeleport.transferGroup(active.destination, sub)) : Set.of();
        Set<UUID> witnesses = new HashSet<>();
        for (UUID id : active.atExit) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null && (travelled.contains(player) || sees(player, active.destination, active.exitCentre))) witnesses.add(id);
        }
        broadcast(witnesses, server, new PortalStage(active.exit, Stage.ARRIVE, active.exitCentre));
        Set<UUID> others = new HashSet<>(active.atExit);
        others.removeAll(witnesses);
        closeExit(active, others, server);
        endTunnel(active, server);
    }

    private static void closeExit(Active active, Set<UUID> watching, MinecraftServer server) {
        for (UUID id : watching) {
            broadcast(Set.of(id), server, new PortalStage(active.exit, Stage.CANCEL, active.unplaced.contains(id) ? UNPLACED : active.exitView));
        }
    }

    private static void broadcast(Set<UUID> watching, MinecraftServer server, CustomPacketPayload payload) {
        for (UUID id : watching) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static void enterTunnel(UUID ship, Active active) {
        if (!(SubLevelContainer.getContainer(active.source).getSubLevel(ship) instanceof ServerSubLevel sub)) return;
        for (ServerPlayer rider : PortalTeleport.ridersOfChain(active.source, PortalTeleport.transferGroup(active.source, sub))) {
            active.tunnelled.add(rider.getUUID());
            PacketDistributor.sendToPlayer(rider, new Tunnel(TunnelAction.ENTER, active.look.style(),
                    WarpSounds.find(active.look.sounds(), Phase.TUNNEL)));
        }
    }

    private static void endTunnel(Active active, MinecraftServer server) {
        for (UUID id : active.tunnelled) {
            ServerPlayer player = server.getPlayerList().getPlayer(id);
            if (player != null) PacketDistributor.sendToPlayer(player, new Tunnel(TunnelAction.ARRIVED, active.look.style(), Optional.empty()));
        }
    }

    public static void requestView(ServerPlayer player, int id) {
        if (!AeroPortalsConfig.DESTINATION_VIEW.get()) return;
        for (Active active : ACTIVE.values()) {
            if (id != active.entrance && id != active.exit) continue;
            if (!usesView(active)
                    && ACTIVE.values().stream().filter(WarpEffects::usesView).count() >= AeroPortalsConfig.DESTINATION_VIEW_MAX_ACTIVE.get()) return;
            if (active.arrived || !(id == active.exit ? active.atExit : active.atEntrance).contains(player.getUUID())) return;
            ServerLevel shown = id == active.exit ? active.source : active.destination;
            if (shown.dimension() == TwilightForestCompat.DIMENSION && TwilightForestCompat.isLockedOutOfPortal(player)) return;
            Deque<Sending> queue = SENDING.computeIfAbsent(player.getUUID(), key -> new ArrayDeque<>());
            if (queue.stream().anyMatch(sending -> sending.id == id)) return;
            queue.add(new Sending(id, active));
            return;
        }
    }

    private static boolean usesView(Active active) {
        return !active.arrived && !active.views.isEmpty()
                || SENDING.values().stream().flatMap(Deque::stream).anyMatch(sending -> sending.active == active);
    }

    private static void stopSending(Active active) {
        SENDING.values().forEach(queue -> queue.removeIf(sending -> sending.active == active));
    }

    private static boolean isLoaded(ServerLevel level, Vec3 centre) {
        ChunkPos middle = new ChunkPos(BlockPos.containing(centre));
        return ChunkPos.rangeClosed(middle, AeroPortalsConfig.DESTINATION_VIEW_RADIUS.get())
                .allMatch(chunk -> level.getChunkSource().getChunkNow(chunk.x, chunk.z) != null);
    }

    private static CompletableFuture<byte[]> capture(ServerLevel level, Vec3 centre) {
        long started = System.nanoTime();
        byte[] raw = ViewSnapshot.capture(level, BlockPos.containing(centre), AeroPortalsConfig.DESTINATION_VIEW_RADIUS.get(),
                VIEW_SECTIONS_UP_AND_DOWN, VIEW_SECTIONS_UP_AND_DOWN);
        AeroPortals.LOGGER.debug("[AeroPortals] copied {} KB around {} in {} for a portal view in {} ms", raw.length / 1024, centre,
                level.dimension().location(), (System.nanoTime() - started) / 1_000_000);
        var biomes = ViewSnapshot.biomes(level.registryAccess());
        return CompletableFuture.supplyAsync(() -> ViewSnapshot.compress(ViewSnapshot.hideBuried(raw, biomes, ViewSnapshot.origin(centre))), Util.backgroundExecutor());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (!ACTIVE.isEmpty()) tickPortals();
        if (!SENDING.isEmpty()) sendViews(event.getServer());
    }

    private static void tickPortals() {
        for (UUID ship : List.copyOf(ACTIVE.keySet())) {
            Active active = ACTIVE.get(ship);
            active.age++;
            if (active.arrived) {
                if (active.age > KEEP_AFTER_ARRIVAL) {
                    ACTIVE.remove(ship);
                    stopSending(active);
                }
            } else if (active.age == Math.max(1, active.ticks - TUNNEL_LEAD)) {
                enterTunnel(ship, active);
            } else if (active.age > active.ticks + LOST_AFTER) {
                cancel(ship);
            }
        }
    }

    private static void sendViews(MinecraftServer server) {
        int budget = Math.clamp(AeroPortalsConfig.DESTINATION_VIEW_KB_PER_SECOND.get() * 1024L / 20, 1024, EffectPayloads.MAX_PART);
        for (Iterator<Map.Entry<UUID, Deque<Sending>>> players = SENDING.entrySet().iterator(); players.hasNext(); ) {
            Map.Entry<UUID, Deque<Sending>> entry = players.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Sending next = entry.getValue().peek();
            if (player == null || next == null) {
                players.remove();
                continue;
            }
            if (!next.prepare()) continue;
            if (next.data.isCompletedExceptionally()) {
                AeroPortals.LOGGER.warn("[AeroPortals] a portal view could not be prepared", next.data.exceptionNow());
                entry.getValue().remove();
                continue;
            }
            byte[] data = next.data.join();
            int end = Math.min(data.length, next.offset + budget);
            PacketDistributor.sendToPlayer(player, new ViewPart(next.id, next.offset, data.length, Arrays.copyOfRange(data, next.offset, end)));
            next.offset = end;
            if (end == data.length) entry.getValue().remove();
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ACTIVE.clear();
        SENDING.clear();
    }

    public static boolean isOpen(UUID ship) {
        Active active = ACTIVE.get(ship);
        return active != null && !active.arrived;
    }
}
