package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.net.WarpPayloads;
import com.breakinblocks.aeroportals.warp.DriveStatus;
import com.breakinblocks.aeroportals.warp.WarpBeacons;
import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.breakinblocks.aeroportals.warp.WarpDriveMenu;
import com.breakinblocks.aeroportals.warp.WarpTier;
import com.breakinblocks.aeroportals.warp.WarpTrip;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Comparator;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class WarpDriveScreen extends AbstractContainerScreen<WarpDriveMenu> {
    private static final ResourceLocation SLOT = ResourceLocation.withDefaultNamespace("container/slot");
    private static final int LIST_X = 8;
    private static final int LIST_Y = 18;
    private static final int LIST_WIDTH = 108;
    private static final int ROW_HEIGHT = 12;
    private static final int LIST_ROWS = 7;
    private static final int INFO_X = 122;
    private static final int INFO_WIDTH = 138;
    private static final int BUTTON_Y = 89;
    private static final int BAR_Y = 140;
    private static final int GREEN = 0xFF6FD08C;
    private static final int RED = 0xFFE0736B;
    private static final int TEXT = 0xFFE4E7EC;
    private static final int MUTED = 0xFF9AA3B0;

    private Button action;
    private Button cancel;
    private int scroll;

    public WarpDriveScreen(WarpDriveMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 268;
        this.imageHeight = 234;
    }

    private int accent() {
        return this.menu.tier() == WarpTier.DIMENSIONAL ? 0xFF4FD5E8 : 0xFFB07BF0;
    }

    @Override
    protected void init() {
        super.init();
        this.action = addRenderableWidget(Button.builder(Component.translatable("gui.aeroportals.drive.charge"), button -> {
            DriveStatus status = this.menu.status();
            if (status != null) send(status.state() == WarpDrive.State.READY ? WarpPayloads.Action.JUMP : WarpPayloads.Action.CHARGE, WarpPayloads.NO_BEACON);
        }).bounds(this.leftPos + INFO_X, this.topPos + BUTTON_Y, 68, 16).build());
        this.cancel = addRenderableWidget(Button.builder(Component.translatable("gui.aeroportals.drive.cancel"),
                button -> send(WarpPayloads.Action.CANCEL, WarpPayloads.NO_BEACON))
                .bounds(this.leftPos + INFO_X + 70, this.topPos + BUTTON_Y, 68, 16).build());
        refreshButtons();
    }

    private void send(WarpPayloads.Action chosen, UUID beacon) {
        PacketDistributor.sendToServer(new WarpPayloads.DriveAction(this.menu.containerId, chosen, beacon));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refreshButtons();
    }

    private void refreshButtons() {
        DriveStatus status = this.menu.status();
        WarpDrive.State state = status == null ? WarpDrive.State.IDLE : status.state();
        this.action.setMessage(Component.translatable(state == WarpDrive.State.READY || state == WarpDrive.State.COUNTDOWN
                ? "gui.aeroportals.drive.jump" : "gui.aeroportals.drive.charge"));
        this.action.active = status != null && (state == WarpDrive.State.READY || state == WarpDrive.State.IDLE)
                && status.rows().stream().allMatch(row -> row.met() || state == WarpDrive.State.IDLE);
        this.cancel.active = state.active();
        this.scroll = Math.clamp(this.scroll, 0, maxScroll());
    }

    private int maxScroll() {
        return this.menu.status() == null ? 0 : Math.max(0, this.menu.status().beacons().size() - LIST_ROWS);
    }

    private int rowAt(double mouseX, double mouseY) {
        double x = mouseX - this.leftPos - LIST_X;
        double y = mouseY - this.topPos - LIST_Y;
        if (this.menu.status() == null || x < 0 || x >= LIST_WIDTH || y < 0 || y >= LIST_ROWS * ROW_HEIGHT) return -1;
        int row = (int) (y / ROW_HEIGHT) + this.scroll;
        return row < this.menu.status().beacons().size() ? row : -1;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int row = rowAt(mouseX, mouseY);
        if (button == 0 && row >= 0 && !this.menu.status().state().active()) {
            send(WarpPayloads.Action.SELECT, this.menu.status().beacons().get(row).id());
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        this.scroll = Math.clamp(this.scroll - (int) Math.signum(scrollY), 0, maxScroll());
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        DriveStatus status = this.menu.status();
        if (status == null) return;
        int row = rowAt(mouseX, mouseY);
        if (row >= 0) {
            WarpBeacons.Beacon beacon = status.beacons().get(row);
            List<Component> lines = List.of(Component.literal(beacon.name()), WarpTrip.dimensionName(beacon.dimension()),
                    Component.literal(beacon.pos().toShortString()),
                    Component.translatable(beacon.open() ? "gui.aeroportals.beacon.public" : "gui.aeroportals.beacon.private"));
            graphics.renderComponentTooltip(this.font, lines, mouseX, mouseY);
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;
        graphics.fill(x, y, x + this.imageWidth, y + this.imageHeight, 0xFF14171C);
        graphics.fill(x + 1, y + 1, x + this.imageWidth - 1, y + this.imageHeight - 1, 0xFF2B3038);
        graphics.fill(x + 1, y + 1, x + this.imageWidth - 1, y + 3, accent());
        graphics.fill(x + LIST_X - 1, y + LIST_Y - 1, x + LIST_X + LIST_WIDTH + 1, y + LIST_Y + LIST_ROWS * ROW_HEIGHT + 1, 0xFF14171C);

        DriveStatus status = this.menu.status();
        for (int i = 0; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            graphics.blitSprite(SLOT, x + slot.x - 1, y + slot.y - 1, 18, 18);
            if (status != null && i < WarpDrive.ARTIFACT_SLOTS && i >= status.artifactSlots()) {
                graphics.fill(x + slot.x, y + slot.y, x + slot.x + 16, y + slot.y + 16, 0xB014171C);
            }
        }
        if (status == null) return;
        for (int row = 0; row < LIST_ROWS && row + this.scroll < status.beacons().size(); row++) {
            WarpBeacons.Beacon beacon = status.beacons().get(row + this.scroll);
            int top = y + LIST_Y + row * ROW_HEIGHT;
            boolean chosen = status.target().filter(beacon.id()::equals).isPresent();
            if (chosen) graphics.fill(x + LIST_X, top, x + LIST_X + LIST_WIDTH, top + ROW_HEIGHT, 0xFF3D4550);
            if (chosen) graphics.fill(x + LIST_X, top, x + LIST_X + 2, top + ROW_HEIGHT, accent());
            graphics.drawString(this.font, this.font.plainSubstrByWidth(beacon.name(), LIST_WIDTH - 8), x + LIST_X + 5, top + 2, chosen ? TEXT : MUTED, false);
        }
        if (status.fuelCapacity() >= 0) bar(graphics, x + LIST_X, y + BAR_Y, status.fuel(), status.fuelCapacity(), accent());
        if (status.energyCapacity() >= 0) bar(graphics, x + INFO_X, y + BAR_Y, status.energy(), status.energyCapacity(), 0xFFE0A33C);
        if (status.state().active()) bar(graphics, x + INFO_X, y + LIST_Y + 11, status.progress(), 1, accent());
    }

    private void bar(GuiGraphics graphics, int x, int y, double value, double limit, int color) {
        graphics.fill(x, y, x + LIST_WIDTH, y + 6, 0xFF14171C);
        int filled = limit <= 0 ? 0 : (int) Math.round(Math.clamp(value / limit, 0.0, 1.0) * (LIST_WIDTH - 2));
        graphics.fill(x + 1, y + 1, x + 1 + filled, y + 5, color);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        graphics.drawString(this.font, this.title, 8, 6, TEXT, false);
        graphics.drawString(this.font, Component.translatable("gui.aeroportals.drive.artifacts"), WarpDriveMenu.ARTIFACT_X, WarpDriveMenu.ARTIFACT_Y - 11, MUTED, false);
        graphics.drawString(this.font, Component.translatable("gui.aeroportals.drive.fuel"), WarpDriveMenu.FUEL_X, WarpDriveMenu.FUEL_Y - 11, MUTED, false);
        DriveStatus status = this.menu.status();
        if (status == null) return;
        if (status.beacons().isEmpty()) {
            wrapped(graphics, Component.translatable("gui.aeroportals.drive.no_beacons"), LIST_X + 4, LIST_Y + 4, LIST_WIDTH - 8, MUTED, 7);
        }
        Component state = Component.translatable("gui.aeroportals.drive.state." + status.state().name().toLowerCase(java.util.Locale.ROOT),
                Math.round(status.progress() * 100), (status.timer() + 19) / 20);
        graphics.drawString(this.font, state, INFO_X, LIST_Y, accent(), false);
        int y = LIST_Y + (status.state().active() ? 20 : 11);
        List<DriveStatus.Row> rows = new ArrayList<>(status.rows());
        status.notice().filter(notice -> rows.stream().noneMatch(row -> row.text().equals(notice)))
                .ifPresent(notice -> rows.add(0, new DriveStatus.Row(notice, false)));
        rows.sort(Comparator.comparing(DriveStatus.Row::met));
        for (DriveStatus.Row row : rows) {
            int room = (BUTTON_Y - 2 - y) / 9;
            if (room <= 0) break;
            y += wrapped(graphics, row.text(), INFO_X, y, INFO_WIDTH, row.met() ? GREEN : RED, room) * 9 + 1;
        }
    }

    private int wrapped(GuiGraphics graphics, Component text, int x, int y, int width, int color, int maxLines) {
        List<FormattedCharSequence> lines = this.font.split(text, width);
        int count = Math.min(maxLines, lines.size());
        for (int i = 0; i < count; i++) graphics.drawString(this.font, lines.get(i), x, y + i * 9, color, false);
        return count;
    }
}
