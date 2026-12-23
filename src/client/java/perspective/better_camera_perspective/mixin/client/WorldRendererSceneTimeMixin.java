package perspective.better_camera_perspective.mixin.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import org.joml.Matrix4f;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.client.time.BcpSceneClock;

/**
 * 「场景变速」渲染端注入（V1.9-Alpha，priority 500）。
 *
 * <p>不再往 {@code WorldRenderer} 的任何渲染方法体里插入指令（Sodium 的
 * {@code @Overwrite renderClouds} 与 Sodium Extra fast_weather 的 HEAD-cancel 会拦截）。
 * 改为「ticks 字段伪装」：{@code render} HEAD 保存原值并写入
 * {@code floor(sceneTicks)}，RETURN 恢复。原版 {@code renderWeather} /
 * {@code renderClouds}、Sodium 云层与 Sodium Extra fast_weather 读取的都是这个字段，
 * 一处伪装同时覆盖。</p>
 *
 * <p>小数相位仅通过 {@code renderWeather} 的 {@code tickDelta} 入参改参送入（不改
 * {@code render} 的总 tickDelta，实体插值与方块动画照旧）；雨溅仅做「每场景整数 tick
 * 至多一次」门控与种子改读。</p>
 */
@Environment(EnvType.CLIENT)
@Mixin(value = WorldRenderer.class, priority = 500)
public abstract class WorldRendererSceneTimeMixin {
    @Shadow private int ticks;

    @Unique private int bcp$savedTicks;
    @Unique private boolean bcp$ticksSpoofed;

    @Inject(
        method = "render(Lnet/minecraft/client/util/math/MatrixStack;FJZLnet/minecraft/client/render/Camera;Lnet/minecraft/client/render/GameRenderer;Lnet/minecraft/client/render/LightmapTextureManager;Lorg/joml/Matrix4f;)V",
        at = @At("HEAD")
    )
    private void bcp$onWorldRender(
        MatrixStack matrices,
        float tickDelta,
        long limitTime,
        boolean renderBlockOutline,
        Camera camera,
        GameRenderer gameRenderer,
        LightmapTextureManager lightmapTextureManager,
        Matrix4f projectionMatrix,
        CallbackInfo ci
    ) {
        // 上一帧若异常退出未恢复，先还原真实 ticks 再采样。
        if (this.bcp$ticksSpoofed) {
            this.ticks = this.bcp$savedTicks;
            this.bcp$ticksSpoofed = false;
        }
        BcpSceneClock.onWorldRender(this.ticks, tickDelta, limitTime);
        if (BcpSceneClock.shouldSpoofTicks()) {
            this.bcp$savedTicks = this.ticks;
            this.bcp$ticksSpoofed = true;
            this.ticks = BcpSceneClock.wholeSceneTicks();
        }
    }

    @Inject(
        method = "render(Lnet/minecraft/client/util/math/MatrixStack;FJZLnet/minecraft/client/render/Camera;Lnet/minecraft/client/render/GameRenderer;Lnet/minecraft/client/render/LightmapTextureManager;Lorg/joml/Matrix4f;)V",
        at = @At("RETURN")
    )
    private void bcp$restoreTicks(
        MatrixStack matrices,
        float tickDelta,
        long limitTime,
        boolean renderBlockOutline,
        Camera camera,
        GameRenderer gameRenderer,
        LightmapTextureManager lightmapTextureManager,
        Matrix4f projectionMatrix,
        CallbackInfo ci
    ) {
        if (this.bcp$ticksSpoofed) {
            this.ticks = this.bcp$savedTicks;
            this.bcp$ticksSpoofed = false;
        }
    }

    /** 只改 renderWeather 的 tickDelta 入参（argsOnly），不依赖方法体指令，@Overwrite 不影响。 */
    @ModifyVariable(
        method = "renderWeather(Lnet/minecraft/client/render/LightmapTextureManager;FDDD)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0
    )
    private float bcp$weatherTickDelta(float tickDelta) {
        return BcpSceneClock.shouldSpoofTicks() ? BcpSceneClock.fracSceneTicks() : tickDelta;
    }

    /** 雨溅：每个场景整数 tick 至多放行一次（慢放变稀、定格时不再生成）。 */
    @Inject(method = "tickRainSplashing(Lnet/minecraft/client/render/Camera;)V", at = @At("HEAD"), cancellable = true)
    private void bcp$gateRainSplashing(Camera camera, CallbackInfo ci) {
        if (BcpSceneClock.isActive() && !BcpSceneClock.consumeSplashPermission()) {
            ci.cancel();
        }
    }

    /** tickRainSplashing 在 GameRenderer.tick 调用（不在 render 内），种子单独改读场景整数 tick。 */
    @Redirect(
        method = "tickRainSplashing(Lnet/minecraft/client/render/Camera;)V",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/WorldRenderer;ticks:I", opcode = Opcodes.GETFIELD, ordinal = 0)
    )
    private int bcp$splashSeedTicks(WorldRenderer self) {
        return BcpSceneClock.shouldSpoofTicks() ? BcpSceneClock.splashSeedTicks() : this.ticks;
    }
}