package perspective.better_camera_perspective.clips;

import java.util.ArrayList;
import java.util.List;
import mchorse.bbs_mod.camera.clips.CameraClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories;

/**
 * 时间轴变速导演剪辑。
 *
 * <p>剪辑自身不贡献相机位姿；它只在源时间轴上保存一条速度曲线。
 * 实际播放/导出时间重映射由 {@code perspective.better_camera_perspective.time.BcpTimeWarp}
 * 在各求值入口统一完成。</p>
 */
public class TimelineSpeedClip extends CameraClip {
    public static final String CHANNEL_ID = "timeline_speed";
    public static final float MIN_SPEED = 0.1F;
    public static final float MAX_SPEED = 8.0F;
    public static final float DEFAULT_SPEED = 1.0F;

    public final KeyframeChannel<Float> speed = new KeyframeChannel<>(CHANNEL_ID, KeyframeFactories.FLOAT);

    public TimelineSpeedClip() {
        this.add(this.speed);
    }

    public static float clampSpeed(float value) {
        if (Float.isNaN(value)) {
            return DEFAULT_SPEED;
        }
        return Math.max(MIN_SPEED, Math.min(MAX_SPEED, value));
    }

    /** 求相对剪辑起点 rt 处的速度；空曲线、空值和 NaN 均回退原速。 */
    public float speedAtRelative(float rt) {
        if (this.speed.isEmpty()) {
            return DEFAULT_SPEED;
        }
        float clampedTick = Math.max(0.0F, Math.min(this.duration.get(), rt));
        Float value = this.speed.interpolate(clampedTick);
        return value == null ? DEFAULT_SPEED : clampSpeed(value);
    }

    /** 当前关键帧实际值域（UI 读数）；空曲线返回 {1, 1}。 */
    public float[] speedRange() {
        if (this.speed.isEmpty()) {
            return new float[]{DEFAULT_SPEED, DEFAULT_SPEED};
        }
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        for (Keyframe<Float> keyframe : this.speed.getKeyframes()) {
            Float value = keyframe.getValue();
            if (value == null || Float.isNaN(value)) {
                continue;
            }
            float clamped = clampSpeed(value);
            min = Math.min(min, clamped);
            max = Math.max(max, clamped);
        }
        return min == Float.POSITIVE_INFINITY
            ? new float[]{DEFAULT_SPEED, DEFAULT_SPEED}
            : new float[]{min, max};
    }

    /** 纯导演剪辑：不写 position，也不写 clipData。 */
    @Override
    protected void applyClip(ClipContext context, Position position) {
        // Intentionally empty.
    }

    @Override
    protected Clip create() {
        return new TimelineSpeedClip();
    }

    /**
     * 拆分时在切点两侧重采样边界帧，再截断区间外关键帧，保证左右速度曲线连续。
     * BBS 在右侧副本上调用本方法，original 为左侧原剪辑，offset 为切点。
     */
    @Override
    protected void breakDownClip(Clip original, int offset) {
        super.breakDownClip(original, offset);
        if (!(original instanceof TimelineSpeedClip left)) {
            return;
        }

        float splitSpeed = left.speedAtRelative(offset);
        float rightDuration = this.duration.get();

        // 左段保留 [0, offset]，切点插入连续值。
        if (!left.speed.isEmpty()) {
            left.speed.insert(offset, splitSpeed);
            removeOutside(left.speed, 0.0F, offset);
        }

        // 右段已是原曲线的深拷贝；先移动到相对坐标，再补齐两端边界。
        this.speed.moveX(-offset);
        if (!this.speed.isEmpty()) {
            float rightEndSpeed = this.speedAtRelative(rightDuration);
            this.speed.insert(0.0F, splitSpeed);
            this.speed.insert(rightDuration, rightEndSpeed);
            removeOutside(this.speed, 0.0F, rightDuration);
        }

    }

    private static void removeOutside(KeyframeChannel<Float> channel, float min, float max) {
        List<Keyframe<Float>> remove = new ArrayList<>();
        for (Keyframe<Float> keyframe : channel.getKeyframes()) {
            float tick = keyframe.getTick();
            if (tick < min || tick > max) {
                remove.add(keyframe);
            }
        }
        for (Keyframe<Float> keyframe : remove) {
            int index = channel.indexOf(keyframe);
            if (index >= 0) {
                channel.remove(index);
            }
        }
        channel.sort();
    }
}
