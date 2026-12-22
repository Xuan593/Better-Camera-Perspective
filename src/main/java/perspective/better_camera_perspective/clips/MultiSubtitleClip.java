package perspective.better_camera_perspective.clips;

import mchorse.bbs_mod.camera.clips.misc.Subtitle;
import mchorse.bbs_mod.camera.clips.misc.SubtitleClip;
import mchorse.bbs_mod.camera.data.Placement;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.data.types.BaseType;
import mchorse.bbs_mod.data.types.ListType;
import mchorse.bbs_mod.data.types.MapType;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.utils.MathUtils;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.clips.ClipContext;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.colors.Colors;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories;
import mchorse.bbs_mod.utils.pose.Transform;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import perspective.better_camera_perspective.api.BcpSubtitleAccess;
import perspective.better_camera_perspective.data.TextColorFrame;
import perspective.better_camera_perspective.data.TextColorFrameKeyframeFactory;
import perspective.better_camera_perspective.data.TextGlowFrame;
import perspective.better_camera_perspective.data.TextGlowFrameKeyframeFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 多样字幕（MultiSubtitle）——服务端剪辑类。
 *
 * 继承 {@link SubtitleClip}，完整保留原生字幕的全部静态属性与渲染数据结构，
 * 同时把「文本 / 字体 / 摆放 / 背景 / 阴影 / 变换 / 约束 / 图像」拆成 24 条关键帧通道。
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
 *
 * V1.8.2-Alpha：
 *   - 「约束」回归：新增行高 / 最大宽度两通道（语义同原生 lineHeight / maxWidth）；
 *   - 「变换」回归：新增旋转通道（度，绕 Z 轴，写入每组 Subtitle.transform.rotate.z）；
 *   - 多组字幕：组 0 留在根上，额外组存于 {@link #extraGroups}（{@code subtitle_groups}），
 *     每组 24 条独立通道并按默认值填充后独立求值、追加进字幕列表；
 *   - 「文本发光」新增垂直 / 水平方向角度（-180~180 度）。
 */
public class MultiSubtitleClip extends SubtitleClip implements SubtitleChannels {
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

    /* 变换 + 约束（V1.8.2-Alpha 回归） */
    public final KeyframeChannel<Float> rotationChannel = new KeyframeChannel<>("subtitle_rotation", KeyframeFactories.FLOAT);
    public final KeyframeChannel<Integer> lineHeightChannel = new KeyframeChannel<>("subtitle_line_height", KeyframeFactories.INTEGER);
    public final KeyframeChannel<Integer> maxWidthChannel = new KeyframeChannel<>("subtitle_max_width", KeyframeFactories.INTEGER);

    /* 图像 */
    public final KeyframeChannel<Link> imageLink = new KeyframeChannel<>("subtitle_image", KeyframeFactories.LINK);
    public final KeyframeChannel<Boolean> imageRightChannel = new KeyframeChannel<>("subtitle_image_right", KeyframeFactories.BOOLEAN);
    public final KeyframeChannel<Float> imageScaleChannel = new KeyframeChannel<>("subtitle_image_scale", KeyframeFactories.FLOAT);

    /* 多组字幕：组 0（字幕1）留在根上；组 1+（字幕2、3…）存放在此 */
    public final ValueString rootGroupName = new ValueString("root_group_name", "");
    public final SubtitleGroupList extraGroups = new SubtitleGroupList("subtitle_groups");

    /* 额外组渲染缓存（与 extraGroups 同序、按需增长；不参与序列化） */
    private final List<Subtitle> extraSubtitles = new ArrayList<>();
    private final List<Transform> extraTransforms = new ArrayList<>();
    private final Transform group0Transform = new Transform();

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
        this.add(this.rotationChannel);
        this.add(this.lineHeightChannel);
        this.add(this.maxWidthChannel);
        this.add(this.imageLink);
        this.add(this.imageRightChannel);
        this.add(this.imageScaleChannel);
        this.add(this.rootGroupName);
        this.add(this.extraGroups);
    }

    public int groupCount() {
        return 1 + this.extraGroups.getAllTyped().size();
    }

    /** g==0 → 组 0（this）；g>=1 → extraGroups.get(g-1)。 */
    public SubtitleChannels channels(int g) {
        return g == 0 ? this : this.extraGroups.getAllTyped().get(g - 1);
    }

    /** 组名（存储值）：空字符串表示使用客户端按序号生成的自动名。 */
    public String groupName(int g) {
        if (g == 0) {
            String name = this.rootGroupName.get();
            return name == null ? "" : name;
        }
        if (g < 0 || g > this.extraGroups.getAllTyped().size()) {
            return "";
        }
        String name = this.extraGroups.getAllTyped().get(g - 1).name.get();
        return name == null ? "" : name;
    }

    /** 重命名组（g==0 为字幕1 / 根组；g>=1 为额外组）；名称留空即恢复默认「字幕 N」。 */
    public void renameGroup(int g, String name) {
        if (g < 0 || g >= this.groupCount()) {
            return;
        }
        String clean = name == null ? "" : name.trim();
        if (g == 0) {
            BaseValue.edit(this.rootGroupName, value -> value.set(clean));
        } else {
            SubtitleGroup group = this.extraGroups.getAllTyped().get(g - 1);
            BaseValue.edit(group.name, value -> value.set(clean));
        }
    }

    /**
     * 删除一个额外字幕组（字幕1 / 根组不可删除）。
     * 删除后后续组自然前移并重新按序号生成默认名（例如删除「字幕 2」后再次新建仍为「字幕 2」）。
     */
    public boolean removeGroup(int g) {
        if (g <= 0 || g >= this.groupCount()) {
            return false;
        }
        BaseValue.edit(this.extraGroups, list -> {
            list.getAllTyped().remove(g - 1);
            list.sync();
        });
        return true;
    }

    @Override
    protected void applyClip(ClipContext context, Position position) {
        super.applyClip(context, position);

        float tick = (float) context.relativeTick + context.transition;
        float factor = this.envelope.factorEnabled((Integer) this.duration.get(), tick);

        /* 组 0：静态值已由 super.applyClip 写入 this.subtitle，再用非空通道覆盖 */
        applyChannelOverrides(this, this.getSubtitle(), tick, factor,
            this.group0Transform, (Transform) this.transform.get());

        /* 额外组：默认值写满 → 再用该组非空通道覆盖 → 追加进字幕列表 */
        List<Subtitle> subtitles = getSubtitles(context);
        List<SubtitleGroup> groups = this.extraGroups.getAllTyped();
        this.syncExtraSubtitles(groups.size());

        for (int i = 0; i < groups.size(); i++) {
            SubtitleGroup group = groups.get(i);
            if (group.isEmpty()) {
                continue;
            }
            Subtitle sub = this.extraSubtitles.get(i);
            Transform transform = this.extraTransforms.get(i);
            applyGroupDefaults(sub, transform, factor);
            applyChannelOverrides(group, sub, tick, factor, transform, null);
            subtitles.add(sub);
        }
    }

    private void syncExtraSubtitles(int n) {
        while (this.extraSubtitles.size() < n) {
            this.extraSubtitles.add(new Subtitle());
        }
        while (this.extraTransforms.size() < n) {
            this.extraTransforms.add(new Transform());
        }
    }

    /** 额外组默认值（与 SubtitleClip 字段默认值一致；每帧写满全部字段，避免残留）。 */
    private static void applyGroupDefaults(Subtitle sub, Transform transform, float factor) {
        Placement placement = new Placement(20.0F);
        int color = Colors.setA(-1, Colors.getA(-1) * factor);
        sub.update("", placement, color, true);
        sub.updateBackground(0, 2.0F, 0.0F, false);
        transform.identity();
        sub.updateTransform(transform, factor);
        sub.updateConstraints(12, 0);
        sub.updateFont(null, 9);
        sub.updateImage(null, true, 1.0F);
    }

    /**
     * 把一组通道里的「非空」部分覆盖到已填充默认 / 静态值的 Subtitle 上；空通道跳过。
     *
     * @param rotationTransform 旋转通道的缓存副本（组 0 = group0Transform；额外组 = extraTransforms[i]）
     * @param rotationBase      组 0 的静态变换作为底；额外组传 null（identity 为底）
     */
    private static void applyChannelOverrides(SubtitleChannels ch, Subtitle sub, float tick, float factor,
                                              Transform rotationTransform, Transform rotationBase) {
        if (!ch.chLabel().isEmpty()) {
            String value = ch.chLabel().interpolate(tick);
            if (value != null) {
                sub.label = value;
            }
        }

        /* 文本颜色帧值（单色 / 双色渐变） */
        TextColorFrame textColorFrame = null;
        if (!ch.chTextColor().isEmpty()) {
            textColorFrame = ch.chTextColor().interpolate(tick);
            if (textColorFrame != null) {
                // 单色模式取 single；渐变模式以 grad1 作为字幕整体 alpha 的载体
                int argb = textColorFrame.gradient ? textColorFrame.grad1 : textColorFrame.single;
                sub.color = Colors.setA(argb, Colors.getA(argb) * factor);
            }
        }

        /* 文本发光帧值 */
        TextGlowFrame glowFrame = null;
        if (!ch.chTextGlow().isEmpty()) {
            glowFrame = ch.chTextGlow().interpolate(tick);
        }

        /* 渐变 / 发光扩展字段无论通道是否为空都写一次，避免复用对象残留上一帧状态 */
        if (sub instanceof BcpSubtitleAccess) {
            BcpSubtitleAccess ext = (BcpSubtitleAccess) sub;
            if (textColorFrame != null) {
                ext.bcp$setTextGradient(textColorFrame.gradient, textColorFrame.grad1, textColorFrame.grad2, textColorFrame.vertical);
            } else {
                ext.bcp$setTextGradient(false, -1, -1, false);
            }
            if (glowFrame != null) {
                ext.bcp$setGlow(glowFrame.enabled, !glowFrame.custom, glowFrame.single, glowFrame.grad1, glowFrame.grad2,
                    glowFrame.gradient, glowFrame.vertical, glowFrame.glowType, glowFrame.intensity, glowFrame.range,
                    glowFrame.angleV, glowFrame.angleH);
            } else {
                ext.bcp$setGlow(false, true, -1, -1, -1, false, false, TextGlowFrame.TYPE_OUTWARD,
                    TextGlowFrame.DEFAULT_INTENSITY, TextGlowFrame.DEFAULT_RANGE,
                    TextGlowFrame.DEFAULT_ANGLE, TextGlowFrame.DEFAULT_ANGLE);
            }
        }

        if (!ch.chTextShadow().isEmpty()) {
            Boolean value = ch.chTextShadow().interpolate(tick);
            if (value != null) {
                sub.textShadow = value;
            }
        }

        boolean hasPlacement = !ch.chWindowX().isEmpty() || !ch.chWindowY().isEmpty()
            || !ch.chOffsetX().isEmpty() || !ch.chOffsetY().isEmpty()
            || !ch.chAnchorX().isEmpty() || !ch.chAnchorY().isEmpty()
            || !ch.chScaleX().isEmpty() || !ch.chScaleY().isEmpty();
        if (hasPlacement) {
            Placement placement = sub.placement != null ? sub.placement.copy() : new Placement(20.0F);
            if (!ch.chWindowX().isEmpty()) {
                Float value = ch.chWindowX().interpolate(tick);
                if (value != null) placement.windowX = value;
            }
            if (!ch.chWindowY().isEmpty()) {
                Float value = ch.chWindowY().interpolate(tick);
                if (value != null) placement.windowY = value;
            }
            if (!ch.chOffsetX().isEmpty()) {
                Float value = ch.chOffsetX().interpolate(tick);
                if (value != null) placement.offsetX = value;
            }
            if (!ch.chOffsetY().isEmpty()) {
                Float value = ch.chOffsetY().interpolate(tick);
                if (value != null) placement.offsetY = value;
            }
            if (!ch.chAnchorX().isEmpty()) {
                Float value = ch.chAnchorX().interpolate(tick);
                if (value != null) placement.anchorX = value;
            }
            if (!ch.chAnchorY().isEmpty()) {
                Float value = ch.chAnchorY().interpolate(tick);
                if (value != null) placement.anchorY = value;
            }
            if (!ch.chScaleX().isEmpty()) {
                Float value = ch.chScaleX().interpolate(tick);
                if (value != null) placement.scaleX = value;
            }
            if (!ch.chScaleY().isEmpty()) {
                Float value = ch.chScaleY().interpolate(tick);
                if (value != null) placement.scaleY = value;
            }
            sub.placement = placement;
        }

        int background = sub.backgroundColor;
        if (!ch.chBackgroundColor().isEmpty()) {
            Color color = ch.chBackgroundColor().interpolate(tick);
            if (color != null) {
                background = color.getARGBColor();
            }
        }

        float backgroundOffset = sub.backgroundOffset;
        if (!ch.chBackgroundOffset().isEmpty()) {
            Float value = ch.chBackgroundOffset().interpolate(tick);
            if (value != null) {
                backgroundOffset = value;
            }
        }

        float shadow = sub.shadow;
        if (!ch.chShadowSize().isEmpty()) {
            Float value = ch.chShadowSize().interpolate(tick);
            if (value != null) {
                shadow = value;
            }
        }

        boolean shadowOpaque = sub.shadowOpaque;
        if (!ch.chShadowOpaque().isEmpty()) {
            Boolean value = ch.chShadowOpaque().interpolate(tick);
            if (value != null) {
                shadowOpaque = value;
            }
        }
        sub.updateBackground(background, backgroundOffset, shadow, shadowOpaque);

        Link font = sub.font;
        if (!ch.chFont().isEmpty()) {
            font = ch.chFont().interpolate(tick);
        }
        int fontSize = sub.fontSize;
        if (!ch.chFontSize().isEmpty()) {
            Integer value = ch.chFontSize().interpolate(tick);
            if (value != null) {
                fontSize = value;
            }
        }
        sub.updateFont(font, fontSize);

        /* 变换：仅旋转（度 → 弧度，写入 rotate.z） */
        if (!ch.chRotation().isEmpty()) {
            Float deg = ch.chRotation().interpolate(tick);
            if (deg != null) {
                if (rotationBase != null) {
                    rotationTransform.copy(rotationBase);
                    rotationTransform.setModeEuler();
                } else {
                    rotationTransform.identity();
                }
                rotationTransform.rotate.z = MathUtils.toRad(deg);
                sub.updateTransform(rotationTransform, factor);
            }
        }

        /* 约束：行高 / 最大宽度 */
        int lineHeight = sub.lineHeight;
        if (!ch.chLineHeight().isEmpty()) {
            Integer value = ch.chLineHeight().interpolate(tick);
            if (value != null) {
                lineHeight = value;
            }
        }
        int maxWidth = sub.maxWidth;
        if (!ch.chMaxWidth().isEmpty()) {
            Integer value = ch.chMaxWidth().interpolate(tick);
            if (value != null) {
                maxWidth = value;
            }
        }
        sub.updateConstraints(lineHeight, maxWidth);

        Link image = sub.image;
        if (!ch.chImage().isEmpty()) {
            image = ch.chImage().interpolate(tick);
        }
        boolean imageRight = sub.imageRight;
        if (!ch.chImageRight().isEmpty()) {
            Boolean value = ch.chImageRight().interpolate(tick);
            if (value != null) {
                imageRight = value;
            }
        }
        float imageScale = sub.imageScale;
        if (!ch.chImageScale().isEmpty()) {
            Float value = ch.chImageScale().interpolate(tick);
            if (value != null) {
                imageScale = value;
            }
        }
        sub.updateImage(image, imageRight, imageScale);
    }

    /**
     * 读档迁移（保留 V1.8.1 逻辑）。
     *
     * 旧存档里 {@code subtitle_text_color} 通道的 type 为 {@code "color"}、每帧 value 为单个整数色值。
     * 在交给 BBS 解析前就地把该通道数据改写为新格式（type → bcp_text_color_frame、帧值 → 帧 Map），
     * 这样 {@code super.fromData} 会直接用新工厂建帧，无需二次加载，重新保存即自动写回新格式。
     *
     * V1.8.2：额外组只可能由 V1.8.2+ 写出（均为新格式），无需迁移；读档后清空额外组渲染缓存。
     */
    @Override
    public void fromData(BaseType data) {
        if (data != null && data.isMap()) {
            migrateTextColorChannel(data.asMap());
        }
        super.fromData(data);
        this.extraSubtitles.clear();
        this.extraTransforms.clear();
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
                int argb = value.asNumeric().intValue();
                frame.put("value", TextColorFrameKeyframeFactory.INSTANCE.toData(TextColorFrame.fromLegacy(argb)));
                migrated = true;
            } else if (oldMapWithColor) {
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

    /* ======================================================================
     *  SubtitleChannels：组 0 的 24 条通道访问器
     * ====================================================================== */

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