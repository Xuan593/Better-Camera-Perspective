package perspective.better_camera_perspective.data;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.utils.interps.IInterp;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import mchorse.bbs_mod.utils.keyframes.factories.IKeyframeFactory;

/**
 * {@link TextGlowFrame} 的 BBS 关键帧数据工厂（V1.8.1-Alpha）。
 *
 * 插值：
 * <ul>
 *   <li>{@code intensity} / {@code range} / {@code angleV} / {@code angleH} / 颜色：走曲线插值
 *       （强度仅下限 0、无上限；范围 clamp 0~30；角度 clamp -180~180）；</li>
 *   <li>{@code enabled} / {@code custom} / {@code gradient} / {@code vertical} / {@code glowType}：
 *       离散开关，段内按 t 取端值（t &lt; 0.5 取 before，否则取 after）。</li>
 * </ul>
 *
 * <p><b>必须在启动时注册进 BBS 全局表</b>（见 {@code BBSAddonEntry#onRegisterKeyframeFactories}）。</p>
 */
public class TextGlowFrameKeyframeFactory implements IKeyframeFactory<TextGlowFrame> {
    public static final TextGlowFrameKeyframeFactory INSTANCE = new TextGlowFrameKeyframeFactory();

    /** 全局序列化类型名（写入影片存档；务必保持稳定）。 */
    public static final String TYPE = "bcp_text_glow_frame";

    private TextGlowFrameKeyframeFactory() {
    }

    @Override
    public BaseType toData(TextGlowFrame value) {
        return value.toData();
    }

    @Override
    public TextGlowFrame fromData(BaseType type) {
        TextGlowFrame frame = new TextGlowFrame();
        if (type != null && type.isMap()) {
            frame.fromData(type.asMap());
        }
        return frame;
    }

    @Override
    public TextGlowFrame createEmpty() {
        return new TextGlowFrame();
    }

    @Override
    public TextGlowFrame copy(TextGlowFrame value) {
        return value.copy();
    }

    @Override
    public TextGlowFrame interpolate(
        Keyframe<TextGlowFrame> prev, Keyframe<TextGlowFrame> before, Keyframe<TextGlowFrame> after,
        Keyframe<TextGlowFrame> next, IInterp interp, float t
    ) {
        return this.interpolate(prev.getValue(), before.getValue(), after.getValue(), next.getValue(), interp, t);
    }

    @Override
    public TextGlowFrame interpolate(
        TextGlowFrame prev, TextGlowFrame before, TextGlowFrame after, TextGlowFrame next, IInterp interp, float t
    ) {
        boolean pickBefore = t < 0.5F;
        boolean enabled = pickBefore ? before.enabled : after.enabled;
        boolean custom = pickBefore ? before.custom : after.custom;
        boolean gradient = pickBefore ? before.gradient : after.gradient;
        boolean vertical = pickBefore ? before.vertical : after.vertical;
        int glowType = pickBefore ? before.glowType : after.glowType;

        int single = ColorLerp.color(prev.single, before.single, after.single, next.single, interp, t);
        int grad1 = ColorLerp.color(prev.grad1, before.grad1, after.grad1, next.grad1, interp, t);
        int grad2 = ColorLerp.color(prev.grad2, before.grad2, after.grad2, next.grad2, interp, t);
        float intensity = ColorLerp.scalar(prev.intensity, before.intensity, after.intensity, next.intensity, interp, t);
        float range = ColorLerp.scalar(prev.range, before.range, after.range, next.range, interp, t);
        float angleV = ColorLerp.scalar(prev.angleV, before.angleV, after.angleV, next.angleV, interp, t);
        float angleH = ColorLerp.scalar(prev.angleH, before.angleH, after.angleH, next.angleH, interp, t);

        return new TextGlowFrame(enabled, custom, gradient, single, grad1, grad2, vertical, glowType, intensity, range,
            TextGlowFrame.clampAngle(angleV), TextGlowFrame.clampAngle(angleH));
    }
}