package perspective.better_camera_perspective.client.ui;

import java.util.ArrayList;
import java.util.List;

import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.context.UIContextMenu;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.context.ContextAction;
import mchorse.bbs_mod.utils.Direction;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * V1.8.0-Alpha：预新建剪辑可视化「分组」模式菜单。
 *
 * 与旧三列布局的区别：分组数随已安装插件变化，因此放弃固定三列，
 * 改为「搜索框 + 固定的可视性设置行 + 纵向分组滚动区」，每组 16px 组头 + 3 列 66×22 网格。
 * 组头左侧 3px 色条 + 组名同色，原版三组统一色，外来组按模组取色。
 */
@Environment(EnvType.CLIENT)
public class BcpGroupedClipMenu extends UIContextMenu {
    public static final int CELL_WIDTH = 66;
    public static final int CELL_HEIGHT = 22;
    public static final int CELL_GAP = 4;
    public static final int COLUMNS = 3;
    public static final int PADDING = 4;
    public static final int SEARCH_H = 18;
    public static final int HEADER_H = 16;
    public static final int GROUP_GAP = 6;
    public static final int SCROLLBAR_W = 6;
    public static final int MAX_CONTENT_H = 236;

    public static final int CONTENT_W = COLUMNS * CELL_WIDTH + (COLUMNS - 1) * CELL_GAP;
    public static final int MENU_W = CONTENT_W + PADDING * 2 + SCROLLBAR_W;

    private final List<ClipGroup> groups;
    private final ContextAction utility;
    private final UITextbox search;
    private final UIScrollView scroll;
    private UIElement content;
    private String filter = "";
    private int contentHeight;
    private int maxContentHeight = MAX_CONTENT_H;
    private UIContext context;

    public BcpGroupedClipMenu(List<ClipGroup> groups, ContextAction utility) {
        this.groups = groups;
        this.utility = utility;

        this.search = new UITextbox((text) -> {
            this.filter = text == null ? "" : text.trim().toLowerCase();
            this.rebuild();
        });
        this.search.placeholder(L10n.lang("bbs.ui.camera.search"));
        this.search.delayedInput();
        this.search.background(true);
        this.search.relative(this).x(PADDING).y(PADDING).w(CONTENT_W).h(SEARCH_H);
        this.add(this.search);

        this.scroll = new UIScrollView();
        this.scroll.relative(this).x(0).y(0).w(1.0F).h(1.0F);
        this.add(this.scroll);

        this.rebuild();
    }

    public static List<ClipGroup> sort(List<ClipGroup> groups) {
        List<ClipGroup> ordered = new ArrayList<>(groups);
        ordered.sort((a, b) -> {
            int rank = Integer.compare(a.rank(), b.rank());
            return rank != 0 ? rank : a.label.compareToIgnoreCase(b.label);
        });

        /* 短名可能撞车（如两个未登记模组都叫 BBS），加序号区分 */
        List<String> used = new ArrayList<>();
        for (ClipGroup group : ordered) {
            String label = group.label;
            int index = 2;
            while (used.contains(label)) {
                label = group.label + " #" + index;
                index++;
            }
            used.add(label);
            if (!label.equals(group.label)) {
                group.rename(label);
            }
        }
        return ordered;
    }

    private void rebuild() {
        this.scroll.removeAll();
        /* 搜索过滤后内容变短，先把滚动位置复位，避免停留在越界偏移 */
        this.scroll.scroll.setScroll(0);

        this.content = new UIElement();
        int y = 0;

        if (this.utility != null) {
            GridActionCell cell = new GridActionCell(this.utility);
            cell.relative(this.content).x(0).y(y).w(CONTENT_W).h(CELL_HEIGHT);
            this.content.add(cell);
            y += CELL_HEIGHT + GROUP_GAP;
        }

        for (ClipGroup group : this.groups) {
            List<ContextAction> visible = new ArrayList<>();
            for (ContextAction action : group.actions) {
                if (this.filter.isEmpty()
                    || (action.label != null && action.label.get().toLowerCase().contains(this.filter))) {
                    visible.add(action);
                }
            }
            if (visible.isEmpty()) {
                continue;
            }

            GroupHeader header = new GroupHeader(group.label, group.color,
                group.label.equals(group.fullName) ? null : group.fullName);
            header.relative(this.content).x(0).y(y).w(CONTENT_W).h(HEADER_H);
            this.content.add(header);
            y += HEADER_H + 2;

            for (int i = 0; i < visible.size(); i++) {
                int column = i % COLUMNS;
                int row = i / COLUMNS;
                GridActionCell cell = new GridActionCell(visible.get(i));
                cell.relative(this.content)
                    .x(column * (CELL_WIDTH + CELL_GAP))
                    .y(y + row * CELL_HEIGHT)
                    .w(CELL_WIDTH)
                    .h(CELL_HEIGHT);
                this.content.add(cell);
            }
            y += ((visible.size() + COLUMNS - 1) / COLUMNS) * CELL_HEIGHT + GROUP_GAP;
        }

        if (this.content.getChildren().isEmpty()) {
            UILabel empty = new UILabel(L10n.lang("bbs.ui.camera.no_match"), 0xFFAAAAAA);
            empty.relative(this.content).x(0).y(0).w(CONTENT_W).h(CELL_HEIGHT);
            this.content.add(empty);
            y = CELL_HEIGHT;
        }

        this.contentHeight = y;
        this.content.relative(this.scroll).x(PADDING).y(PADDING).w(CONTENT_W).h(y);
        this.scroll.add(this.content);
        /* 内容用绝对定位添加，ColumnResizer 不会自动算滚动区，这里手动给像素高度 */
        this.scroll.scroll.scrollSize = y + PADDING * 2;
        this.scroll.resize();

        this.layout();
    }

    private int scrollHeight() {
        return Math.min(this.contentHeight, this.maxContentHeight) + PADDING * 2;
    }

    private int menuHeight() {
        int top = PADDING + SEARCH_H + PADDING;
        if (this.utility != null) {
            top += CELL_HEIGHT + PADDING;
        }
        return top + this.scrollHeight() + PADDING;
    }

    private void layout() {
        int top = PADDING + SEARCH_H + PADDING;
        if (this.utility != null) {
            top += CELL_HEIGHT + PADDING;
        }
        this.scroll.relative(this).x(0).y(top).w(1.0F).h(this.scrollHeight());
        this.scroll.scroll.scrollSize = this.contentHeight + PADDING * 2;

        if (this.context != null) {
            this.set(this.area.x, this.area.y, MENU_W, this.menuHeight());
            this.resize();
            this.scroll.resize();
            this.bounds(this.context.menu.overlay, 5);
        }
    }

    @Override
    public boolean isEmpty() {
        return this.groups.isEmpty();
    }

    @Override
    public void setMouse(UIContext context) {
        this.context = context;
        /* 按窗口高度自适应滚动区上限，避免在 GUI 缩放 4 时菜单超出屏幕 */
        int available = context.menu.overlay.area.h - 10
            - (PADDING + SEARCH_H + PADDING + CELL_HEIGHT + PADDING) - PADDING - PADDING * 2;
        this.maxContentHeight = Math.max(60, Math.min(MAX_CONTENT_H, available));
        this.set(context.mouseX(), context.mouseY(), MENU_W, this.menuHeight());
        this.layout();
        this.bounds(context.menu.overlay, 5);
    }

    /**
     * 组头：左侧 3px 色条 + 组名。组名与色条同色，用于区分来源；原版三组共用同一色。
     */
    public static class GroupHeader extends UIElement {
        private final String label;
        private final int color;
        private final String fullName;

        public GroupHeader(String label, int color, String fullName) {
            this.label = label;
            this.color = color;
            this.fullName = fullName;

            if (fullName != null && !fullName.isEmpty()) {
                this.tooltip(IKey.constant(fullName), Direction.LEFT);
            }
        }

        @Override
        public void render(UIContext context) {
            int x = this.area.x;
            int y = this.area.y;
            int h = this.area.h;
            int fontHeight = context.batcher.getFont().getHeight();

            context.batcher.box(x, y + 3, x + 3, y + h - 3, this.color);
            context.batcher.text(context.batcher.getFont().limitToWidth(this.label, this.area.w - 12),
                x + 8, y + (h - fontHeight) / 2 + 1, this.color);

            super.render(context);
        }
    }
}