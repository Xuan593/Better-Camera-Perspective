package perspective.better_camera_perspective.data;

import mchorse.bbs_mod.utils.interps.IInterp;

/**
 * 帧值插值小工具（供 {@link TextColorFrameKeyframeFactory} 与
 * {@link TextGlowFrameKeyframeFactory} 共用）。
 *
 * 颜色口径与 BBS 原生 {@code ColorKeyframeFactory} 一致：R/G/B/A 四通道各自经
 * {@code interp.interpolate(IInterp.context.set(pre, before, after, next, t))} 求值并 clamp 到 0~1，
 * 再拼回 ARGB。
 */
final class ColorLerp {
    private ColorLerp() {
    }

    /** ARGB 颜色四通道插值（返回 0xAARRGGBB）。 */
    static int color(int preA, int before, int after, int postB, IInterp interp, float t) {
        int a = channel(preA, before, after, postB, 24, interp, t);
        int r = channel(preA, before, after, postB, 16, interp, t);
        int g = channel(preA, before, after, postB, 8, interp, t);
        int b = channel(preA, before, after, postB, 0, interp, t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int channel(int preA, int before, int after, int postB, int shift, IInterp interp, float t) {
        double value = interp.interpolate(IInterp.context.set(
            component(preA, shift),
            component(before, shift),
            component(after, shift),
            component(postB, shift),
            t
        ));
        float clamped = value < 0.0D ? 0.0F : (value > 1.0D ? 1.0F : (float) value);
        return Math.round(clamped * 255.0F);
    }

    private static double component(int color, int shift) {
        return (double) ((color >> shift) & 0xFF) / 255.0D;
    }

    /** 标量插值（范围由调用方 clamp）。 */
    static float scalar(double preA, double before, double after, double postB, IInterp interp, float t) {
        return (float) interp.interpolate(IInterp.context.set(preA, before, after, postB, t));
    }

    static float clamp(float value, float min, float max) {
        return value < min ? min : (value > max ? max : value);
    }
}