package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.BBSSettings;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.utils.Batcher2D;
import mchorse.bbs_mod.ui.framework.elements.utils.FontRenderer;
import mchorse.bbs_mod.ui.utils.Scroll;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A1.8（V1.8.1-Alpha 特别规划 · 方案 3）：往期日志只读富文本视图。
 *
 * 解析 {@code past_logs.bcplog}（块级标签 + § 行内样式，由 tools/gen_past_logs.py 生成），
 * 按块类型样式表布局折行（H1 大标题 / H2 金色版本块 / H3 小节 / 正文 / 条目悬挂缩进 /
 * 引用灰条 / 代码块 / 分隔线），每帧只绘制可见行；单层垂直滚动条；不处理输入与焦点。
 * 几何与装饰由本类负责，颜色 / 粗体等行内样式全部由生成物内嵌的 § 格式码承担。
 */
@Environment(EnvType.CLIENT)
public class BcpLogView extends UIElement {
    /** 内容区四边留白（横轴不计入折行宽度） */
    public static final int PAD_LEFT = 8;
    public static final int PAD_TOP = 6;
    public static final int PAD_RIGHT = 10;
    public static final int PAD_BOTTOM = 6;

    private static final int GOLD = 0xFFFFAA00;
    private static final int TINT_GOLD = 0x22FFAA00;
    private static final int BAR_GRAY = 0x88AAAAAA;
    private static final int CODE_BG = 0x16000000;
    private static final int HR_COLOR = 0x66FFFFFF;
    private static final int BODY_COLOR = 0xFFF2F2F2;
    private static final int BODY_COLOR_LIGHT = 0xFF404040;

    private final Scroll vertical = new Scroll(this.area);
    private List<Block> blocks = Collections.emptyList();
    private List<Line> lines = Collections.emptyList();
    private List<Deco> decos = Collections.emptyList();
    private int layoutWidth = -1;

    public BcpLogView() {
        this.vertical.cancelScrollEdge = true;
        this.vertical.scrollSpeed = 20;
    }

    /** .bcplog 数据块（一行一块） */
    public static final class Block {
        public final String type;
        public final int level;
        public final String text;

        public Block(String type, int level, String text) {
            this.type = type;
            this.level = level;
            this.text = text;
        }
    }

    public void setBlocks(List<Block> blocks) {
        this.blocks = blocks == null ? Collections.emptyList() : blocks;
        this.layoutWidth = -1;
        if (this.area.w > 0) {
            this.relayout();
        }
    }

    @Override
    public void resize() {
        super.resize();
        if (this.area.w > 0 && this.area.w != this.layoutWidth) {
            this.layoutWidth = this.area.w;
            this.relayout();
        }
        this.vertical.clamp();
    }

    /** 已折行的一行文本（内容区相对坐标；§ 样式码内嵌在 text 中） */
    private static final class Line {
        final String text;
        final int x;
        final int y;
        final int h;
        final boolean bodyColor;

        Line(String text, int x, int y, int h, boolean bodyColor) {
            this.text = text;
            this.x = x;
            this.y = y;
            this.h = h;
            this.bodyColor = bodyColor;
        }
    }

    /** 块级装饰：H2 竖条 / 底纹、QUOTE 竖条、CODE 背景、HR 线、LI 圆点 */
    private static final class Deco {
        static final int BAR = 0;
        static final int TINT = 1;
        static final int BG = 2;
        static final int LINE = 3;
        static final int BULLET = 4;

        final int kind;
        final int x;
        final int y;
        final int w;
        final int h;
        final int color;
        final String text;

        Deco(int kind, int x, int y, int w, int h, int color, String text) {
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.color = color;
            this.text = text;
        }
    }

    private FontRenderer font() {
        return Batcher2D.getDefaultTextRenderer();
    }

    private void relayout() {
        this.lines = new ArrayList<>();
        this.decos = new ArrayList<>();
        if (this.blocks.isEmpty()) {
            this.vertical.scrollSize = PAD_TOP + PAD_BOTTOM;
            this.vertical.clamp();
            return;
        }
        FontRenderer font = this.font();
        int innerW = Math.max(24, this.area.w - PAD_LEFT - PAD_RIGHT);
        int y = 0;
        for (Block block : this.blocks) {
            switch (block.type) {
                case "H1" -> y = this.layoutH1(font, innerW, y, block);
                case "H2" -> y = this.layoutH2(font, innerW, y, block);
                case "H3" -> y = this.layoutText(font, innerW, y, block, 2, 8, 2, 15, false);
                case "P" -> y = this.layoutText(font, innerW, y, block, 0, 4, 4, 16, true);
                case "LI" -> y = this.layoutLi(font, innerW, y, block);
                case "QUOTE" -> y = this.layoutQuote(font, innerW, y, block);
                case "CODE" -> y = this.layoutCode(font, innerW, y, block);
                case "HR" -> y = this.layoutHr(innerW, y);
                default -> y = this.layoutText(font, innerW, y, block, 0, 4, 4, 16, true);
            }
        }
        this.vertical.scrollSize = y + PAD_TOP + PAD_BOTTOM;
        this.vertical.clamp();
    }

    /** 大标题：白 + 粗体，底部 1px 金色分隔线，下间距 10 */
    private int layoutH1(FontRenderer font, int innerW, int y, Block block) {
        y = this.layoutText(font, innerW, y, block, 0, 8, 0, 18, false);
        this.decos.add(new Deco(Deco.LINE, 2, y, innerW - 4, 1, GOLD, null));
        return y + 1 + 10;
    }

    /** 版本块：左侧 3px 金色竖条 + 行底淡金底纹，上间距 12 / 下间距 4 */
    private int layoutH2(FontRenderer font, int innerW, int y, Block block) {
        y += 12;
        int start = y;
        List<String> wrapped = font.wrap(block.text, Math.max(10, innerW - 6 - 4));
        if (wrapped.isEmpty()) {
            wrapped = List.of("");
        }
        for (String s : wrapped) {
            this.lines.add(new Line(s, 6, y, 16, false));
            y += 16;
        }
        int h = y - start;
        this.decos.add(new Deco(Deco.BAR, 2, start, 3, h, GOLD, null));
        this.decos.add(new Deco(Deco.TINT, 5, start, innerW - 5, h, TINT_GOLD, null));
        return y + 4;
    }

    /** 通用文本块：折行 + 上下间距 */
    private int layoutText(FontRenderer font, int innerW, int y, Block block, int x,
                           int topGap, int bottomGap, int lineHeight, boolean bodyColor) {
        y += topGap;
        List<String> wrapped = font.wrap(block.text, Math.max(10, innerW - x - 4));
        if (wrapped.isEmpty()) {
            wrapped = List.of("");
        }
        for (String s : wrapped) {
            this.lines.add(new Line(s, x, y, lineHeight, bodyColor));
            y += lineHeight;
        }
        return y + bottomGap;
    }

    /** 列表条目：金色圆点（二级起灰色），缩进 12×级别，悬挂缩进 12，条目间距 2 */
    private int layoutLi(FontRenderer font, int innerW, int y, Block block) {
        int indent = Math.max(0, Math.min(2, block.level - 1)) * 12;
        int x = indent + 12;
        List<String> wrapped = font.wrap(block.text, Math.max(10, innerW - x - 4));
        if (wrapped.isEmpty()) {
            wrapped = List.of("");
        }
        int start = y;
        for (String s : wrapped) {
            this.lines.add(new Line(s, x, y, 16, true));
            y += 16;
        }
        this.decos.add(new Deco(Deco.BULLET, indent + 1, start, 0, 0, 0,
                block.level <= 1 ? "§6•§r" : "§7•§r"));
        return y + 2;
    }

    /** 引用：左侧 2px 灰色竖条，内边距 7，行高 15 */
    private int layoutQuote(FontRenderer font, int innerW, int y, Block block) {
        y += 2;
        int start = y;
        List<String> wrapped = font.wrap(block.text, Math.max(10, innerW - 9 - 4));
        if (wrapped.isEmpty()) {
            wrapped = List.of("");
        }
        for (String s : wrapped) {
            this.lines.add(new Line(s, 9, y, 15, false));
            y += 15;
        }
        int h = y - start;
        this.decos.add(new Deco(Deco.BAR, 2, start - 2, 2, h + 4, BAR_GRAY, null));
        return y + 2;
    }

    /** 代码块：淡蓝文字 + 块背景略深，保留原缩进，行高 15 */
    private int layoutCode(FontRenderer font, int innerW, int y, Block block) {
        y += 3;
        int start = y;
        List<String> wrapped = font.wrap(block.text, Math.max(10, innerW - 4 - 4));
        if (wrapped.isEmpty()) {
            wrapped = List.of("");
        }
        for (String s : wrapped) {
            this.lines.add(new Line(s, 4, y, 15, false));
            y += 15;
        }
        int h = y - start;
        this.decos.add(new Deco(Deco.BG, 2, start - 3, innerW - 4, h + 6, CODE_BG, null));
        return y + 3;
    }

    /** 分隔线：1px 半透明白线，上间距 6 / 下间距 6 */
    private int layoutHr(int innerW, int y) {
        y += 6;
        this.decos.add(new Deco(Deco.LINE, 2, y, innerW - 4, 1, HR_COLOR, null));
        return y + 1 + 6;
    }

    @Override
    public void render(UIContext context) {
        if (this.blocks.isEmpty()) {
            return;
        }
        Batcher2D batcher = context.batcher;
        /* 背景与 UITextarea 一致（BBSSettings.inputSurface()） */
        this.area.render(batcher, BBSSettings.inputSurface());
        this.vertical.drag(context.mouseX, context.mouseY);
        batcher.clip(this.area, context);
        int baseX = this.area.x + PAD_LEFT;
        int baseY = this.area.y + PAD_TOP - (int) this.vertical.getScroll();
        int right = this.area.ex() - PAD_RIGHT;
        int ey = this.area.ey();
        boolean light = BBSSettings.lightSurfaces();
        int bodyColor = light ? BODY_COLOR_LIGHT : BODY_COLOR;

        for (Deco deco : this.decos) {
            int dy = baseY + deco.y;
            int dey = dy + Math.max(1, deco.h);
            if (dy > ey || dey < this.area.y) {
                continue;
            }
            switch (deco.kind) {
                case Deco.BAR -> batcher.box(baseX + deco.x, dy, baseX + deco.x + deco.w, dey, deco.color);
                case Deco.TINT -> batcher.box(baseX + deco.x, dy, right, dey, deco.color);
                case Deco.BG -> batcher.box(baseX + deco.x, dy, baseX + deco.x + deco.w, dey, deco.color);
                case Deco.LINE -> batcher.box(baseX + deco.x, dy, baseX + deco.x + deco.w, dy + 1, deco.color);
                case Deco.BULLET -> batcher.text(deco.text, baseX + deco.x, dy, -1, true);
                default -> {
                }
            }
        }

        for (Line line : this.lines) {
            int ly = baseY + line.y;
            if (ly > ey) {
                break;
            }
            if (ly + line.h < this.area.y) {
                continue;
            }
            batcher.text(line.text, baseX + line.x, ly, line.bodyColor ? bodyColor : -1, true);
        }

        this.vertical.renderScrollbar(batcher);
        batcher.unclip(context);
    }

    @Override
    public boolean subMouseClicked(UIContext context) {
        if (this.vertical.mouseClicked(context)) {
            return true;
        }
        /* 只读视图：吞掉区内左键，避免其他元素响应；右键放行 */
        return this.area.isInside(context) && context.mouseButton != 1;
    }

    @Override
    public boolean subMouseScrolled(UIContext context) {
        return this.vertical.scrollSize > this.area.h && this.vertical.mouseScroll(context);
    }

    @Override
    public boolean subMouseReleased(UIContext context) {
        this.vertical.mouseReleased(context);
        return false;
    }
}
