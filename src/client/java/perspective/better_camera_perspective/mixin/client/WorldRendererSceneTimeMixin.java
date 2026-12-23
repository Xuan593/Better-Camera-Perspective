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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.client.time.BcpSceneClock;

/** 雨雪、云层、雨溅统一读取场景相位；不写回 WorldRenderer.ticks 本体。 */
@Environment(EnvType.CLIENT)
@Mixin(value = WorldRenderer.class, priority = 500)
public abstract class WorldRendererSceneTimeMixin {
    @Shadow private int ticks;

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
        BcpSceneClock.onWorldRender(this.ticks, tickDelta, limitTime);
    }

    @ModifyVariable(
        method = "renderWeather(Lnet/minecraft/client/render/LightmapTextureManager;FDDD)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0
    )
    private float bcp$weatherTickDelta(float tickDelta) {
        return BcpSceneClock.shouldDriveWeatherPhase() ? BcpSceneClock.fracSceneTicks() : tickDelta;
    }

    @Redirect(
        method = "renderWeather(Lnet/minecraft/client/render/LightmapTextureManager;FDDD)V",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/WorldRenderer;ticks:I", opcode = Opcodes.GETFIELD, ordinal = 0)
    )
    private int bcp$weatherTicksRain(WorldRenderer self) {
        return BcpSceneClock.shouldDriveWeatherPhase() ? BcpSceneClock.wholeSceneTicks() : this.ticks;
    }

    @Redirect(
        method = "renderWeather(Lnet/minecraft/client/render/LightmapTextureManager;FDDD)V",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/WorldRenderer;ticks:I", opcode = Opcodes.GETFIELD, ordinal = 1)
    )
    private int bcp$weatherTicksGrid(WorldRenderer self) {
        return BcpSceneClock.shouldDriveWeatherPhase() ? BcpSceneClock.wholeSceneTicks() : this.ticks;
    }

    @Redirect(
        method = "renderWeather(Lnet/minecraft/client/render/LightmapTextureManager;FDDD)V",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/WorldRenderer;ticks:I", opcode = Opcodes.GETFIELD, ordinal = 2)
    )
    private int bcp$weatherTicksSnow(WorldRenderer self) {
        return BcpSceneClock.shouldDriveWeatherPhase() ? BcpSceneClock.wholeSceneTicks() : this.ticks;
    }

    @ModifyVariable(
        method = "renderClouds(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FDDD)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0
    )
    private float bcp$cloudTickDelta(float tickDelta) {
        return BcpSceneClock.SYNC_CLOUDS && BcpSceneClock.shouldDriveWeatherPhase()
            ? BcpSceneClock.fracSceneTicks()
            : tickDelta;
    }

    @Redirect(
        method = "renderClouds(Lnet/minecraft/client/util/math/MatrixStack;Lorg/joml/Matrix4f;FDDD)V",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/WorldRenderer;ticks:I", opcode = Opcodes.GETFIELD, ordinal = 0)
    )
    private int bcp$cloudTicks(WorldRenderer self) {
        return BcpSceneClock.SYNC_CLOUDS && BcpSceneClock.shouldDriveWeatherPhase()
            ? BcpSceneClock.wholeSceneTicks()
            : this.ticks;
    }

    @Inject(method = "tickRainSplashing(Lnet/minecraft/client/render/Camera;)V", at = @At("HEAD"), cancellable = true)
    private void bcp$gateRainSplashing(Camera camera, CallbackInfo ci) {
        if (BcpSceneClock.isActive() && !BcpSceneClock.consumeSplashPermission()) {
            ci.cancel();
        }
    }

    @Redirect(
        method = "tickRainSplashing(Lnet/minecraft/client/render/Camera;)V",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/render/WorldRenderer;ticks:I", opcode = Opcodes.GETFIELD, ordinal = 0)
    )
    private int bcp$splashSeedTicks(WorldRenderer self) {
        return BcpSceneClock.isActive() ? BcpSceneClock.splashSeedTicks() : this.ticks;
    }
}
