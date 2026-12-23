package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.camera.Camera;
import mchorse.bbs_mod.camera.controller.CameraWorkCameraController;
import mchorse.bbs_mod.camera.controller.RunnerCameraController;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.utils.clips.Clips;
import net.fabricmc.api.EnvType;
import net.minecraft.client.MinecraftClient;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.client.time.BcpSceneClock;
import perspective.better_camera_perspective.client.time.BcpWarpedClock;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 编辑器播放头：ticks/cursorFraction 保持输出时间，相机和 Replay 求值改用源时间。 */
@Environment(EnvType.CLIENT)
@Mixin(RunnerCameraController.class)
public abstract class RunnerCameraControllerMixin extends CameraWorkCameraController implements BcpWarpedClock {
    @Shadow public int ticks;
    @Shadow private float cursorFraction;
    @Shadow private float lastTransition;
    @Shadow private Position manual;
    @Shadow private UIFilmPanel panel;

    @Unique private double bcp$sourcePosition;
    @Unique private double bcp$previousSourcePosition;
    @Unique private boolean bcp$warped;

    @Shadow
    public abstract float getTransition(float transition);

    @Unique
    private void bcp$refresh() {
        boolean has = this.context.clips != null && BcpTimeWarp.hasSpeedClips(this.context.clips);
        if (has != this.bcp$warped) {
            this.bcp$warped = has;
            double output = this.ticks + this.cursorFraction;
            this.bcp$sourcePosition = has ? BcpTimeWarp.sourceTimeAtOutput(this.context.clips, output) : output;
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
        }
    }

    @Inject(method = "setCursor", at = @At("HEAD"))
    private void bcp$setCursor(float tick, CallbackInfo ci) {
        if (this.context.clips != null && BcpTimeWarp.hasSpeedClips(this.context.clips)) {
            this.bcp$warped = true;
            this.bcp$sourcePosition = BcpTimeWarp.sourceTimeAtOutput(this.context.clips, Math.max(0.0F, tick));
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
        } else {
            this.bcp$warped = false;
            this.bcp$sourcePosition = Math.max(0.0F, tick);
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
        }
    }

    @Inject(method = "update", at = @At("HEAD"))
    private void bcp$update(CallbackInfo ci) {
        this.bcp$refresh();
        if (this.bcp$warped && this.context.playing && this.manual == null && this.context.clips != null) {
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
            this.bcp$sourcePosition = BcpTimeWarp.advance(this.context.clips, this.bcp$sourcePosition, 1.0D);
        }
    }

    @Redirect(method = "update", at = @At(value = "INVOKE", target = "Lmchorse/bbs_mod/utils/clips/Clips;calculateDuration()I"))
    private int bcp$outputDuration(Clips clips) {
        return this.bcp$warped
            ? (int) Math.ceil(BcpTimeWarp.outputDurationTicks(clips, clips.calculateDuration()))
            : clips.calculateDuration();
    }

    @Inject(method = "setup", at = @At("HEAD"), cancellable = true)
    private void bcp$setup(Camera camera, float transition, CallbackInfo ci) {
        this.bcp$refresh();
        if (!this.bcp$warped) {
            return;
        }

        this.lastTransition = transition;
        if (this.manual != null) {
            this.manual.apply(camera);
            BcpSceneClock.report(this.bcp$getClips(), this.bcp$getSourcePosition(), false);
        } else if (this.context.clips != null) {
            boolean free = this.panel.getController().getPovMode() == 1;
            double source = this.bcp$sourceAt(this.getTransition(transition));
            BcpSceneClock.report(this.bcp$getClips(), source,
                this.context.playing && !MinecraftClient.getInstance().isPaused());
            this.apply(free ? null : camera, BcpTimeWarp.srcTick(source), BcpTimeWarp.srcFrac(source));
        }
        this.panel.getController().handleCamera(camera, transition);
        ci.cancel();
    }

    @Override
    public boolean bcp$isWarped() {
        return this.bcp$warped;
    }

    @Override
    public Clips bcp$getClips() {
        return this.context.clips;
    }

    @Override
    public int bcp$getRawTick() {
        return this.ticks;
    }

    @Override
    public double bcp$getPreviousSourcePosition() {
        return this.bcp$previousSourcePosition;
    }

    @Override
    public double bcp$getSourcePosition() {
        return this.bcp$sourcePosition;
    }

    @Override
    public double bcp$sourceAt(float outputTransition) {
        if (!this.bcp$warped) {
            return this.ticks + outputTransition;
        }
        return this.context.playing
            ? BcpTimeWarp.advance(this.context.clips, this.bcp$sourcePosition, outputTransition)
            : this.bcp$sourcePosition;
    }
}
