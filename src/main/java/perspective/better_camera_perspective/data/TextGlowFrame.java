package perspective.better_camera_perspective.data;

import mchorse.bbs_mod.data.types.MapType;

/**
 * 多样字幕「文本发光」帧值（V1.8.1-Alpha；V1.8.2-Alpha 新增发光方向角度）。
 *
 * 字段：
 * <ul>
 *   <li>{@link #enabled}：是否启用文本发光（整体开关）；</li>
 *   <li>{@link #custom}：false = 跟随文本颜色（默认）；true = 自定义发光色；</li>
 *   <li>{@link #gradient} / {@link #single} / {@link #grad1} / {@link #grad2} / {@link #vertical}：
 *       自定义发光色组（单色或双色渐变，渐变方向 水平 / 垂直）；</li>
 *   <li>{@link #glowType}：发光类型 0 = 向外 / 1 = 向内 / 2 = 向外 + 向内；</li>
 *   <li>{@link #intensity}：发光强度 ≥ 0（默认 1，无上限）；</li>
 *   <li>{@link #range}：发光范围 0~30（屏幕像素，与 BBS 字幕阴影同坐标系）；</li>
 *   <li>{@link #angleV} / {@link #angleH}：垂直角度（发光）/ 水平角度（发光），-180~180 度，默认 0。</li>
 * </ul>
 *
 * 序列化：{@code on} / {@code custom} / {@code gradient} / {@code single} / {@code grad1} / {@code grad2}
 * / {@code vertical} / {@code type} / {@code intensity} / {@code range} / {@code angleV} / {@code angleH}。
 */
public final class TextGlowFrame {
    public static final int TYPE_OUTWARD = 0;
    public static final int TYPE_INWARD = 1;
    public static final int TYPE_BOTH = 2;

    public static final int DEFAULT_COLOR = 0xFFFFFFFF;
    public static final float DEFAULT_INTENSITY = 1.0F;
    public static final float DEFAULT_RANGE = 10.0F;
    public static final float MIN_RANGE = 0.0F;
    public static final float MAX_RANGE = 30.0F;
    public static final float DEFAULT_ANGLE = 0.0F;
    public static final float MIN_ANGLE = -180.0F;
    public static final float MAX_ANGLE = 180.0F;

    public boolean enabled;
    public boolean custom;
    public boolean gradient;
    public int single;
    public int grad1;
    public int grad2;
    public boolean vertical;
    public int glowType;
    public float intensity;
    public float range;
    public float angleV;
    public float angleH;

    public TextGlowFrame() {
        this(false, false, false, DEFAULT_COLOR, DEFAULT_COLOR, DEFAULT_COLOR, false,
            TYPE_OUTWARD, DEFAULT_INTENSITY, DEFAULT_RANGE, DEFAULT_ANGLE, DEFAULT_ANGLE);
    }

    public TextGlowFrame(boolean enabled, boolean custom, boolean gradient, int single, int grad1, int grad2,
                         boolean vertical, int glowType, float intensity, float range) {
        this(enabled, custom, gradient, single, grad1, grad2, vertical, glowType, intensity, range,
            DEFAULT_ANGLE, DEFAULT_ANGLE);
    }

    public TextGlowFrame(boolean enabled, boolean custom, boolean gradient, int single, int grad1, int grad2,
                         boolean vertical, int glowType, float intensity, float range,
                         float angleV, float angleH) {
        this.enabled = enabled;
        this.custom = custom;
        this.gradient = gradient;
        this.single = single;
        this.grad1 = grad1;
        this.grad2 = grad2;
        this.vertical = vertical;
        this.glowType = clampType(glowType);
        this.intensity = clampIntensity(intensity);
        this.range = clampRange(range);
        this.angleV = clampAngle(angleV);
        this.angleH = clampAngle(angleH);
    }

    /** 默认值：关闭、跟随文本颜色、不渐变、白、向外、强度 1、范围 10、角度 0°/0°。 */
    public static TextGlowFrame defaults() {
        return new TextGlowFrame();
    }

    public static int clampType(int type) {
        return type < TYPE_OUTWARD ? TYPE_OUTWARD : (type > TYPE_BOTH ? TYPE_BOTH : type);
    }

    /** 强度仅保底为 0（不设上限；NaN 归 0）。 */
    public static float clampIntensity(float intensity) {
        if (Float.isNaN(intensity)) {
            return 0.0F;
        }
        return Math.max(intensity, 0.0F);
    }

    public static float clampRange(float range) {
        return ColorLerp.clamp(range, MIN_RANGE, MAX_RANGE);
    }

    /** 发光角度限幅到 -180~180（NaN 归 0）。 */
    public static float clampAngle(float angle) {
        if (Float.isNaN(angle)) {
            return DEFAULT_ANGLE;
        }
        return ColorLerp.clamp(angle, MIN_ANGLE, MAX_ANGLE);
    }

    /** 序列化为 MapType。 */
    public MapType toData() {
        MapType map = new MapType();
        map.putBool("on", this.enabled);
        map.putBool("custom", this.custom);
        map.putBool("gradient", this.gradient);
        map.putInt("single", this.single);
        map.putInt("grad1", this.grad1);
        map.putInt("grad2", this.grad2);
        map.putBool("vertical", this.vertical);
        map.putInt("type", this.glowType);
        map.putFloat("intensity", this.intensity);
        map.putFloat("range", this.range);
        map.putFloat("angleV", this.angleV);
        map.putFloat("angleH", this.angleH);
        return map;
    }

    /** 从 MapType 反序列化（缺字段给默认值，范围 / 角度值 clamp）。 */
    public void fromData(MapType map) {
        this.enabled = map.getBool("on", false);
        this.custom = map.getBool("custom", false);
        this.gradient = map.getBool("gradient", false);
        this.single = map.getInt("single", DEFAULT_COLOR);
        this.grad1 = map.getInt("grad1", this.single);
        this.grad2 = map.getInt("grad2", this.single);
        this.vertical = map.getBool("vertical", false);
        this.glowType = clampType(map.getInt("type", TYPE_OUTWARD));
        this.intensity = clampIntensity(map.getFloat("intensity", DEFAULT_INTENSITY));
        this.range = clampRange(map.getFloat("range", DEFAULT_RANGE));
        this.angleV = clampAngle(map.getFloat("angleV", DEFAULT_ANGLE));
        this.angleH = clampAngle(map.getFloat("angleH", DEFAULT_ANGLE));
    }

    /** 深拷贝。 */
    public TextGlowFrame copy() {
        return new TextGlowFrame(this.enabled, this.custom, this.gradient, this.single, this.grad1, this.grad2,
            this.vertical, this.glowType, this.intensity, this.range, this.angleV, this.angleH);
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof TextGlowFrame other)) {
            return false;
        }
        return this.enabled == other.enabled && this.custom == other.custom && this.gradient == other.gradient
            && this.single == other.single && this.grad1 == other.grad1 && this.grad2 == other.grad2
            && this.vertical == other.vertical && this.glowType == other.glowType
            && Float.compare(this.intensity, other.intensity) == 0 && Float.compare(this.range, other.range) == 0
            && Float.compare(this.angleV, other.angleV) == 0 && Float.compare(this.angleH, other.angleH) == 0;
    }

    @Override
    public int hashCode() {
        int result = Boolean.hashCode(this.enabled);
        result = 31 * result + Boolean.hashCode(this.custom);
        result = 31 * result + Boolean.hashCode(this.gradient);
        result = 31 * result + this.single;
        result = 31 * result + this.grad1;
        result = 31 * result + this.grad2;
        result = 31 * result + Boolean.hashCode(this.vertical);
        result = 31 * result + this.glowType;
        result = 31 * result + Float.floatToIntBits(this.intensity);
        result = 31 * result + Float.floatToIntBits(this.range);
        result = 31 * result + Float.floatToIntBits(this.angleV);
        result = 31 * result + Float.floatToIntBits(this.angleH);
        return result;
    }
}