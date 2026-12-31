package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.net.WarpPayloads;
import com.breakinblocks.aeroportals.warp.WarpBeaconBlockEntity;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

public final class WarpBeaconScreen extends Screen {
    private static final int FIELD_WIDTH = 200;

    private final WarpPayloads.OpenBeacon beacon;
    private String nameText;
    private boolean open;

    WarpBeaconScreen(WarpPayloads.OpenBeacon beacon) {
        super(Component.translatable("block.aeroportals.portal_beacon"));
        this.beacon = beacon;
        this.nameText = beacon.name();
        this.open = beacon.open();
    }

    @Override
    protected void init() {
        int left = (this.width - FIELD_WIDTH) / 2;
        int top = this.height / 2 - 40;
        EditBox name = new EditBox(this.font, left, top + 14, FIELD_WIDTH, 20, Component.translatable("gui.aeroportals.beacon.name"));
        name.setMaxLength(WarpBeaconBlockEntity.MAX_NAME);
        name.setValue(this.nameText);
        name.setEditable(this.beacon.editable());
        name.setResponder(value -> this.nameText = value);
        addRenderableWidget(name);
        if (this.beacon.editable()) setInitialFocus(name);

        CycleButton<Boolean> access = CycleButton.booleanBuilder(
                        Component.translatable("gui.aeroportals.beacon.public"), Component.translatable("gui.aeroportals.beacon.private"))
                .withInitialValue(this.open)
                .create(left, top + 42, FIELD_WIDTH, 20, Component.translatable("gui.aeroportals.beacon.access"), (button, value) -> this.open = value);
        access.active = this.beacon.editable();
        addRenderableWidget(access);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> finish()).bounds(left, top + 68, FIELD_WIDTH, 20).build());
    }

    private void finish() {
        if (this.beacon.editable()) {
            PacketDistributor.sendToServer(new WarpPayloads.EditBeacon(this.beacon.pos(), this.nameText, this.open));
        }
        onClose();
    }

    @Override
    public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            finish();
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.height / 2 - 56, 0xFFFFFF);
        graphics.drawString(this.font, Component.translatable("gui.aeroportals.beacon.name"), (this.width - FIELD_WIDTH) / 2, this.height / 2 - 38, 0xA0A0A0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
