package perspective.better_camera_perspective.client.render;

import mchorse.bbs_mod.BBSModClient;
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
 * BCP 自定义着色器加载器（V1.8.1-Alpha）。
 *
 * <p>文本发光需要一张「字形剪影模糊」合成着色器 {@code bcp_subtitles_glow}：
 * 采样离屏剪影纹理，按圆盘采样做柔光扩散，再按发光类型（向外 / 向内 / 向外+向内）、
 * 强度与范围输出带透明度衰减的光晕。着色器资源位于：
 * {@code assets/better_camera_perspective/shaders/core/bcp_subtitles_glow.{json,vsh,fsh}}。</p>
 *
 * <p>MC 1.20.1 的 {@link ShaderProgram} 只会从 {@code minecraft:shaders/core/<name>.*} 取资源，
 * 因此这里提供一个与 BBS 同思路的代理 {@link ResourceFactory}：把 {@code minecraft:shaders/core/*}
 * 重定向到 {@code better_camera_perspective:shaders/core/*}。</p>
 *
 * <p>重建时机：以 {@link BBSShaders#getSubtitlesProgram()} 的实例身份作为「BBS 着色器代次」。
 * 资源重载后 BBS 会重建自己的着色器（实例变化），本类据此在下一次渲染时懒重建，
 * 不依赖额外的重载监听；加载失败只记录一次错误并禁用发光，不影响主字幕渲染。</p>
 */
@Environment(EnvType.CLIENT)
public final class BcpShaders {
    private static final Logger LOGGER = LoggerFactory.getLogger("better_camera_perspective");

    /** 发光合成着色器名（对应 shaders/core/bcp_subtitles_glow.*）。 */
    public static final String GLOW_PROGRAM = "bcp_subtitles_glow";

    private static final String BCP_NAMESPACE = "better_camera_perspective";
    private static final String MC_NAMESPACE = "minecraft";
    private static final String CORE_MARKER = "/core/";

    private static ShaderProgram glowProgram;
    /** 上一次尝试加载所对应的 BBS 字幕着色器实例（null 表示尚未与任何实例绑定）。 */
    private static ShaderProgram glowBuiltFor;
    private static boolean glowAttempted;

    private BcpShaders() {
    }

    /** 取发光着色器；BBS 着色器代次变化（如资源重载）后自动重建。失败返回 null。 */
    public static ShaderProgram getGlowProgram() {
        ShaderProgram currentSubtitles = BBSShaders.getSubtitlesProgram();

        if (glowAttempted && glowBuiltFor == currentSubtitles) {
            return glowProgram;
        }

        glowAttempted = true;
        glowBuiltFor = currentSubtitles;
        closeGlow();

        if (currentSubtitles == null) {
            return null;
        }

        try {
            ResourceFactory base = MinecraftClient.getInstance().getResourceManager();
            ResourceFactory proxy = id -> {
                Identifier target = id;
                if (MC_NAMESPACE.equals(id.getNamespace()) && id.getPath().contains(CORE_MARKER)) {
                    target = new Identifier(BCP_NAMESPACE, id.getPath());
                }
                return base.getResource(target);
            };

            glowProgram = new ShaderProgram(proxy, GLOW_PROGRAM, VertexFormats.POSITION_TEXTURE_COLOR);
            LOGGER.info("[BCP] 文本发光着色器 {} 加载成功", GLOW_PROGRAM);
        } catch (Throwable t) {
            glowProgram = null;
            LOGGER.error("[BCP] 文本发光着色器 {} 加载失败：文本发光本次不可用（其余渲染不受影响）", GLOW_PROGRAM, t);
        }

        return glowProgram;
    }

    private static void closeGlow() {
        if (glowProgram != null) {
            try {
                glowProgram.close();
            } catch (Throwable ignored) {
            }
            glowProgram = null;
        }
    }
}