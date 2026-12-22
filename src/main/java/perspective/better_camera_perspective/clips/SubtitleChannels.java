package perspective.better_camera_perspective.clips;

import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import perspective.better_camera_perspective.data.TextColorFrame;
import perspective.better_camera_perspective.data.TextGlowFrame;

/**
 * 多样字幕单组通道访问器（V1.8.2-Alpha）。
 *
 * <p>把组 0（{@link MultiSubtitleClip} 根上的字段）与额外组（{@link SubtitleGroup}）
 * 统一成同一套 24 条通道访问方法，供界面建轨与 {@code applyClip} 求值共用。</p>
 */
public interface SubtitleChannels {
    KeyframeChannel<String> chLabel();

    KeyframeChannel<TextColorFrame> chTextColor();

    KeyframeChannel<TextGlowFrame> chTextGlow();

    KeyframeChannel<Boolean> chTextShadow();

    KeyframeChannel<Link> chFont();

    KeyframeChannel<Integer> chFontSize();

    KeyframeChannel<Float> chWindowX();

    KeyframeChannel<Float> chWindowY();

    KeyframeChannel<Float> chOffsetX();

    KeyframeChannel<Float> chOffsetY();

    KeyframeChannel<Float> chAnchorX();

    KeyframeChannel<Float> chAnchorY();

    KeyframeChannel<Float> chScaleX();

    KeyframeChannel<Float> chScaleY();

    KeyframeChannel<Color> chBackgroundColor();

    KeyframeChannel<Float> chBackgroundOffset();

    KeyframeChannel<Float> chShadowSize();

    KeyframeChannel<Boolean> chShadowOpaque();

    KeyframeChannel<Float> chRotation();

    KeyframeChannel<Integer> chLineHeight();

    KeyframeChannel<Integer> chMaxWidth();

    KeyframeChannel<Link> chImage();

    KeyframeChannel<Boolean> chImageRight();

    KeyframeChannel<Float> chImageScale();
}