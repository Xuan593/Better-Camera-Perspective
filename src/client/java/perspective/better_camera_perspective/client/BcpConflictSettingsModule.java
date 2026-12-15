package perspective.better_camera_perspective.client;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.api.client.events.RegisterClientSettingsEvent;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;

/** BBS 设置页「摄像机编辑设置」模块，注册剪辑处理开关 */
@Environment(EnvType.CLIENT)
public class BcpConflictSettingsModule {
    public static final String MODULE_ID = "conflict_features";

    private static final Logger LOGGER = LoggerFactory.getLogger("better_camera_perspective_client");

    public static void register(RegisterClientSettingsEvent event) {
        try {
            BBSMod.setupConfig(
                Icons.FRUSTUM,
                MODULE_ID,
                new File(BBSMod.getSettingsFolder(), MODULE_ID + ".json"),
                (builder) -> {
                    // 1号位：往期日志
                    BcpPastLogsModule.registerValues(builder);
                    // 2号位：功能冲突检测
                    BcpConflictDetection.registerValues(builder);
                    // 3号位：可视化设置
                    BcpClipProcessing.registerValues(builder);
                    // 4号位：关键帧处理设置
                    BcpKeyframeProcessing.registerValues(builder);
                }
            );
            /* 配置读盘已完成，此时再强制隐藏设置项为 [自适应]，避免被旧配置里的 default 覆盖 */
            BcpClipProcessing.forceAdaptiveButtonSize();
        } catch (Exception e) {
            LOGGER.error("[BCP] 设置页「摄像机编辑设置」注册失败", e);
        }
    }
}
