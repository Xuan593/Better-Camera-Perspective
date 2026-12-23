package perspective.better_camera_perspective.client;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.client.events.RegisterClientSettingsEvent;
import mchorse.bbs_mod.api.client.events.RegisterClipPanelsEvent;
import mchorse.bbs_mod.api.client.events.RegisterL10nEvent;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.factory.MapFactory;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import perspective.better_camera_perspective.BBSAddonEntry;
import perspective.better_camera_perspective.client.clips.MultiTrackerClientClip;
import perspective.better_camera_perspective.clips.MultiSubtitleClip;
import perspective.better_camera_perspective.clips.SceneSpeedClip;
import perspective.better_camera_perspective.client.ui.UIMultiSubtitleClip;
import perspective.better_camera_perspective.client.ui.UIMultiTrackerClip;
import perspective.better_camera_perspective.client.ui.UISceneSpeedClip;

/**
 * BBS 附加包客户端入口（fabric.mod.json 的 "bbs-client-addon" 字段）。
 *
 * RegisterClipPanelsEvent 由 BBSModClient 在初始化时 post（此时 BBS 工厂必然已创建）：
 *   1. 用相同 Link id 注册客户端剪辑类（多样追踪用 MultiTrackerClientClip 覆盖，多样字幕直接用 MultiSubtitleClip）；
 *   2. 注册对应剪辑的 UI 面板（按运行时剪辑类匹配）。
 *
 * RegisterL10nEvent：注册本 mod 的语言文件（剪辑显示名「多样追踪」「多样字幕」）。
 */
@Environment(EnvType.CLIENT)
public class BBSClientAddonEntry implements BBSAddonMod {
    private static final Logger LOGGER = LoggerFactory.getLogger("better_camera_perspective_client");
    private static L10n registeredL10n;

    @Subscribe
    public void onRegisterClipPanels(RegisterClipPanelsEvent event) {
        try {
            MapFactory<Clip, ClipFactoryData> factory = BBSMod.getFactoryCameraClips();
            if (factory == null) {
                LOGGER.warn("[BCP] 相机剪辑工厂为空，无法注册客户端剪辑类");
            } else {
                factory.register(
                    Link.bbs(BBSAddonEntry.MULTI_TRACKER_ID),
                    MultiTrackerClientClip.class,
                    new ClipFactoryData(Icons.USER, 0xFFB74D)
                );
                LOGGER.info("[BCP] 「多样追踪」客户端剪辑类 (MultiTrackerClientClip) 注册成功");
            }

            event.register(MultiTrackerClientClip.class, UIMultiTrackerClip::new);
            LOGGER.info("[BCP] 「多样追踪」UI 面板 (UIMultiTrackerClip) 注册成功");

            if (factory != null) {
                factory.register(
                    Link.bbs(BBSAddonEntry.MULTI_SUBTITLE_ID),
                    MultiSubtitleClip.class,
                    new ClipFactoryData(Icons.FONT, 0xFF4DD0E1)
                );
                LOGGER.info("[BCP] 「多样字幕」客户端剪辑类 (MultiSubtitleClip) 注册成功");
            }

            event.register(MultiSubtitleClip.class, UIMultiSubtitleClip::new);
            LOGGER.info("[BCP] 「多样字幕」UI 面板 (UIMultiSubtitleClip) 注册成功");

            if (factory != null) {
                factory.register(
                    Link.bbs(BBSAddonEntry.SCENE_SPEED_ID),
                    SceneSpeedClip.class,
                    new ClipFactoryData(Icons.STOPWATCH, BBSAddonEntry.SCENE_SPEED_COLOR)
                );
                LOGGER.info("[BCP] 「场景变速」客户端剪辑类 (SceneSpeedClip) 注册成功");
            }

            event.register(SceneSpeedClip.class, UISceneSpeedClip::new);
            LOGGER.info("[BCP] 「场景变速」UI 面板 (UISceneSpeedClip) 注册成功");
        } catch (Exception e) {
            LOGGER.error("[BCP] 客户端剪辑 / UI 面板注册失败", e);
        }
    }

    @Subscribe
    public void onRegisterSettings(RegisterClientSettingsEvent event) {
        try {
            BcpModeValueUi.register();
            BcpPastLogsModule.register();
            BcpConflictSettingsModule.register(event);
            detectAddons();
        } catch (Exception e) {
            LOGGER.error("[BCP] 设置页注册异常", e);
        }
    }

    @Subscribe
    public void onRegisterL10n(RegisterL10nEvent event) {
        if (event.l10n != null && registeredL10n != event.l10n) {
            registeredL10n = event.l10n;
            event.l10n.registerOne(lang -> Link.assets("better_camera_perspective/strings/" + lang + ".json"));
            try {
                event.l10n.reload();
                LOGGER.info("[BCP] 多样追踪语言文件注册并加载成功");
            } catch (RuntimeException e) {
                LOGGER.error("[BCP] 多样追踪语言文件加载失败", e);
            }
        }
    }

    /**
     * V1.7.3-Alpha：检测已安装的 BBS 附加插件，预防剪辑/轨道冲突。
     */
    private static void detectAddons() {
        FabricLoader loader = FabricLoader.getInstance();
        if (loader.isModLoaded("bbs_pov")) {
            LOGGER.info("[BCP] 检测到 BBS-POV 插件（Glaxium POV），剪辑与轨道已做兼容");
        }
        if (loader.isModLoaded("bbslezy")) {
            LOGGER.info("[BCP] 检测到 bbs-lezy 插件，剪辑与轨道已做兼容");
        }
        if (loader.isModLoaded("bbsplusplus")) {
            LOGGER.info("[BCP] 检测到 BBS-Cubed 插件（bbsplusplus），剪辑与轨道已做兼容");
        }
    }
}
