package perspective.better_camera_perspective.mixin.client;

import java.io.File;
import java.util.List;
import mchorse.bbs_mod.audio.AudioRenderer;
import mchorse.bbs_mod.camera.clips.misc.AudioClip;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.ui.film.PanelVideoExportSession;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.utils.clips.Clips;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import perspective.better_camera_perspective.client.audio.BcpWarpedAudioRenderer;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 面板视频导出：输出帧数与音频都按时间重映射后的时长。 */
@Environment(EnvType.CLIENT)
@Mixin(PanelVideoExportSession.class)
public abstract class PanelVideoExportSessionMixin {
    @Shadow private UIFilmPanel editor;

    @ModifyVariable(method = "start", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int bcp$outputDuration(int duration) {
        Film film = (Film) this.editor.getData();
        return film != null && BcpTimeWarp.hasSpeedClips(film.camera)
            ? (int) Math.ceil(BcpTimeWarp.outputDurationTicks(film.camera, duration))
            : duration;
    }

    @Redirect(method = "prepare", at = @At(value = "INVOKE", target = "Lmchorse/bbs_mod/audio/AudioRenderer;renderAudio(Ljava/io/File;Ljava/util/List;IIFF)Z"))
    private boolean bcp$renderAudio(File file, List<AudioClip> clips, int duration, int sampleRate, float start, float end) {
        Clips camera = ((Film) this.editor.getData()).camera;
        return BcpWarpedAudioRenderer.renderAudio(file, clips, camera, duration, sampleRate, start, end);
    }
}
