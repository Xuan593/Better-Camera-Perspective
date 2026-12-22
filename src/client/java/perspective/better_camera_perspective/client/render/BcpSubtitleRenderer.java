package perspective.better_camera_perspective.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.VertexSorter;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.camera.clips.misc.Subtitle;
import mchorse.bbs_mod.camera.data.Placement;
import mchorse.bbs_mod.client.BBSShaders;
import mchorse.bbs_mod.graphics.Framebuffer;
import mchorse.bbs_mod.graphics.texture.Texture;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.film.UIImageRenderer;
import mchorse.bbs_mod.ui.framework.elements.utils.Batcher2D;
import mchorse.bbs_mod.ui.framework.elements.utils.FontRenderer;
import mchorse.bbs_mod.utils.MatrixStackUtils;
import mchorse.bbs_mod.utils.StringUtils;
import mchorse.bbs_mod.utils.colors.Colors;
import mchorse.bbs_mod.utils.pose.Transform;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import perspective.better_camera_perspective.api.BcpSubtitleAccess;
import perspective.better_camera_perspective.data.TextGlowFrame;

import java.util.List;
import java.util.function.Supplier;

/**
 * 多样字幕增强渲染器（V1.8.1-Alpha，文本发光 = 方案二「真实发光」多趟管线）。
 *
 * <p>当某一帧的字幕列表里存在启用了「文本渐变」「文本发光」或具有可见旋转的字幕时，
 * {@code UISubtitleRendererMixin} 会取消 BBS 原生的 {@code UISubtitleRenderer.renderSubtitles}，
 * 改由本类渲染。主体流程沿用 BBS 2.7 原生渲染（同一离屏文本帧缓冲、
 * 同一排版坐标与阴影参数），并增强以下能力：</p>
 *
 * <ol>
 *   <li><b>文本颜色渐变</b>：水平逐字取「字中心 x」、垂直逐行取「行中心 y」求比例 t，
 *       颜色 = lerp(渐变1, 渐变2, t)。</li>
 *   <li><b>文本发光（方案二 · 真实发光）</b>：
 *       <ul>
 *         <li>剪影帧缓冲 A：比主画布四周多扩边 {@code P = ceil(MAX_RANGE) + 2 = 32} 单位，
 *             线性过滤（GL_LINEAR），按 BBS 相同排版把文字画成纯白无阴影剪影；</li>
 *         <li>模糊：σx = range·scaleX / 2.4、σy = range·scaleY / 2.4（剪影像素）；
 *             按 min(σx, σy) 选降采样级数 k，A 做 k 级 2× 盒式降采样得 A_ds；
 *             再横、纵各一趟 17-tap 高斯（R = 8，σ 按 2^k 折算）得 C_ds；</li>
 *         <li>合成：{@code bcp_subtitles_glow} 用 {@code Sampler0 = C_ds}、{@code Sampler1 = A}；
 *             向外 glow = blurred，向内 glow = (1 − blurred) × mask；加法混合；</li>
 *         <li>合成画布对齐：主层 quad 仍在 {@code drawX/drawY}，发光 quad 向左上偏 {@code (P−5)·scale}
 *             使两张画布的「主画布 (5,5)」精确重合；{@code GlowRect} 按扩边后的剪影画布归一化。</li>
 *       </ul>
 *       发光颜色可「跟随文本颜色」（含文本渐变）或自定义单色 / 渐变；强度 ≥ 0（默认 1，无上限）、范围 0~30。</li>
 *   <li><b>变换旋转</b>：按字幕 envelope factor 正向插值，避免正常播放时旋转被重置为零。</li>
 * </ol>
 */
@Environment(EnvType.CLIENT)
public final class BcpSubtitleRenderer {
    private static final Link GLOW_FRAMEBUFFER_LINK = new Link("better_camera_perspective", "camera_subtitles_glow");
    private static final Link GLOW_TEXTURE_LINK = new Link("better_camera_perspective", "camera_subtitles_glow_tex");
    private static final Link GLOW_WORK_A_FRAMEBUFFER_LINK = new Link("better_camera_perspective", "camera_subtitles_glow_a");
    private static final Link GLOW_WORK_A_TEXTURE_LINK = new Link("better_camera_perspective", "camera_subtitles_glow_a_tex");
    private static final Link GLOW_WORK_B_FRAMEBUFFER_LINK = new Link("better_camera_perspective", "camera_subtitles_glow_b");
    private static final Link GLOW_WORK_B_TEXTURE_LINK = new Link("better_camera_perspective", "camera_subtitles_glow_b_tex");
    private static final Link GLOW_WORK_C_FRAMEBUFFER_LINK = new Link("better_camera_perspective", "camera_subtitles_glow_c");
    private static final Link GLOW_WORK_C_TEXTURE_LINK = new Link("better_camera_perspective", "camera_subtitles_glow_c_tex");

    /** 降采样/高斯共用的工作帧缓冲数量（ping-pong：降采样逐级写、横纵高斯各落一个）。 */
    private static final int GLOW_WORK_BUFFERS = 3;

    /** 剪影画布四周扩边（单位）：P = ceil(2 × MAX_RANGE) + 2 = 62。
     *  最大光晕可见半径 ≈ range（≤30）+ 最大方向位移 range（≤30）= 60 ≤ P → 任意 range / 角度组合不裁边。 */
    private static final int GLOW_PADDING = (int) Math.ceil(TextGlowFrame.MAX_RANGE * 2.0F) + 2;

    /** 高斯 σ 换算系数：可见尾部 ≈ 2.4σ ≈ range 屏幕单位。 */
    private static final float SIGMA_FACTOR = 2.4F;

    /** 降采样目标：使降采样后的最小轴 σ 落在约 1.25~2.5 texel（17-tap 高斯覆盖 ±8 texel）。 */
    private static final float DOWNSAMPLE_TARGET_SIGMA = 2.5F;

    /** 降采样级数上限（异常超大缩放时的保护）。 */
    private static final int MAX_DOWNSAMPLE_LEVELS = 10;

    private static final float LN2 = (float) Math.log(2.0);

    private BcpSubtitleRenderer() {
    }

    /** 字幕列表中是否有任何字幕需要走增强渲染（渐变、发光或旋转）。 */
    public static boolean needsEnhancedRendering(List<?> subtitles) {
        if (subtitles == null || subtitles.isEmpty()) {
            return false;
        }
        for (Object object : subtitles) {
            if (object instanceof Subtitle subtitle && hasVisibleRotation(subtitle)) {
                return true;
            }
            if (object instanceof BcpSubtitleAccess) {
                BcpSubtitleAccess ext = (BcpSubtitleAccess) object;
                if (ext.bcp$isTextGradient() || ext.bcp$isGlow()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** 旋转也必须走增强路径，确保未开启渐变/发光时同样使用下方修正后的变换插值。 */
    private static boolean hasVisibleRotation(Subtitle subtitle) {
        if (subtitle.transform == null) {
            return false;
        }
        org.joml.Quaternionf rotation = subtitle.transform.createRotation();
        return Math.abs(rotation.x) > 0.000001F
            || Math.abs(rotation.y) > 0.000001F
            || Math.abs(rotation.z) > 0.000001F;
    }

    /** 主文本离屏帧缓冲（与 BBS 原生一致：GL_NEAREST，保持字形像素清晰）。 */
    private static Framebuffer getTextFramebuffer() {
        return BBSModClient.getFramebuffers().getFramebuffer(Link.bbs("camera_subtitles"), (f) -> {
            Texture texture = BBSModClient.getTextures().createTexture(Link.bbs("test"));
            texture.setFilter(9728);
            texture.setWrap(33071);
            f.deleteTextures();
            f.attach(texture, 36064);
            f.unbind();
        });
    }

    /** 剪影帧缓冲 A（GL_LINEAR + CLAMP_TO_EDGE）：原始剪影，亦作合成着色器的 Sampler1（向内掩码）。 */
    private static Framebuffer getGlowFramebuffer() {
        return createGlowFramebuffer(GLOW_FRAMEBUFFER_LINK, GLOW_TEXTURE_LINK);
    }

    /** 模糊链工作帧缓冲（GL_LINEAR + CLAMP_TO_EDGE）：降采样 ping-pong 与横/纵高斯目标。 */
    private static Framebuffer getGlowWorkFramebuffer(int index) {
        switch (index) {
            case 0:
                return createGlowFramebuffer(GLOW_WORK_A_FRAMEBUFFER_LINK, GLOW_WORK_A_TEXTURE_LINK);
            case 1:
                return createGlowFramebuffer(GLOW_WORK_B_FRAMEBUFFER_LINK, GLOW_WORK_B_TEXTURE_LINK);
            default:
                return createGlowFramebuffer(GLOW_WORK_C_FRAMEBUFFER_LINK, GLOW_WORK_C_TEXTURE_LINK);
        }
    }

    private static Framebuffer createGlowFramebuffer(Link framebufferLink, Link textureLink) {
        return BBSModClient.getFramebuffers().getFramebuffer(framebufferLink, (f) -> {
            Texture texture = BBSModClient.getTextures().createTexture(textureLink);
            texture.setFilter(9729); // GL_LINEAR
            texture.setWrap(33071);  // GL_CLAMP_TO_EDGE
            f.deleteTextures();
            f.attach(texture, 36064);
            f.unbind();
        });
    }

    @SuppressWarnings("unchecked")
    public static void renderSubtitles(MatrixStack stack, Batcher2D batcher, List<?> rawSubtitles) {
        List<Subtitle> subtitles = (List<Subtitle>) (List<?>) rawSubtitles;
        if (subtitles == null || subtitles.isEmpty()) {
            return;
        }

        ShaderProgram program = BBSShaders.getSubtitlesProgram();
        if (program == null) {
            return;
        }

        net.minecraft.client.gl.GlUniform blur = program.getUniform("Blur");
        net.minecraft.client.gl.GlUniform textureSize = program.getUniform("TextureSize");
        Supplier<ShaderProgram> supplier = () -> program;
        net.minecraft.client.gl.Framebuffer fb = MinecraftClient.getInstance().getFramebuffer();
        float width = UIImageRenderer.getUnitWidth();
        float height = 1080.0F;
        Matrix4f cache = new Matrix4f(RenderSystem.getProjectionMatrix());
        Framebuffer framebuffer = getTextFramebuffer();
        Texture texture = framebuffer.getMainTexture();
        Matrix4f ortho = (new Matrix4f()).ortho(0.0F, width, height, 0.0F, -100.0F, 100.0F);
        RenderSystem.depthFunc(519);
        RenderSystem.disableCull();

        for (Subtitle subtitle : subtitles) {
            renderSubtitle(stack, batcher, subtitle, fb, framebuffer, texture, blur, textureSize, supplier, width, height, ortho);
        }

        RenderSystem.setProjectionMatrix(cache, VertexSorter.BY_Z);
        RenderSystem.enableCull();
    }

    private static void renderSubtitle(MatrixStack stack, Batcher2D batcher, Subtitle subtitle,
                                       net.minecraft.client.gl.Framebuffer fb, Framebuffer framebuffer, Texture texture,
                                       net.minecraft.client.gl.GlUniform blur, net.minecraft.client.gl.GlUniform textureSize,
                                       Supplier<ShaderProgram> supplier,
                                       float width, float height, Matrix4f ortho) {
        float alpha = Colors.getA(subtitle.color);
        if (alpha <= 0.0F) {
            return;
        }

        BcpSubtitleAccess ext = subtitle instanceof BcpSubtitleAccess ? (BcpSubtitleAccess) subtitle : null;

        /* ---------- 扩展参数解析 ---------- */
        boolean useGradient = ext != null && ext.bcp$isTextGradient();
        int grad1 = useGradient ? ext.bcp$getTextGrad1() : -1;
        int grad2 = useGradient ? ext.bcp$getTextGrad2() : -1;
        boolean gradVertical = useGradient && ext.bcp$isTextGradVertical();

        boolean glowRequested = ext != null && ext.bcp$isGlow() && ext.bcp$getGlowIntensity() > 0.0F;
        int glowType = glowRequested ? ext.bcp$getGlowType() : TextGlowFrame.TYPE_OUTWARD;
        boolean glowOutward = glowRequested && (glowType == TextGlowFrame.TYPE_OUTWARD || glowType == TextGlowFrame.TYPE_BOTH);
        boolean glowInward = glowRequested && (glowType == TextGlowFrame.TYPE_INWARD || glowType == TextGlowFrame.TYPE_BOTH);
        boolean glowGradient;
        boolean glowVertical;
        int glowSingle;
        int glowGrad1;
        int glowGrad2;
        float glowIntensity = 1.0F;
        float glowRange = TextGlowFrame.DEFAULT_RANGE;
        float glowAngleV = TextGlowFrame.DEFAULT_ANGLE;
        float glowAngleH = TextGlowFrame.DEFAULT_ANGLE;

        if (glowRequested) {
            glowIntensity = ext.bcp$getGlowIntensity();
            glowRange = ext.bcp$getGlowRange();
            glowAngleV = ext.bcp$getGlowAngleV();
            glowAngleH = ext.bcp$getGlowAngleH();
            if (ext.bcp$isGlowFollow()) {
                if (useGradient) {
                    // 跟随文本颜色：文本开渐变则发光同为渐变（同两端色、同方向）
                    glowGradient = true;
                    glowVertical = gradVertical;
                    glowGrad1 = grad1;
                    glowGrad2 = grad2;
                    glowSingle = grad1;
                } else {
                    glowGradient = false;
                    glowVertical = false;
                    glowSingle = subtitle.color;
                    glowGrad1 = subtitle.color;
                    glowGrad2 = subtitle.color;
                }
            } else {
                glowGradient = ext.bcp$isGlowGradient();
                glowVertical = ext.bcp$isGlowVertical();
                glowSingle = ext.bcp$getGlowSingle();
                glowGrad1 = ext.bcp$getGlowGrad1();
                glowGrad2 = ext.bcp$getGlowGrad2();
            }
        } else {
            glowGradient = false;
            glowVertical = false;
            glowSingle = -1;
            glowGrad1 = -1;
            glowGrad2 = -1;
        }

        /* ---------- 排版度量（与 BBS 原生逐行一致） ---------- */
        String label = StringUtils.processColoredText(subtitle.label);
        FontRenderer font = BBSModClient.getFonts().get(subtitle.font, subtitle.fontSize, subtitle.placement.scaleX);
        if (font == null) {
            font = Batcher2D.getDefaultTextRenderer();
        }

        int lineHeight = subtitle.lineHeight > 0 ? subtitle.lineHeight : font.getLineHeight();
        Placement placement = subtitle.placement;
        int w = 0;
        int h;
        float x = width * placement.windowX + placement.offsetX;
        float y = height * placement.windowY + placement.offsetY;
        float scaleX = placement.scaleX;
        float scaleY = placement.scaleY;
        int subColor = subtitle.color;
        List<String> strings = subtitle.maxWidth <= 10 ? java.util.Collections.singletonList(label) : font.wrap(label, subtitle.maxWidth);

        for (String string : strings) {
            w = Math.max(w, font.getWidth(string.trim()));
        }

        h = (strings.size() - 1) * lineHeight + font.getHeight();

        Texture imgTex = null;
        float gap = 6.0F;
        float imgW = 0.0F;
        float imgH = 0.0F;
        if (subtitle.image != null && BBSModClient.getTextures().has(subtitle.image)) {
            imgTex = BBSModClient.getTextures().getTexture(subtitle.image);
            if (imgTex != BBSModClient.getTextures().getError()) {
                imgH = (float) lineHeight * subtitle.imageScale;
                if (imgH <= 0.0F) {
                    imgH = 0.0F;
                }
                if (imgTex.height > 0) {
                    imgW = (float) imgTex.width * (imgH / (float) imgTex.height);
                }
            }
        }

        float contentW = (float) w + (imgTex != null && imgH > 0.0F ? gap + imgW : 0.0F);
        float contentH = Math.max((float) h, imgH);
        int fw = (int) ((contentW + 10.0F) * scaleX);
        int fh = (int) ((contentH + 10.0F) * scaleY);
        if (fw <= 0 || fh <= 0) {
            return;
        }

        float totalW = contentW + 10.0F;
        float totalH = contentH + 10.0F;
        Matrix4f contentOrtho = (new Matrix4f()).ortho(0.0F, totalW, 0.0F, totalH, -100.0F, 100.0F);

        /* ---------- 主文本离屏帧缓冲 ---------- */
        RenderSystem.setProjectionMatrix(contentOrtho, VertexSorter.BY_Z);
        RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
        prepareFramebuffer(framebuffer, fw, fh);

        float baseX = 5.0F;
        float baseY = 5.0F;
        float textLeft = baseX + (imgTex != null && imgH > 0.0F && !subtitle.imageRight ? imgW + gap : 0.0F);
        float textAreaW = (float) w;
        float yy = baseY + (contentH - (float) h) / 2.0F;
        float yy0 = yy;

        if (Colors.getA(subtitle.backgroundColor) > 0.0F) {
            float o = subtitle.backgroundOffset;
            float bgX1 = baseX - o;
            float bgY1 = yy - o;
            float bgX2 = baseX + contentW + o - 1.0F;
            float bgY2 = yy + (float) h + o;
            batcher.box(bgX1, bgY1, bgX2, bgY2, Colors.mulA(subtitle.backgroundColor, alpha));
        }

        if (imgTex != null && imgH > 0.0F) {
            float imgX = subtitle.imageRight ? baseX + contentW - imgW : baseX;
            float imgY = baseY + (contentH - imgH) / 2.0F;
            batcher.texturedBox(imgTex, Colors.setA(-1, 1.0F), imgX, imgY, imgW, imgH, 0.0F, 0.0F, (float) imgTex.width, (float) imgTex.height, imgTex.width, imgTex.height);
        }

        FontRenderer previousFont = batcher.setFont(font);

        try {
            drawTextLines(batcher, font, strings, textLeft, textAreaW, yy0, lineHeight, h, subColor, subtitle.textShadow,
                useGradient, grad1, grad2, gradVertical);
        } finally {
            batcher.setFont(previousFont);
        }

        /* ---------- 文本发光（方案二）：剪影 A → 降采样链 → 横/纵高斯 ---------- */
        ShaderProgram glowProgram = null;
        Texture glowMaskTex = null;
        Texture blurredTex = null;
        int glowQuadW = 0;
        int glowQuadH = 0;
        float glowTotalW = 0.0F;
        float glowTotalH = 0.0F;
        float glowTextLeft = 0.0F;
        float glowYY = 0.0F;
        float glowShiftU = 0.0F;
        float glowShiftV = 0.0F;

        if (glowOutward || glowInward) {
            glowProgram = BcpShaders.getGlowProgram();
            ShaderProgram blurProgram = BcpShaders.getBlurProgram();
            ShaderProgram downsampleProgram = BcpShaders.getDownsampleProgram();

            if (glowProgram == null || blurProgram == null || downsampleProgram == null) {
                // 任一发光着色器加载失败 → 本次仅降级为不发光，主渲染不受影响
                glowOutward = false;
                glowInward = false;
                glowProgram = null;
            } else {
                int padding = GLOW_PADDING;
                glowTotalW = contentW + 2.0F * padding;
                glowTotalH = contentH + 2.0F * padding;
                glowQuadW = (int) Math.ceil(glowTotalW * scaleX);
                glowQuadH = (int) Math.ceil(glowTotalH * scaleY);
                // 角度 → 光晕位移（剪影画布 UV 空间；+u = 屏幕向右，屏幕向下 = v 减小）
                glowShiftU = glowRange * (glowAngleH / 180.0F) / glowTotalW;
                glowShiftV = -glowRange * (glowAngleV / 180.0F) / glowTotalH;

                if (glowQuadW <= 0 || glowQuadH <= 0) {
                    glowOutward = false;
                    glowInward = false;
                    glowProgram = null;
                } else {
                    Framebuffer glowFb = getGlowFramebuffer();
                    glowMaskTex = glowFb.getMainTexture();

                    // 剪影离屏（P 扩边画布，y-up 正交）：剪影排版坐标 = P + 主画布内相对偏移（主画布原点在 (5,5)）
                    Matrix4f glowOrtho = (new Matrix4f()).ortho(0.0F, glowTotalW, 0.0F, glowTotalH, -100.0F, 100.0F);
                    RenderSystem.setProjectionMatrix(glowOrtho, VertexSorter.BY_Z);
                    prepareFramebuffer(glowFb, glowQuadW, glowQuadH);

                    glowTextLeft = (float) padding + (textLeft - baseX);
                    glowYY = (float) padding + (contentH - (float) h) / 2.0F;

                    FontRenderer previousGlowFont = batcher.setFont(font);
                    try {
                        drawGlowSilhouette(batcher, font, strings, glowTextLeft, textAreaW, glowYY, lineHeight);
                    } finally {
                        batcher.setFont(previousGlowFont);
                    }

                    // σ（剪影纹理像素）：可见尾部 ≈ 2.4σ ≈ range 屏幕单位；两轴不等等时按较小者保守选降采样级
                    float sigmaX = glowRange * Math.max(Math.abs(scaleX), 0.0001F) / SIGMA_FACTOR;
                    float sigmaY = glowRange * Math.max(Math.abs(scaleY), 0.0001F) / SIGMA_FACTOR;
                    float sigmaMin = Math.min(sigmaX, sigmaY);
                    int levels = (int) Math.round(Math.log(Math.max(sigmaMin, 0.0001F) / DOWNSAMPLE_TARGET_SIGMA) / LN2);
                    levels = Math.max(0, Math.min(levels, MAX_DOWNSAMPLE_LEVELS));
                    while (levels > 0 && ((glowQuadW >> levels) < 2 || (glowQuadH >> levels) < 2)) {
                        levels--;
                    }

                    blurredTex = buildGlowBlurChain(stack, batcher, downsampleProgram, blurProgram,
                        glowFb.getMainTexture(), glowQuadW, glowQuadH, levels, sigmaX, sigmaY);
                }
            }
        }

        /* ---------- 合成回主画面（与 BBS 原生相同的变换；混合状态由各着色器 JSON blend 决定） ---------- */
        fb.beginWrite(true);
        subtitle.box.set(x - (float) fw * placement.anchorX, y - (float) fh * placement.anchorY, (float) fw, (float) fh, width);
        RenderSystem.setProjectionMatrix(ortho, VertexSorter.BY_Z);
        Transform transform = new Transform();
        // JOML lerp 的 t=1 才取目标值；正常播放 factor=1，必须直接传 factor，否则旋转等变换会被插回默认值。
        transform.lerp(subtitle.transform, subtitle.factor);
        stack.push();
        stack.translate(x, y, 0.0F);
        MatrixStackUtils.applyTransform(stack, transform);

        if (blur != null) {
            blur.set(subtitle.shadow, subtitle.shadowOpaque ? 1.0F : 0.0F);
        }
        if (textureSize != null) {
            textureSize.set((float) texture.width, (float) texture.height);
        }

        float drawX = (float) (-fw) * placement.anchorX;
        float drawY = (float) (-fh) * placement.anchorY;

        if (blurredTex != null && glowMaskTex != null && glowProgram != null) {
            // 发光 quad 对齐：主层 (5,5) 对应剪影画布 (P,P) → 发光 quad 左上角 = 主层左上角 − (P−5)·scale
            float glowDrawX = drawX - (float) (GLOW_PADDING - 5) * scaleX;
            float glowDrawY = drawY - (float) (GLOW_PADDING - 5) * scaleY;
            // 渐变矩形按扩边后的剪影画布归一化（剪影画布 UV 与主画布同向）
            float rectU0 = glowTextLeft / glowTotalW;
            float rectU1 = (glowTextLeft + textAreaW) / glowTotalW;
            float rectV0 = glowYY / glowTotalH;
            float rectV1 = (glowYY + (float) h) / glowTotalH;

            // 1) 向外光晕：先画（衬在主层文字下面）
            if (glowOutward) {
                drawGlowComposite(batcher, glowProgram, blurredTex, glowMaskTex, alpha,
                    glowDrawX, glowDrawY, (float) glowQuadW, (float) glowQuadH, 0,
                    glowGradient, glowVertical, glowSingle, glowGrad1, glowGrad2, glowIntensity,
                    rectU0, rectV0, rectU1, rectV1, glowShiftU, glowShiftV);
            }

            // 2) 主层：BBS 原生离屏文本纹理（此时带阴影参数与 anchor 偏移）
            batcher.texturedBox(supplier, texture.id, Colors.setA(-1, alpha), drawX, drawY, (float) texture.width, (float) texture.height,
                0.0F, 0.0F, (float) texture.width, (float) texture.height, texture.width, texture.height);

            // 3) 向内柔光：后画（叠在文字内缘）
            if (glowInward) {
                drawGlowComposite(batcher, glowProgram, blurredTex, glowMaskTex, alpha,
                    glowDrawX, glowDrawY, (float) glowQuadW, (float) glowQuadH, 1,
                    glowGradient, glowVertical, glowSingle, glowGrad1, glowGrad2, glowIntensity,
                    rectU0, rectV0, rectU1, rectV1, glowShiftU, glowShiftV);
            }
        } else {
            // 无发光（或发光着色器不可用）：仅主层
            batcher.texturedBox(supplier, texture.id, Colors.setA(-1, alpha), drawX, drawY, (float) texture.width, (float) texture.height,
                0.0F, 0.0F, (float) texture.width, (float) texture.height, texture.width, texture.height);
        }

        stack.pop();
    }

    /* ======================================================================
     *  离屏帧缓冲工具
     * ====================================================================== */

    /** 只在尺寸变化时重分配纹理（BBS 的 Texture.setSize 每次都会 glTexImage2D），随后绑定并清为全透明黑。 */
    private static void prepareFramebuffer(Framebuffer framebuffer, int w, int h) {
        Texture tex = framebuffer.getMainTexture();
        if (tex.width != w || tex.height != h) {
            framebuffer.resize(w, h);
        }
        RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
        framebuffer.applyClear();
    }

    /* ======================================================================
     *  发光模糊链（降采样 + 可分离高斯）
     * ====================================================================== */

    /**
     * 从剪影 A 构建模糊结果 C_ds：
     * A → D1 → … → A_ds（{@code levels} 级 2× 盒式降采样，每级一个全屏 quad），
     * 再横高斯（A_ds → B_ds）、纵高斯（B_ds → C_ds），返回 C_ds 的纹理。
     */
    private static Texture buildGlowBlurChain(MatrixStack stack, Batcher2D batcher,
                                              ShaderProgram downsampleProgram, ShaderProgram blurProgram,
                                              Texture silhouetteTex, int glowW, int glowH,
                                              int levels, float sigmaX, float sigmaY) {
        Texture current = silhouetteTex;
        int curW = glowW;
        int curH = glowH;
        int nextWork = 0;

        for (int i = 0; i < levels; i++) {
            int dstW = Math.max(1, (curW + 1) / 2);
            int dstH = Math.max(1, (curH + 1) / 2);
            Framebuffer dst = getGlowWorkFramebuffer(nextWork % GLOW_WORK_BUFFERS);
            nextWork++;

            RenderSystem.setProjectionMatrix((new Matrix4f()).ortho(0.0F, (float) dstW, 0.0F, (float) dstH, -100.0F, 100.0F), VertexSorter.BY_Z);
            prepareFramebuffer(dst, dstW, dstH);
            setVec2Uniform(downsampleProgram.getUniform("TextureSize"), curW, curH);
            drawFullscreenPass(stack, batcher, downsampleProgram, current, dstW, dstH);

            current = dst.getMainTexture();
            curW = dstW;
            curH = dstH;
        }

        // 降采样后 σ 折算到降采样像素空间（两轴公用同一 DS = 2^levels）
        float ds = (float) (1 << levels);

        Framebuffer hFb = getGlowWorkFramebuffer(nextWork % GLOW_WORK_BUFFERS);
        nextWork++;
        runBlurPass(stack, batcher, blurProgram, current, hFb, curW, curH, 1.0F, 0.0F, sigmaX / ds);

        Framebuffer vFb = getGlowWorkFramebuffer(nextWork % GLOW_WORK_BUFFERS);
        runBlurPass(stack, batcher, blurProgram, hFb.getMainTexture(), vFb, curW, curH, 0.0F, 1.0F, sigmaY / ds);

        return vFb.getMainTexture();
    }

    private static void runBlurPass(MatrixStack stack, Batcher2D batcher, ShaderProgram blurProgram,
                                    Texture src, Framebuffer dst, int w, int h,
                                    float dirX, float dirY, float sigma) {
        RenderSystem.setProjectionMatrix((new Matrix4f()).ortho(0.0F, (float) w, 0.0F, (float) h, -100.0F, 100.0F), VertexSorter.BY_Z);
        prepareFramebuffer(dst, w, h);

        setVec2Uniform(blurProgram.getUniform("TextureSize"), src.width, src.height);
        net.minecraft.client.gl.GlUniform dir = blurProgram.getUniform("BlurDir");
        if (dir != null) {
            dir.set(dirX, dirY);
        }
        net.minecraft.client.gl.GlUniform sigmaUniform = blurProgram.getUniform("BlurSigma");
        if (sigmaUniform != null) {
            sigmaUniform.set(sigma);
        }

        drawFullscreenPass(stack, batcher, blurProgram, src, w, h);
    }

    /** 离屏全屏 pass：着色器以 JSON blend（ONE / ZERO 覆盖写）决定混合，不受全局混合状态影响。 */
    private static void drawFullscreenPass(MatrixStack stack, Batcher2D batcher, ShaderProgram program,
                                           Texture src, int dstW, int dstH) {
        stack.push();
        stack.loadIdentity();
        try {
            batcher.texturedBox(() -> program, src.id, Colors.setA(-1, 1.0F), 0.0F, 0.0F, (float) dstW, (float) dstH,
                0.0F, 0.0F, (float) src.width, (float) src.height, src.width, src.height);
        } finally {
            stack.pop();
        }
    }

    private static void setVec2Uniform(net.minecraft.client.gl.GlUniform uniform, int x, int y) {
        if (uniform != null) {
            uniform.set((float) x, (float) y);
        }
    }

    /* ======================================================================
     *  文本绘制
     * ====================================================================== */

    private static void drawTextLines(Batcher2D batcher, FontRenderer font, List<String> strings,
                                      float textLeft, float textAreaW, float yy0, int lineHeight, int h,
                                      int subColor, boolean shadow, boolean gradient, int grad1, int grad2, boolean vertical) {
        float yy = yy0;

        if (!gradient) {
            // 完全复刻 BBS 原生的单色整行绘制
            for (String string : strings) {
                String line = string.trim();
                int xx = (int) (textLeft + (textAreaW - (float) font.getWidth(line)) / 2.0F);
                batcher.text(line, (float) xx, (float) ((int) yy), Colors.setA(subColor, 1.0F), shadow);
                yy += (float) lineHeight;
            }
            return;
        }

        if (vertical) {
            // 垂直渐变：每行取行中心 y 在整块文本高度内的比例
            for (String string : strings) {
                String line = string.trim();
                int xx = (int) (textLeft + (textAreaW - (float) font.getWidth(line)) / 2.0F);
                float center = yy + (float) font.getHeight() / 2.0F;
                float t = h <= 0 ? 0.0F : clamp01((center - yy0) / (float) h);
                int color = Colors.lerp(grad1, grad2, t);
                batcher.text(line, (float) xx, (float) ((int) yy), Colors.setA(color, 1.0F), shadow);
                yy += (float) lineHeight;
            }
            return;
        }

        // 水平渐变：逐字符取字中心 x 在文本区宽度内的比例
        for (String string : strings) {
            String line = string.trim();
            int xx = (int) (textLeft + (textAreaW - (float) font.getWidth(line)) / 2.0F);
            drawHorizontalGradientLine(batcher, font, line, textLeft, textAreaW, xx, (int) yy, grad1, grad2, shadow);
            yy += (float) lineHeight;
        }
    }

    private static void drawHorizontalGradientLine(Batcher2D batcher, FontRenderer font, String line,
                                                   float textLeft, float textAreaW, int startX, int y,
                                                   int grad1, int grad2, boolean shadow) {
        int x = startX;
        int i = 0;
        int length = line.length();

        while (i < length) {
            int cp = line.codePointAt(i);
            int cpCount = Character.charCount(cp);

            if (cp == '§' && i + cpCount < length) {
                // 格式码整段跳过（§ + 码字符）：渐变优先于 § 颜色码 / 样式码
                int next = line.codePointAt(i + cpCount);
                i += cpCount + Character.charCount(next);
                continue;
            }

            String glyph = line.substring(i, i + cpCount);
            i += cpCount;

            int glyphWidth = font.getWidth(glyph);
            float center = (float) x + (float) glyphWidth / 2.0F;
            float t = textAreaW <= 0.0F ? 0.0F : clamp01((center - textLeft) / textAreaW);
            int color = Colors.lerp(grad1, grad2, t);
            batcher.text(glyph, (float) x, (float) y, Colors.setA(color, 1.0F), shadow);
            x += glyphWidth;
        }
    }

    /** 发光剪影：纯白、无阴影、字形排版与主文本一致（在 P 扩边画布坐标系中；只取 alpha 通道参与模糊）。 */
    private static void drawGlowSilhouette(Batcher2D batcher, FontRenderer font, List<String> strings,
                                           float textLeft, float textAreaW, float yy0, int lineHeight) {
        float yy = yy0;

        for (String string : strings) {
            String line = string.trim();
            int xx = (int) (textLeft + (textAreaW - (float) font.getWidth(line)) / 2.0F);
            batcher.text(line, (float) xx, (float) ((int) yy), -1, false);
            yy += (float) lineHeight;
        }
    }

    /* ======================================================================
     *  发光合成
     * ====================================================================== */

    /**
     * 把模糊结果 C_ds 与原始剪影 A 一次性合成到主画面：
     * {@code Sampler0 = blurredTex（C_ds）}，{@code Sampler1 = silhouetteTex（A）}；
     * 加法混合由 {@code bcp_subtitles_glow.json} 的 blend（srcRGB=SRC_ALPHA / dstRGB=ONE，
     * alpha = ONE / ONE_MINUS_SRC_ALPHA）在着色器 bind 时自动生效。
     */
    private static void drawGlowComposite(Batcher2D batcher, ShaderProgram glowProgram,
                                          Texture blurredTex, Texture silhouetteTex,
                                          float alpha, float x, float y, float w, float h, int part,
                                          boolean gradient, boolean vertical, int single, int grad1, int grad2, float intensity,
                                          float rectU0, float rectV0, float rectU1, float rectV1,
                                          float shiftU, float shiftV) {
        net.minecraft.client.gl.GlUniform color1 = glowProgram.getUniform("GlowColor1");
        net.minecraft.client.gl.GlUniform color2 = glowProgram.getUniform("GlowColor2");
        net.minecraft.client.gl.GlUniform gradientUniform = glowProgram.getUniform("GlowGradient");
        net.minecraft.client.gl.GlUniform verticalUniform = glowProgram.getUniform("GlowVertical");
        net.minecraft.client.gl.GlUniform partUniform = glowProgram.getUniform("GlowPart");
        net.minecraft.client.gl.GlUniform strengthUniform = glowProgram.getUniform("GlowStrength");
        net.minecraft.client.gl.GlUniform rectUniform = glowProgram.getUniform("GlowRect");
        net.minecraft.client.gl.GlUniform shiftUniform = glowProgram.getUniform("GlowShift");

        if (gradient) {
            setUniformColor(color1, grad1);
            setUniformColor(color2, grad2);
        } else {
            setUniformColor(color1, single);
            setUniformColor(color2, single);
        }
        if (gradientUniform != null) {
            gradientUniform.set(gradient ? 1.0F : 0.0F);
        }
        if (verticalUniform != null) {
            verticalUniform.set(vertical ? 1.0F : 0.0F);
        }
        if (partUniform != null) {
            partUniform.set((float) part);
        }
        if (strengthUniform != null) {
            strengthUniform.set(intensity);
        }
        if (rectUniform != null) {
            rectUniform.set(rectU0, rectV0, rectU1, rectV1);
        }
        if (shiftUniform != null) {
            shiftUniform.set(shiftU, shiftV);
        }

        // 纹理单元 1 = Sampler1（原始剪影）；单元 0（C_ds）由 batcher.texturedBox 内部绑定
        RenderSystem.setShaderTexture(1, silhouetteTex.id);

        batcher.texturedBox(() -> glowProgram, blurredTex.id, Colors.setA(-1, alpha), x, y, w, h,
            0.0F, 0.0F, (float) blurredTex.width, (float) blurredTex.height, blurredTex.width, blurredTex.height);
    }

    private static void setUniformColor(net.minecraft.client.gl.GlUniform uniform, int argb) {
        if (uniform == null) {
            return;
        }
        uniform.set(Colors.getR(argb), Colors.getG(argb), Colors.getB(argb), Colors.getA(argb));
    }

    private static float clamp01(float value) {
        return value < 0.0F ? 0.0F : (value > 1.0F ? 1.0F : value);
    }
}