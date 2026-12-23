package perspective.better_camera_perspective.client.ui;

import java.util.HashMap;
import java.util.Map;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.factories.UIKeyframeFactory;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * BCP 专用关键帧值 UI 工厂注册表（v1.0）。
 *
 * 与 BBS 的 UIKeyframeFactory.PROPERTIES 静态注册表分离，避免 x/y/z 通道 id
 * 在 BBS 其他模块（ReplayKeyframes / FormProperties 等）中全局污染：
 * 只有「多样追踪」/「多样字幕」剪辑的关键帧编辑器（由 UIKeyframeFactoryMixin 识别）才会查本表。
 */
@Environment(EnvType.CLIENT)
public class BcpKeyframeFactories {
    private static final Map<String, UIKeyframeFactory.IUIKeyframeFactoryFactory> PROPERTIES = new HashMap<>();
    private static boolean registered = false;

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;
        // 帧级位置通道 xd / yd / zd：游动 + 追踪四值帧级编辑
        PROPERTIES.put("xd", (kf, ed) -> new UIXyzKeyframeFactory(kf, ed, 0));
        PROPERTIES.put("yd", (kf, ed) -> new UIXyzKeyframeFactory(kf, ed, 1));
        PROPERTIES.put("zd", (kf, ed) -> new UIXyzKeyframeFactory(kf, ed, 2));
        // 角度关键帧值面板：调试（-360~+360）+ 正式（不限）双值联动编辑
        PROPERTIES.put("yaw", (kf, ed) -> new UIAngleKeyframeFactory(kf, ed));
        PROPERTIES.put("pitch", (kf, ed) -> new UIAngleKeyframeFactory(kf, ed));
        PROPERTIES.put("roll", (kf, ed) -> new UIAngleKeyframeFactory(kf, ed));
        // 相位追踪轴：每帧独立开关 + 朝向跟随强度（V1.6.1-Alpha）
        PROPERTIES.put("phase", (kf, ed) -> new UIPhaseKeyframeFactory(kf, ed));
        // 多样字幕字体轨：LINK 类型但需要字体选择器，而非纹理选择器（V1.8.0-Alpha）
        PROPERTIES.put("subtitle_font", (kf, ed) -> new UIFontLinkKeyframeFactory(kf, ed));
        // 多样字幕文本颜色轨：单色 / 双色渐变（水平 / 垂直）帧值面板（V1.8.1-Alpha）
        PROPERTIES.put("subtitle_text_color", (kf, ed) -> new UITextColorKeyframeFactory(kf, ed));
        // 多样字幕文本发光轨：开关 / 跟随或自定义颜色与渐变 / 发光类型 / 强度 / 范围帧值面板（V1.8.1-Alpha）
        PROPERTIES.put("subtitle_text_glow", (kf, ed) -> new UITextGlowKeyframeFactory(kf, ed));
        // 场景变速：0.0~8.0 数值框 + 快捷倍率（V1.9-Alpha）
        PROPERTIES.put("scene_speed", (kf, ed) -> new UISceneSpeedKeyframeFactory(kf, ed));
    }

    public static UIKeyframeFactory.IUIKeyframeFactoryFactory get(String name) {
        return PROPERTIES.get(name);
    }
}
