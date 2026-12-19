package perspective.better_camera_perspective.clips;

import mchorse.bbs_mod.camera.clips.misc.Subtitle;
import mchorse.bbs_mod.camera.clips.misc.SubtitleClip;
import mchorse.bbs_mod.camera.data.Placement;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.colors.Colors;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import perspective.better_camera_perspective.api.BcpSubtitleAccess;
import perspective.better_camera_perspective.data.TextColorFrame;
import perspective.better_camera_perspective.data.TextColorFrameKeyframeFactory;
import perspective.better_camera_perspective.data.TextGlowFrame;
import perspective.better_camera_perspective.data.TextGlowFrameKeyframeFactory;

/**
 * 多样字幕（MultiSubtitle）——服务端剪辑类。
 *
 * 继承 {@link SubtitleClip}，完整保留原生字幕的全部静态属性与渲染数据结构，
 * 同时把「文本 / 字体 / 摆放 / 背景 / 阴影 / 图像」拆成 22 条关键帧通道。
 *
 * 求值口径（与用户锁定的剪辑设置一致）：
 *   - 编辑关键帧界面内的轨道数据一旦非空，就在该帧覆盖剪辑属性面板的静态值；
 *   - 通道为空时完全保持原生字幕的静态行为；
 *   - 文本内容轨只覆写渲染缓存 {@link Subtitle#label}，绝不回写 {@code clip.title}，
 *     避免时间轴名称、存档与搜索被逐帧污染。
 *
 * V1.8.1-Alpha：
 *   - 「文本颜色」通道由原生 COLOR 值升级为 {@link TextColorFrame}（单色 / 双色渐变 + 方向）；
 *   - 新增「文本发光」通道 {@link TextGlowFrame}（开关 / 跟随或自定义颜色与渐变 / 发光类型 / 强度 / 范围）；
 *   - 旧存档里 type=color 的文本颜色通道在 {@link #fromData(BaseType)} 中自动迁移为单色帧。
 */
public class MultiSubtitleClip extends SubtitleClip {
    private static final Logger LOGGER = LoggerFactory.getLogger("better_camera_perspective");

    /* 文本 */
    public final KeyframeChannel<String> label = new KeyframeChannel<>("subtitle_label", KeyframeFactories.STRING);
    public final KeyframeChannel<TextColorFrame> textColor = new KeyframeChannel<>("subtitle_text_color", TextColorFrameKeyframeFactory.INSTANCE);
    public final KeyframeChannel<TextGlowFrame> textGlow = new KeyframeChannel<>("subtitle_text_glow", TextGlowFrameKeyframeFactory.INSTANCE);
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

        /* V1.8.1-Alpha：文本颜色帧值（单色 / 双色渐变） */
        TextColorFrame textColorFrame = null;
        if (!this.textColor.isEmpty()) {
            textColorFrame = this.textColor.interpolate(tick);
            if (textColorFrame != null) {
                // 单色模式取 single；渐变模式以 grad1 作为字幕整体 alpha 的载体（见规划 5.2.2）
                int argb = textColorFrame.gradient ? textColorFrame.grad1 : textColorFrame.single;
                float factor = this.envelope.factorEnabled((Integer) this.duration.get(), tick);
                subtitle.color = Colors.setA(argb, Colors.getA(argb) * factor);
            }
        }

        /* V1.8.1-Alpha：文本发光帧值 */
        TextGlowFrame glowFrame = null;
        if (!this.textGlow.isEmpty()) {
            glowFrame = this.textGlow.interpolate(tick);
        }

        /* 把渐变 / 发光参数写入 Subtitle 的扩展字段（客户端 mixin 才实现该接口，服务端安全跳过） */
        if (subtitle instanceof BcpSubtitleAccess) {
            BcpSubtitleAccess ext = (BcpSubtitleAccess) subtitle;
            if (textColorFrame != null) {
                ext.bcp$setTextGradient(textColorFrame.gradient, textColorFrame.grad1, textColorFrame.grad2, textColorFrame.vertical);
            } else {
                // 通道为空 / 无有效帧：清掉可能残留的渐变状态，回退原生单色渲染
                ext.bcp$setTextGradient(false, -1, -1, false);
            }
            if (glowFrame != null) {
                ext.bcp$setGlow(glowFrame.enabled, !glowFrame.custom, glowFrame.single, glowFrame.grad1, glowFrame.grad2,
                    glowFrame.gradient, glowFrame.vertical, glowFrame.glowType, glowFrame.intensity, glowFrame.range);
            } else {
                ext.bcp$setGlow(false, true, -1, -1, -1, false, false, TextGlowFrame.TYPE_OUTWARD,
                    TextGlowFrame.DEFAULT_INTENSITY, TextGlowFrame.DEFAULT_RANGE);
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

    /**
     * V1.8.1-Alpha：读档迁移。
     *
     * 旧存档里 {@code subtitle_text_color} 通道的 type 为 {@code "color"}、每帧 value 为单个整数色值。
     * 在交给 BBS 解析前就地把该通道数据改写为新格式（type → bcp_text_color_frame、帧值 → 帧 Map），
     * 这样 {@code super.fromData} 会直接用新工厂建帧，无需二次加载，重新保存即自动写回新格式。
     */
    @Override
    public void fromData(BaseType data) {
        if (data != null && data.isMap()) {
            migrateTextColorChannel(data.asMap());
        }
        super.fromData(data);
    }

    private static void migrateTextColorChannel(MapType root) {
        BaseType rawChannel = root.get("subtitle_text_color");
        if (rawChannel == null || !rawChannel.isMap()) {
            return;
        }
        MapType channel = rawChannel.asMap();
        String type = channel.getString("type", "");
        BaseType rawKeyframes = channel.get("keyframes");
        if (rawKeyframes == null || !rawKeyframes.isList()) {
            return;
        }
        ListType keyframes = rawKeyframes.asList();
        boolean legacyType = "color".equals(type);
        boolean migrated = false;

        for (BaseType entry : keyframes) {
            if (entry == null || !entry.isMap()) {
                continue;
            }
            MapType frame = entry.asMap();
            BaseType value = frame.get("value");
            if (value == null) {
                continue;
            }
            boolean numeric = value.isNumeric();
            boolean oldMapWithColor = value.isMap() && !value.asMap().has("gradient") && !value.asMap().has("single")
                && value.asMap().has("color");
            if (numeric) {
                // 旧版 type=color 的整数帧值（也兼容个别仍写整数的过渡帧）
                int argb = value.asNumeric().intValue();
                frame.put("value", TextColorFrameKeyframeFactory.INSTANCE.toData(TextColorFrame.fromLegacy(argb)));
                migrated = true;
            } else if (oldMapWithColor) {
                // 过渡数据：{color: <int>}
                int argb = value.asMap().getInt("color", TextColorFrame.DEFAULT_COLOR);
                frame.put("value", TextColorFrameKeyframeFactory.INSTANCE.toData(TextColorFrame.fromLegacy(argb)));
                migrated = true;
            }
        }

        if (legacyType) {
            channel.putString("type", TextColorFrameKeyframeFactory.TYPE);
            migrated = true;
        }
        if (migrated) {
            LOGGER.info("[BCP] 多样字幕文本颜色通道已从旧格式迁移为 {}{}",
                TextColorFrameKeyframeFactory.TYPE, legacyType ? "（type=color → 新类型）" : "");
        }
    }

    @Override
    protected Clip create() {
        return new MultiSubtitleClip();
    }
}
