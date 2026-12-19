package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.camera.data.Placement;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.Keys;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.clips.UISubtitleClip;
import mchorse.bbs_mod.ui.film.replays.UIReplaysEditor;
import mchorse.bbs_mod.ui.film.utils.keyframes.UIFilmKeyframes;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UISection;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.items.FoldState;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeEditor;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeSheet;
import mchorse.bbs_mod.utils.clips.Clips;
import mchorse.bbs_mod.utils.colors.Color;
import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.clips.MultiSubtitleClip;
import perspective.better_camera_perspective.data.TextColorFrame;
import perspective.better_camera_perspective.data.TextGlowFrame;

import java.util.function.Supplier;

/**
 * 多样字幕（MultiSubtitle）——剪辑 UI 面板。
 *
 * 完整复用 {@link UISubtitleClip} 的 8 个原生字幕面板（文本 / 字体 / 摆放 / 背景 /
 * 阴影 / 变换 / 约束 / 图像），在「文本」面板上方插入「编辑关键帧」入口。
 *
 * 点击入口后，BBS 原生关键帧视图接管：
 *   - 一级 Section：文本 / 字体 / 摆放 / 背景 / 阴影 / 图像；
 *   - 「摆放」下 4 个二级组头：位置 / 偏移 / 锚点 / 缩放；
 *   - 共 22 条叶子轨道；组头只负责折叠，不产生关键帧。
 *
 * 原生 Section + parent/children 折叠由 UIKeyframeDopeSheet 直接支持，无需额外 mixin。
 */
@Environment(EnvType.CLIENT)
public class UIMultiSubtitleClip extends UISubtitleClip {
    private static final int COLOR_TEXT = 0xFFFFB74D;
    private static final int COLOR_FONT = 0xFF64B5F6;
    private static final int COLOR_PLACEMENT = 0xFF81C784;
    private static final int COLOR_BACKGROUND = 0xFFBA68C8;
    private static final int COLOR_SHADOW = 0xFFE57373;
    private static final int COLOR_IMAGE = 0xFF4DD0E1;

    public UIButton edit;
    public UIKeyframeEditor keyframes;

    private FoldState<String> folds;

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
            // 默认只展开「文本」；字体 / 摆放 / 背景 / 阴影 / 图像保持折叠。
            this.folds.set("subtitle_text", true);
        }

        this.keyframes.view.getGraph().clearSelection();
        this.keyframes.view.removeAllSheets();
        this.buildSheets(this.multi());
        this.keyframes.view.getDopeSheet().setExpanded(this.folds);
    }

    private void buildSheets(MultiSubtitleClip clip) {
        Placement placement = (Placement) clip.placement.get();

        /* 1. 文本：剪辑标题 / 文本颜色 / 文字阴影 / 文本发光 */
        UIKeyframeSheet.Section text = section("subtitle_text", UIKeys.CAMERA_PANELS_SUBTITLE_TEXT, COLOR_TEXT);
        addLeaf(text, null, "subtitle_label",
            L10n.lang("bbs.ui.camera.panels.subtitle_clip_title"), clip.label, () -> clip.title.get());
        addLeaf(text, null, "subtitle_text_color",
            L10n.lang("bbs.ui.camera.panels.subtitle_text_color"), clip.textColor,
            () -> TextColorFrame.fromLegacy(clip.color.get()));
        addLeaf(text, null, "subtitle_text_shadow",
            UIKeys.CAMERA_PANELS_SUBTITLE_TEXT_SHADOW, clip.textShadowChannel,
            () -> clip.textShadow.get());
        addLeaf(text, null, "subtitle_text_glow",
            L10n.lang("bbs.ui.camera.panels.subtitle_text_glow"), clip.textGlow,
            () -> TextGlowFrame.defaults());

        /* 2. 字体：字体 / 字号 */
        UIKeyframeSheet.Section font = section("subtitle_font", UIKeys.CAMERA_PANELS_SUBTITLE_FONT, COLOR_FONT);
        addLeaf(font, null, "subtitle_font",
            UIKeys.CAMERA_PANELS_SUBTITLE_FONT, clip.fontLink, () -> clip.font.get());
        addLeaf(font, null, "subtitle_font_size",
            UIKeys.CAMERA_PANELS_SUBTITLE_FONT_SIZE, clip.fontSizeChannel,
            () -> clip.fontSize.get());

        /* 3. 摆放：位置 / 偏移 / 锚点 / 缩放，各自二级展开 X、Y */
        UIKeyframeSheet.Section placementSection = section(
            "subtitle_placement", UIKeys.CAMERA_PANELS_PLACEMENT, COLOR_PLACEMENT
        );

        UIKeyframeSheet groupPos = addGroup(placementSection, "subtitle_group_pos",
            UIKeys.CAMERA_PANELS_PLACEMENT_POSITION);
        addLeaf(placementSection, groupPos, "subtitle_win_x", IKey.constant("X"),
            clip.windowX, () -> placement.windowX);
        addLeaf(placementSection, groupPos, "subtitle_win_y", IKey.constant("Y"),
            clip.windowY, () -> placement.windowY);

        UIKeyframeSheet groupOffset = addGroup(placementSection, "subtitle_group_offset",
            UIKeys.CAMERA_PANELS_PLACEMENT_OFFSET);
        addLeaf(placementSection, groupOffset, "subtitle_offset_x", IKey.constant("X"),
            clip.offsetX, () -> placement.offsetX);
        addLeaf(placementSection, groupOffset, "subtitle_offset_y", IKey.constant("Y"),
            clip.offsetY, () -> placement.offsetY);

        UIKeyframeSheet groupAnchor = addGroup(placementSection, "subtitle_group_anchor",
            UIKeys.CAMERA_PANELS_PLACEMENT_ANCHOR);
        addLeaf(placementSection, groupAnchor, "subtitle_anchor_x", IKey.constant("X"),
            clip.anchorX, () -> placement.anchorX);
        addLeaf(placementSection, groupAnchor, "subtitle_anchor_y", IKey.constant("Y"),
            clip.anchorY, () -> placement.anchorY);

        UIKeyframeSheet groupScale = addGroup(placementSection, "subtitle_group_scale",
            UIKeys.CAMERA_PANELS_PLACEMENT_SCALE);
        addLeaf(placementSection, groupScale, "subtitle_scale_x", IKey.constant("X"),
            clip.scaleX, () -> placement.scaleX);
        addLeaf(placementSection, groupScale, "subtitle_scale_y", IKey.constant("Y"),
            clip.scaleY, () -> placement.scaleY);

        /* 4. 背景：背景颜色 / 背景偏移 */
        UIKeyframeSheet.Section background = section(
            "subtitle_background", UIKeys.CAMERA_PANELS_SUBTITLE_BACKGROUND, COLOR_BACKGROUND
        );
        addLeaf(background, null, "subtitle_bg_color",
            L10n.lang("bbs.ui.camera.panels.subtitle_bg_color"), clip.backgroundColor,
            () -> Color.rgba(clip.background.get()));
        addLeaf(background, null, "subtitle_bg_offset",
            L10n.lang("bbs.ui.camera.panels.subtitle_bg_offset"), clip.bgOffset,
            () -> clip.backgroundOffset.get());

        /* 5. 阴影：阴影距离 / 不透明 */
        UIKeyframeSheet.Section shadow = section(
            "subtitle_shadow", UIKeys.CAMERA_PANELS_SUBTITLE_SHADOW, COLOR_SHADOW
        );
        addLeaf(shadow, null, "subtitle_shadow_size",
            L10n.lang("bbs.ui.camera.panels.subtitle_shadow_size"), clip.shadowSize,
            () -> clip.shadow.get());
        addLeaf(shadow, null, "subtitle_shadow_opaque",
            UIKeys.CAMERA_PANELS_SUBTITLE_OPAQUE, clip.shadowOpaqueChannel,
            () -> clip.shadowOpaque.get());

        /* 6. 图像：图像 / 置于文字右侧 / 图像缩放 */
        UIKeyframeSheet.Section image = section(
            "subtitle_image", UIKeys.CAMERA_PANELS_SUBTITLE_IMAGE, COLOR_IMAGE
        );
        addLeaf(image, null, "subtitle_image",
            UIKeys.CAMERA_PANELS_SUBTITLE_IMAGE, clip.imageLink, () -> clip.image.get());
        addLeaf(image, null, "subtitle_image_right",
            UIKeys.CAMERA_PANELS_SUBTITLE_IMAGE_RIGHT, clip.imageRightChannel,
            () -> clip.imageRight.get());
        addLeaf(image, null, "subtitle_image_scale",
            L10n.lang("bbs.ui.camera.panels.subtitle_image_scale"), clip.imageScaleChannel,
            () -> clip.imageScale.get());
    }

    private UIKeyframeSheet.Section section(String id, IKey title, int color) {
        return new UIKeyframeSheet.Section(id, title, null, color);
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
