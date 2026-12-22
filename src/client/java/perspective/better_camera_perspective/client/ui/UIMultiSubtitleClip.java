package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.camera.data.Placement;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.ui.Keys;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.clips.UISubtitleClip;
import mchorse.bbs_mod.ui.film.replays.UIReplaysEditor;
import mchorse.bbs_mod.ui.film.utils.keyframes.UIFilmKeyframes;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.items.FoldState;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeEditor;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeSheet;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.graphs.UIKeyframeDopeSheet;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIPromptOverlayPanel;
import mchorse.bbs_mod.ui.utils.context.ContextMenuManager;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.MathUtils;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.colors.Colors;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.pose.Transform;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.joml.Vector3f;
import perspective.better_camera_perspective.clips.MultiSubtitleClip;
import perspective.better_camera_perspective.clips.SubtitleChannels;
import perspective.better_camera_perspective.clips.SubtitleGroup;
import perspective.better_camera_perspective.data.TextColorFrame;
import perspective.better_camera_perspective.data.TextGlowFrame;

import java.util.function.Supplier;

/**
 * 多样字幕（MultiSubtitle）——剪辑 UI 面板（V1.8.2-Alpha）。
 *
 * 完整复用 {@link UISubtitleClip} 的 8 个原生字幕面板（文本 / 字体 / 摆放 / 背景 /
 * 阴影 / 变换 / 约束 / 图像），在「文本」面板上方插入「编辑关键帧」入口。
 *
 * 关键帧视图层级（V1.8.2-Alpha）：
 *   - 一级 Section：字幕组名（字幕 1、字幕 2……，id = subtitle_group_{i}）；
 *   - 二级组行：文本 / 字体 / 摆放 / 背景 / 阴影 / 变换 / 约束 / 图像；
 *   - 三级及以下：叶子轨或摆放的 4 个三级子组（位置 / 偏移 / 锚点 / 缩放 → X/Y）；
 *   - 每组 24 条叶子轨道；组行与子组由 GroupChannel 承载，不参与求值与存档；
 *   - 组内轨道 id 统一使用下划线（g0_group_text、g0_subtitle_label…），避免带「/」的
 *     id 被第三方轨道名翻译（Cubed KeyframeLocalizer）当作路径加前缀；
 *   - 每个字幕组使用独立色相（组 0 保留原紫色，其余组按黄金角偏移），组内所有轨道同色；
 *   - 关键帧视图内右键菜单：新建组；在组 Section / 轨道行上右键可重命名组，额外组可删除组。
 */
@Environment(EnvType.CLIENT)
public class UIMultiSubtitleClip extends UISubtitleClip {
    private static final int COLOR_GROUP = 0xFF9575CD;

    /** 黄金角（弧度归一化后的小数部分），用于按组号错开色相，确保任意组颜色互不相同。 */
    private static final float GROUP_HUE_STEP = 0.381966F;

    public UIButton edit;
    public UIKeyframeEditor keyframes;

    private FoldState<String> folds;
    /** 最近一次在轨道树中右键指向/选中的字幕组索引（默认 0；-1 表示没有）。 */
    private int contextGroup = 0;

    public UIMultiSubtitleClip(MultiSubtitleClip clip, IUIClipsDelegate editor) {
        super(clip, editor);
    }

    private MultiSubtitleClip multi() {
        return (MultiSubtitleClip) this.clip;
    }

    @Override
    protected void registerUI() {
        super.registerUI();

        BcpKeyframeFactories.register();

        this.keyframes = new UIKeyframeEditor(consumer -> new UIFilmKeyframes(this.editor, consumer));
        this.keyframes.view.rulerRenderer(context -> UIReplaysEditor.renderRuler(
            context, this.keyframes.view, (UIClipsPanel) this.editor,
            (Clips) this.clip.getParent(), this.clip.tick.get()
        ));
        this.keyframes.view.duration(() -> this.clip.duration.get());
        this.keyframes.setUndoId("multi_subtitle_keyframes");

        this.keyframes.view.context((ContextMenuManager menu) -> {
            if (this.keyframes.view.isEditing()) {
                return; // 单轨（折线图）编辑模式：保持 BBS 的值调整菜单
            }
            menu.action(Icons.ADD, L10n.lang("bcp.subtitle.new_group"), this::newSubtitleGroup);

            int target = this.groupAtCursor();
            if (target >= 0) {
                this.contextGroup = target;
            } else {
                int remembered = BcpSubtitleGroupSelection.get(this.keyframes.view.getDopeSheet());
                if (remembered >= 0) {
                    this.contextGroup = remembered;
                }
            }
            target = this.contextGroup;
            MultiSubtitleClip clip = this.multi();
            if (target >= 0 && target < clip.groupCount()) {
                this.contextGroup = target;
                BcpSubtitleGroupSelection.set(this.keyframes.view.getDopeSheet(), target);
                String targetName = this.displayName(clip, target);
                int group = target;
                menu.action(
                    Icons.EDIT,
                    L10n.lang("bcp.subtitle.rename_group_action").format(new Object[]{ targetName }),
                    () -> this.renameSubtitleGroup(group)
                );
                if (group > 0) {
                    menu.action(
                        Icons.REMOVE,
                        L10n.lang("bcp.subtitle.delete_group_action").format(new Object[]{ targetName }),
                        () -> this.deleteSubtitleGroup(group)
                    );
                }
            }
        });

        this.edit = new UIButton(UIKeys.GENERAL_EDIT, b -> {
            this.editor.embedView(this.keyframes);
            this.keyframes.view.resetView();
            this.keyframes.view.getGraph().clearSelection();
        });
        this.edit.keys().register(Keys.FORMS_EDIT, () -> this.edit.clickItself());
    }

    @Override
    protected void registerPanels() {
        super.registerPanels();

        // 原生「文本」Section 是字幕面板的第一个业务节。UIColor 的父级是 UISection.fields
        // 容器，必须再取一级才是 panels 的直接子 Section；否则 addBefore 找不到目标，
        // 会静默失败并导致整节「关键帧 / 编辑」按钮消失。
        UIElement target = this.color.getParent();
        if (target != null) {
            target = target.getParent();
        }

        UISection keyframesSection = this.section(UIKeys.CAMERA_PANELS_KEYFRAMES, this.edit);
        if (target != null) {
            this.panels.addBefore(target, keyframesSection);
        } else {
            this.panels.add(keyframesSection);
        }
    }

    @Override
    public void fillData() {
        super.fillData();

        if (this.folds == null) {
            this.folds = new FoldState<>(false);
            // 默认只展开「字幕 1」及其「文本」节；其余组 / 节保持折叠
            this.folds.set("subtitle_group_0", true);
            this.folds.set("g0_group_text", true);
        }

        this.rebuildKeyframeSheets();
    }

    private void rebuildKeyframeSheets() {
        this.keyframes.view.getGraph().clearSelection();
        this.keyframes.view.removeAllSheets();
        this.buildSheets(this.multi());
        UIKeyframeDopeSheet dope = this.keyframes.view.getDopeSheet();
        dope.setExpanded(this.folds);
        int count = this.multi().groupCount();
        if (this.contextGroup >= count) {
            this.contextGroup = -1;
        }
        if (BcpSubtitleGroupSelection.get(dope) >= count) {
            BcpSubtitleGroupSelection.set(dope, -1);
        }
    }

    private void newSubtitleGroup() {
        MultiSubtitleClip clip = this.multi();
        int newIndex = clip.groupCount();
        SubtitleGroup group = new SubtitleGroup(String.valueOf(clip.extraGroups.getAll().size()));
        BaseValue.edit(clip.extraGroups, list -> {
            list.add(group);
            list.sync();
        });

        if (this.folds == null) {
            this.folds = new FoldState<>(false);
        }
        this.folds.set("subtitle_group_" + newIndex, true);
        this.folds.set("g" + newIndex + "_group_text", true);
        this.contextGroup = newIndex;
        BcpSubtitleGroupSelection.set(this.keyframes.view.getDopeSheet(), newIndex);
        this.rebuildKeyframeSheets();
    }

    private void deleteSubtitleGroup(int g) {
        MultiSubtitleClip clip = this.multi();
        if (g <= 0 || g >= clip.groupCount()) {
            return;
        }
        if (clip.removeGroup(g)) {
            if (this.contextGroup == g) {
                this.contextGroup = -1;
            } else if (this.contextGroup > g) {
                this.contextGroup--;
            }
            BcpSubtitleGroupSelection.shiftAfterDelete(this.keyframes.view.getDopeSheet(), g);
            this.rebuildKeyframeSheets();
        }
    }

    private void renameSubtitleGroup(int g) {
        MultiSubtitleClip clip = this.multi();
        if (g < 0 || g >= clip.groupCount()) {
            return;
        }
        // 关键帧视图嵌入后，本剪辑面板可能已脱离 UI 树；必须从当前可见视图取得上下文。
        UIContext context = this.keyframes.view.getContext();
        if (context == null) {
            context = this.getContext();
        }
        if (context == null) {
            return;
        }
        String current = clip.groupName(g);
        final int group = g;
        UIPromptOverlayPanel panel = new UIPromptOverlayPanel(
            L10n.lang("bcp.subtitle.rename_group"),
            L10n.lang("bcp.subtitle.rename_group_hint"),
            value -> {
                MultiSubtitleClip target = this.multi();
                if (group >= 0 && group < target.groupCount()) {
                    target.renameGroup(group, value);
                    this.rebuildKeyframeSheets();
                }
            }
        );
        panel.text.setText(current == null ? "" : current);
        UIOverlay.addOverlay(context, panel);
    }

    /** 解析当前鼠标位置所在的字幕组索引（支持 Section 分组标题行与普通轨道行）；无则 -1。 */
    private int groupAtCursor() {
        UIContext context = this.keyframes.view.getContext();
        if (context == null || !this.keyframes.view.area.isInside(context)) {
            return -1;
        }
        UIKeyframeDopeSheet dope = this.keyframes.view.getDopeSheet();
        if (!(dope instanceof BcpDopeSheetHit hit)) {
            return -1;
        }
        return BcpSubtitleGroupSelection.parseGroupId(hit.bcp$sectionIdAt(context.mouseY));
    }

    private String defaultGroupName(int g) {
        return L10n.lang("bcp.subtitle.group_name").format(new Object[]{ String.valueOf(g + 1) }).get();
    }

    /** 客户端显示名：组名非空则用自定义名，否则按当前序号生成「字幕 N」。 */
    private String displayName(MultiSubtitleClip clip, int g) {
        String custom = clip.groupName(g);
        if (custom != null && !custom.isEmpty()) {
            return custom;
        }
        return this.defaultGroupName(g);
    }

    private void buildSheets(MultiSubtitleClip clip) {
        int count = clip.groupCount();
        for (int g = 0; g < count; g++) {
            String name = this.displayName(clip, g);
            String prefix = "g" + g + "_";
            int color = groupColor(COLOR_GROUP, g);
            UIKeyframeSheet.Section sec = new UIKeyframeSheet.Section(
                "subtitle_group_" + g, IKey.constant(name), null, color);
            this.buildGroup(clip, g, prefix, sec, clip.channels(g), this.defaultGroupName(g));
        }
    }

    private void buildGroup(MultiSubtitleClip clip, int g, String prefix,
                            UIKeyframeSheet.Section sec, SubtitleChannels ch, String autoName) {
        boolean first = g == 0;
        Placement placement = (Placement) clip.placement.get();
        Transform staticTransform = (Transform) clip.transform.get();

        /* ── 文本 ── */
        UIKeyframeSheet text = addGroup(sec, prefix + "group_text", UIKeys.CAMERA_PANELS_SUBTITLE_TEXT);
        addLeaf(sec, text, prefix + "subtitle_label", L10n.lang("bbs.ui.camera.panels.subtitle_clip_title"), ch.chLabel(),
            seed(first, () -> clip.title.get(), () -> autoName));
        addLeaf(sec, text, prefix + "subtitle_text_color", L10n.lang("bbs.ui.camera.panels.subtitle_text_color"), ch.chTextColor(),
            seed(first, () -> TextColorFrame.fromLegacy(clip.color.get()), () -> TextColorFrame.fromLegacy(-1)));
        addLeaf(sec, text, prefix + "subtitle_text_shadow", UIKeys.CAMERA_PANELS_SUBTITLE_TEXT_SHADOW, ch.chTextShadow(),
            seed(first, () -> clip.textShadow.get(), () -> true));
        addLeaf(sec, text, prefix + "subtitle_text_glow", L10n.lang("bbs.ui.camera.panels.subtitle_text_glow"), ch.chTextGlow(),
            () -> TextGlowFrame.defaults());

        /* ── 字体 ── */
        UIKeyframeSheet font = addGroup(sec, prefix + "group_font", UIKeys.CAMERA_PANELS_SUBTITLE_FONT);
        addLeaf(sec, font, prefix + "subtitle_font", UIKeys.CAMERA_PANELS_SUBTITLE_FONT, ch.chFont(),
            seed(first, () -> clip.font.get(), () -> null));
        addLeaf(sec, font, prefix + "subtitle_font_size", UIKeys.CAMERA_PANELS_SUBTITLE_FONT_SIZE, ch.chFontSize(),
            seed(first, () -> clip.fontSize.get(), () -> 9));

        /* ── 摆放：4 个三级子组 × X/Y 四级叶子 ── */
        UIKeyframeSheet placementGroup = addGroup(sec, prefix + "group_placement",
            UIKeys.CAMERA_PANELS_PLACEMENT);

        UIKeyframeSheet pos = addGroup(sec, prefix + "subtitle_group_pos",
            UIKeys.CAMERA_PANELS_PLACEMENT_POSITION);
        pos.setParent(placementGroup);
        addLeaf(sec, pos, prefix + "subtitle_win_x", IKey.constant("X"), ch.chWindowX(),
            seed(first, () -> placement.windowX, () -> 0.5F));
        addLeaf(sec, pos, prefix + "subtitle_win_y", IKey.constant("Y"), ch.chWindowY(),
            seed(first, () -> placement.windowY, () -> 0.5F));

        UIKeyframeSheet offset = addGroup(sec, prefix + "subtitle_group_offset",
            UIKeys.CAMERA_PANELS_PLACEMENT_OFFSET);
        offset.setParent(placementGroup);
        addLeaf(sec, offset, prefix + "subtitle_offset_x", IKey.constant("X"), ch.chOffsetX(),
            seed(first, () -> placement.offsetX, () -> 0.0F));
        addLeaf(sec, offset, prefix + "subtitle_offset_y", IKey.constant("Y"), ch.chOffsetY(),
            seed(first, () -> placement.offsetY, () -> 0.0F));

        UIKeyframeSheet anchor = addGroup(sec, prefix + "subtitle_group_anchor",
            UIKeys.CAMERA_PANELS_PLACEMENT_ANCHOR);
        anchor.setParent(placementGroup);
        addLeaf(sec, anchor, prefix + "subtitle_anchor_x", IKey.constant("X"), ch.chAnchorX(),
            seed(first, () -> placement.anchorX, () -> 0.5F));
        addLeaf(sec, anchor, prefix + "subtitle_anchor_y", IKey.constant("Y"), ch.chAnchorY(),
            seed(first, () -> placement.anchorY, () -> 0.5F));

        UIKeyframeSheet scale = addGroup(sec, prefix + "subtitle_group_scale",
            UIKeys.CAMERA_PANELS_PLACEMENT_SCALE);
        scale.setParent(placementGroup);
        addLeaf(sec, scale, prefix + "subtitle_scale_x", IKey.constant("X"), ch.chScaleX(),
            seed(first, () -> placement.scaleX, () -> 20.0F));
        addLeaf(sec, scale, prefix + "subtitle_scale_y", IKey.constant("Y"), ch.chScaleY(),
            seed(first, () -> placement.scaleY, () -> 20.0F));

        /* ── 背景 ── */
        UIKeyframeSheet background = addGroup(sec, prefix + "group_background",
            UIKeys.CAMERA_PANELS_SUBTITLE_BACKGROUND);
        addLeaf(sec, background, prefix + "subtitle_bg_color",
            L10n.lang("bbs.ui.camera.panels.subtitle_bg_color"), ch.chBackgroundColor(),
            seed(first, () -> Color.rgba(clip.background.get()), () -> Color.rgba(0)));
        addLeaf(sec, background, prefix + "subtitle_bg_offset",
            L10n.lang("bbs.ui.camera.panels.subtitle_bg_offset"), ch.chBackgroundOffset(),
            seed(first, () -> clip.backgroundOffset.get(), () -> 2.0F));

        /* ── 阴影 ── */
        UIKeyframeSheet shadow = addGroup(sec, prefix + "group_shadow",
            UIKeys.CAMERA_PANELS_SUBTITLE_SHADOW);
        addLeaf(sec, shadow, prefix + "subtitle_shadow_size",
            L10n.lang("bbs.ui.camera.panels.subtitle_shadow_size"), ch.chShadowSize(),
            seed(first, () -> clip.shadow.get(), () -> 0.0F));
        addLeaf(sec, shadow, prefix + "subtitle_shadow_opaque",
            UIKeys.CAMERA_PANELS_SUBTITLE_OPAQUE, ch.chShadowOpaque(),
            seed(first, () -> clip.shadowOpaque.get(), () -> false));

        /* ── 变换（阴影下、约束上；仅旋转） ── */
        UIKeyframeSheet transform = addGroup(sec, prefix + "group_transform",
            UIKeys.CAMERA_PANELS_SUBTITLE_TRANSFORM);
        addLeaf(sec, transform, prefix + "subtitle_rotation", UIKeys.TRANSFORMS_ROTATE, ch.chRotation(),
            seed(first, () -> MathUtils.toDeg(staticTransform.getEulerRotation(new Vector3f()).z), () -> 0.0F));

        /* ── 约束（变换下、图像上） ── */
        UIKeyframeSheet constraint = addGroup(sec, prefix + "group_constraint",
            UIKeys.CAMERA_PANELS_SUBTITLE_CONSTRAINT);
        addLeaf(sec, constraint, prefix + "subtitle_line_height",
            L10n.lang("bcp.subtitle.line_height"), ch.chLineHeight(),
            seed(first, () -> clip.lineHeight.get(), () -> 12));
        addLeaf(sec, constraint, prefix + "subtitle_max_width",
            UIKeys.CAMERA_PANELS_SUBTITLE_MAX_WIDTH, ch.chMaxWidth(),
            seed(first, () -> clip.maxWidth.get(), () -> 0));

        /* ── 图像 ── */
        UIKeyframeSheet image = addGroup(sec, prefix + "group_image",
            UIKeys.CAMERA_PANELS_SUBTITLE_IMAGE);
        addLeaf(sec, image, prefix + "subtitle_image",
            UIKeys.CAMERA_PANELS_SUBTITLE_IMAGE, ch.chImage(),
            seed(first, () -> clip.image.get(), () -> null));
        addLeaf(sec, image, prefix + "subtitle_image_right",
            UIKeys.CAMERA_PANELS_SUBTITLE_IMAGE_RIGHT, ch.chImageRight(),
            seed(first, () -> clip.imageRight.get(), () -> true));
        addLeaf(sec, image, prefix + "subtitle_image_scale",
            L10n.lang("bbs.ui.camera.panels.subtitle_image_scale"), ch.chImageScale(),
            seed(first, () -> clip.imageScale.get(), () -> 1.0F));
    }

    private static Supplier<Object> seed(boolean first, Supplier<Object> forFirst, Supplier<Object> forExtra) {
        return first ? forFirst : forExtra;
    }

    /** 按组号旋转色相（组 0 保持原色；其余组沿黄金角错开），保证组与组之间轨道颜色不同。 */
    private static int groupColor(int baseColor, int group) {
        if (group <= 0) {
            return baseColor;
        }
        float r = ((baseColor >> 16) & 0xFF) / 255F;
        float g = ((baseColor >> 8) & 0xFF) / 255F;
        float b = (baseColor & 0xFF) / 255F;
        Color hsb = Colors.RGBtoHSV(r, g, b);
        float hue = (hsb.r + group * GROUP_HUE_STEP) % 1F;
        if (hue < 0F) {
            hue += 1F;
        }
        Color out = Colors.HSVtoRGB(hue, hsb.g, hsb.b);
        int cr = Math.max(0, Math.min(255, Math.round(out.r * 255F)));
        int cg = Math.max(0, Math.min(255, Math.round(out.g * 255F)));
        int cb = Math.max(0, Math.min(255, Math.round(out.b * 255F)));
        return (baseColor & 0xFF000000) | (cr << 16) | (cg << 8) | cb;
    }

    private UIKeyframeSheet addGroup(UIKeyframeSheet.Section section, String id, IKey title) {
        UIKeyframeSheet sheet = new UIKeyframeSheet(id, title, section.color(), new GroupChannel(id), null);
        sheet.section = section;
        this.keyframes.view.addSheet(sheet);
        return sheet;
    }

    private void addLeaf(UIKeyframeSheet.Section section, UIKeyframeSheet parent,
                         String id, IKey title, KeyframeChannel<?> channel, Supplier<Object> seed) {
        UIKeyframeSheet sheet = new UIKeyframeSheet(id, title, section.color(), channel, null);
        sheet.section = section;
        if (seed != null) {
            sheet.seed(seed);
        }
        if (parent != null) {
            sheet.setParent(parent);
        }
        this.keyframes.view.addSheet(sheet);
    }
}