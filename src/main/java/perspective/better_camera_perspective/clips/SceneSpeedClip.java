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
import perspective.better_camera_perspective.time.BcpSceneSpeedSink;

/**
 * 「场景变速」剪辑（V1.9-Alpha）。
 *
 * <p>它不重映射影片时间轴、不改相机位姿，只是在自身区间内按关键帧曲线把「场景因素倍率」
 * 写入 {@link BcpSceneSpeedSink}：雨雪下落、云层、普通粒子、雨溅节奏与光影植被风摆
 * （Iris {@code frameTimeCounter}）由客户端 {@code BcpSceneClock} 按该倍率推进相位。
 * 镜头、字幕、音频与成品时长保持原样。</p>
 *
 * <p>语义：0× = 定格，0.5× = 半速，1× = 原速，2× = 两倍速（上限 8×）。</p>
 */
public class SceneSpeedClip extends CameraClip {
    public static final String CHANNEL_ID = "scene_speed";
    public static final float MIN_SPEED = 0.0F;
    public static final float MAX_SPEED = 8.0F;
    public static final float DEFAULT_SPEED = 1.0F;

    public final KeyframeChannel<Float> speed = new KeyframeChannel<>(CHANNEL_ID, KeyframeFactories.FLOAT);

    public SceneSpeedClip() {
        this.add(this.speed);
    }

    public static float clampSpeed(float value) {
        if (Float.isNaN(value)) {
            return DEFAULT_SPEED;
        }
        return Math.max(MIN_SPEED, Math.min(MAX_SPEED, value));
    }

    /** 求相对剪辑起点 rt 处的场景倍率；空曲线、空值和 NaN 均回退原速。 */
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

    /** 伪装属性写入：不写 position，也不写 clipData。 */
    @Override
    protected void applyClip(ClipContext context, Position position) {
        float s = this.speedAtRelative(context.relativeTick + context.transition);
        BcpSceneSpeedSink.speed = s;
    }

    /** 编辑器播放头停在所选剪辑末尾时 BBS 会调用 applyLast；停用的剪辑不得写入倍率。 */
    @Override
    public void applyLast(ClipContext context, Position position) {
        if (this.enabled.get()) {
            super.applyLast(context, position);
        }
    }

    @Override
    protected Clip create() {
        return new SceneSpeedClip();
    }

    /**
     * 拆分时在切点两侧重采样边界帧，再截断区间外关键帧，保证左右速度曲线连续。
     * BBS 在右侧副本上调用本方法，original 为左侧原剪辑，offset 为切点。
     */
    @Override
    protected void breakDownClip(Clip original, int offset) {
        super.breakDownClip(original, offset);
        if (!(original instanceof SceneSpeedClip left)) {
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