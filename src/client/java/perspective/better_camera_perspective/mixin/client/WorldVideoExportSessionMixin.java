package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.film.Film;
import mchorse.bbs_mod.film.VideoExportSession;
import mchorse.bbs_mod.film.WorldVideoExportSession;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import perspective.better_camera_perspective.client.audio.BcpWarpedAudioRenderer;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 世界视频导出：保留 BBS / Lezy 的 WAV 生成结果，再在 RETURN 后处理，避免 Redirect 冲突。 */
@Environment(EnvType.CLIENT)
@Mixin(WorldVideoExportSession.class)
public abstract class WorldVideoExportSessionMixin extends VideoExportSession {
    @Shadow private Film film;

    @Inject(method = "prepare", at = @At("RETURN"))
    private void bcp$warpPreparedAudio(CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() || this.film == null || this.audioFile == null
            || !BcpTimeWarp.hasSpeedClips(this.film.camera)) {
            return;
        }

        // Lezy 会把源 WAV 延长到整部影片；后处理沿用相同范围，避免吞掉它的兼容行为。
        int sourceDuration = Math.max(this.film.camera.calculateDuration(), this.film.calculateDuration());
        if (!BcpWarpedAudioRenderer.warpExistingAudio(this.audioFile, this.film.camera, sourceDuration)) {
            System.err.println("[BCP] 世界导出 WAV 变速后处理失败，已保留 BBS / Lezy 原始音频文件。");
        }
    }
}
