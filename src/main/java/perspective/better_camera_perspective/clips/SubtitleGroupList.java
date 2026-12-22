package perspective.better_camera_perspective.clips;

import mchorse.bbs_mod.settings.values.core.ValueList;

/**
 * 额外字幕组列表（V1.8.2-Alpha），存档键 {@code subtitle_groups}。
 */
public class SubtitleGroupList extends ValueList<SubtitleGroup> {
    public SubtitleGroupList(String id) {
        super(id);
    }

    @Override
    protected SubtitleGroup create(String id) {
        return new SubtitleGroup(id);
    }
}