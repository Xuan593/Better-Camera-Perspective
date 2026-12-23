package perspective.better_camera_perspective.mixin.client;

import java.util.List;
import mchorse.bbs_mod.camera.clips.CameraClipContext;
import mchorse.bbs_mod.camera.clips.misc.AudioClientClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.WorldFilmController;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.Clips;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import perspective.better_camera_perspective.client.time.BcpSceneClock;
import perspective.better_camera_perspective.client.time.BcpWarpedClock;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 世界播放：原始 tick 继续走输出时间，源时间单独按速度曲线积分推进。 */
@Environment(EnvType.CLIENT)
@Mixin(WorldFilmController.class)
public abstract class WorldFilmControllerMixin extends BaseFilmController implements BcpWarpedClock {
    @Shadow public int tick;
    @Shadow public int duration;
    @Shadow protected CameraClipContext context;
    @Shadow protected Position position;

    @Unique private double bcp$sourcePosition;
    @Unique private double bcp$previousSourcePosition;
    @Unique private boolean bcp$warped;
    @Unique private int bcp$lastRawTick;
    @Unique private int bcp$cachedSourceDuration = -1;
    @Unique private int bcp$lastDurationTick = -1;

    private WorldFilmControllerMixin() {
        super(null);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void bcp$init(Film film, CallbackInfo ci) {
        this.bcp$warped = BcpTimeWarp.hasSpeedClips(film.camera);
        this.bcp$sourcePosition = 0.0D;
        this.bcp$previousSourcePosition = 0.0D;
        this.bcp$lastRawTick = this.tick;
        if (this.bcp$warped) {
            this.duration = (int) Math.ceil(BcpTimeWarp.outputDurationTicks(film.camera, film.calculateDuration()));
        }
    }

    @Unique
    private void bcp$refresh() {
        if (this.film == null) {
            return;
        }
        boolean has = BcpTimeWarp.hasSpeedClips(this.film.camera);
        boolean changed = has != this.bcp$warped;
        if (changed) {
            this.bcp$warped = has;
            this.bcp$sourcePosition = has ? BcpTimeWarp.sourceTimeAtOutput(this.film.camera, this.tick) : this.tick;
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
            this.bcp$lastRawTick = this.tick;
        }
        int sourceDuration = this.film.calculateDuration();
        boolean scheduledRefresh = has && this.tick % 20 == 0 && this.bcp$lastDurationTick != this.tick;
        if (changed || sourceDuration != this.bcp$cachedSourceDuration || scheduledRefresh) {
            this.duration = has
                ? (int) Math.ceil(BcpTimeWarp.outputDurationTicks(this.film.camera, sourceDuration))
                : sourceDuration;
            this.bcp$cachedSourceDuration = sourceDuration;
            this.bcp$lastDurationTick = this.tick;
        }
    }

    @Inject(method = "update", at = @At("HEAD"), cancellable = true)
    private void bcp$update(CallbackInfo ci) {
        this.bcp$refresh();
        if (!this.bcp$warped) {
            return;
        }

        if (this.tick != this.bcp$lastRawTick) {
            this.bcp$sourcePosition = BcpTimeWarp.sourceTimeAtOutput(this.film.camera, this.tick);
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
            this.bcp$lastRawTick = this.tick;
        }
        if (!this.paused) {
            this.bcp$previousSourcePosition = this.bcp$sourcePosition;
            this.bcp$sourcePosition = BcpTimeWarp.advance(this.film.camera, this.bcp$sourcePosition, 1.0D);
            ++this.tick;
            this.bcp$lastRawTick = this.tick;
        }

        // 调 BaseFilmController.update()；getTick() 的注入会提供源整数 tick。
        super.update();
        ci.cancel();
    }

    @Inject(method = "getTick", at = @At("HEAD"), cancellable = true)
    private void bcp$getSourceTick(CallbackInfoReturnable<Integer> cir) {
        if (this.bcp$warped) {
            cir.setReturnValue(BcpTimeWarp.srcTick(this.bcp$sourcePosition));
        }
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void bcp$render(WorldRenderContext renderContext, CallbackInfo ci) {
        this.bcp$refresh();
        if (!this.bcp$warped) {
            return;
        }

        super.render(renderContext);
        double source = this.bcp$sourceAt(renderContext.tickDelta());
        BcpSceneClock.report(this.bcp$getClips(), source,
            !this.paused && this.tick < this.duration && !MinecraftClient.getInstance().isPaused());
        int ticks = Math.max(0, BcpTimeWarp.srcTick(source));
        float transition = (float) Math.max(0.0D, source - ticks);
        List<Clip> clips = this.context.clips.getClips(ticks);
        this.context.clipData.clear();
        if (clips.isEmpty()) {
            ci.cancel();
            return;
        }

        this.context.setup(ticks, transition);
        for (Clip clip : clips) {
            this.context.apply(clip, this.position);
        }
        this.context.currentLayer = 0;
        AudioClientClip.manageSounds(this.context);
        ci.cancel();
    }

    @Override
    public boolean bcp$isWarped() {
        return this.bcp$warped;
    }

    @Override
    public Clips bcp$getClips() {
        return this.film == null ? null : this.film.camera;
    }

    @Override
    public int bcp$getRawTick() {
        return this.tick;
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
        return this.bcp$warped
            ? BcpTimeWarp.advance(this.film.camera, this.bcp$sourcePosition, outputTransition)
            : this.tick + outputTransition;
    }
}
