package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UICirculate;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UIColor;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframes;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIKeyframeFactory;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.data.TextColorFrame;

/**
 * 多样字幕「文本颜色」帧值面板（V1.8.1-Alpha）。
 *
 * <p>选中 {@code subtitle_text_color} 通道的关键帧时显示：</p>
 * <pre>
 *   [渐变 开关]                    ← 是否启用双色渐变
 *   （未渐变）[颜色 拾色器]          ← 单色
 *   （渐变）  渐变1 [拾色器]
 *              渐变2 [拾色器]
 *              方向   [水平 / 垂直]
 * </pre>
 *
 * <p>编辑采用「拷贝 → 修改 → {@code setValue}」的方式写回当前帧（与 BBS 原生工厂一致，
 * 由关键帧图处理自动关键帧 / 撤销），读写之外不触碰其它通道。</p>
 */
@Environment(EnvType.CLIENT)
public class UITextColorKeyframeFactory extends UIKeyframeFactory<TextColorFrame> {
    private static final int COLOR_TEXT = 0xEEEEEE;

    private final UIToggle gradientToggle;
    private final UIColor singleColor;
    private final UIElement grad1Row;
    private final UIElement grad2Row;
    private final UIElement directionRow;
    private final UIColor grad1Color;
    private final UIColor grad2Color;
    private final UICirculate direction;

    private boolean refreshing;

    public UITextColorKeyframeFactory(Keyframe<TextColorFrame> keyframe, UIKeyframes editor) {
        super(keyframe, editor);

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

        this.scroll.add(this.gradientToggle, this.singleColor, this.grad1Row, this.grad2Row, this.directionRow);
        this.refresh();
    }

    /** 当前显示值（自动关键帧跟随播放头时取插值结果，否则取当前帧值）。 */
    private TextColorFrame frame() {
        Object value = null;
        if (this.editor != null && this.editor.getGraph() != null) {
            value = this.getDisplayValue();
        }
        if (!(value instanceof TextColorFrame)) {
            value = this.keyframe.getValue();
        }
        return value instanceof TextColorFrame ? (TextColorFrame) value : TextColorFrame.defaults();
    }

    private void write(TextColorFrame frame) {
        this.setValue(frame);
        this.refresh();
    }

    private void setGradient(boolean gradient) {
        TextColorFrame frame = this.frame().copy();
        frame.gradient = gradient;
        this.write(frame);
    }

    private void setSingle(Integer color) {
        TextColorFrame frame = this.frame().copy();
        frame.single = color;
        this.write(frame);
    }

    private void setGrad1(Integer color) {
        TextColorFrame frame = this.frame().copy();
        frame.grad1 = color;
        this.write(frame);
    }

    private void setGrad2(Integer color) {
        TextColorFrame frame = this.frame().copy();
        frame.grad2 = color;
        this.write(frame);
    }

    private void setVertical(boolean vertical) {
        TextColorFrame frame = this.frame().copy();
        frame.vertical = vertical;
        this.write(frame);
    }

    /** 把当前帧值同步到控件并按「单色 / 渐变」切换显示项。 */
    private void refresh() {
        if (this.refreshing) {
            return;
        }
        this.refreshing = true;
        try {
            TextColorFrame frame = this.frame();
            this.gradientToggle.setValue(frame.gradient);
            this.singleColor.setColor(frame.single);
            this.grad1Color.setColor(frame.grad1);
            this.grad2Color.setColor(frame.grad2);
            this.direction.setValue(frame.vertical ? 1 : 0);

            this.singleColor.setVisible(!frame.gradient);
            this.grad1Row.setVisible(frame.gradient);
            this.grad2Row.setVisible(frame.gradient);
            this.directionRow.setVisible(frame.gradient);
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