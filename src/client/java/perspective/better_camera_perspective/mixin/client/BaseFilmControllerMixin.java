package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import perspective.better_camera_perspective.client.time.BcpTimeWarpRuntime;

/** BaseFilmController 的连续实体帧与离散动作统一接入点。 */
@Environment(EnvType.CLIENT)
@Mixin(BaseFilmController.class)
public abstract class BaseFilmControllerMixin {
    @Inject(method = "getTransition", at = @At("HEAD"), cancellable = true)
    private void bcp$sourceTransition(IEntity entity, float transition, CallbackInfoReturnable<Float> cir) {
        BaseFilmController controller = (BaseFilmController) (Object) this;
        if (!controller.paused) {
            float mapped = BcpTimeWarpRuntime.sourceTransition(controller, transition);
            if (mapped != transition) {
                cir.setReturnValue(mapped);
            }
        }
    }

    @Redirect(
        method = {"applyReplay", "updateEntities"},
        at = @At(value = "INVOKE", target = "Lmchorse/bbs_mod/film/replays/Replay;applyClientActions(ILmchorse/bbs_mod/forms/entities/IEntity;Lmchorse/bbs_mod/film/Film;)V")
    )
    private void bcp$applyClientActions(Replay replay, int ticks, IEntity entity, Film film) {
        BcpTimeWarpRuntime.applyClientActions((BaseFilmController) (Object) this, replay, ticks, entity, film);
    }
}
