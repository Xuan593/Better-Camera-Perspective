package perspective.better_camera_perspective.mixin.client;

import java.util.Map;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.audio.SoundPlayer;
import mchorse.bbs_mod.camera.clips.misc.AudioClientClip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 预览音频沿用源时间位置，音高随当前速度变化；不做音调保持。 */
@Environment(EnvType.CLIENT)
@Mixin(AudioClientClip.class)
public abstract class AudioClientClipMixin {
    @Shadow
    public static Map getPlayback(ClipContext context) {
        throw new AssertionError();
    }

    @Inject(method = "manageSounds", at = @At("HEAD"), cancellable = true)
    private static void bcp$manageSounds(ClipContext context, CallbackInfo ci) {
        float speed = context.clips == null ? 1.0F : BcpTimeWarp.speedAt(context.clips, context.ticks + context.transition);
        boolean warped = speed != 1.0F;
        Map<Object, Object> playback = getPlayback(context);
        boolean mute = BBSSettings.videoMuteAudioWhileRender.get() && BBSModClient.getVideoRecorder().isRecording();

        for (Map.Entry<Object, Object> entry : playback.entrySet()) {
            AudioPlaybackAccessor state = (AudioPlaybackAccessor) (Object) entry.getValue();
            float tickTime = state.bcp$getSeconds();
            SoundPlayer player = BBSModClient.getSounds().playUnique(entry.getKey(), state.bcp$getLink());
            if (player == null) {
                continue;
            }

            player.setVolume(mute ? 0.0F : state.bcp$getGain());
            if (warped) {
                player.setPitch(Math.max(0.5F, Math.min(2.0F, speed)));
            }
            if (!(tickTime < 0.0F) && !(tickTime >= player.getBuffer().getDuration())) {
                float time = player.getPlaybackPosition();
                float diff = Math.abs(tickTime - time);
                if (context.playing && !player.isPlaying()) {
                    player.play();
                } else if (!context.playing && player.isPlaying()) {
                    player.pause();
                }
                float threshold = warped ? Math.max(0.05F, 0.05F * speed) : 0.05F;
                if (diff > threshold) {
                    player.setPlaybackPosition(tickTime);
                }
            } else if (player.isPlaying()) {
                player.pause();
            }
        }
        ci.cancel();
    }
}
