package perspective.better_camera_perspective.client.render;

import com.mojang.blaze3d.platform.GlStateManager.DstFactor;
import com.mojang.blaze3d.platform.GlStateManager.SrcFactor;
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
import net.minecraft.client.gl.GlUniform;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import perspective.better_camera_perspective.api.BcpSubtitleAccess;
import perspective.better_camera_perspective.data.TextGlowFrame;

import java.util.List;
import java.util.function.Supplier;

/**
 * 多样字幕增强渲染器（V1.8.1-Alpha）。
 *
 * <p>当某一帧的字幕列表里存在启用了「文本渐变」或「文本发光」的字幕时，
 * {@code UISubtitleRendererMixin} 会取消 BBS 原生的 {@code UISubtitleRenderer.renderSubtitles}，
 * 改由本类渲染。主体流程与 BBS 2.7 原生渲染完全一致（同一离屏文本帧缓冲、
 * 同一排版坐标、同一变换与阴影参数），仅在两处增强：</p>
 *
 * <ol>
 *   <li><b>文本颜色渐变</b>：
 *     <ul>
 *       <li>水平：逐字符取「字中心 x」在文本区内的比例 t，颜色 = lerp(渐变1, 渐变2, t)，
 *           逐字调用 {@code batcher.text} 绘制（遇 § 跳过格式码：渐变优先于 § 颜色码）；</li>
 *       <li>垂直：逐行取「行中心 y」在整块文本高度内的比例 t，整行着色；</li>
 *       <li>未开启渐变：仍走 BBS 原生整行着色（{@code subtitle.color}）。</li>
 *     </ul>
 *   </li>
 *   <li><b>文本发光</b>：把文字以纯白无阴影剪影画进一张同尺寸离屏帧缓冲（同一排版坐标），
 *       再用自有着色器 {@code bcp_subtitles_glow} 在主层前后做光晕合成：
 *       向外光晕画在主层之前（主文字盖住内圈），向内光晕画在主层之后（叠在文字边缘内）。
 *       发光颜色可「跟随文本颜色」（含文本渐变）或自定义单色 / 渐变；强度 0~1、范围 1~30。</li>
 * </ol>
 *
 * <p>所有 GL 状态（投影矩阵、混合、裁剪面）均按 BBS 原逻辑在结束时恢复；
 * 额外的清屏颜色在每次清屏前显式设为全透明黑，确保离屏帧缓冲背景恒为透明。</p>
 */
@Environment(EnvType.CLIENT)
public final class BcpSubtitleRenderer {
    private static final Link GLOW_FRAMEBUFFER_LINK = new Link("better_camera_perspective", "camera_subtitles_glow");
    private static final Link GLOW_TEXTURE_LINK = new Link("better_camera_perspective", "camera_subtitles_glow_tex");

    private BcpSubtitleRenderer() {
    }

    /** 字幕列表中是否有任何字幕需要走增强渲染（渐变或发光）。 */
    public static boolean needsEnhancedRendering(List<?> subtitles) {
        if (subtitles == null || subtitles.isEmpty()) {
            return false;
        }
        for (Object object : subtitles) {
            if (object instanceof BcpSubtitleAccess) {
                BcpSubtitleAccess ext = (BcpSubtitleAccess) object;
                if (ext.bcp$isTextGradient() || ext.bcp$isGlow()) {
                    return true;
                }
            }
        }
        return false;
    }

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

    private static Framebuffer getGlowFramebuffer() {
        return BBSModClient.getFramebuffers().getFramebuffer(GLOW_FRAMEBUFFER_LINK, (f) -> {
            Texture texture = BBSModClient.getTextures().createTexture(GLOW_TEXTURE_LINK);
            texture.setFilter(9728);
            texture.setWrap(33071);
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

        GlUniform blur = program.getUniform("Blur");
        GlUniform textureSize = program.getUniform("TextureSize");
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
                                       GlUniform blur, GlUniform textureSize, Supplier<ShaderProgram> supplier,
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

        if (glowRequested) {
            glowIntensity = ext.bcp$getGlowIntensity();
            glowRange = ext.bcp$getGlowRange();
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
        framebuffer.resize(fw, fh);
        framebuffer.applyClear();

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

        /* ---------- 文本发光：离屏剪影 ---------- */
        ShaderProgram glowProgram = null;
        Texture glowTex = null;
        float glowRangeUnits = 0.0F;

        if (glowOutward || glowInward) {
            glowProgram = BcpShaders.getGlowProgram();
            if (glowProgram != null) {
                Framebuffer glowFb = getGlowFramebuffer();
                glowTex = glowFb.getMainTexture();
                RenderSystem.setProjectionMatrix(contentOrtho, VertexSorter.BY_Z);
                RenderSystem.clearColor(0.0F, 0.0F, 0.0F, 0.0F);
                glowFb.resize(fw, fh);
                glowFb.applyClear();

                FontRenderer previousFont2 = batcher.setFont(font);
                try {
                    drawGlowSilhouette(batcher, font, strings, textLeft, textAreaW, yy0, lineHeight);
                } finally {
                    batcher.setFont(previousFont2);
                }

                // 发光范围单位为「离屏画布像素」，帧缓冲被 placement 缩放过，这里按 scaleX 折算
                glowRangeUnits = glowRange * Math.max(scaleX, 0.0001F);
            } else {
                glowOutward = false;
                glowInward = false;
            }
        }

        /* ---------- 合成回主画面（与 BBS 原生相同的变换与混合） ---------- */
        fb.beginWrite(true);
        subtitle.box.set(x - (float) fw * placement.anchorX, y - (float) fh * placement.anchorY, (float) fw, (float) fh, width);
        RenderSystem.setProjectionMatrix(ortho, VertexSorter.BY_Z);
        Transform transform = new Transform();
        transform.lerp(subtitle.transform, 1.0F - subtitle.factor);
        stack.push();
        stack.translate(x, y, 0.0F);
        MatrixStackUtils.applyTransform(stack, transform);

        if (blur != null) {
            blur.set(subtitle.shadow, subtitle.shadowOpaque ? 1.0F : 0.0F);
        }
        if (textureSize != null) {
            textureSize.set((float) texture.width, (float) texture.height);
        }

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(SrcFactor.SRC_ALPHA, DstFactor.ONE_MINUS_SRC_ALPHA, SrcFactor.ONE, DstFactor.ONE_MINUS_SRC_ALPHA);

        float drawX = (float) (-fw) * placement.anchorX;
        float drawY = (float) (-fh) * placement.anchorY;

        // 渐变矩形（UV 空间）：水平取文本区左右，垂直取文本块上下（v 随排版 y 增大而增大，行 0 在上）
        float rectU0 = textLeft / totalW;
        float rectU1 = (textLeft + textAreaW) / totalW;
        float rectV0 = yy0 / totalH;
        float rectV1 = (yy0 + (float) h) / totalH;

        // 1) 向外光晕：先画（衬在主层文字下面）
        if (glowOutward && glowProgram != null && glowTex != null) {
            drawGlowPass(batcher, glowProgram, glowTex, alpha, drawX, drawY, glowRangeUnits, 0,
                glowGradient, glowVertical, glowSingle, glowGrad1, glowGrad2, glowIntensity,
                rectU0, rectV0, rectU1, rectV1);
        }

        // 2) 主层：BBS 原生离屏文本纹理（此时带阴影参数与 anchor 偏移）
        batcher.texturedBox(supplier, texture.id, Colors.setA(-1, alpha), drawX, drawY, (float) texture.width, (float) texture.height,
            0.0F, 0.0F, (float) texture.width, (float) texture.height, texture.width, texture.height);

        // 3) 向内光晕：后画（叠在文字内缘）
        if (glowInward && glowProgram != null && glowTex != null) {
            drawGlowPass(batcher, glowProgram, glowTex, alpha, drawX, drawY, glowRangeUnits, 1,
                glowGradient, glowVertical, glowSingle, glowGrad1, glowGrad2, glowIntensity,
                rectU0, rectV0, rectU1, rectV1);
        }

        stack.pop();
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

    /** 发光剪影：纯白、无阴影、与主文本完全相同的排版坐标（只取 alpha 通道参与模糊）。 */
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

    private static void drawGlowPass(Batcher2D batcher, ShaderProgram glowProgram, Texture glowTex,
                                     float alpha, float x, float y, float rangeUnits, int part,
                                     boolean gradient, boolean vertical, int single, int grad1, int grad2, float intensity,
                                     float rectU0, float rectV0, float rectU1, float rectV1) {
        GlUniform color1 = glowProgram.getUniform("GlowColor1");
        GlUniform color2 = glowProgram.getUniform("GlowColor2");
        GlUniform gradientUniform = glowProgram.getUniform("GlowGradient");
        GlUniform verticalUniform = glowProgram.getUniform("GlowVertical");
        GlUniform partUniform = glowProgram.getUniform("GlowPart");
        GlUniform strengthUniform = glowProgram.getUniform("GlowStrength");
        GlUniform rangeUniform = glowProgram.getUniform("GlowRange");
        GlUniform rectUniform = glowProgram.getUniform("GlowRect");
        GlUniform sizeUniform = glowProgram.getUniform("TextureSize");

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
        if (rangeUniform != null) {
            rangeUniform.set(rangeUnits);
        }
        if (rectUniform != null) {
            rectUniform.set(rectU0, rectV0, rectU1, rectV1);
        }
        if (sizeUniform != null) {
            sizeUniform.set((float) glowTex.width, (float) glowTex.height);
        }

        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(SrcFactor.SRC_ALPHA, DstFactor.ONE_MINUS_SRC_ALPHA, SrcFactor.ONE, DstFactor.ONE_MINUS_SRC_ALPHA);
        batcher.texturedBox(() -> glowProgram, glowTex.id, Colors.setA(-1, alpha), x, y,
            (float) glowTex.width, (float) glowTex.height,
            0.0F, 0.0F, (float) glowTex.width, (float) glowTex.height, glowTex.width, glowTex.height);
    }

    private static void setUniformColor(GlUniform uniform, int argb) {
        if (uniform == null) {
            return;
        }
        uniform.set(Colors.getR(argb), Colors.getG(argb), Colors.getB(argb), Colors.getA(argb));
    }

    private static float clamp01(float value) {
        return value < 0.0F ? 0.0F : (value > 1.0F ? 1.0F : value);
    }
}