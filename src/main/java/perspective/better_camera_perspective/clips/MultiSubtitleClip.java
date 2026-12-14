package perspective.better_camera_perspective.clips;

import mchorse.bbs_mod.camera.clips.misc.Subtitle;
import mchorse.bbs_mod.camera.clips.misc.SubtitleClip;
import mchorse.bbs_mod.camera.data.Placement;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.colors.Colors;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories;

/**
 * 多样字幕（MultiSubtitle）——服务端剪辑类。
 *
 * 继承 {@link SubtitleClip}，完整保留原生字幕的全部静态属性与渲染数据结构，
 * 同时把「文本 / 字体 / 摆放 / 背景 / 阴影 / 图像」拆成 20 条关键帧通道。
 *
 * 求值口径（与用户锁定的剪辑设置一致）：
 *   - 编辑关键帧界面内的轨道数据一旦非空，就在该帧覆盖剪辑属性面板的静态值；
 *   - 通道为空时完全保持原生字幕的静态行为；
 *   - 文本内容轨只覆写渲染缓存 {@link Subtitle#label}，绝不回写 {@code clip.title}，
 *     避免时间轴名称、存档与搜索被逐帧污染。
 */
public class MultiSubtitleClip extends SubtitleClip {
    /* 文本 */
    public final KeyframeChannel<String> label = new KeyframeChannel<>("subtitle_label", KeyframeFactories.STRING);
    public final KeyframeChannel<Color> textColor = new KeyframeChannel<>("subtitle_text_color", KeyframeFactories.COLOR);
    public final KeyframeChannel<Boolean> textShadowChannel = new KeyframeChannel<>("subtitle_text_shadow", KeyframeFactories.BOOLEAN);

    /* 字体 */
    public final KeyframeChannel<Link> fontLink = new KeyframeChannel<>("subtitle_font", KeyframeFactories.LINK);
    public final KeyframeChannel<Integer> fontSizeChannel = new KeyframeChannel<>("subtitle_font_size", KeyframeFactories.INTEGER);

    /* 摆放：位置 / 偏移 / 锚点 / 缩放，各自拆 X、Y 两条标量通道 */
    public final KeyframeChannel<Float> windowX = new KeyframeChannel<>("subtitle_win_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> windowY = new KeyframeChannel<>("subtitle_win_y", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> offsetX = new KeyframeChannel<>("subtitle_offset_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> offsetY = new KeyframeChannel<>("subtitle_offset_y", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> anchorX = new KeyframeChannel<>("subtitle_anchor_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> anchorY = new KeyframeChannel<>("subtitle_anchor_y", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> scaleX = new KeyframeChannel<>("subtitle_scale_x", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Float> scaleY = new KeyframeChannel<>("subtitle_scale_y", KeyframeFactories.FLOAT);

    /* 背景 */
    public final KeyframeChannel<Color> backgroundColor = new KeyframeChannel<>("subtitle_bg_color", KeyframeFactories.COLOR);
    public final KeyframeChannel<Float> bgOffset = new KeyframeChannel<>("subtitle_bg_offset", KeyframeFactories.FLOAT);

    /* 阴影 */
    public final KeyframeChannel<Float> shadowSize = new KeyframeChannel<>("subtitle_shadow_size", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Boolean> shadowOpaqueChannel = new KeyframeChannel<>("subtitle_shadow_opaque", KeyframeFactories.BOOLEAN);

    /* 图像 */
    public final KeyframeChannel<Link> imageLink = new KeyframeChannel<>("subtitle_image", KeyframeFactories.LINK);
    public final KeyframeChannel<Boolean> imageRightChannel = new KeyframeChannel<>("subtitle_image_right", KeyframeFactories.BOOLEAN);
    public final KeyframeChannel<Float> imageScaleChannel = new KeyframeChannel<>("subtitle_image_scale", KeyframeFactories.FLOAT);

    public MultiSubtitleClip() {
        this.add(this.label);
        this.add(this.textColor);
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
        this.add(this.imageLink);
        this.add(this.imageRightChannel);
        this.add(this.imageScaleChannel);
    }

    @Override
    protected void applyClip(ClipContext context, Position position) {
        super.applyClip(context, position);

        Subtitle subtitle = this.getSubtitle();
        float tick = (float) context.relativeTick + context.transition;

        if (!this.label.isEmpty()) {
            String value = this.label.interpolate(tick);
            if (value != null) {
                subtitle.label = value;
            }
        }

        if (!this.textColor.isEmpty()) {
            Color color = this.textColor.interpolate(tick);
            if (color != null) {
                int argb = color.getARGBColor();
                float factor = this.envelope.factorEnabled((Integer) this.duration.get(), tick);
                subtitle.color = Colors.setA(argb, Colors.getA(argb) * factor);
            }
        }

        if (!this.textShadowChannel.isEmpty()) {
            Boolean value = this.textShadowChannel.interpolate(tick);
            if (value != null) {
                subtitle.textShadow = value;
            }
        }

        boolean hasPlacement = !this.windowX.isEmpty() || !this.windowY.isEmpty()
            || !this.offsetX.isEmpty() || !this.offsetY.isEmpty()
            || !this.anchorX.isEmpty() || !this.anchorY.isEmpty()
            || !this.scaleX.isEmpty() || !this.scaleY.isEmpty();
        if (hasPlacement) {
            Placement placement = ((Placement) this.placement.get()).copy();
            if (!this.windowX.isEmpty()) {
                Float value = this.windowX.interpolate(tick);
                if (value != null) placement.windowX = value;
            }
            if (!this.windowY.isEmpty()) {
                Float value = this.windowY.interpolate(tick);
                if (value != null) placement.windowY = value;
            }
            if (!this.offsetX.isEmpty()) {
                Float value = this.offsetX.interpolate(tick);
                if (value != null) placement.offsetX = value;
            }
            if (!this.offsetY.isEmpty()) {
                Float value = this.offsetY.interpolate(tick);
                if (value != null) placement.offsetY = value;
            }
            if (!this.anchorX.isEmpty()) {
                Float value = this.anchorX.interpolate(tick);
                if (value != null) placement.anchorX = value;
            }
            if (!this.anchorY.isEmpty()) {
                Float value = this.anchorY.interpolate(tick);
                if (value != null) placement.anchorY = value;
            }
            if (!this.scaleX.isEmpty()) {
                Float value = this.scaleX.interpolate(tick);
                if (value != null) placement.scaleX = value;
            }
            if (!this.scaleY.isEmpty()) {
                Float value = this.scaleY.interpolate(tick);
                if (value != null) placement.scaleY = value;
            }
            subtitle.placement = placement;
        }

        int background = subtitle.backgroundColor;
        if (!this.backgroundColor.isEmpty()) {
            Color color = this.backgroundColor.interpolate(tick);
            if (color != null) {
                background = color.getARGBColor();
            }
        }

        float backgroundOffset = subtitle.backgroundOffset;
        if (!this.bgOffset.isEmpty()) {
            Float value = this.bgOffset.interpolate(tick);
            if (value != null) {
                backgroundOffset = value;
            }
        }

        float shadow = subtitle.shadow;
        if (!this.shadowSize.isEmpty()) {
            Float value = this.shadowSize.interpolate(tick);
            if (value != null) {
                shadow = value;
            }
        }

        boolean shadowOpaque = subtitle.shadowOpaque;
        if (!this.shadowOpaqueChannel.isEmpty()) {
            Boolean value = this.shadowOpaqueChannel.interpolate(tick);
            if (value != null) {
                shadowOpaque = value;
            }
        }
        subtitle.updateBackground(background, backgroundOffset, shadow, shadowOpaque);

        Link font = subtitle.font;
        if (!this.fontLink.isEmpty()) {
            font = this.fontLink.interpolate(tick);
        }
        int fontSize = subtitle.fontSize;
        if (!this.fontSizeChannel.isEmpty()) {
            Integer value = this.fontSizeChannel.interpolate(tick);
            if (value != null) {
                fontSize = value;
            }
        }
        subtitle.updateFont(font, fontSize);

        Link image = subtitle.image;
        if (!this.imageLink.isEmpty()) {
            image = this.imageLink.interpolate(tick);
        }
        boolean imageRight = subtitle.imageRight;
        if (!this.imageRightChannel.isEmpty()) {
            Boolean value = this.imageRightChannel.interpolate(tick);
            if (value != null) {
                imageRight = value;
            }
        }
        float imageScale = subtitle.imageScale;
        if (!this.imageScaleChannel.isEmpty()) {
            Float value = this.imageScaleChannel.interpolate(tick);
            if (value != null) {
                imageScale = value;
            }
        }
        subtitle.updateImage(image, imageRight, imageScale);
    }

    @Override
    protected Clip create() {
        return new MultiSubtitleClip();
    }
}
