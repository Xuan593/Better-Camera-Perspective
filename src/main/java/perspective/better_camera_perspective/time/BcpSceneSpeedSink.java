package perspective.better_camera_perspective.time;

/**
 * 「场景变速」剪辑到客户端场景时钟的共享倍率槽（主源集，无 Minecraft 依赖）。
 *
 * <p>剪辑求值时写入当前倍率；客户端 {@code BcpSceneClock} 每帧读取后立即重置为
 * {@link #DEFAULT_SPEED}，只有剪辑持续播放并持续写入才会持续生效，剪辑结束、停用或
 * 离开区间后场景自动回落 1×，不留状态残留。</p>
 */
public final class BcpSceneSpeedSink {
    public static final float DEFAULT_SPEED = 1.0F;

    /** 场景因素（雨雪下落、云层、粒子、雨溅节奏、光影植被风摆）的当前倍率。 */
    public static volatile float speed = DEFAULT_SPEED;

    private BcpSceneSpeedSink() {
    }
}