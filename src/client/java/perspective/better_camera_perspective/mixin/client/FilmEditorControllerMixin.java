package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.camera.controller.RunnerCameraController;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.ui.film.controller.FilmEditorController;
import mchorse.bbs_mod.ui.film.controller.UIFilmController;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import perspective.better_camera_perspective.client.time.BcpTimeWarpRuntime;
import perspective.better_camera_perspective.client.time.BcpWarpedClock;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 影片编辑器内 Replay 的源时间求值；播放头本身仍显示输出时间。 */
@Environment(EnvType.CLIENT)
@Mixin(FilmEditorController.class)
public abstract class FilmEditorControllerMixin extends BaseFilmController {
    @Shadow public UIFilmController controller;
    @Shadow private int lastTick;

    private FilmEditorControllerMixin() {
        super(null);
    }

    @Inject(method = "getTick", at = @At("HEAD"), cancellable = true)
    private void bcp$getTick(CallbackInfoReturnable<Integer> cir) {
        RunnerCameraController runner = this.controller.panel.getRunner();
        if (runner instanceof BcpWarpedClock clock && clock.bcp$isWarped()) {
            cir.setReturnValue(BcpTimeWarp.srcTick(clock.bcp$getSourcePosition()));
        }
    }

    @Inject(method = "updateEntities", at = @At("HEAD"), cancellable = true)
    private void bcp$updateEntities(int ignored, CallbackInfo ci) {
        RunnerCameraController runner = this.controller.panel.getRunner();
        if (runner instanceof BcpWarpedClock clock && clock.bcp$isWarped()) {
            int ticks = BcpTimeWarp.srcTick(clock.bcp$getSourcePosition());
            super.updateEntities(ticks);
            this.lastTick = ticks;
            ci.cancel();
        }
    }

    @Inject(method = "getTransition", at = @At("HEAD"), cancellable = true)
    private void bcp$getTransition(IEntity entity, float transition, CallbackInfoReturnable<Float> cir) {
        if (this.controller.panel.getRunner() instanceof BcpWarpedClock clock && clock.bcp$isWarped()) {
            cir.setReturnValue(BcpTimeWarpRuntime.sourceTransition((BaseFilmController) (Object) this, transition));
        }
    }

    @Redirect(
        method = "applyReplay",
        at = @At(value = "INVOKE", target = "Lmchorse/bbs_mod/film/replays/Replay;applyClientActions(ILmchorse/bbs_mod/forms/entities/IEntity;Lmchorse/bbs_mod/film/Film;)V")
    )
    private void bcp$applyClientActions(Replay replay, int ticks, IEntity entity, Film film) {
        BcpTimeWarpRuntime.applyClientActions((BaseFilmController) (Object) this, replay, ticks, entity, film);
    }
}
