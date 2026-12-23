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
import perspective.better_camera_perspective.clips.SceneSpeedClip;

/** 「场景变速」帧值面板：0.0~8.0 数值框 + 常用倍率快捷按钮。 */
@Environment(EnvType.CLIENT)
public class UISceneSpeedKeyframeFactory extends UIFloatKeyframeFactory {
    public UISceneSpeedKeyframeFactory(Keyframe<Float> keyframe, UIKeyframes editor) {
        super(keyframe, editor);
        this.value.limit(SceneSpeedClip.MIN_SPEED, SceneSpeedClip.MAX_SPEED);
        this.value.tooltip(L10n.lang("bcp.scene_speed.channel"));

        this.scroll.add(UI.row(2, 0, 0,
            speedButton(0.0F), speedButton(0.25F), speedButton(0.5F), speedButton(1.0F)));
        this.scroll.add(UI.row(2, 0, 0,
            speedButton(1.5F), speedButton(2.0F), speedButton(4.0F), speedButton(8.0F)));
    }

    private UIButton speedButton(float speed) {
        return new UIButton(IKey.constant(formatSpeed(speed)), button -> {
            this.setValue(SceneSpeedClip.clampSpeed(speed));
            this.value.setValue(speed);
        });
    }

    private static String formatSpeed(float speed) {
        if (speed == Math.rint(speed)) {
            return (int) speed + "×";
        }
        return speed + "×";
    }
}