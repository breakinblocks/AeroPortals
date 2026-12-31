package com.breakinblocks.aeroportals.compat.kubejs;

import com.breakinblocks.aeroportals.api.WarpCostEvent;
import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public class WarpCostKubeEvent implements KubeEvent {
    private final WarpCostEvent parent;

    public WarpCostKubeEvent(WarpCostEvent parent) {
        this.parent = parent;
    }

    public ServerSubLevel getSub() {
        return this.parent.ship();
    }

    public List<ServerSubLevel> getChain() {
        return this.parent.group();
    }

    public int getChainSize() {
        return this.parent.group().size();
    }

    public ServerLevel getSrcLevel() {
        return this.parent.source();
    }

    public ServerLevel getDstLevel() {
        return this.parent.destination();
    }

    public String getSrcDimension() {
        return this.parent.source().dimension().location().toString();
    }

    public String getDstDimension() {
        return this.parent.destination().dimension().location().toString();
    }

    public BlockPos getTarget() {
        return this.parent.target();
    }

    public ServerPlayer getPilot() {
        return this.parent.pilot() == null ? null : this.parent.source().getServer().getPlayerList().getPlayer(this.parent.pilot());
    }

    public boolean isInterdimensional() {
        return this.parent.interdimensional();
    }

    public double getDistance() {
        return this.parent.distance();
    }

    public double getMass() {
        return this.parent.mass();
    }

    public int getCoils() {
        return this.parent.coils();
    }

    public long getFuel() {
        return this.parent.fuel();
    }

    public void setFuel(long fuel) {
        this.parent.setFuel(fuel);
    }

    public long getEnergy() {
        return this.parent.energy();
    }

    public void setEnergy(long energy) {
        this.parent.setEnergy(energy);
    }

    public double getStress() {
        return this.parent.stress();
    }

    public void setStress(double stress) {
        this.parent.setStress(stress);
    }

    public double getMassLimit() {
        return this.parent.massLimit();
    }

    public void setMassLimit(double massLimit) {
        this.parent.setMassLimit(massLimit);
    }

    public String getStyle() {
        return this.parent.style().toString();
    }

    public void setStyle(String style) {
        this.parent.setStyle(ResourceLocation.parse(style));
    }

    public String getSounds() {
        return this.parent.sounds().toString();
    }

    public void setSounds(String sounds) {
        this.parent.setSounds(ResourceLocation.parse(sounds));
    }

    public void refuse(Component reason) {
        this.parent.refuse(reason);
    }
}
