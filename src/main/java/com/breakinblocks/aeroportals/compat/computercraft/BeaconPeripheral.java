package com.breakinblocks.aeroportals.compat.computercraft;

import com.breakinblocks.aeroportals.warp.WarpBeaconBlockEntity;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.api.peripheral.IPeripheral;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class BeaconPeripheral implements IPeripheral {
    private final WarpBeaconBlockEntity beacon;
    private final Map<IComputerAccess, WarpBeaconBlockEntity.TrafficListener> computers = new ConcurrentHashMap<>();

    BeaconPeripheral(WarpBeaconBlockEntity beacon) {
        this.beacon = beacon;
    }

    @Override
    public String getType() {
        return "portal_beacon";
    }

    @Override
    public Object getTarget() {
        return this.beacon;
    }

    @Override
    public boolean equals(IPeripheral other) {
        return other instanceof BeaconPeripheral peripheral && peripheral.beacon == this.beacon;
    }

    @Override
    public void attach(IComputerAccess computer) {
        String side = computer.getAttachmentName();
        WarpBeaconBlockEntity.TrafficListener listener = (traffic, ship, name, seconds) -> {
            switch (traffic) {
                case INCOMING -> computer.queueEvent("aeroportals_incoming", side, ship.toString(), name, seconds);
                case ARRIVED -> computer.queueEvent("aeroportals_arrived", side, ship.toString(), name);
                case CANCELLED -> computer.queueEvent("aeroportals_cancelled", side, ship.toString(), name);
            }
        };
        this.computers.put(computer, listener);
        this.beacon.addTrafficListener(listener);
    }

    @Override
    public void detach(IComputerAccess computer) {
        WarpBeaconBlockEntity.TrafficListener listener = this.computers.remove(computer);
        if (listener != null) this.beacon.removeTrafficListener(listener);
    }

    @LuaFunction(mainThread = true)
    public final MethodResult getName() {
        String name = this.beacon.publicName();
        return name == null ? MethodResult.of(null, "This beacon is private") : MethodResult.of(name);
    }

    @LuaFunction(mainThread = true)
    public final String getId() {
        return this.beacon.id().toString();
    }

    @LuaFunction(mainThread = true)
    public final boolean isPublic() {
        return this.beacon.open();
    }
}
