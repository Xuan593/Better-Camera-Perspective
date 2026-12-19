#version 150

/*
 * BCP 多样字幕 · 文本发光合成着色器（V1.8.1-Alpha）
 *
 * 输入：Sampler0 = 文本剪影离屏纹理（字形处 alpha = 1，其余 = 0；RGB 不参与计算）。
 * 流程：
 *   1. 以当前像素为圆心、GlowRange 像素为半径做圆盘采样（黄金角螺旋 32 点），得到归一化模糊值 blurred；
 *   2. 按 GlowPart 取发光量：
 *        GlowPart = 0（向外）：blurred * (1 - 字形 alpha)  —— 只在字形之外形成光晕；
 *        GlowPart = 1（向内）：(1 - blurred) * 字形 alpha  —— 只在字形内部、由边缘向内衰减；
 *   3. 乘 GlowStrength（强度 0~1）并 clamp；
 *   4. 颜色：GlowGradient = 0 取 GlowColor1；= 1 时按 GlowVertical 在 GlowRect 指定的
 *      UV 矩形内做 水平（左→右）/ 垂直（上→下）渐变（GlowRect = (u0, v0, u1, v1)）；
 *   5. 输出非预乘 RGBA：alpha = 颜色 alpha * 发光量 * 顶点 alpha（字幕整体透明度）。
 */

uniform sampler2D Sampler0;

uniform vec2 TextureSize;
uniform vec4 GlowColor1;
uniform vec4 GlowColor2;
uniform float GlowGradient;
uniform float GlowVertical;
uniform float GlowPart;
uniform float GlowStrength;
uniform float GlowRange;
uniform vec4 GlowRect;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

const int SAMPLES = 32;

void main()
{
    float mask = texture(Sampler0, texCoord0).a;

    vec2 radius = vec2(GlowRange) / max(TextureSize, vec2(1.0));

    float acc = 0.0;
    float weightSum = 0.0;

    for (int i = 0; i < SAMPLES; i++)
    {
        float fi = float(i) + 0.5;
        float r = sqrt(fi / float(SAMPLES));
        float angle = fi * 2.39996323;
        vec2 offset = vec2(cos(angle), sin(angle)) * r * radius;
        float w = 1.0 - r * 0.85;

        acc += texture(Sampler0, texCoord0 + offset).a * w;
        weightSum += w;
    }

    float blurred = acc / max(weightSum, 0.0001);

    float glow;

    if (GlowPart < 0.5)
    {
        /* 向外光晕 */
        glow = blurred * (1.0 - mask) * 1.8;
    }
    else
    {
        /* 向内柔光 */
        glow = (1.0 - blurred) * mask * 1.6;
    }

    glow = clamp(glow * GlowStrength, 0.0, 1.0);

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