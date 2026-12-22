package perspective.better_camera_perspective.client.ui;

import mchorse.bbs_mod.ui.framework.elements.input.keyframes.graphs.UIKeyframeDopeSheet;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * 多样字幕关键帧视图中「当前选中字幕组」的轻量记忆（按 DopeSheet 实例隔离）。
 *
 * <p>左键点击 Section 标题行或任意轨道行时记录所属字幕组；右键菜单在空白处打开时
 * 回退使用该记录，从而支持「选中组 → 右键重命名 / 删除」。</p>
 */
public final class BcpSubtitleGroupSelection {
    private static final Map<UIKeyframeDopeSheet, Integer> SELECTED = new WeakHashMap<>();

    private BcpSubtitleGroupSelection() {
    }

    public static int parseGroupId(String sectionId) {
        String prefix = "subtitle_group_";
        if (sectionId == null || !sectionId.startsWith(prefix)) {
            return -1;
        }
        try {
            return Integer.parseInt(sectionId.substring(prefix.length()));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static void remember(UIKeyframeDopeSheet dope, String sectionId) {
        int group = parseGroupId(sectionId);
        if (group >= 0) {
            SELECTED.put(dope, group);
        }
    }

    public static int get(UIKeyframeDopeSheet dope) {
        Integer group = SELECTED.get(dope);
        return group == null ? -1 : group;
    }

    public static void set(UIKeyframeDopeSheet dope, int group) {
        if (group < 0) {
            SELECTED.remove(dope);
        } else {
            SELECTED.put(dope, group);
        }
    }

    public static void shiftAfterDelete(UIKeyframeDopeSheet dope, int deleted) {
        int selected = get(dope);
        if (selected == deleted) {
            SELECTED.remove(dope);
        } else if (selected > deleted) {
            SELECTED.put(dope, selected - 1);
        }
    }
}