package perspective.better_camera_perspective.client.ui;

/**
 * 关键帧轨道表命中辅助（由 {@code UIKeyframeDopeSheetMixin} 实现）：
 * 给定鼠标 Y 坐标，返回该位置对应的轨道 Section id（支持 Section 分组标题行与普通轨道行）。
 */
public interface BcpDopeSheetHit {
    String bcp$sectionIdAt(int mouseY);
}