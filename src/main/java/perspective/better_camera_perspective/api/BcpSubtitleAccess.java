package perspective.better_camera_perspective.api;

/**
 * 「多样字幕」渲染扩展字段访问接口（V1.8.1-Alpha）。
 *
 * BBS 原生 {@code Subtitle} 只携带单一 {@code color} 与阴影相关字段，
 * 无法表达「渐变文本颜色」与「文本发光」。本接口由客户端 mixin
 * （{@code SubtitleMixin}）织入 {@code mchorse.bbs_mod.camera.clips.misc.Subtitle}，
 * 承载每个字幕实例的扩展渲染参数：
 *
 * <ul>
 *   <li>文本渐变：{@code gradient} 开关、{@code grad1}/{@code grad2} 两端 ARGB、
 *       {@code vertical} 方向（水平 / 垂直）；单色模式仍走原生 {@code subtitle.color}；</li>
 *   <li>文本发光：{@code enabled} 开关、{@code follow} 是否跟随文本颜色、
 *       {@code single}/{@code grad1}/{@code grad2}/{@code gradient}/{@code vertical}
 *       （自定义发光色与渐变）、{@code glowType}（0 向外 / 1 向内 / 2 向外+向内）、
 *       {@code intensity} 强度 ≥ 0（默认 1，无上限）、{@code range} 范围 0~30。</li>
 * </ul>
 *
 * <p>服务端（主源集）不加载客户端 mixin，因此 {@code MultiSubtitleClip#applyClip}
 * 中一律以 {@code instanceof BcpSubtitleAccess} 判定，未织入时安全跳过。</p>
 */
public interface BcpSubtitleAccess {
    /* ---------- 文本渐变 ---------- */

    void bcp$setTextGradient(boolean gradient, int grad1, int grad2, boolean vertical);

    boolean bcp$isTextGradient();

    int bcp$getTextGrad1();

    int bcp$getTextGrad2();

    boolean bcp$isTextGradVertical();

    /* ---------- 文本发光 ---------- */

    void bcp$setGlow(boolean enabled, boolean follow, int single, int grad1, int grad2,
                     boolean gradient, boolean vertical, int glowType,
                     float intensity, float range, float angleV, float angleH);

    boolean bcp$isGlow();

    boolean bcp$isGlowFollow();

    boolean bcp$isGlowGradient();

    int bcp$getGlowSingle();

    int bcp$getGlowGrad1();

    int bcp$getGlowGrad2();

    boolean bcp$isGlowVertical();

    int bcp$getGlowType();

    float bcp$getGlowIntensity();

    float bcp$getGlowRange();

    float bcp$getGlowAngleV();

    float bcp$getGlowAngleH();
}