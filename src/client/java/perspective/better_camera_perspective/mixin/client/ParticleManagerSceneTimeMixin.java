package perspective.better_camera_perspective.mixin.client;

import com.google.common.collect.EvictingQueue;
import java.util.Collection;
import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.particle.EmitterParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.client.time.BcpSceneClock;

/** 普通粒子按场景整数 tick 补步，小数相位用于渲染插值。 */
@Environment(EnvType.CLIENT)
@Mixin(ParticleManager.class)
public abstract class ParticleManagerSceneTimeMixin {
    @Shadow private Map<ParticleTextureSheet, Queue<Particle>> particles;
    @Shadow private Queue<EmitterParticle> newEmitterParticles;
    @Shadow private Queue<Particle> newParticles;

    @Unique private long bcp$lastSyncedSceneInt = Long.MIN_VALUE;

    @Shadow
    private void tickParticles(Collection<Particle> particles) {
        throw new AssertionError();
    }

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void bcp$sceneTick(CallbackInfo ci) {
        if (!BcpSceneClock.isActive()) {
            this.bcp$lastSyncedSceneInt = Long.MIN_VALUE;
            return;
        }
        this.bcp$syncParticlesToScene();
        ci.cancel();
    }

    @Inject(method = "renderParticles", at = @At("HEAD"))
    private void bcp$syncBeforeRender(CallbackInfo ci) {
        if (BcpSceneClock.isActive()) {
            this.bcp$syncParticlesToScene();
        }
    }

    @ModifyVariable(method = "renderParticles", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private float bcp$renderParticleDelta(float tickDelta) {
        return BcpSceneClock.isActive() ? BcpSceneClock.fracSceneTicks() : tickDelta;
    }

    @Unique
    private void bcp$syncParticlesToScene() {
        long now = (long) Math.floor(BcpSceneClock.sceneTicks());
        if (this.bcp$lastSyncedSceneInt == Long.MIN_VALUE) {
            this.bcp$lastSyncedSceneInt = now;
        }
        long diff = now - this.bcp$lastSyncedSceneInt;
        if (diff < 0L) {
            diff = 0L;
        }
        int steps = (int) Math.min(diff, BcpSceneClock.MAX_PARTICLE_STEPS_PER_FRAME);
        for (int step = 0; step < steps; ++step) {
            for (Queue<Particle> queue : this.particles.values()) {
                this.tickParticles(queue);
            }
            Iterator<EmitterParticle> iterator = this.newEmitterParticles.iterator();
            while (iterator.hasNext()) {
                EmitterParticle emitter = iterator.next();
                emitter.tick();
                if (!emitter.isAlive()) {
                    iterator.remove();
                }
            }
            this.bcp$drainNewParticles();
        }
        this.bcp$lastSyncedSceneInt = now;
        // steps=0 也要排空队列，新生粒子不能卡在暂存队列。
        this.bcp$drainNewParticles();
    }

    @Unique
    private void bcp$drainNewParticles() {
        if (this.newParticles.isEmpty()) {
            return;
        }
        Queue<Particle> drained = EvictingQueue.create(16384);
        Particle particle;
        while ((particle = this.newParticles.poll()) != null) {
            drained.add(particle);
        }
        for (Particle queued : drained) {
            this.particles.computeIfAbsent(queued.getType(), sheet -> EvictingQueue.create(16384)).add(queued);
        }
    }
}
