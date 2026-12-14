package perspective.better_camera_perspective.client.ui;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector2i;
import org.lwjgl.glfw.GLFW;

import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.UIScrollView;
import mchorse.bbs_mod.ui.framework.elements.context.UIContextMenu;
import mchorse.bbs_mod.ui.framework.elements.input.text.UITextbox;
import mchorse.bbs_mod.ui.framework.elements.utils.FontRenderer;
import mchorse.bbs_mod.ui.framework.elements.utils.UIDraggable;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.ui.utils.Area;
import mchorse.bbs_mod.ui.utils.context.ContextAction;
import mchorse.bbs_mod.utils.Direction;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * V1.8.0-Alpha：预新建剪辑可视化「分组」模式菜单。
 *
 * 与旧三列布局的区别：分组数随已安装插件变化，因此放弃固定三列，
 * 改为「拖动条 + 搜索框 + 固定的可视性设置行 + 纵向分组滚动区」，
 * 每组 16px 组头 + 自适应列宽网格。组头左侧 3px 色条 + 组名同色，
 * 原版三组统一色，外来组按模组取色。
 *
 * 尺寸与位置：顶部拖动条可移动菜单，右下角握把可缩放（列数随宽度自动变化）。
 * 尺寸在当前游戏会话内记忆，位置每次在鼠标处打开。
 */
@Environment(EnvType.CLIENT)
public class BcpGroupedClipMenu extends UIContextMenu {
    public static final int CELL_HEIGHT = 22;
    public static final int CELL_GAP = 4;
    public static final int DEFAULT_CELL_WIDTH = 66;
    public static final int COLUMNS = 3;
    public static final int PADDING = 4;
    public static final int SEARCH_H = 18;
    public static final int HANDLE_H = 18;
    public static final int HEADER_H = 16;
    public static final int GROUP_GAP = 6;
    public static final int SCROLLBAR_W = 6;
    public static final int MAX_CONTENT_H = 236;
    public static final int RESIZE_GRIP = 14;

    public static final int CONTENT_W = COLUMNS * DEFAULT_CELL_WIDTH + (COLUMNS - 1) * CELL_GAP;
    public static final int MENU_W = CONTENT_W + PADDING * 2 + SCROLLBAR_W;
    public static final int MIN_MENU_W = 96;

    /* 会话内记忆用户拖出来的尺寸；位置不记忆，仍跟随鼠标打开 */
    private static int savedWidth = -1;
    private static int savedHeight = -1;
    private static boolean hasCustomSize = false;

    private final List<ClipGroup> groups;
    private final ContextAction utility;
    private final UITextbox search;
    private final UIScrollView scroll;
    private final UIDraggable moveHandle;
    private final UIDraggable resizeHandle;
    private UIElement content;
    private String filter = "";
    private int contentHeight;
    private int maxContentHeight = MAX_CONTENT_H;
    private int menuW = MENU_W;
    private int menuH;
    private int menuX;
    private int menuY;
    private UIContext context;

    public BcpGroupedClipMenu(List<ClipGroup> groups, ContextAction utility) {
        this.groups = groups;
        this.utility = utility;

        this.search = new UITextbox((text) -> {
            this.filter = text == null ? "" : text.trim().toLowerCase();
            this.rebuild(false);
        });
        this.search.placeholder(L10n.lang("bbs.ui.camera.search"));
        this.search.delayedInput();
        this.search.background(true);
        this.search.relative(this);
        this.add(this.search);

        this.scroll = new UIScrollView();
        this.scroll.relative(this).x(0).y(0).w(1.0F).h(1.0F);
        this.add(this.scroll);

        this.moveHandle = new UIDraggable(this::dragMove)
            .reference(() -> new Vector2i(this.area.x, this.area.y))
            .rendering(this::renderMoveHandle);
        this.moveHandle.relative(this);
        this.moveHandle.tooltip(L10n.lang("bbs.ui.camera.group_drag"), Direction.LEFT);
        this.add(this.moveHandle);

        this.resizeHandle = new UIDraggable(this::dragResize)
            .reference(() -> new Vector2i(this.area.w, this.area.h))
            .rendering(this::renderResizeHandle)
            .cursors(GLFW.GLFW_RESIZE_NWSE_CURSOR, GLFW.GLFW_RESIZE_NWSE_CURSOR);
        this.resizeHandle.relative(this);
        this.resizeHandle.tooltip(L10n.lang("bbs.ui.camera.group_resize"), Direction.LEFT);
        this.add(this.resizeHandle);

        this.rebuild(false);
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

    /* ------------------------------------------------------------------ 布局 */

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private int contentWidth() {
        return Math.max(48, this.menuW - PADDING * 2 - SCROLLBAR_W);
    }

    private static int columnsFor(int width) {
        int content = Math.max(48, width - PADDING * 2 - SCROLLBAR_W);
        return Math.max(1, (content + CELL_GAP) / (DEFAULT_CELL_WIDTH + CELL_GAP));
    }

    private int columns() {
        return columnsFor(this.menuW);
    }

    private int cellWidth() {
        int columns = this.columns();
        return Math.max(40, (this.contentWidth() - (columns - 1) * CELL_GAP) / columns);
    }

    private int topOffset() {
        int top = HANDLE_H + PADDING + SEARCH_H + PADDING;
        if (this.utility != null) {
            top += CELL_HEIGHT + PADDING;
        }
        return top;
    }

    private int minHeight() {
        return this.topOffset() + CELL_HEIGHT + PADDING;
    }

    private int autoHeight() {
        return this.topOffset() + Math.min(this.contentHeight, this.maxContentHeight) + PADDING * 3;
    }

    /* ------------------------------------------------------------------ 内容 */

    private void rebuild(boolean keepScroll) {
        double scrolled = keepScroll ? this.scroll.scroll.getScroll() : 0;

        this.scroll.removeAll();
        if (!keepScroll) {
            this.scroll.scroll.setScroll(0);
        }

        this.content = new UIElement();
        int width = this.contentWidth();
        int columns = this.columns();
        int cellWidth = this.cellWidth();
        int y = 0;

        if (this.utility != null) {
            GridActionCell cell = new GridActionCell(this.utility);
            cell.relative(this.content).x(0).y(y).w(width).h(CELL_HEIGHT);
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
            header.relative(this.content).x(0).y(y).w(width).h(HEADER_H);
            this.content.add(header);
            y += HEADER_H + 2;

            for (int i = 0; i < visible.size(); i++) {
                int column = i % columns;
                int row = i / columns;
                GridActionCell cell = new GridActionCell(visible.get(i));
                cell.relative(this.content)
                    .x(column * (cellWidth + CELL_GAP))
                    .y(y + row * CELL_HEIGHT)
                    .w(cellWidth)
                    .h(CELL_HEIGHT);
                this.content.add(cell);
            }
            y += ((visible.size() + columns - 1) / columns) * CELL_HEIGHT + GROUP_GAP;
        }

        if (this.content.getChildren().isEmpty()) {
            UILabel empty = new UILabel(L10n.lang("bbs.ui.camera.no_match"), 0xFFAAAAAA);
            empty.relative(this.content).x(0).y(0).w(width).h(CELL_HEIGHT);
            this.content.add(empty);
            y = CELL_HEIGHT;
        }

        this.contentHeight = y;
        this.content.relative(this.scroll).x(PADDING).y(PADDING).w(width).h(y);
        this.scroll.add(this.content);
        /* 内容用绝对定位添加，ColumnResizer 不会自动算滚动区，这里手动给像素高度 */
        this.scroll.scroll.scrollSize = y + PADDING * 2;
        this.scroll.scroll.setScroll(scrolled);
        this.scroll.scroll.clamp();

        this.applyLayout();
    }

    private void applyLayout() {
        if (this.context == null) {
            return;
        }

        Area overlay = this.context.menu.overlay.area;
        int maxWidth = Math.max(MIN_MENU_W, overlay.w - 10);
        int maxHeight = Math.max(this.minHeight(), overlay.h - 10);

        this.menuW = clamp(this.menuW, MIN_MENU_W, maxWidth);
        if (!hasCustomSize) {
            this.menuH = this.autoHeight();
        }
        this.menuH = clamp(this.menuH, this.minHeight(), maxHeight);
        this.menuX = clamp(this.menuX, overlay.x + 5,
            Math.max(overlay.x + 5, overlay.ex() - this.menuW - 5));
        this.menuY = clamp(this.menuY, overlay.y + 5,
            Math.max(overlay.y + 5, overlay.ey() - this.menuH - 5));

        this.set(this.menuX, this.menuY, this.menuW, this.menuH);

        this.search.x(PADDING).y(HANDLE_H + PADDING).w(this.contentWidth()).h(SEARCH_H);
        this.scroll.x(0).y(this.topOffset()).w(1.0F).h(this.menuH - this.topOffset() - PADDING);
        this.moveHandle.x(0).y(0).w(1.0F).h(HANDLE_H);
        this.resizeHandle.x(1.0F, -RESIZE_GRIP).y(1.0F, -RESIZE_GRIP).wh(RESIZE_GRIP, RESIZE_GRIP);

        this.resize();
        this.scroll.scroll.scrollSize = this.contentHeight + PADDING * 2;
        this.scroll.resize();
        this.bounds(this.context.menu.overlay, 5);
    }

    private void dragMove(UIContext context) {
        if (this.context == null) {
            return;
        }

        Area overlay = this.context.menu.overlay.area;
        int x = clamp(context.mouseX, overlay.x + 5,
            Math.max(overlay.x + 5, overlay.ex() - this.menuW - 5));
        int y = clamp(context.mouseY, overlay.y + 5,
            Math.max(overlay.y + 5, overlay.ey() - this.menuH - 5));

        if (x == this.menuX && y == this.menuY) {
            return;
        }

        this.menuX = x;
        this.menuY = y;
        this.applyLayout();
    }

    private void dragResize(UIContext context) {
        if (this.context == null) {
            return;
        }

        Area overlay = this.context.menu.overlay.area;
        int maxWidth = Math.max(MIN_MENU_W, overlay.w - 10);
        int maxHeight = Math.max(this.minHeight(), overlay.h - 10);
        int width = clamp(context.mouseX, MIN_MENU_W, maxWidth);
        int height = clamp(context.mouseY, this.minHeight(), maxHeight);
        boolean widthChanged = width != this.menuW;

        this.menuW = width;
        this.menuH = height;
        hasCustomSize = true;
        savedWidth = width;
        savedHeight = height;

        if (widthChanged) {
            /* 宽度变化会改变列数与格子宽度，需要重建内容 */
            this.rebuild(true);
        } else {
            this.applyLayout();
        }
    }

    /* ------------------------------------------------------------------ 绘制 */

    private void renderMoveHandle(UIContext context) {
        Area area = this.area;
        boolean hover = area.isInside(context);
        int color = hover ? 0xFFB0BEC5 : 0xFF757575;
        int x = area.x + 6;
        int y = area.y + area.h / 2;

        context.batcher.box(x, y - 4, x + 10, y - 3, color);
        context.batcher.box(x, y - 1, x + 7, y, color);
        context.batcher.box(x, y + 2, x + 4, y + 3, color);

        FontRenderer font = context.batcher.getFont();
        int textY = area.y + (area.h - font.getHeight()) / 2 + 1;
        String title = L10n.lang("bbs.ui.camera.group_title").get();
        context.batcher.text(font.limitToWidth(title, Math.max(0, area.w - 30)), x + 16, textY, color);

        String hint = L10n.lang("bbs.ui.camera.group_hint").get();
        int hintWidth = area.w - 30 - font.getWidth(title) - 12;
        if (hintWidth > 24) {
            String fit = font.limitToWidth(hint, hintWidth);
            context.batcher.text(fit, area.ex() - 6 - font.getWidth(fit), textY, 0xFF7A7A7A);
        }
    }

    private void renderResizeHandle(UIContext context) {
        int color = this.area.isInside(context) ? 0xFFB0BEC5 : 0xFF757575;

        for (int i = 0; i < 4; i++) {
            int x = this.area.ex() - 3 - i * 3;
            int y = this.area.ey() - 3 - i * 3;
            context.batcher.box(x - 2, y - 2, x, y, color);
        }
    }

    /* ------------------------------------------------------------------ 生命周期 */

    @Override
    public boolean isEmpty() {
        return this.groups.isEmpty();
    }

    @Override
    public void setMouse(UIContext context) {
        this.context = context;
        /* 按窗口高度自适应滚动区上限，避免在 GUI 缩放 4 时菜单超出屏幕 */
        int available = context.menu.overlay.area.h - 10
            - (HANDLE_H + PADDING + SEARCH_H + PADDING + CELL_HEIGHT + PADDING) - PADDING - PADDING * 2;
        this.maxContentHeight = Math.max(60, Math.min(MAX_CONTENT_H, available));

        this.menuW = savedWidth > 0 ? savedWidth : MENU_W;
        this.menuH = hasCustomSize && savedHeight > 0 ? savedHeight : 0;
        this.menuX = context.mouseX();
        this.menuY = context.mouseY();

        this.rebuild(false);
        this.applyLayout();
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