package com.breakinblocks.aeroportals.client;

import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.UUID;

public final class RiderHold {
    private static final int LIMIT_TICKS = 600;

    private static UUID ship;
    private static Vec3 spot;
    private static int ticks;
    private static Level heldIn;

    private RiderHold() {}

    public static void start(UUID heldTo, Vec3 heldAt) {
        ship = heldTo;
        spot = heldAt;
        ticks = 0;
        heldIn = Minecraft.getInstance().level;
    }

    static void clear() {
        ship = null;
        heldIn = null;
    }

    static boolean isActive() {
        return ship != null;
    }

    public static boolean holds(LocalPlayer player) {
        if (ship == null) return false;
        var container = SubLevelContainer.getContainer(player.level());
        if (container != null && container.getSubLevel(ship) instanceof ClientSubLevel loaded && loaded.isFinalized()) {
            PlayerFreezeExtension rider = (PlayerFreezeExtension) player;
            rider.sable$freezeTo(ship, new Vector3d(spot.x, spot.y, spot.z));
            rider.sable$teleport();
            rider.sable$freezeTo(null, null);
            clear();
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        boolean letGo = ++ticks > LIMIT_TICKS && mc.screen == null && mc.options.keyShift.isDown();
        if (letGo) ((PlayerFreezeExtension) player).sable$freezeTo(null, null);
        if (player.isDeadOrDying() || player.level() != heldIn || letGo) {
            clear();
            return false;
        }
        if (ticks > LIMIT_TICKS && ticks % 20 == 0) {
            mc.gui.setOverlayMessage(Component.translatable("message.aeroportals.hold.waiting", mc.options.keyShift.getTranslatedKeyMessage()), false);
        }
        return true;
    }
}
