package perspective.better_camera_perspective.client.render;

import mchorse.bbs_mod.client.BBSShaders;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.resource.ResourceFactory;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * BCP 自定义着色器加载器（V1.8.1-Alpha，规划 6.3.8 方案二）。
 *
 * <p>文本发光（真实发光）由三个着色器协作完成：</p>
 * <ul>
 *   <li>{@code bcp_subtitles_downsample}：2× 盒式降采样（4 点线性采样，把二值方块字形剪影逐步变软）；</li>
 *   <li>{@code bcp_subtitles_blur}：可分离高斯单趟（17-tap，{@code BlurDir} + {@code BlurSigma}）；</li>
 *   <li>{@code bcp_subtitles_glow}：合成着色器（{@code Sampler0} = 模糊结果、{@code Sampler1} = 原始剪影；
 *       向外 = blurred，向内 = (1 − blurred) × mask；颜色 / 渐变 / 强度 / 发光部位 + 加法混合）。</li>
 * </ul>
 * 着色器资源位于 {@code assets/better_camera_perspective/shaders/core/bcp_subtitles_*.{json,vsh,fsh}}。
 *
 * <p>MC 1.20.1 的 {@link ShaderProgram} 只会从 {@code minecraft:shaders/core/<name>.*} 取资源，
 * 因此这里提供一个与 BBS 同思路的代理 {@link ResourceFactory}：把 {@code minecraft:shaders/core/*}
 * 重定向到 {@code better_camera_perspective:shaders/core/*}。</p>
 *
 * <p>重建时机：以 {@link BBSShaders#getSubtitlesProgram()} 的实例身份作为「BBS 着色器代次」。
 * 资源重载后 BBS 会重建自己的着色器（实例变化），本类据此在下一次渲染时懒重建，
 * 不依赖额外的重载监听；任一加载失败只记录一次错误，渲染端按「发光不可用」降级，
 * 不影响主字幕渲染。</p>
 */
@Environment(EnvType.CLIENT)
public final class BcpShaders {
    private static final Logger LOGGER = LoggerFactory.getLogger("better_camera_perspective");

    /** 发光合成着色器名（对应 shaders/core/bcp_subtitles_glow.*）。 */
    public static final String GLOW_PROGRAM = "bcp_subtitles_glow";
    /** 降采样着色器名（对应 shaders/core/bcp_subtitles_downsample.*）。 */
    public static final String DOWNSAMPLE_PROGRAM = "bcp_subtitles_downsample";
    /** 可分离高斯着色器名（对应 shaders/core/bcp_subtitles_blur.*）。 */
    public static final String BLUR_PROGRAM = "bcp_subtitles_blur";

    private static final String BCP_NAMESPACE = "better_camera_perspective";
    private static final String MC_NAMESPACE = "minecraft";
    private static final String CORE_MARKER = "/core/";

    private static ShaderProgram glowProgram;
    private static ShaderProgram downsampleProgram;
    private static ShaderProgram blurProgram;
    /** 上一次尝试加载所对应的 BBS 字幕着色器实例（null 表示尚未与任何实例绑定）。 */
    private static ShaderProgram builtFor;
    private static boolean attempted;

    private BcpShaders() {
    }

    /** 取发光合成着色器；BBS 着色器代次变化（如资源重载）后自动重建。失败返回 null。 */
    public static ShaderProgram getGlowProgram() {
        ensureBuilt();
        return glowProgram;
    }

    /** 取降采样着色器；失败返回 null。 */
    public static ShaderProgram getDownsampleProgram() {
        ensureBuilt();
        return downsampleProgram;
    }

    /** 取可分离高斯着色器；失败返回 null。 */
    public static ShaderProgram getBlurProgram() {
        ensureBuilt();
        return blurProgram;
    }

    /** 当前这一代次的三个发光着色器是否全部就绪（任一缺失 → 本次发光管线降级为不发光）。 */
    public static boolean isGlowPipelineReady() {
        ensureBuilt();
        return glowProgram != null && downsampleProgram != null && blurProgram != null;
    }

    private static void ensureBuilt() {
        ShaderProgram currentSubtitles = BBSShaders.getSubtitlesProgram();

        if (attempted && builtFor == currentSubtitles) {
            return;
        }

        attempted = true;
        builtFor = currentSubtitles;
        closeAll();

        if (currentSubtitles == null) {
            return;
        }

        ResourceFactory base = MinecraftClient.getInstance().getResourceManager();
        ResourceFactory proxy = id -> {
            Identifier target = id;
            if (MC_NAMESPACE.equals(id.getNamespace()) && id.getPath().contains(CORE_MARKER)) {
                target = new Identifier(BCP_NAMESPACE, id.getPath());
            }
            return base.getResource(target);
        };

        downsampleProgram = load(proxy, DOWNSAMPLE_PROGRAM);
        blurProgram = load(proxy, BLUR_PROGRAM);
        glowProgram = load(proxy, GLOW_PROGRAM);
    }

    private static ShaderProgram load(ResourceFactory proxy, String name) {
        try {
            ShaderProgram program = new ShaderProgram(proxy, name, VertexFormats.POSITION_TEXTURE_COLOR);
            LOGGER.info("[BCP] 文本发光着色器 {} 加载成功", name);
            return program;
        } catch (Throwable t) {
            LOGGER.error("[BCP] 文本发光着色器 {} 加载失败：本次文本发光不可用（其余渲染不受影响）", name, t);
            return null;
        }
    }

    private static void closeAll() {
        close(glowProgram);
        close(downsampleProgram);
        close(blurProgram);
        glowProgram = null;
        downsampleProgram = null;
        blurProgram = null;
    }

    private static void close(ShaderProgram program) {
        if (program != null) {
            try {
                program.close();
            } catch (Throwable ignored) {
            }
        }
    }
}