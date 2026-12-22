#version 150

/*
 * BCP 多样字幕 · 文本发光合成着色器（V1.8.1-Alpha，方案二「真实发光」）
 *
 * 输入（两张纹理均为 GL_LINEAR + CLAMP_TO_EDGE）：
 *   Sampler0 = C_ds：降采样 + 横向高斯 + 纵向高斯之后的模糊结果（alpha 为模糊后的光量）；
 *   Sampler1 = A：原始文本剪影（带 P=32 扩边；字形处 alpha = 1，其余 = 0），用作「向内」的边缘掩码。
 *
 * 发光量：
 *   GlowPart = 0（向外）：glow = blurred；            —— 沿高斯尾部向字形外扩散的柔和光晕；
 *   GlowPart = 1（向内）：glow = (1 - blurred) * mask；—— 仅字形内部、由边缘向内衰减的柔光。
 * 乘 GlowStrength（强度 ≥ 0，默认 1，无上限；不再封顶 1，越大越亮、光晕越往尾部铺开）。
 *
 * 颜色：GlowGradient = 0 取 GlowColor1；= 1 时在 GlowRect 指定的 UV 矩形（按 P 扩边后的剪影画布归一化）
 * 内做渐变：GlowVertical = 0 水平左→右，= 1 垂直上→下。
 * 输出非预乘 RGBA：alpha = 颜色 alpha × 发光量 × 顶点 alpha；混合由 JSON blend 负责（加法混合，
 * srcRGB = SRC_ALPHA、dstRGB = ONE；alpha 通道 ONE / ONE_MINUS_SRC_ALPHA）。
 */

uniform sampler2D Sampler0;
uniform sampler2D Sampler1;

uniform vec4 GlowColor1;
uniform vec4 GlowColor2;
uniform float GlowGradient;
uniform float GlowVertical;
uniform float GlowPart;
uniform float GlowStrength;
uniform vec4 GlowRect;
uniform vec2 GlowShift;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main()
{
    float mask = texture(Sampler1, texCoord0).a;

    float glow;

    if (GlowPart < 0.5)
    {
        /* 向外光晕：模糊结果沿 -GlowShift 采样 = 屏幕上向 GlowShift 方向平移 */
        float blurred = texture(Sampler0, texCoord0 - GlowShift).a;
        glow = blurred;
    }
    else
    {
        /* 向内柔光：反向采样 → 内侧靠偏移方向一侧的边缘更亮 */
        float blurred = texture(Sampler0, texCoord0 + GlowShift).a;
        glow = (1.0 - blurred) * mask;
    }

    glow = max(glow * GlowStrength, 0.0);

    float t = 0.0;

    if (GlowGradient > 0.5)
    {
        if (GlowVertical > 0.5)
        {
            t = clamp((texCoord0.y - GlowRect.y) / max(GlowRect.w - GlowRect.y, 0.00001), 0.0, 1.0);
        }
        else
        {
            t = clamp((texCoord0.x - GlowRect.x) / max(GlowRect.z - GlowRect.x, 0.00001), 0.0, 1.0);
        }
    }

    vec4 color = mix(GlowColor1, GlowColor2, t);

    fragColor = vec4(color.rgb, color.a * glow * vertexColor.a);
}