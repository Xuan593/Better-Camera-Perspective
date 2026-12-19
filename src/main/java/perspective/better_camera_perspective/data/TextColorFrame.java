package perspective.better_camera_perspective.data;

import mchorse.bbs_mod.data.types.MapType;

/**
 * 多样字幕「文本颜色」帧值（V1.8.1-Alpha）。
 *
 * 取代原先直接使用 BBS 原生 COLOR 值的文本颜色通道，额外携带「双色渐变」信息：
 *
 * <ul>
 *   <li>{@link #gradient}：是否启用双色渐变；关闭时使用单色 {@link #single}；</li>
 *   <li>{@link #single}：单色模式颜色（ARGB）；</li>
 *   <li>{@link #grad1} / {@link #grad2}：渐变两端颜色（ARGB）；</li>
 *   <li>{@link #vertical}：渐变方向，false = 水平（左 → 右，仅文本区域），
 *       true = 垂直（上 → 下，每行取行中心）。</li>
 * </ul>
 *
 * 序列化：{@code gradient} / {@code single} / {@code grad1} / {@code grad2} / {@code vertical}。
 * 旧存档（通道 type=color、帧值为单个整数色值）在 {@code MultiSubtitleClip#fromData}
 * 里通过 {@link #fromLegacy(int)} 迁移为单色帧。
 */
public final class TextColorFrame {
    /** 默认单色：不透明白色（与 BBS 原生字幕默认色一致）。 */
    public static final int DEFAULT_COLOR = 0xFFFFFFFF;

    public boolean gradient;
    public int single;
    public int grad1;
    public int grad2;
    public boolean vertical;

    public TextColorFrame() {
        this(false, DEFAULT_COLOR, DEFAULT_COLOR, DEFAULT_COLOR, false);
    }

    public TextColorFrame(boolean gradient, int single, int grad1, int grad2, boolean vertical) {
        this.gradient = gradient;
        this.single = single;
        this.grad1 = grad1;
        this.grad2 = grad2;
        this.vertical = vertical;
    }

    /** 默认值：单色白色、不渐变。 */
    public static TextColorFrame defaults() {
        return new TextColorFrame();
    }

    /** 旧版「单一整数色值」帧迁移：单色、不渐变。 */
    public static TextColorFrame fromLegacy(int argb) {
        return new TextColorFrame(false, argb, argb, argb, false);
    }

    /** 序列化为 MapType。 */
    public MapType toData() {
        MapType map = new MapType();
        map.putBool("gradient", this.gradient);
        map.putInt("single", this.single);
        map.putInt("grad1", this.grad1);
        map.putInt("grad2", this.grad2);
        map.putBool("vertical", this.vertical);
        return map;
    }

    /** 从 MapType 反序列化（缺字段给默认值，兼容早期不完整数据）。 */
    public void fromData(MapType map) {
        this.gradient = map.getBool("gradient", false);
        this.single = map.getInt("single", DEFAULT_COLOR);
        this.grad1 = map.getInt("grad1", this.single);
        this.grad2 = map.getInt("grad2", this.single);
        this.vertical = map.getBool("vertical", false);
    }

    /** 深拷贝。 */
    public TextColorFrame copy() {
        return new TextColorFrame(this.gradient, this.single, this.grad1, this.grad2, this.vertical);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof TextColorFrame other)) {
            return false;
        }
        return this.gradient == other.gradient && this.single == other.single
            && this.grad1 == other.grad1 && this.grad2 == other.grad2
            && this.vertical == other.vertical;
    }

    @Override
    public int hashCode() {
        int result = Boolean.hashCode(this.gradient);
        result = 31 * result + this.single;
        result = 31 * result + this.grad1;
        result = 31 * result + this.grad2;
        result = 31 * result + Boolean.hashCode(this.vertical);
        return result;
    }
}