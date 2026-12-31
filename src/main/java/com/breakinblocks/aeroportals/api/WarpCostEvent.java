package com.breakinblocks.aeroportals.api;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.Event;

import java.util.List;
import java.util.UUID;

public final class WarpCostEvent extends Event {
    private final ServerLevel source;
    private final ServerLevel destination;
    private final ServerSubLevel ship;
    private final List<ServerSubLevel> group;
    private final BlockPos target;
    private final UUID pilot;
    private final boolean interdimensional;
    private final double distance;
    private final double mass;
    private final int coils;
    private long fuel;
    private long energy;
    private double stress;
    private double massLimit;
    private ResourceLocation style;
    private ResourceLocation sounds;
    private Component refusal;

    public WarpCostEvent(ServerLevel source, ServerLevel destination, ServerSubLevel ship, List<ServerSubLevel> group, BlockPos target,
                         UUID pilot, boolean interdimensional, double distance, double mass, int coils, long fuel, long energy,
                         double stress, double massLimit, ResourceLocation style, ResourceLocation sounds) {
        this.source = source;
        this.destination = destination;
        this.ship = ship;
        this.group = group;
        this.target = target;
        this.pilot = pilot;
        this.interdimensional = interdimensional;
        this.distance = distance;
        this.mass = mass;
        this.coils = coils;
        this.fuel = fuel;
        this.energy = energy;
        this.stress = stress;
        this.massLimit = massLimit;
        this.style = style;
        this.sounds = sounds;
    }

    public ServerLevel source() {
        return this.source;
    }

    public ServerLevel destination() {
        return this.destination;
    }

    public ServerSubLevel ship() {
        return this.ship;
    }

    public List<ServerSubLevel> group() {
        return this.group;
    }

    public BlockPos target() {
        return this.target;
    }

    public UUID pilot() {
        return this.pilot;
    }

    public boolean interdimensional() {
        return this.interdimensional;
    }

    public double distance() {
        return this.distance;
    }

    public double mass() {
        return this.mass;
    }

    public int coils() {
        return this.coils;
    }

    public long fuel() {
        return this.fuel;
    }

    public void setFuel(long fuel) {
        this.fuel = Math.max(0, fuel);
    }

    public long energy() {
        return this.energy;
    }

    public void setEnergy(long energy) {
        this.energy = Math.max(0, energy);
    }

    public double stress() {
        return this.stress;
    }

    public void setStress(double stress) {
        this.stress = Math.max(0, stress);
    }

    public double massLimit() {
        return this.massLimit;
    }

    public void setMassLimit(double massLimit) {
        this.massLimit = Math.max(0, massLimit);
    }

    public ResourceLocation style() {
        return this.style;
    }

    public void setStyle(ResourceLocation style) {
        this.style = style;
    }

    public ResourceLocation sounds() {
        return this.sounds;
    }

    public void setSounds(ResourceLocation sounds) {
        this.sounds = sounds;
    }

    public Component refusal() {
        return this.refusal;
    }

    public void refuse(Component reason) {
        this.refusal = reason;
    }
}
