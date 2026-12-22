package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframes;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIFloatKeyframeFactory;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.clips.TimelineSpeedClip;

/** 速度帧值面板：0.1~8.0 数值框 + 常用倍率快捷按钮。 */
@Environment(EnvType.CLIENT)
public class UISpeedKeyframeFactory extends UIFloatKeyframeFactory {
    public UISpeedKeyframeFactory(Keyframe<Float> keyframe, UIKeyframes editor) {
        super(keyframe, editor);
        this.value.limit(TimelineSpeedClip.MIN_SPEED, TimelineSpeedClip.MAX_SPEED);
        this.value.tooltip(L10n.lang("bcp.speed.name"));

        this.scroll.add(UI.row(2, 0, 0,
            speedButton(0.5F), speedButton(1.0F), speedButton(1.5F)));
        this.scroll.add(UI.row(2, 0, 0,
            speedButton(2.0F), speedButton(4.0F)));
    }

    private UIButton speedButton(float speed) {
        String label = speed == 1.0F ? "1×" : (speed == 0.5F ? "0.5×" : (speed == 1.5F ? "1.5×" : (speed == 2.0F ? "2×" : "4×")));
        return new UIButton(IKey.constant(label), button -> {
            this.setValue(TimelineSpeedClip.clampSpeed(speed));
            this.value.setValue(speed);
        });
    }
}
