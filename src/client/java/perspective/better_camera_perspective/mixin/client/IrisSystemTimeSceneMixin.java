package perspective.better_camera_perspective.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.client.time.BcpSceneClock;

/**
 * Iris 自身每帧时间更新完成后的场景相位同步。
 *
 * <p>Iris 的 WorldRenderer HEAD 回调会依次写入 cloudTime，并调用
 * {@code SystemTimeUniforms.TIMER.beginFrame(limitTime)} 累加真实帧时间。
 * 仅在 WorldRenderer HEAD 写一次无法跨越不同 Mixin 的应用顺序；这里在
 * {@code beginFrame} 返回后恢复同一条场景相位，保证水波、水下植物和其他
 * 读取 frameTimeCounter 的光影效果看到最终一致的时间。</p>
 *
 * <p>目标通过字符串声明并标记 {@link Pseudo}，未安装 Iris 时不加载本注入；
 * 方法布局变化时也不影响游戏启动，原 WorldRenderer 入口同步仍然保留。</p>
 */
@Pseudo
@Environment(EnvType.CLIENT)
@Mixin(targets = "net.irisshaders.iris.uniforms.SystemTimeUniforms$Timer", remap = false)
public abstract class IrisSystemTimeSceneMixin {
    @Inject(method = "beginFrame(J)V", at = @At("RETURN"), remap = false, require = 0)
    private void bcp$afterIrisTimer(long now, CallbackInfo ci) {
        BcpSceneClock.onIrisTimerUpdated();
    }
}
