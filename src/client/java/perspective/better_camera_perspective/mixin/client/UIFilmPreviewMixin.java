package perspective.better_camera_perspective.mixin.client;

import java.io.File;
import java.util.List;
import mchorse.bbs_mod.audio.AudioRenderer;
import mchorse.bbs_mod.camera.clips.misc.AudioClip;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.ui.film.UIFilmPanel;
import mchorse.bbs_mod.ui.film.UIFilmPreview;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import perspective.better_camera_perspective.client.audio.BcpWarpedAudioRenderer;

/** 「渲染音频」菜单同样使用时间重映射，不处理 MinecraftSoundCapture。 */
@Environment(EnvType.CLIENT)
@Mixin(UIFilmPreview.class)
public abstract class UIFilmPreviewMixin {
    @Shadow private UIFilmPanel panel;

    @Redirect(method = "renderAudio", at = @At(value = "INVOKE", target = "Lmchorse/bbs_mod/audio/AudioRenderer;renderAudio(Ljava/io/File;Ljava/util/List;IIFF)Z"))
    private boolean bcp$renderAudio(File file, List<AudioClip> clips, int duration, int sampleRate, float start, float end) {
        return BcpWarpedAudioRenderer.renderAudio(file, clips, ((Film) this.panel.getData()).camera, duration, sampleRate, start, end);
    }
}
