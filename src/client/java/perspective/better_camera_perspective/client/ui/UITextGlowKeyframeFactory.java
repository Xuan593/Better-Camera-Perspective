package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframes;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIKeyframeFactory;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.data.TextGlowFrame;

/**
 * 多样字幕「文本发光」帧值面板（V1.8.1-Alpha）。
 *
 * <p>选中 {@code subtitle_text_glow} 通道的关键帧时显示：</p>
 * <pre>
 *   [启用发光 开关]                 ← 整体开关（默认关）
 *   [自定义 开关]                   ← 关 = 跟随文本颜色，开 = 自定义发光色
 *   （跟随） 发光色跟随文本颜色         ← 淡色说明行
 *   （自定义）  [双色渐变 开关]
 *   （自定义·单色）[颜色 拾色器]
 *   （自定义·渐变） 渐变1 [拾色器]
 *                    渐变2 [拾色器]
 *                    方向   [水平渐变 / 垂直渐变]
 *   发光类型 [向外发光 / 向内发光 / 内外都发光]
 *   发光强度 [≥ 0 滑条，不设上限]
 *   发光范围 [0 ~ 30 滑条]
 *   垂直角度（发光） [-180 ~ 180 滑条]
 *   水平角度（发光） [-180 ~ 180 滑条]
 * </pre>
 *
 * <p>可见性规则：跟随 → 仅显示「发光色跟随文本颜色」说明行，隐藏整组发光颜色控件；
 * 自定义为关 → 隐藏「双色渐变」；发光渐变为关 → 隐藏「渐变2」与「方向」。
 * 发光类型 / 强度 / 范围始终显示，便于预先调节。</p>
 */
@Environment(EnvType.CLIENT)
public class UITextGlowKeyframeFactory extends UIKeyframeFactory<TextGlowFrame> {
    private static final int COLOR_TEXT = 0xEEEEEE;
    private static final int COLOR_HINT = 0xFF8A8A8A;

    private final UIToggle enabledToggle;
    private final UIToggle customToggle;
    private final UILabel followHint;
    private final UIToggle gradientToggle;
    private final UIColor singleColor;
    private final UIElement grad1Row;
    private final UIElement grad2Row;
    private final UIElement directionRow;
    private final UIColor grad1Color;
    private final UIColor grad2Color;
    private final UICirculate direction;
    private final UICirculate typeCycle;
    private final UITrackpad intensitySlider;
    private final UITrackpad rangeSlider;
    private final UITrackpad angleVSlider;
    private final UITrackpad angleHSlider;

    private boolean refreshing;

    public UITextGlowKeyframeFactory(Keyframe<TextGlowFrame> keyframe, UIKeyframes editor) {
        super(keyframe, editor);

        this.enabledToggle = new UIToggle(L10n.lang("bbs.ui.camera.panels.subtitle_glow_enable"),
            false, (UIToggle toggle) -> this.setGlowEnabled(toggle.getValue()));
        this.enabledToggle.h(15);

        this.customToggle = new UIToggle(L10n.lang("bbs.ui.camera.panels.subtitle_text_glow_custom"),
            false, (UIToggle toggle) -> this.setCustom(toggle.getValue()));
        this.customToggle.h(15);

        this.followHint = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_text_glow_follow_hint"), COLOR_HINT);
        this.followHint.h(12);

        this.gradientToggle = new UIToggle(L10n.lang("bbs.ui.camera.panels.subtitle_gradient"),
            false, (UIToggle toggle) -> this.setGradient(toggle.getValue()));
        this.gradientToggle.h(15);

        this.singleColor = new UIColor((Integer color) -> this.setSingle(color)).withAlpha();

        UILabel grad1Label = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_gradient_1"), COLOR_TEXT);
        grad1Label.wh(38, 16);
        this.grad1Color = new UIColor((Integer color) -> this.setGrad1(color)).withAlpha();
        this.grad1Row = UI.row(2, 0, 0, grad1Label, this.grad1Color);

        UILabel grad2Label = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_gradient_2"), COLOR_TEXT);
        grad2Label.wh(38, 16);
        this.grad2Color = new UIColor((Integer color) -> this.setGrad2(color)).withAlpha();
        this.grad2Row = UI.row(2, 0, 0, grad2Label, this.grad2Color);

        UILabel directionLabel = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_gradient_direction"), COLOR_TEXT);
        directionLabel.wh(32, 16);
        this.direction = new UICirculate((UICirculate cycle) -> this.setVertical(cycle.getValue() == 1));
        this.direction.addLabel(L10n.lang("bbs.ui.camera.panels.subtitle_gradient_horizontal"));
        this.direction.addLabel(L10n.lang("bbs.ui.camera.panels.subtitle_gradient_vertical"));
        this.directionRow = UI.row(2, 0, 0, directionLabel, this.direction);

        UILabel typeLabel = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_glow_type"), COLOR_TEXT);
        typeLabel.wh(56, 16);
        this.typeCycle = new UICirculate((UICirculate cycle) -> this.setGlowType(cycle.getValue()));
        this.typeCycle.addLabel(L10n.lang("bbs.ui.camera.panels.subtitle_glow_outward"));
        this.typeCycle.addLabel(L10n.lang("bbs.ui.camera.panels.subtitle_glow_inward"));
        this.typeCycle.addLabel(L10n.lang("bbs.ui.camera.panels.subtitle_glow_inward_outward"));
        UIElement typeRow = UI.row(2, 0, 0, typeLabel, this.typeCycle);

        UILabel intensityLabel = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_glow_intensity"), COLOR_TEXT);
        intensityLabel.wh(56, 16);
        this.intensitySlider = new UITrackpad((Double value) -> this.setIntensity(value.floatValue()));
        this.intensitySlider.limit(0.0D); // 仅下限 0，不设上限
        UIElement intensityRow = UI.row(2, 0, 0, intensityLabel, this.intensitySlider);

        UILabel rangeLabel = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_glow_range"), COLOR_TEXT);
        rangeLabel.wh(56, 16);
        this.rangeSlider = new UITrackpad((Double value) -> this.setRange(value.floatValue()));
        this.rangeSlider.limit((double) TextGlowFrame.MIN_RANGE, (double) TextGlowFrame.MAX_RANGE);
        UIElement rangeRow = UI.row(2, 0, 0, rangeLabel, this.rangeSlider);

        UILabel angleVLabel = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_glow_angle_vertical"), COLOR_TEXT);
        angleVLabel.wh(56, 16);
        this.angleVSlider = new UITrackpad((Double value) -> this.setAngleV(value.floatValue()));
        this.angleVSlider.limit((double) TextGlowFrame.MIN_ANGLE, (double) TextGlowFrame.MAX_ANGLE);
        UIElement angleVRow = UI.row(2, 0, 0, angleVLabel, this.angleVSlider);

        UILabel angleHLabel = new UILabel(L10n.lang("bbs.ui.camera.panels.subtitle_glow_angle_horizontal"), COLOR_TEXT);
        angleHLabel.wh(56, 16);
        this.angleHSlider = new UITrackpad((Double value) -> this.setAngleH(value.floatValue()));
        this.angleHSlider.limit((double) TextGlowFrame.MIN_ANGLE, (double) TextGlowFrame.MAX_ANGLE);
        UIElement angleHRow = UI.row(2, 0, 0, angleHLabel, this.angleHSlider);

        this.scroll.add(this.enabledToggle, this.customToggle, this.followHint, this.gradientToggle,
            this.singleColor, this.grad1Row, this.grad2Row, this.directionRow,
            typeRow, intensityRow, rangeRow, angleVRow, angleHRow);
        this.refresh();
    }

    /** 当前显示值（自动关键帧跟随播放头时取插值结果，否则取当前帧值）。 */
    private TextGlowFrame frame() {
        Object value = null;
        if (this.editor != null && this.editor.getGraph() != null) {
            value = this.getDisplayValue();
        }
        if (!(value instanceof TextGlowFrame)) {
            value = this.keyframe.getValue();
        }
        return value instanceof TextGlowFrame ? (TextGlowFrame) value : TextGlowFrame.defaults();
    }

    private void write(TextGlowFrame frame) {
        this.setValue(frame);
        this.refresh();
    }

    private void setGlowEnabled(boolean enabled) {
        TextGlowFrame frame = this.frame().copy();
        frame.enabled = enabled;
        this.write(frame);
    }

    private void setCustom(boolean custom) {
        TextGlowFrame frame = this.frame().copy();
        frame.custom = custom;
        this.write(frame);
    }

    private void setGradient(boolean gradient) {
        TextGlowFrame frame = this.frame().copy();
        frame.gradient = gradient;
        this.write(frame);
    }

    private void setSingle(Integer color) {
        TextGlowFrame frame = this.frame().copy();
        frame.single = color;
        this.write(frame);
    }

    private void setGrad1(Integer color) {
        TextGlowFrame frame = this.frame().copy();
        frame.grad1 = color;
        this.write(frame);
    }

    private void setGrad2(Integer color) {
        TextGlowFrame frame = this.frame().copy();
        frame.grad2 = color;
        this.write(frame);
    }

    private void setVertical(boolean vertical) {
        TextGlowFrame frame = this.frame().copy();
        frame.vertical = vertical;
        this.write(frame);
    }

    private void setGlowType(int type) {
        TextGlowFrame frame = this.frame().copy();
        frame.glowType = TextGlowFrame.clampType(type);
        this.write(frame);
    }

    private void setIntensity(float intensity) {
        TextGlowFrame frame = this.frame().copy();
        frame.intensity = TextGlowFrame.clampIntensity(intensity);
        this.write(frame);
    }

    private void setRange(float range) {
        TextGlowFrame frame = this.frame().copy();
        frame.range = TextGlowFrame.clampRange(range);
        this.write(frame);
    }

    private void setAngleV(float angle) {
        TextGlowFrame frame = this.frame().copy();
        frame.angleV = TextGlowFrame.clampAngle(angle);
        this.write(frame);
    }

    private void setAngleH(float angle) {
        TextGlowFrame frame = this.frame().copy();
        frame.angleH = TextGlowFrame.clampAngle(angle);
        this.write(frame);
    }

    /** 把当前帧值同步到控件，并按「跟随 / 自定义 / 渐变」切换显示项。 */
    private void refresh() {
        if (this.refreshing) {
            return;
        }
        this.refreshing = true;
        try {
            TextGlowFrame frame = this.frame();

            this.enabledToggle.setValue(frame.enabled);
            this.customToggle.setValue(frame.custom);
            this.gradientToggle.setValue(frame.gradient);
            this.singleColor.setColor(frame.single);
            this.grad1Color.setColor(frame.grad1);
            this.grad2Color.setColor(frame.grad2);
            this.direction.setValue(frame.vertical ? 1 : 0);
            this.typeCycle.setValue(frame.glowType);
            this.intensitySlider.setValue(frame.intensity);
            this.rangeSlider.setValue(frame.range);
            this.angleVSlider.setValue(frame.angleV);
            this.angleHSlider.setValue(frame.angleH);

            boolean custom = frame.custom;
            boolean gradient = custom && frame.gradient;

            this.followHint.setVisible(!custom);
            this.gradientToggle.setVisible(custom);
            this.singleColor.setVisible(custom && !frame.gradient);
            this.grad1Row.setVisible(gradient);
            this.grad2Row.setVisible(gradient);
            this.directionRow.setVisible(gradient);
        } finally {
            this.refreshing = false;
        }
    }

    @Override
    public void update() {
        super.update();
        this.refresh();
    }
}