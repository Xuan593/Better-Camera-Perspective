package perspective.better_camera_perspective.time;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import perspective.better_camera_perspective.clips.TimelineSpeedClip;

/** 时间轴变速纯函数库：源时间 ↔ 输出时间的求值与积分，不保存跨控制器状态。 */
public final class BcpTimeWarp {
    public static final float MIN_SPEED = TimelineSpeedClip.MIN_SPEED;
    public static final float MAX_SPEED = TimelineSpeedClip.MAX_SPEED;
    public static final int MAX_SUBSTEPS = 8;
    public static final int MAX_CATCHUP_ACTION_TICKS = 64;
    private static final double DURATION_STEP = 0.25D;

    private BcpTimeWarp() {
    }

    public static boolean hasSpeedClips(Clips clips) {
        return clips != null && coveringAny(clips);
    }

    private static boolean coveringAny(Clips clips) {
        for (Clip clip : clips.get()) {
            if (clip instanceof TimelineSpeedClip speed && speed.enabled.get() && !speed.speed.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** 按 layer 升序返回有效变速剪辑；同 layer 保持 BBS 原列表顺序。 */
    public static List<TimelineSpeedClip> activeSpeedClips(Clips clips) {
        List<TimelineSpeedClip> result = new ArrayList<>();
        if (clips == null) {
            return result;
        }
        for (Clip clip : clips.get()) {
            if (clip instanceof TimelineSpeedClip speed && speed.enabled.get() && !speed.speed.isEmpty()) {
                result.add(speed);
            }
        }
        result.sort(Comparator.comparingInt(clip -> clip.layer.get()));
        return result;
    }

    /** 大 layer 优先，同 layer 后添加者优先；不做速度相乘。 */
    public static TimelineSpeedClip coveringClip(Clips clips, double position) {
        if (clips == null || position < 0.0D || Double.isNaN(position)) {
            return null;
        }
        TimelineSpeedClip hit = null;
        int hitLayer = Integer.MIN_VALUE;
        for (Clip clip : clips.get()) {
            if (!(clip instanceof TimelineSpeedClip speed) || !speed.enabled.get() || speed.speed.isEmpty()) {
                continue;
            }
            double start = speed.tick.get();
            double end = start + speed.duration.get();
            if (position < start || position >= end) {
                continue;
            }
            int layer = speed.layer.get();
            if (hit == null || layer >= hitLayer) {
                hit = speed;
                hitLayer = layer;
            }
        }
        return hit;
    }

    public static float speedAt(Clips clips, double position) {
        TimelineSpeedClip hit = coveringClip(clips, position);
        if (hit == null) {
            return TimelineSpeedClip.DEFAULT_SPEED;
        }
        return hit.speedAtRelative((float) (position - hit.tick.get()));
    }

    /** RK2 中点积分，按初始估算速度自适应拆分，最多 8 子步。 */
    public static double advance(Clips clips, double position, double outputDelta) {
        if (outputDelta == 0.0D || Double.isNaN(outputDelta)) {
            return position;
        }
        if (!hasSpeedClips(clips)) {
            return position + outputDelta;
        }
        double magnitude = Math.abs(outputDelta);
        float startSpeed = speedAt(clips, position);
        float estimatedEndSpeed = speedAt(clips, position + outputDelta);
        int steps = (int) Math.max(1L, Math.min(MAX_SUBSTEPS,
            (long) Math.ceil(magnitude * Math.max(startSpeed, estimatedEndSpeed))));
        double h = outputDelta / steps;
        double current = position;
        for (int i = 0; i < steps; i++) {
            double k1 = speedAt(clips, current);
            double midpoint = current + 0.5D * h * k1;
            double k2 = speedAt(clips, midpoint);
            current += h * k2;
        }
        return current;
    }

    /** E(D) = ∫0^D 1/v(p) dp；断点对齐后 Simpson 积分。 */
    public static double outputDurationTicks(Clips clips, double sourceDuration) {
        return outputDeltaTicks(clips, 0.0D, sourceDuration);
    }

    /** 求任意源时间区间的累计输出时长，供音频顺序构建逆映射表。 */
    public static double outputDeltaTicks(Clips clips, double sourceStart, double sourceEnd) {
        if (Double.isNaN(sourceStart) || Double.isNaN(sourceEnd)) {
            return 0.0D;
        }
        if (sourceEnd < sourceStart) {
            return -outputDeltaTicks(clips, sourceEnd, sourceStart);
        }
        if (!hasSpeedClips(clips)) {
            return Math.max(0.0D, sourceEnd - sourceStart);
        }
        if (sourceEnd <= 0.0D) {
            return 0.0D;
        }
        double rangeStart = Math.max(0.0D, sourceStart);
        double rangeEnd = Math.max(rangeStart, sourceEnd);
        if (rangeEnd == rangeStart) {
            return 0.0D;
        }

        TreeSet<Double> breakpoints = new TreeSet<>();
        breakpoints.add(rangeStart);
        breakpoints.add(rangeEnd);
        for (TimelineSpeedClip clip : activeSpeedClips(clips)) {
            double start = Math.max(0.0D, clip.tick.get());
            double end = start + clip.duration.get();
            if (start > rangeStart && start < rangeEnd) {
                breakpoints.add(start);
            }
            if (end > rangeStart && end < rangeEnd) {
                breakpoints.add(end);
            }
            for (Keyframe<Float> keyframe : clip.speed.getKeyframes()) {
                double point = clip.tick.get() + keyframe.getTick();
                if (point > Math.max(start, rangeStart) && point < Math.min(end, rangeEnd)) {
                    breakpoints.add(point);
                }
            }
        }

        List<Double> points = new ArrayList<>(breakpoints);
        double output = 0.0D;
        for (int i = 0; i + 1 < points.size(); i++) {
            output += integrateSegment(clips, points.get(i), points.get(i + 1));
        }
        return output;
    }

    private static double integrateSegment(Clips clips, double start, double end) {
        double length = end - start;
        if (length <= 0.0D) {
            return 0.0D;
        }
        int steps = Math.max(1, (int) Math.ceil(length / DURATION_STEP));
        double h = length / steps;
        double epsilon = Math.min(1.0E-5D, length * 1.0E-3D);
        double result = 0.0D;
        for (int i = 0; i < steps; i++) {
            double a = start + i * h;
            double b = i + 1 == steps ? end : a + h;
            double evalA = i == 0 ? a + epsilon : a;
            double evalB = i + 1 == steps ? b - epsilon : b;
            double va = speedAt(clips, evalA);
            double vm = speedAt(clips, (a + b) * 0.5D);
            double vb = speedAt(clips, evalB);
            result += (b - a) / 6.0D * (1.0D / va + 4.0D / vm + 1.0D / vb);
        }
        return result;
    }

    public static double outputDurationSeconds(Clips clips, double sourceDuration) {
        return outputDurationTicks(clips, sourceDuration) / 20.0D;
    }

    /** 源位置 p 对应的累计输出时间 E(p)，供音频逆映射使用。 */
    public static double outputTimeAt(Clips clips, double sourcePosition) {
        return outputDurationTicks(clips, Math.max(0.0D, sourcePosition));
    }

    /** 输出时间反查源时间；用于播放头 seek 和导出音频的逆映射。 */
    public static double sourceTimeAtOutput(Clips clips, double outputPosition) {
        if (outputPosition <= 0.0D || !hasSpeedClips(clips)) {
            return Math.max(0.0D, outputPosition);
        }
        double high = Math.max(1.0D, outputPosition);
        for (int i = 0; i < 24 && outputTimeAt(clips, high) < outputPosition; i++) {
            high *= 2.0D;
        }
        double low = 0.0D;
        for (int i = 0; i < 42; i++) {
            double middle = (low + high) * 0.5D;
            if (outputTimeAt(clips, middle) < outputPosition) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return (low + high) * 0.5D;
    }

    public static double lerpSource(double previousSource, double currentSource, float transition) {
        float t = Float.isNaN(transition) ? 0.0F : Math.max(0.0F, Math.min(1.0F, transition));
        return previousSource + (currentSource - previousSource) * t;
    }

    public static int srcTick(double sourcePosition) {
        return (int) Math.floor(sourcePosition);
    }

    public static float srcFrac(double sourcePosition) {
        double fraction = sourcePosition - Math.floor(sourcePosition);
        if (fraction >= 1.0D) {
            fraction = Math.nextDown(1.0D);
        }
        return (float) Math.max(0.0D, fraction);
    }
}
