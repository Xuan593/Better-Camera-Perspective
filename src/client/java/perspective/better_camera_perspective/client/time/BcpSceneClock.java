package perspective.better_camera_perspective.client.time;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.client.BBSRendering;
import mchorse.bbs_mod.utils.VideoRecorder;
import mchorse.bbs_mod.utils.clips.Clips;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/**
 * 场景虚拟时钟：只推进场景时间相位，不改变游戏 tick 次数。
 *
 * <p>雨雪、云层、Iris 风场、普通粒子、雨溅共用同一连续相位。激活时按源时间
 * 推进，非激活时按原版 tickDelta 自然流动；进入、退出、seek 均不瞬移。</p>
 */
@Environment(EnvType.CLIENT)
public final class BcpSceneClock {
    /** false：普通暂停/停止时场景按原版常速流动；true：激活期暂停时冻结场景。 */
    public static final boolean FREEZE_ON_PAUSE = false;
    public static final boolean SYNC_CLOUDS = true;
    public static final int MAX_PARTICLE_STEPS_PER_FRAME = 16;
    /** 2^24，同时是 32 与 512 的倍数，保证雨雪格点索引回绕连续。 */
    public static final long WRAP_MOD = 16_777_216L;

    private static boolean active;
    private static boolean weatherDriving;
    private static double sceneTicks;
    private static float shaderCounter;

    private static Clips reportedClips;
    private static boolean reportedClipsValid;
    private static double reportedSource;
    private static boolean reportedPlaying;
    private static long reportedAtRenderSeq = Long.MIN_VALUE;
    private static long renderSeq;
    private static double prevSource;
    private static double prevVanillaPhase;
    private static boolean phaseInitialized;
    private static long lastFrameToken = Long.MIN_VALUE;

    private static long lastSplashSceneInt = Long.MIN_VALUE;
    private static boolean hasSplashBaseline;

    private BcpSceneClock() {
    }

    /** 各播放控制器在自身 source 求值后上报心跳。 */
    public static void report(Clips clips, double source, boolean playing) {
        reportedClips = clips;
        reportedClipsValid = BcpTimeWarp.hasSpeedClips(clips);
        reportedSource = Double.isFinite(source) ? source : 0.0D;
        reportedPlaying = playing;
        reportedAtRenderSeq = renderSeq;
    }

    /** WorldRenderer.render HEAD，每帧调用一次。 */
    public static void onWorldRender(int worldTicks, float tickDelta, long frameToken) {
        if (frameToken == lastFrameToken) {
            return;
        }
        lastFrameToken = frameToken;
        ++renderSeq;

        VideoRecorder recorder = BBSModClient.getVideoRecorder();
        if (recorder != null && recorder.isRecording() && !BBSRendering.canRender) {
            // 录制等待帧不积分、不写 uniform；保留 prevSource，真实输出帧补完整源差分。
            return;
        }

        double nowVanilla = worldTicks + (double) tickDelta;
        double dv;
        if (!phaseInitialized) {
            sceneTicks = nowVanilla;
            dv = 0.0D;
            phaseInitialized = true;
        } else {
            dv = clampDelta(nowVanilla - prevVanillaPhase);
        }
        prevVanillaPhase = nowVanilla;

        boolean sessionAlive = reportedClipsValid && reportedClips != null
            && renderSeq - reportedAtRenderSeq >= 0L
            && renderSeq - reportedAtRenderSeq <= 2L;
        boolean mcPaused = MinecraftClient.getInstance().isPaused();
        boolean freezeHold = FREEZE_ON_PAUSE && active && sessionAlive && (mcPaused || !reportedPlaying);
        boolean nowActive = (sessionAlive && reportedPlaying && !mcPaused) || freezeHold;
        double dt = 0.0D;

        if (active) {
            if (nowActive) {
                dt = freezeHold ? 0.0D : clampDelta(reportedSource - prevSource);
            }
        } else if (nowActive) {
            // 上升沿首帧不跳相，Iris 当前值即风相位起点。
            dt = 0.0D;
            IrisBridge.writePhase(IrisBridge.readFrameTimeCounterOrDefault(shaderCounter));
        } else {
            sceneTicks += dv;
        }

        if (nowActive && active) {
            sceneTicks += dt;
            shaderCounter += (float) (dt / 20.0D);
            if (shaderCounter >= 3600.0F) {
                shaderCounter %= 3600.0F;
            }
            IrisBridge.writePhase(shaderCounter);
        } else if (nowActive) {
            shaderCounter = IrisBridge.readFrameTimeCounterOrDefault(shaderCounter);
        }
        // 下降沿不再推进，Iris 从最后写入值继续自然累加。

        active = nowActive;
        // 一旦接管过雨雪 / 云层就保持连续相位；非激活仅恢复 dv，不能切回裸 ticks 造成跳相。
        weatherDriving = active || weatherDriving;
        if (!active) {
            shaderCounter = IrisBridge.readFrameTimeCounterOrDefault(shaderCounter);
        }
        prevSource = reportedSource;
    }

    private static double clampDelta(double value) {
        if (!Double.isFinite(value) || value <= 0.0D) {
            return 0.0D;
        }
        return Math.min(value, 64.0D);
    }

    public static boolean isActive() {
        return active;
    }

    public static boolean shouldDriveWeatherPhase() {
        return weatherDriving;
    }

    public static double sceneTicks() {
        return sceneTicks;
    }

    public static double sceneSeconds() {
        return shaderCounter;
    }

    public static float fracSceneTicks() {
        double fraction = sceneTicks - Math.floor(sceneTicks);
        return (float) Math.max(0.0D, Math.min(1.0D, fraction));
    }

    public static int wholeSceneTicks() {
        return (int) (Math.floor(sceneTicks) % WRAP_MOD);
    }

    /** 雨溅每次游戏 tick 调用；每个场景整数 tick 至多放行一次。 */
    public static boolean consumeSplashPermission() {
        long now = (long) Math.floor(sceneTicks);
        if (!hasSplashBaseline) {
            hasSplashBaseline = true;
            lastSplashSceneInt = now;
            return false;
        }
        if (now == lastSplashSceneInt) {
            return false;
        }
        lastSplashSceneInt = now;
        return true;
    }

    public static int splashSeedTicks() {
        return wholeSceneTicks();
    }

    /** 仅通过字符串与反射访问 Iris，避免新增编译期依赖。 */
    private static final class IrisBridge {
        private static final boolean IRIS_PRESENT;
        private static final Field FRAME_TIME_COUNTER;
        private static final Object TIMER;
        private static final Method SET_CLOUD_TIME;
        private static final Object CAPTURED_STATE;
        private static boolean writeWarned;

        static {
            Field timerField = null;
            Object timer = null;
            Method cloudMethod = null;
            Object captured = null;
            boolean present = false;
            try {
                Class<?> systemTimes = Class.forName("net.irisshaders.iris.uniforms.SystemTimeUniforms");
                Field timerHandle = systemTimes.getField("TIMER");
                timer = timerHandle.get(null);
                timerField = timer.getClass().getDeclaredField("frameTimeCounter");
                timerField.setAccessible(true);

                Class<?> capturedClass = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
                captured = capturedClass.getField("INSTANCE").get(null);
                cloudMethod = capturedClass.getMethod("setCloudTime", float.class);
                present = true;
            } catch (Throwable ignored) {
                // Iris 未安装或版本布局不同：雨雪、云层、粒子仍可变速。
                timerField = null;
                timer = null;
                cloudMethod = null;
                captured = null;
            }
            IRIS_PRESENT = present;
            TIMER = timer;
            FRAME_TIME_COUNTER = timerField;
            CAPTURED_STATE = captured;
            SET_CLOUD_TIME = cloudMethod;
        }

        private static float readFrameTimeCounterOrDefault(float fallback) {
            if (!IRIS_PRESENT) {
                return fallback;
            }
            try {
                return FRAME_TIME_COUNTER.getFloat(TIMER);
            } catch (Throwable ignored) {
                return fallback;
            }
        }

        private static void writePhase(float value) {
            if (!IRIS_PRESENT) {
                return;
            }
            try {
                // 只覆写 frameTimeCounter，不动 lastFrameTime / lastStartTime。
                FRAME_TIME_COUNTER.setFloat(TIMER, value);
                SET_CLOUD_TIME.invoke(CAPTURED_STATE, value);
            } catch (Throwable throwable) {
                if (!writeWarned) {
                    writeWarned = true;
                    System.err.println("[BCP] 场景风相位写入 Iris 失败（仅提示一次）: " + throwable);
                }
            }
        }
    }
}
