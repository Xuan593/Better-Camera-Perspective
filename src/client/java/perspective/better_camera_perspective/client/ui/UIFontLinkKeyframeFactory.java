package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.fonts.FontManager;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframes;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIKeyframeFactory;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIStringOverlayPanel;
import mchorse.bbs_mod.utils.keyframes.Keyframe;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * 多样字幕「字体」轨道的专用关键帧值面板。
 *
 * BBS 原生 LINK 工厂一律弹纹理选择器；字幕字体虽然同样是 Link，但需要列出
 * FontManager 的字体条目。这里保留 UIKeyframeFactory 的 tick / duration /
 * 插值手柄，只把「选择纹理」替换为「选择字体」。
 */
@Environment(EnvType.CLIENT)
public class UIFontLinkKeyframeFactory extends UIKeyframeFactory<Link> {
    public UIFontLinkKeyframeFactory(Keyframe<Link> keyframe, UIKeyframes editor) {
        super(keyframe, editor);

        this.scroll.add(new UIButton(UIKeys.CAMERA_PANELS_SUBTITLE_FONT_PICK, (b) -> {
            UIStringOverlayPanel panel = UIStringOverlayPanel.links(
                UIKeys.CAMERA_PANELS_SUBTITLE_FONT_PICK,
                FontManager.getFontLinks(),
                (link) -> this.editor.getGraph().setValue(link, true, true)
            );
            UIOverlay.addOverlay(this.getContext(), panel.set((Link) this.keyframe.getValue()));
        }));
    }
}
