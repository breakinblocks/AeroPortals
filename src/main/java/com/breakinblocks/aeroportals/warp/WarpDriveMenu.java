package com.breakinblocks.aeroportals.warp;

import com.breakinblocks.aeroportals.net.WarpPayloads;
import com.breakinblocks.aeroportals.registry.ModMenus;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Objects;
import java.util.UUID;

public final class WarpDriveMenu extends AbstractContainerMenu {
    public static final int ARTIFACT_X = 8;
    public static final int ARTIFACT_Y = 118;
    public static final int FUEL_X = 222;
    public static final int FUEL_Y = 118;
    public static final int INVENTORY_X = 53;
    public static final int INVENTORY_Y = 152;
    private static final int STATUS_INTERVAL = 10;
    private static final int ACTION_STATUS_DELAY = 3;
    private static final int MAX_ACTIONS = 5;
    private static final int DRIVE_SLOTS = WarpDrive.ARTIFACT_SLOTS + 2;

    private final WarpDrive drive;
    private final Player player;
    private final WarpTier tier;
    private int sinceStatus = STATUS_INTERVAL;
    private int sinceActions;
    private int actions;
    private DriveStatus status;

    public WarpDriveMenu(int id, Inventory inventory, WarpDrive drive) {
        this(id, inventory, drive, drive.tier(), drive.artifacts(), drive.fuelSlots());
    }

    public WarpDriveMenu(int id, Inventory inventory, RegistryFriendlyByteBuf data) {
        this(id, inventory, null, data.readEnum(WarpTier.class), new ItemStackHandler(WarpDrive.ARTIFACT_SLOTS), new ItemStackHandler(2));
    }

    private WarpDriveMenu(int id, Inventory inventory, WarpDrive drive, WarpTier tier,
                          IItemHandlerModifiable artifacts, IItemHandlerModifiable fuel) {
        super(ModMenus.WARP_DRIVE.get(), id);
        this.drive = drive;
        this.tier = tier;
        this.player = inventory.player;
        for (int i = 0; i < WarpDrive.ARTIFACT_SLOTS; i++) {
            addSlot(new SlotItemHandler(artifacts, i, ARTIFACT_X + i * 18, ARTIFACT_Y) {
                @Override
                public int getMaxStackSize() {
                    return 1;
                }

                @Override
                public int getMaxStackSize(ItemStack stack) {
                    return 1;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return !locked() && super.mayPlace(stack);
                }

                @Override
                public boolean mayPickup(Player player) {
                    return !locked() && super.mayPickup(player);
                }
            });
        }
        addSlot(new SlotItemHandler(fuel, WarpDrive.FUEL_SLOT, FUEL_X, FUEL_Y));
        addSlot(new SlotItemHandler(fuel, WarpDrive.RESIDUE_SLOT, FUEL_X + 22, FUEL_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new Slot(inventory, 9 + row * 9 + column, INVENTORY_X + column * 18, INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, INVENTORY_Y + 58));
        }
    }

    private boolean locked() {
        WarpDrive.State state = this.drive != null ? this.drive.state() : this.status == null ? WarpDrive.State.IDLE : this.status.state();
        return state == WarpDrive.State.COUNTDOWN;
    }

    public WarpTier tier() {
        return this.tier;
    }

    public DriveStatus status() {
        return this.status;
    }

    public void receive(DriveStatus received) {
        this.status = received;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (this.drive == null) return;
        if (++this.sinceActions >= STATUS_INTERVAL) {
            this.sinceActions = 0;
            this.actions = 0;
        }
        if (++this.sinceStatus < STATUS_INTERVAL) return;
        sendStatus();
    }

    private void sendStatus() {
        this.sinceStatus = 0;
        if (this.player instanceof ServerPlayer viewer && this.drive.isLive()) {
            PacketDistributor.sendToPlayer(viewer, new WarpPayloads.Status(this.containerId, this.drive.status(viewer)));
        }
    }

    public void act(ServerPlayer actor, WarpPayloads.Action action, UUID beacon) {
        if (this.drive == null || ++this.actions > MAX_ACTIONS || !stillValid(actor)) return;
        WarpDrive.State state = this.drive.state();
        UUID target = this.drive.target();
        Component notice = this.drive.notice();
        switch (action) {
            case SELECT -> this.drive.select(actor, beacon);
            case CHARGE -> this.drive.charge(actor);
            case JUMP -> this.drive.jump(actor);
            case CANCEL -> this.drive.cancel();
        }
        if (state != this.drive.state() || !Objects.equals(target, this.drive.target()) || !Objects.equals(notice, this.drive.notice())) {
            this.sinceStatus = Math.max(this.sinceStatus, STATUS_INTERVAL - ACTION_STATUS_DELAY);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player mover, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem() || !slot.mayPickup(mover)) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index < DRIVE_SLOTS
                ? moveItemStackTo(stack, DRIVE_SLOTS, this.slots.size(), true)
                : moveItemStackTo(stack, WarpDrive.ARTIFACT_SLOTS, WarpDrive.ARTIFACT_SLOTS + 1, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(mover, stack);
        return before;
    }

    @Override
    public boolean stillValid(Player viewer) {
        return this.drive == null || this.drive.canUse(viewer);
    }
}
