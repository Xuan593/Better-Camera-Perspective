package perspective.better_camera_perspective.clips;

import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.core.ValueGroup;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories;
import perspective.better_camera_perspective.data.TextColorFrame;
import perspective.better_camera_perspective.data.TextColorFrameKeyframeFactory;
import perspective.better_camera_perspective.data.TextGlowFrame;
import perspective.better_camera_perspective.data.TextGlowFrameKeyframeFactory;

/**
 * 额外字幕组（字幕 2、字幕 3……）的值对象（V1.8.2-Alpha）。
 *
 * <p>每组包含组名（预留，默认空 → 界面按序号生成「字幕 N」）与 24 条独立关键帧通道：
 * 文本 4 / 字体 2 / 摆放 8 / 背景 2 / 阴影 2 / 变换（旋转）1 / 约束 2 / 图像 3。</p>
 */
public class SubtitleGroup extends ValueGroup implements SubtitleChannels {
    /** 组名（默认为空 → 显示时按序号自动生成「字幕 N」）。 */
    public final ValueString name = new ValueString("name", "");

    public final KeyframeChannel<String> label = new KeyframeChannel<>("subtitle_label", KeyframeFactories.STRING);
    public final KeyframeChannel<TextColorFrame> textColor = new KeyframeChannel<>("subtitle_text_color", TextColorFrameKeyframeFactory.INSTANCE);
    public final KeyframeChannel<TextGlowFrame> textGlow = new KeyframeChannel<>("subtitle_text_glow", TextGlowFrameKeyframeFactory.INSTANCE);
    public final KeyframeChannel<Boolean> textShadowChannel = new KeyframeChannel<>("subtitle_text_shadow", KeyframeFactories.BOOLEAN);

    public final KeyframeChannel<Link> fontLink = new KeyframeChannel<>("subtitle_font", KeyframeFactories.LINK);
    public final KeyframeChannel<Integer> fontSizeChannel = new KeyframeChannel<>("subtitle_font_size", KeyframeFactories.INTEGER);

    public final KeyframeChannel<Float> windowX = new KeyframeChannel<>("subtitle_win_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> windowY = new KeyframeChannel<>("subtitle_win_y", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> offsetX = new KeyframeChannel<>("subtitle_offset_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> offsetY = new KeyframeChannel<>("subtitle_offset_y", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> anchorX = new KeyframeChannel<>("subtitle_anchor_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> anchorY = new KeyframeChannel<>("subtitle_anchor_y", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> scaleX = new KeyframeChannel<>("subtitle_scale_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> scaleY = new KeyframeChannel<>("subtitle_scale_y", KeyframeFactories.FLOAT);

    public final KeyframeChannel<Color> backgroundColor = new KeyframeChannel<>("subtitle_bg_color", KeyframeFactories.COLOR);
    public final KeyframeChannel<Float> bgOffset = new KeyframeChannel<>("subtitle_bg_offset", KeyframeFactories.FLOAT);

    public final KeyframeChannel<Float> shadowSize = new KeyframeChannel<>("subtitle_shadow_size", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Boolean> shadowOpaqueChannel = new KeyframeChannel<>("subtitle_shadow_opaque", KeyframeFactories.BOOLEAN);

    /** 变换：旋转（度，绕 Z 轴）。 */
    public final KeyframeChannel<Float> rotationChannel = new KeyframeChannel<>("subtitle_rotation", KeyframeFactories.FLOAT);

    public final KeyframeChannel<Integer> lineHeightChannel = new KeyframeChannel<>("subtitle_line_height", KeyframeFactories.INTEGER);
    public final KeyframeChannel<Integer> maxWidthChannel = new KeyframeChannel<>("subtitle_max_width", KeyframeFactories.INTEGER);

    public final KeyframeChannel<Link> imageLink = new KeyframeChannel<>("subtitle_image", KeyframeFactories.LINK);
    public final KeyframeChannel<Boolean> imageRightChannel = new KeyframeChannel<>("subtitle_image_right", KeyframeFactories.BOOLEAN);
    public final KeyframeChannel<Float> imageScaleChannel = new KeyframeChannel<>("subtitle_image_scale", KeyframeFactories.FLOAT);

    public SubtitleGroup(String id) {
        super(id);
        this.add(this.name);
        this.add(this.label);
        this.add(this.textColor);
        this.add(this.textGlow);
        this.add(this.textShadowChannel);
        this.add(this.fontLink);
        this.add(this.fontSizeChannel);
        this.add(this.windowX);
        this.add(this.windowY);
        this.add(this.offsetX);
        this.add(this.offsetY);
        this.add(this.anchorX);
        this.add(this.anchorY);
        this.add(this.scaleX);
        this.add(this.scaleY);
        this.add(this.backgroundColor);
        this.add(this.bgOffset);
        this.add(this.shadowSize);
        this.add(this.shadowOpaqueChannel);
        this.add(this.rotationChannel);
        this.add(this.lineHeightChannel);
        this.add(this.maxWidthChannel);
        this.add(this.imageLink);
        this.add(this.imageRightChannel);
        this.add(this.imageScaleChannel);
    }

    /** 24 条通道是否全部为空（该组从未打点 → 求值时跳过，不产生空 Subtitle）。 */
    public boolean isEmpty() {
        return this.label.isEmpty()
            && this.textColor.isEmpty()
            && this.textGlow.isEmpty()
            && this.textShadowChannel.isEmpty()
            && this.fontLink.isEmpty()
            && this.fontSizeChannel.isEmpty()
            && this.windowX.isEmpty()
            && this.windowY.isEmpty()
            && this.offsetX.isEmpty()
            && this.offsetY.isEmpty()
            && this.anchorX.isEmpty()
            && this.anchorY.isEmpty()
            && this.scaleX.isEmpty()
            && this.scaleY.isEmpty()
            && this.backgroundColor.isEmpty()
            && this.bgOffset.isEmpty()
            && this.shadowSize.isEmpty()
            && this.shadowOpaqueChannel.isEmpty()
            && this.rotationChannel.isEmpty()
            && this.lineHeightChannel.isEmpty()
            && this.maxWidthChannel.isEmpty()
            && this.imageLink.isEmpty()
            && this.imageRightChannel.isEmpty()
            && this.imageScaleChannel.isEmpty();
    }

    @Override
    public KeyframeChannel<String> chLabel() {
        return this.label;
    }

    @Override
    public KeyframeChannel<TextColorFrame> chTextColor() {
        return this.textColor;
    }

    @Override
    public KeyframeChannel<TextGlowFrame> chTextGlow() {
        return this.textGlow;
    }

    @Override
    public KeyframeChannel<Boolean> chTextShadow() {
        return this.textShadowChannel;
    }

    @Override
    public KeyframeChannel<Link> chFont() {
        return this.fontLink;
    }

    @Override
    public KeyframeChannel<Integer> chFontSize() {
        return this.fontSizeChannel;
    }

    @Override
    public KeyframeChannel<Float> chWindowX() {
        return this.windowX;
    }

    @Override
    public KeyframeChannel<Float> chWindowY() {
        return this.windowY;
    }

    @Override
    public KeyframeChannel<Float> chOffsetX() {
        return this.offsetX;
    }

    @Override
    public KeyframeChannel<Float> chOffsetY() {
        return this.offsetY;
    }

    @Override
    public KeyframeChannel<Float> chAnchorX() {
        return this.anchorX;
    }

    @Override
    public KeyframeChannel<Float> chAnchorY() {
        return this.anchorY;
    }

    @Override
    public KeyframeChannel<Float> chScaleX() {
        return this.scaleX;
    }

    @Override
    public KeyframeChannel<Float> chScaleY() {
        return this.scaleY;
    }

    @Override
    public KeyframeChannel<Color> chBackgroundColor() {
        return this.backgroundColor;
    }

    @Override
    public KeyframeChannel<Float> chBackgroundOffset() {
        return this.bgOffset;
    }

    @Override
    public KeyframeChannel<Float> chShadowSize() {
        return this.shadowSize;
    }

    @Override
    public KeyframeChannel<Boolean> chShadowOpaque() {
        return this.shadowOpaqueChannel;
    }

    @Override
    public KeyframeChannel<Float> chRotation() {
        return this.rotationChannel;
    }

    @Override
    public KeyframeChannel<Integer> chLineHeight() {
        return this.lineHeightChannel;
    }

    @Override
    public KeyframeChannel<Integer> chMaxWidth() {
        return this.maxWidthChannel;
    }

    @Override
    public KeyframeChannel<Link> chImage() {
        return this.imageLink;
    }

    @Override
    public KeyframeChannel<Boolean> chImageRight() {
        return this.imageRightChannel;
    }

    @Override
    public KeyframeChannel<Float> chImageScale() {
        return this.imageScaleChannel;
    }
}