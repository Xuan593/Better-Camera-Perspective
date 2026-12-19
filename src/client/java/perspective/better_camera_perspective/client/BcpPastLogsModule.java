package perspective.better_camera_perspective.client;

import mchorse.bbs_mod.settings.SettingsBuilder;
import mchorse.bbs_mod.settings.ui.UIValueMap;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import perspective.better_camera_perspective.client.ui.BcpLogView;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * V1.5.0：设置页「摄像机编辑设置」新增子设置页「往期日志」。
 * A1.8（V1.8.1-Alpha 特别规划）：内置展示由「.md 原文直出 UITextarea」升级为
 * 「past_logs.bcplog + BcpLogView 块级富文本渲染」。
 *
 *  - {@link #registerValues(SettingsBuilder)}：注册 category「past_logs」+ {@link BcpMarkdownValue}
 *    （在 BcpConflictSettingsModule 的 builder 回调中最先调用，配合 UISettingsOverlayPanelMixin 锁定 1 号位）；
 *  - {@link #register()}：向 UIValueMap 注册渲染 —— 读取打包进 mod 的
 *    「past_logs.bcplog」（生成器 tools/gen_past_logs.py，母本 BBS扩展交付\往期日志.md 不变），
 *    解析为块列表后交给 {@link BcpLogView} 渲染（单层垂直滚动条，只绘制可见行）。
 */
@Environment(EnvType.CLIENT)
public class BcpPastLogsModule {
    public static final String CATEGORY = "past_logs";
    public static final String VALUE_CONTENT = "content";

    /** A1.8：内置展示资源（块级标签 + § 行内样式，UTF-8 无 BOM / LF） */
    private static final String LOG_RESOURCE = "/assets/better_camera_perspective/doc/past_logs.bcplog";

    private static final Logger LOGGER = LoggerFactory.getLogger("better_camera_perspective_client");
    private static boolean valuesRegistered = false;
    private static boolean uiRegistered = false;

    /** 注册子设置页 category + 占位值（在 conflict_features 模块 builder 回调中最先调用） */
    public static void registerValues(SettingsBuilder builder) {
        if (valuesRegistered) return;
        try {
            builder.category(CATEGORY);
            builder.register(new BcpMarkdownValue(VALUE_CONTENT));
            valuesRegistered = true;
        } catch (Exception e) {
            LOGGER.error("[BCP] 子设置页「往期日志」注册失败", e);
        }
    }

    /** 注册 BcpMarkdownValue 的只读渲染（BcpLogView） */
    public static void register() {
        if (uiRegistered) return;
        try {
            UIValueMap.register(BcpMarkdownValue.class, (value, row) -> renderLog(loadLog(), row));
            uiRegistered = true;
        } catch (Exception e) {
            LOGGER.error("[BCP] 子设置页「往期日志」UI 注册失败", e);
        }
    }

    /** 从 mod 资源读取往期日志 .bcplog，解析为块列表（失败时兜底字符串块） */
    private static List<BcpLogView.Block> loadLog() {
        try (InputStream in = BcpPastLogsModule.class.getResourceAsStream(LOG_RESOURCE)) {
            if (in == null) {
                LOGGER.error("[BCP] 未找到往期日志资源 past_logs.bcplog");
                return fallback("（未找到往期日志资源 past_logs.bcplog）");
            }
            String raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            /* Step 1 止血：换行 / BOM 归一化（CRLF 的 \r 会渲染成缺字框） */
            raw = raw.replace("\r\n", "\n").replace('\r', '\n');
            if (raw.startsWith("\uFEFF")) {
                raw = raw.substring(1);
            }
            return parseBlocks(raw);
        } catch (Exception e) {
            LOGGER.error("[BCP] 读取往期日志资源失败", e);
            return fallback("（往期日志读取失败）");
        }
    }

    /** 解析 .bcplog（一行一块；LI 为 LI\t级别\t文本；META 为生成器校验行，不显示） */
    private static List<BcpLogView.Block> parseBlocks(String raw) {
        List<BcpLogView.Block> blocks = new ArrayList<>();
        boolean metaSeen = false;
        for (String line : raw.split("\n", -1)) {
            if (line.isEmpty()) {
                continue;
            }
            int tab = line.indexOf('\t');
            if (tab <= 0) {
                continue;
            }
            String tag = line.substring(0, tab);
            String rest = line.substring(tab + 1);
            switch (tag) {
                case "META": {
                    metaSeen = true;
                    LOGGER.info("[BCP] 往期日志生成物校验行：{}", rest);
                    break;
                }
                case "LI": {
                    int tab2 = rest.indexOf('\t');
                    if (tab2 > 0) {
                        int level = 1;
                        try {
                            level = Integer.parseInt(rest.substring(0, tab2));
                        } catch (NumberFormatException ignored) {
                        }
                        blocks.add(new BcpLogView.Block("LI",
                                Math.max(1, Math.min(3, level)), rest.substring(tab2 + 1)));
                    } else {
                        blocks.add(new BcpLogView.Block("LI", 1, rest));
                    }
                    break;
                }
                case "HR":
                    blocks.add(new BcpLogView.Block("HR", 0, ""));
                    break;
                case "H1":
                case "H2":
                case "H3":
                case "P":
                case "QUOTE":
                case "CODE":
                    blocks.add(new BcpLogView.Block(tag, 0, rest));
                    break;
                default:
                    LOGGER.warn("[BCP] 往期日志生成物含未知块类型：{}", tag);
            }
        }
        if (!metaSeen) {
            LOGGER.warn("[BCP] 往期日志生成物缺少校验行（META），请重新运行 tools/gen_past_logs.py");
        }
        if (blocks.isEmpty()) {
            return fallback("（往期日志内容为空或格式错误）");
        }
        return blocks;
    }

    private static List<BcpLogView.Block> fallback(String message) {
        List<BcpLogView.Block> blocks = new ArrayList<>();
        blocks.add(new BcpLogView.Block("P", 0, message));
        return blocks;
    }

    /** 将块列表渲染为 BcpLogView（只读滚动视图，打开默认在顶部） */
    private static List<UIElement> renderLog(List<BcpLogView.Block> blocks, UIElement row) {
        List<UIElement> els = new ArrayList<>();
        if (blocks.isEmpty()) {
            return els;
        }
        BcpLogView view = new BcpLogView();
        view.setBlocks(blocks);
        view.relative(row).w(1.0F).h(480);
        els.add(view);
        return els;
    }
}
