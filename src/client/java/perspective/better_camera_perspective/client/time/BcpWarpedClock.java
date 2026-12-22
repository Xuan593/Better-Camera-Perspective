package perspective.better_camera_perspective.client.time;

import mchorse.bbs_mod.utils.clips.Clips;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/** 各播放控制器向统一变速运行时暴露的只读时钟。 */
@Environment(EnvType.CLIENT)
public interface BcpWarpedClock {
    boolean bcp$isWarped();
    Clips bcp$getClips();
    int bcp$getRawTick();
    double bcp$getPreviousSourcePosition();
    double bcp$getSourcePosition();

    /** 输出帧的小数进度映射到源时间；暂停/拖动时由实现决定是否额外推进。 */
    double bcp$sourceAt(float outputTransition);
}
