package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.resources.Link;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** AudioClientClip.Playback 的只读访问器，避免复制其包私有数据。 */
@Environment(EnvType.CLIENT)
@Mixin(targets = "mchorse.bbs_mod.camera.clips.misc.AudioClientClip$Playback")
public interface AudioPlaybackAccessor {
    @Accessor("link") Link bcp$getLink();
    @Accessor("seconds") float bcp$getSeconds();
    @Accessor("gain") float bcp$getGain();
}
