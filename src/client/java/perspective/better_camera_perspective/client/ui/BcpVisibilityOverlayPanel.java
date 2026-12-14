package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.BBSMod;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlayPanel;
import mchorse.bbs_mod.ui.utils.UI;
import mchorse.bbs_mod.ui.utils.resizers.layout.GridResizer;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.factory.IFactory;
import perspective.better_camera_perspective.client.ui.BcpGroupedClipMenu.GroupHeader;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.client.BcpClipProcessing;
import perspective.better_camera_perspective.client.BcpPovTrackTranslator;
import perspective.better_camera_perspective.client.BcpVisibility;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.2.1-Alpha → v1.3.2 → V1.5.2-Alpha：「可视性设置」面板（overlay）。
 *
 * 从摄像机编辑器右键添加剪辑菜单中的「可视性设置」项打开。
 * 每个剪辑一行开关；列表固定 3 列网格排列，单元格间距翻倍（8px）。
 * 调整即时生效并写盘；底部「返回」关闭面板。
 *
 * V1.5.2-Alpha 排布模式（由「可视化设置」→「可视化筛选排布」控制）：
 *  - 动态：筛选后列表自动重新排列（可见剪辑排前，隐藏剪辑沉底）—— 原行为；
 *  - 静态：筛选后不重排，被隐藏的剪辑在此界面的布局位置不变。
 *
 * V1.8.0-Alpha：摄像机编辑器的面板改为按来源模组分组
 * （BBS → Cubed → BCP → 其余按短名字母序，来源由 {@link BcpClipOrigin} 自动识别）；
 * 动态 / 静态改为「组内生效」：动态隐藏项沉到本组末尾、重新打开回到原位，静态组内位置不变。
 * POV 等其他编辑器仍走原版平铺 + 全局动态 / 静态逻辑。
 */
@Environment(EnvType.CLIENT)
public class BcpVisibilityOverlayPanel extends UIOverlayPanel {
    /** 固定列数 */
    private static final int COLUMNS = 3;
    /** 网格间距（px），v1.3.2 由 4 翻倍到 8 */
    private static final int GRID_GAP = 8;
    /** 来源组头高度 */
    private static final int HEADER_H = 16;

    private final UIScrollView scroll;
    /** 本面板对应的剪辑工厂（V1.7.20-Alpha：按编辑器分池，不再固定读摄像机工厂） */
    private final IFactory<Clip, ClipFactoryData> factory;
    /** 摄像机编辑器：按来源模组分组；POV 等其他编辑器保持原版平铺 */
    private final boolean grouped;

    public BcpVisibilityOverlayPanel(IFactory<Clip, ClipFactoryData> factory) {
        super(L10n.lang("bbs.ui.camera.visibility_settings"));

        this.factory = factory != null ? factory : BBSMod.getFactoryCameraClips();
        this.grouped = this.factory == BBSMod.getFactoryCameraClips();

        // 剪辑列表（3 列网格 + 可滚动）
        this.scroll = UI.scrollView(4, 6);
        this.scroll.relative(this.content).xy(0, 0).w(1.0F).h(1.0F, -32);
        this.content.add(this.scroll);

        // 返回按钮
        UIButton back = new UIButton(L10n.lang("bbs.ui.camera.panels.back"), b -> this.close());
        back.relative(this.content).x(1.0F, -90).y(1.0F, -26).w(80).h(20);
        this.content.add(back);

        this.rebuild();
    }

    public BcpVisibilityOverlayPanel() {
        this(null);
    }

    /** 重建列表（初始构建 / 筛选调整后自动重排） */
    private void rebuild() {
        double scrolled = this.scroll.scroll.getScroll();

        this.scroll.removeAll();
        if (this.factory == null) {
            this.scroll.resize();
            return;
        }

        if (this.grouped) {
            this.buildGrouped();
        } else {
            this.buildFlat();
        }

        this.scroll.resize();
        this.scroll.scroll.setScroll(scrolled);
        this.scroll.scroll.clamp();
    }

    /* ------------------------------------------------------------------ 摄像机编辑器：按来源模组分组 */

    private void buildGrouped() {
        List<Link> keys = new ArrayList<>(this.factory.getKeys());
        Map<String, VisGroup> map = new LinkedHashMap<>();

        for (Link key : keys) {
            BcpClipOrigin.Origin origin = BcpClipOrigin.of(this.factory, key);
            String id = origin.nativeBbs ? BcpClipOrigin.BBS_ID : "mod:" + origin.modId;
            VisGroup group = map.get(id);
            if (group == null) {
                group = new VisGroup(id, origin);
                map.put(id, group);
            }
            group.keys.add(key);
        }

        List<VisGroup> groups = new ArrayList<>(map.values());
        groups.sort(Comparator
            .comparingInt(VisGroup::rank)
            .thenComparing(g -> g.label, String.CASE_INSENSITIVE_ORDER));

        boolean dynamic = BcpClipProcessing.getVisibilityLayoutMode() != BcpClipProcessing.LAYOUT_STATIC_IDX;

        for (int i = 0; i < groups.size(); i++) {
            VisGroup group = groups.get(i);
            if (dynamic) {
                // 稳定排序：可见项保持原注册顺序，隐藏项沉到本组末尾；重新打开即回到原位
                group.keys.sort((a, b) -> Boolean.compare(
                    BcpVisibility.getVisible(this.factory, b),
                    BcpVisibility.getVisible(this.factory, a)));
            }

            GroupHeader header = new GroupHeader(
                group.label, group.color,
                group.label.equals(group.fullName) ? null : group.fullName);
            header.relative(this.scroll).w(1.0F).h(HEADER_H);
            if (i > 0) {
                UIElement spacer = new UIElement();
                spacer.relative(this.scroll).w(1.0F).h(4);
                this.scroll.add(spacer);
            }
            this.scroll.add(header);

            UIElement grid = new UIElement();
            grid.relative(this.scroll).w(1.0F);
            GridResizer.apply(grid, GRID_GAP).items(COLUMNS);

            for (Link key : group.keys) {
                grid.add(this.createToggle(grid, key));
            }

            this.scroll.add(grid);
        }
    }

    private UIToggle createToggle(UIElement parent, Link key) {
        UIToggle toggle = new UIToggle(
            BcpPovTrackTranslator.localized(UIKeys.C_CLIP.get(key)),
            BcpVisibility.getVisible(this.factory, key),
            t -> {
                BcpVisibility.setVisible(this.factory, key, t.getValue());
                this.rebuild();
            }
        );
        toggle.relative(parent).w(1.0F).h(20);
        return toggle;
    }

    private static final class VisGroup {
        final String id;
        final String label;
        final String fullName;
        final int color;
        final boolean nativeBbs;
        final List<Link> keys = new ArrayList<>();

        VisGroup(String id, BcpClipOrigin.Origin origin) {
            this.id = id;
            this.nativeBbs = origin.nativeBbs;
            this.color = origin.color;
            this.label = origin.nativeBbs ? "BBS" : origin.shortName;
            this.fullName = origin.nativeBbs ? "BBS" : origin.fullName;
        }

        int rank() {
            if (this.nativeBbs) {
                return 0;
            }
            if ("Cubed".equalsIgnoreCase(this.label)) {
                return 1;
            }
            if ("BCP".equalsIgnoreCase(this.label)) {
                return 2;
            }
            return 3;
        }
    }

    /* ------------------------------------------------------------------ POV 等其他编辑器：原版平铺 */

    private void buildFlat() {
        UIElement grid = new UIElement();
        grid.relative(this.scroll).w(1.0F);
        GridResizer.apply(grid, GRID_GAP).items(COLUMNS);

        List<Link> keys = new ArrayList<>(this.factory.getKeys());
        // 静态模式：保留原注册顺序，被隐藏的剪辑布局位置不变（不重排）
        // 动态模式：筛选后自动重排（可见剪辑排前，隐藏剪辑沉底）
        if (BcpClipProcessing.getVisibilityLayoutMode() != BcpClipProcessing.LAYOUT_STATIC_IDX) {
            keys.sort((a, b) -> Boolean.compare(
                BcpVisibility.getVisible(this.factory, b),
                BcpVisibility.getVisible(this.factory, a)));
        }

        for (Link key : keys) {
            grid.add(this.createToggle(grid, key));
        }

        this.scroll.add(grid);
    }
}