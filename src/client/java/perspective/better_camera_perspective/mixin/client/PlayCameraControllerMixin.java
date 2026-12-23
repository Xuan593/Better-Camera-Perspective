package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.controller.CameraWorkCameraController;
import mchorse.bbs_mod.camera.controller.PlayCameraController;
import mchorse.bbs_mod.utils.clips.Clips;
import net.fabricmc.api.EnvType;
import net.minecraft.client.MinecraftClient;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.client.time.BcpSceneClock;
import perspective.better_camera_perspective.client.time.BcpWarpedClock;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 独立相机播放（非影片编辑器）的源时间推进。 */
@Environment(EnvType.CLIENT)
@Mixin(PlayCameraController.class)
public abstract class PlayCameraControllerMixin extends CameraWorkCameraController implements BcpWarpedClock {
    @Shadow private int ticks;
    @Shadow private int duration;

    @Unique private double bcp$sourcePosition;
    @Unique private double bcp$previousSourcePosition;
    @Unique private boolean bcp$warped;
    @Unique private int bcp$cachedSourceDuration = -1;
    @Unique private int bcp$lastDurationTick = -1;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void bcp$init(Clips clips, CallbackInfo ci) {
        this.bcp$warped = BcpTimeWarp.hasSpeedClips(clips);
        if (this.bcp$warped) {
            this.duration = (int) Math.ceil(BcpTimeWarp.outputDurationTicks(clips, clips.calculateDuration()));
        }
    }

    @Unique
    private void bcp$refresh() {
        boolean has = this.context.clips != null && BcpTimeWarp.hasSpeedClips(this.context.clips);
        boolean changed = has != this.bcp$warped;
        if (changed) {
            this.bcp$warped = has;
            this.bcp$sourcePosition = has ? BcpTimeWarp.sourceTimeAtOutput(this.context.clips, this.ticks) : this.ticks;
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
        }
        if (has) {
            int sourceDuration = this.context.clips.calculateDuration();
            boolean scheduledRefresh = this.ticks % 20 == 0 && this.bcp$lastDurationTick != this.ticks;
            if (changed || sourceDuration != this.bcp$cachedSourceDuration || scheduledRefresh) {
                this.duration = (int) Math.ceil(BcpTimeWarp.outputDurationTicks(this.context.clips, sourceDuration));
                this.bcp$cachedSourceDuration = sourceDuration;
                this.bcp$lastDurationTick = this.ticks;
            }
        }
    }

    @Inject(method = "update", at = @At("HEAD"))
    private void bcp$update(CallbackInfo ci) {
        this.bcp$refresh();
        if (this.bcp$warped) {
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
            this.bcp$sourcePosition = BcpTimeWarp.advance(this.context.clips, this.bcp$sourcePosition, 1.0D);
        }
    }

    @Inject(method = "setup", at = @At("HEAD"), cancellable = true)
    private void bcp$setup(Camera camera, float transition, CallbackInfo ci) {
        this.bcp$refresh();
        if (this.bcp$warped) {
            double source = this.bcp$sourceAt(transition);
            BcpSceneClock.report(this.bcp$getClips(), source, !MinecraftClient.getInstance().isPaused());
            this.apply(camera, BcpTimeWarp.srcTick(source), BcpTimeWarp.srcFrac(source));
            ci.cancel();
        }
    }

    @Override public boolean bcp$isWarped() { return this.bcp$warped; }
    @Override public Clips bcp$getClips() { return this.context.clips; }
    @Override public int bcp$getRawTick() { return this.ticks; }
    @Override public double bcp$getPreviousSourcePosition() { return this.bcp$previousSourcePosition; }
    @Override public double bcp$getSourcePosition() { return this.bcp$sourcePosition; }

    @Override
    public double bcp$sourceAt(float outputTransition) {
        return this.bcp$warped
            ? BcpTimeWarp.advance(this.context.clips, this.bcp$sourcePosition, outputTransition)
            : this.ticks + outputTransition;
    }
}
