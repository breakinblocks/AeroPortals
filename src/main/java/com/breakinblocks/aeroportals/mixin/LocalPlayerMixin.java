package com.breakinblocks.aeroportals.mixin;

import com.breakinblocks.aeroportals.client.RiderHold;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {
    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void aeroportals$holdUntilShipLoads(CallbackInfo ci) {
        if (RiderHold.holds((LocalPlayer) (Object) this)) ci.cancel();
    }
}
