package perspective.better_camera_perspective.client.time;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.client.BBSRendering;
import mchorse.bbs_mod.utils.VideoRecorder;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.time.BcpSceneSpeedSink;

/**
 * 场景虚拟时钟（倍率积分器，V1.9-Alpha）。
 *
 * <p>它不改 Minecraft 游戏 tick，也不重映射影片时间轴；只维护一条连续的「场景相位」
 * {@code sceneTicks}（单位：原版 tick）。每帧按
 * {@code dt = clamp(ΔworldTicks) × scene_speed} 推进，其中 {@code scene_speed} 由
 * 「场景变速」剪辑经 {@link BcpSceneSpeedSink} 写入（读后立即归 1×）。</p>
 *
 * <p>雨雪下落、云层、普通粒子、雨溅节奏与光影植被风摆（Iris {@code frameTimeCounter}）
 * 共用这一条相位：倍率 0 定格、0.5 半速、2 两倍速。从未出现过非 1× 倍率的会话
 * 走 fast-path，不写字段也不写 uniform，与未安装本功能完全一致；一旦接管就持续用
 * 连续相位积分，退出剪辑后倍率自然回 1×，相位连续不跳变。</p>
 */
@Environment(EnvType.CLIENT)
public final class BcpSceneClock {
    public static final float MIN_SPEED = 0.0F;
    public static final float MAX_SPEED = 8.0F;
    public static final float DEFAULT_SPEED = 1.0F;
    public static final int MAX_PARTICLE_STEPS_PER_FRAME = 16;
    /** 2^24，同时是 32 与 512 的倍数，保证雨雪格点索引回绕连续。 */
    public static final long WRAP_MOD = 16_777_216L;

    /** 是否已接管场景相位（一旦出现过非 1× 倍率即为 true，之后保持连续积分）。 */
    private static boolean engaged;
    private static boolean phaseInitialized;
    private static double sceneTicks;
    private static float shaderCounter;
    private static double prevVanillaPhase;
    private static long lastFrameToken = Long.MIN_VALUE;

    private static long lastSplashSceneInt = Long.MIN_VALUE;
    private static boolean hasSplashBaseline;

    private BcpSceneClock() {
    }

    /**
     * 读取并清空本帧「场景变速」剪辑写入的倍率；NaN 或越界值安全限幅。
     * 重置后若剪辑不再写入，下一帧即回落 1×。
     */
    public static float consumeSpeed() {
        float value = BcpSceneSpeedSink.speed;
        BcpSceneSpeedSink.speed = DEFAULT_SPEED;
        if (Float.isNaN(value)) {
            return DEFAULT_SPEED;
        }
        return Math.max(MIN_SPEED, Math.min(MAX_SPEED, value));
    }

    /** WorldRenderer.render HEAD，每帧调用一次（frameToken 为当帧 nanoTime，同帧去重）。 */
    public static void onWorldRender(int worldTicks, float tickDelta, long frameToken) {
        if (frameToken == lastFrameToken) {
            return;
        }
        lastFrameToken = frameToken;

        VideoRecorder recorder = BBSModClient.getVideoRecorder();
        if (recorder != null && recorder.isRecording() && !BBSRendering.canRender) {
            // 录制等待帧：不积分、不写 uniform、不消费 sink（保留到真实输出帧）。
            return;
        }

        double nowVanilla = worldTicks + (double) tickDelta;
        double dv = 0.0D;
        if (!phaseInitialized) {
            phaseInitialized = true;
            sceneTicks = nowVanilla;
        } else {
            double raw = nowVanilla - prevVanillaPhase;
            if (raw < -1.0D || raw > 400.0D) {
                // 世界切换 / ticks 被重置：连续相位失去参照，重新锚定到原版。
                sceneTicks = nowVanilla;
                if (engaged) {
                    shaderCounter = IrisBridge.readFrameTimeCounterOrDefault(shaderCounter);
                }
            } else {
                dv = clampDelta(raw);
            }
        }
        prevVanillaPhase = nowVanilla;

        float speed = consumeSpeed();
        if (!engaged) {
            if (speed == DEFAULT_SPEED) {
                // fast-path：从未出现过非 1× 倍率，场景相位严格等于原版。
                sceneTicks = nowVanilla;
                return;
            }
            engaged = true;
            // 上升沿：风相位继承 Iris 当前值，避免植被跳相。
            shaderCounter = IrisBridge.readFrameTimeCounterOrDefault(shaderCounter);
        }

        double dt = dv * (double) speed;
        sceneTicks += dt;
        shaderCounter += (float) (dt / 20.0D);
        if (shaderCounter >= 3600.0F) {
            shaderCounter %= 3600.0F;
        }
        // 若本入口晚于 Iris，立即供本帧 uniform 使用；若早于 Iris，则由
        // IrisSystemTimeSceneMixin 在 Timer.beginFrame 返回后再次同步。
        IrisBridge.writePhase(shaderCounter);
    }

    /**
     * Iris {@code SystemTimeUniforms.Timer.beginFrame(long)} 返回后调用。
     * 不推进相位、不消费剪辑倍率，只撤销 Iris 本帧对真实时间的重新累加。
     */
    public static void onIrisTimerUpdated() {
        if (engaged) {
            IrisBridge.writePhase(shaderCounter);
        }
    }

    private static double clampDelta(double value) {
        if (!Double.isFinite(value) || value <= 0.0D) {
            return 0.0D;
        }
        return Math.min(value, 64.0D);
    }

    /** 是否已进入场景相位接管态（粒子计时、雨溅门控用）。 */
    public static boolean isActive() {
        return engaged;
    }

    /** 渲染端是否应把 WorldRenderer.ticks 伪装为场景整数 tick。 */
    public static boolean shouldSpoofTicks() {
        return engaged;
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

    /** 雨溅每次客户端 tick 调用；每个场景整数 tick 至多放行一次。 */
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