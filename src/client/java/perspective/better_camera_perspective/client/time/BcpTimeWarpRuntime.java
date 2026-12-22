package perspective.better_camera_perspective.client.time;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import mchorse.bbs_mod.camera.controller.RunnerCameraController;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.ui.film.controller.FilmEditorController;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 播放控制器的共享逻辑：实体小数帧、离散动作去重与快进补算。 */
@Environment(EnvType.CLIENT)
public final class BcpTimeWarpRuntime {
    private static final Map<BaseFilmController, Map<String, Integer>> ACTION_TICKS = new WeakHashMap<>();

    private BcpTimeWarpRuntime() {
    }

    public static BcpWarpedClock clock(BaseFilmController controller) {
        if (controller instanceof BcpWarpedClock clock) {
            return clock;
        }
        if (controller instanceof FilmEditorController editor && editor.controller != null) {
            RunnerCameraController runner = editor.controller.panel.getRunner();
            if (runner instanceof BcpWarpedClock clock) {
                return clock;
            }
        }
        return null;
    }

    public static float sourceTransition(BaseFilmController controller, float outputTransition) {
        BcpWarpedClock clock = clock(controller);
        if (clock == null || !clock.bcp$isWarped()) {
            return outputTransition;
        }
        double source = clock.bcp$sourceAt(outputTransition);
        return (float) (source - Math.floor(clock.bcp$getSourcePosition()));
    }

    /** 不变速时直接调用 BBS 原方法；变速时慢放去重、快进按源 tick 补算。 */
    public static void applyClientActions(BaseFilmController controller, Replay replay, int ticks, IEntity entity, Film film) {
        BcpWarpedClock clock = clock(controller);
        if (clock == null || !clock.bcp$isWarped()) {
            replay.applyClientActions(ticks, entity, film);
            return;
        }

        int rawTick = clock.bcp$getRawTick();
        String key = replay.getId() + "@" + entity.getClass().getName();
        Map<String, Integer> states = ACTION_TICKS.computeIfAbsent(controller, ignored -> new HashMap<>());
        Integer lastRaw = states.get(key);
        if (lastRaw != null && lastRaw == rawTick) {
            return;
        }

        int previous = BcpTimeWarp.srcTick(clock.bcp$getPreviousSourcePosition());
        int current = BcpTimeWarp.srcTick(clock.bcp$getSourcePosition());
        if (current <= previous) {
            states.put(key, rawTick);
            return;
        }

        int first = Math.max(0, Math.max(previous + 1, current - BcpTimeWarp.MAX_CATCHUP_ACTION_TICKS + 1));
        for (int tick = first; tick <= current; tick++) {
            replay.applyClientActions(tick, entity, film);
        }
        states.put(key, rawTick);
    }
}
