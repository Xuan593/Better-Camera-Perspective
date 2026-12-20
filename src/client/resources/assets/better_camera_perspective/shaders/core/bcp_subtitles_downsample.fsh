#version 150

/*
 * BCP 多样字幕 · 文本发光降采样着色器（V1.8.1-Alpha，方案二）
 *
 * 单级 2× 盒式降采样：目标像素覆盖源纹理 2×2 texel。
 * 目标像素中心的 texCoord0 对应源纹理的 2×2 交界处（源 texel 坐标 2x+1），
 * 在 ±0.5 源 texel 处各做一次 GL_LINEAR 采样（每次正好落在 1 个源 texel 中心），
 * 4 点取平均写入 alpha；RGB 不参与后续计算，写 0。
 */

uniform sampler2D Sampler0;
uniform vec2 TextureSize;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

void main()
{
    vec2 halfTexel = 0.5 / max(TextureSize, vec2(1.0));

    float a00 = texture(Sampler0, texCoord0 + vec2(-halfTexel.x, -halfTexel.y)).a;
    float a10 = texture(Sampler0, texCoord0 + vec2( halfTexel.x, -halfTexel.y)).a;
    float a01 = texture(Sampler0, texCoord0 + vec2(-halfTexel.x,  halfTexel.y)).a;
    float a11 = texture(Sampler0, texCoord0 + vec2( halfTexel.x,  halfTexel.y)).a;

    fragColor = vec4(0.0, 0.0, 0.0, (a00 + a10 + a01 + a11) * 0.25);
}