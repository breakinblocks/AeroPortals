package com.breakinblocks.aeroportals.client;

import com.breakinblocks.aeroportals.warp.WarpDrive;
import com.breakinblocks.aeroportals.warp.WarpSounds.Cue;
import dev.ryanhcode.sable.Sable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;

public final class WarpSoundPlayer {
    private static final float FADE_PER_TICK = 0.12f;
    private static final Map<WarpDrive, CueSound> CHARGING = new HashMap<>();

    private WarpSoundPlayer() {}

    static final class CueSound extends AbstractTickableSoundInstance {
        private final Cue cue;
        private final Supplier<Vec3> place;
        private final DoubleSupplier amount;
        private final BooleanSupplier playing;
        private float fade = 1;

        private CueSound(Cue cue, boolean loop, Supplier<Vec3> place, DoubleSupplier amount, BooleanSupplier playing) {
            super(SoundEvent.createVariableRangeEvent(cue.sound()), SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
            this.cue = cue;
            this.place = place;
            this.amount = amount;
            this.playing = playing;
            this.looping = loop;
            this.delay = 0;
            this.attenuation = Attenuation.NONE;
            this.relative = place == null;
            update();
        }

        @Override
        public void tick() {
            if (!this.playing.getAsBoolean()) this.fade -= FADE_PER_TICK;
            if (this.fade <= 0) stop();
            else update();
        }

        private void update() {
            this.pitch = this.cue.pitch((float) this.amount.getAsDouble());
            float near = 1;
            if (this.place != null) {
                Vec3 at = this.place.get();
                this.x = at.x;
                this.y = at.y;
                this.z = at.z;
                double distance = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(at);
                near = (float) Math.clamp(1 - distance / this.cue.range(), 0, 1);
            }
            this.volume = this.cue.volume() * this.fade * near;
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }

    public static void once(Cue cue, Vec3 at) {
        Minecraft.getInstance().getSoundManager().play(new CueSound(cue, false, () -> at, () -> 0, () -> true));
    }

    static CueSound loop(Cue cue, Supplier<Vec3> place, DoubleSupplier amount, BooleanSupplier playing) {
        CueSound sound = new CueSound(cue, true, place, amount, playing);
        Minecraft.getInstance().getSoundManager().play(sound);
        return sound;
    }

    static boolean isPlaying(CueSound sound) {
        return sound != null && !sound.isStopped() && Minecraft.getInstance().getSoundManager().isActive(sound);
    }

    static void forgetFinished() {
        CHARGING.values().removeIf(sound -> !isPlaying(sound));
    }

    public static void charging(WarpDrive drive) {
        if (isPlaying(CHARGING.get(drive))) return;
        Vec3 block = drive.owner().getBlockPos().getBottomCenter().add(0, 1, 0);
        CHARGING.put(drive, loop(drive.chargeCue(), () -> Sable.HELPER.projectOutOfSubLevel(drive.owner().getLevel(), block), drive::progress,
                () -> drive.state() == WarpDrive.State.CHARGING && !drive.owner().isRemoved()
                        && drive.owner().getLevel() == Minecraft.getInstance().level));
    }
}
