#version 150

/*
 * BCP 多样字幕 · 文本发光可分离高斯着色器（V1.8.1-Alpha，方案二）
 *
 * 单趟 17-tap（R = 8）对称高斯：沿 BlurDir（横 (1,0) 或纵 (0,1)）在
 * 降采样空间（σ = BlurSigma，单位：当前源纹理 texel）做一维卷积。
 * 权重 w(i) = exp(-i² / (2σ²))（i = -R..R），归一化后把结果写入 alpha。
 * 横向与纵向各跑一趟即得 σx × σy 的二维高斯模糊。
 */

uniform sampler2D Sampler0;
uniform vec2 TextureSize;
uniform vec2 BlurDir;
uniform float BlurSigma;

in vec2 texCoord0;
in vec4 vertexColor;

out vec4 fragColor;

const int R = 8;

void main()
{
    float sigma = max(BlurSigma, 0.0001);
    float invTwoSigma2 = 1.0 / (2.0 * sigma * sigma);
    vec2 stepUV = BlurDir / max(TextureSize, vec2(1.0));

    float acc = texture(Sampler0, texCoord0).a;
    float weightSum = 1.0;

    for (int i = 1; i <= R; i++)
    {
        float fi = float(i);
        float w = exp(-(fi * fi) * invTwoSigma2);
        vec2 offset = stepUV * fi;

        acc += texture(Sampler0, texCoord0 + offset).a * w;
        acc += texture(Sampler0, texCoord0 - offset).a * w;
        weightSum += 2.0 * w;
    }

    fragColor = vec4(0.0, 0.0, 0.0, acc / max(weightSum, 0.0001));
}