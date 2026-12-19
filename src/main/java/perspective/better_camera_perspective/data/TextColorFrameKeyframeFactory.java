package perspective.better_camera_perspective.data;

import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.utils.interps.IInterp;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import mchorse.bbs_mod.utils.keyframes.factories.IKeyframeFactory;

/**
 * {@link TextColorFrame} 的 BBS 关键帧数据工厂（V1.8.1-Alpha）。
 *
 * 插值：
 * <ul>
 *   <li>{@code single} / {@code grad1} / {@code grad2}：ARGB 四通道各自走曲线插值；</li>
 *   <li>{@code gradient}（是否双色渐变）/ {@code vertical}（方向）：离散开关，段内按 t 取端值。</li>
 * </ul>
 *
 * <p><b>必须在启动时注册进 BBS 全局表</b>（见 {@code BBSAddonEntry#onRegisterKeyframeFactories}），
 * 否则存档写不出类型名、读档时该通道关键帧会被整段丢弃（与 XyzFrameData / PhaseFrameData 同理）。</p>
 */
public class TextColorFrameKeyframeFactory implements IKeyframeFactory<TextColorFrame> {
    public static final TextColorFrameKeyframeFactory INSTANCE = new TextColorFrameKeyframeFactory();

    /** 全局序列化类型名（写入影片存档；务必保持稳定，改名会导致旧存档读不回）。 */
    public static final String TYPE = "bcp_text_color_frame";

    private TextColorFrameKeyframeFactory() {
    }

    @Override
    public BaseType toData(TextColorFrame value) {
        return value.toData();
    }

    @Override
    public TextColorFrame fromData(BaseType type) {
        TextColorFrame frame = new TextColorFrame();
        if (type != null && type.isMap()) {
            frame.fromData(type.asMap());
        } else if (type != null && type.isNumeric()) {
            // 兜底：若某处仍残留旧版整数色值，按单色帧读取
            frame = TextColorFrame.fromLegacy(type.asNumeric().intValue());
        }
        return frame;
    }

    @Override
    public TextColorFrame createEmpty() {
        return new TextColorFrame();
    }

    @Override
    public TextColorFrame copy(TextColorFrame value) {
        return value.copy();
    }

    @Override
    public TextColorFrame interpolate(
        Keyframe<TextColorFrame> prev, Keyframe<TextColorFrame> before, Keyframe<TextColorFrame> after,
        Keyframe<TextColorFrame> next, IInterp interp, float t
    ) {
        return this.interpolate(prev.getValue(), before.getValue(), after.getValue(), next.getValue(), interp, t);
    }

    @Override
    public TextColorFrame interpolate(
        TextColorFrame prev, TextColorFrame before, TextColorFrame after, TextColorFrame next, IInterp interp, float t
    ) {
        boolean gradient = t < 0.5F ? before.gradient : after.gradient;
        boolean vertical = t < 0.5F ? before.vertical : after.vertical;
        int single = ColorLerp.color(prev.single, before.single, after.single, next.single, interp, t);
        int grad1 = ColorLerp.color(prev.grad1, before.grad1, after.grad1, next.grad1, interp, t);
        int grad2 = ColorLerp.color(prev.grad2, before.grad2, after.grad2, next.grad2, interp, t);
        return new TextColorFrame(gradient, single, grad1, grad2, vertical);
    }
}