package perspective.better_camera_perspective.mixin.client;

import java.io.File;
import java.util.List;
import mchorse.bbs_mod.audio.AudioRenderer;
import mchorse.bbs_mod.camera.clips.misc.AudioClip;
import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.WorldVideoExportSession;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import perspective.better_camera_perspective.client.audio.BcpWarpedAudioRenderer;

/** 世界视频导出的 WAV 重采样。 */
@Environment(EnvType.CLIENT)
@Mixin(WorldVideoExportSession.class)
public abstract class WorldVideoExportSessionMixin {
    @Shadow private Film film;

    @Redirect(method = "prepare", at = @At(value = "INVOKE", target = "Lmchorse/bbs_mod/audio/AudioRenderer;renderAudio(Ljava/io/File;Ljava/util/List;IIFF)Z"))
    private boolean bcp$renderAudio(File file, List<AudioClip> clips, int duration, int sampleRate, float start, float end) {
        return BcpWarpedAudioRenderer.renderAudio(file, clips, this.film.camera, duration, sampleRate, start, end);
    }
}
