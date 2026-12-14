package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.utils.keyframes.KeyframeChannel;
import mchorse.bbs_mod.utils.keyframes.factories.KeyframeFactories;

/**
 * 二级组头专用空壳通道。
 *
 * {@link mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeSheet} 的父行
 * 必须持有一条 KeyframeChannel 才能参与原生折叠树；本通道不加入
 * {@code MultiSubtitleClip} 的值树，也不参与存档或求值。
 *
 * {@link #insert(float, Float)} 恒定返回 -1，使 BBS 的 addKeyframe 路径拿不到关键帧，
 * 从而避免在组头行上误建关键帧；组头行本身仍由原生 parent/children 折叠逻辑处理。
 */
public class GroupChannel extends KeyframeChannel<Float> {
    public GroupChannel(String id) {
        super(id, KeyframeFactories.FLOAT);
    }

    @Override
    public int insert(float tick, Float value) {
        return -1;
    }
}
