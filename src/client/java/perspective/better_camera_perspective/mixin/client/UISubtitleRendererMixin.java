package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.ui.film.UISubtitleRenderer;
import mchorse.bbs_mod.ui.framework.elements.utils.Batcher2D;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.client.render.BcpSubtitleRenderer;

import java.util.List;

/**
 * V1.8.1-Alpha：字幕渲染入口分流。
 *
 * <p>BBS 原生 {@code UISubtitleRenderer.renderSubtitles(stack, batcher, subtitles)} 在 HEAD 处判断：
 * 只要本帧字幕里存在启用了「文本渐变」「文本发光」或具有可见旋转的字幕，就取消原方法，
 * 改调 {@link BcpSubtitleRenderer#renderSubtitles}（内部保留原生流程并修正旋转插值）。</p>
 *
 * <p>全部字幕均未启用扩展且无旋转时直接放行，行为与未安装本模组时完全一致；
 * 两种路径在同一帧内不会并存，因此互斥失败时也不会出现「原生 + 增强」双重渲染。</p>
 */
@Environment(EnvType.CLIENT)
@Mixin(UISubtitleRenderer.class)
public class UISubtitleRendererMixin {
    @Inject(method = "renderSubtitles", at = @At("HEAD"), cancellable = true)
    private static void bcp$renderSubtitles(MatrixStack stack, Batcher2D batcher, List subtitles, CallbackInfo ci) {
        if (BcpSubtitleRenderer.needsEnhancedRendering(subtitles)) {
            ci.cancel();
            BcpSubtitleRenderer.renderSubtitles(stack, batcher, subtitles);
        }
    }
}