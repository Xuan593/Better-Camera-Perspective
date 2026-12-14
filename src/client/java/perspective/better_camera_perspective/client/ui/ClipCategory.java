package perspective.better_camera_perspective.client.ui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * V1.8.0-Alpha：原版（BBS 自带）剪辑的三组分类。
 *
 * 「分组」模式下只对来源为 bbs 的剪辑调用本类；外来剪辑按来源模组分组，
 * 因此这里不再包含 multi_tracker / multi_subtitle 等 BCP 剪辑。
 */
@Environment(EnvType.CLIENT)
public final class ClipCategory {
    public static final int COVER = 0;
    public static final int MODIFIER = 1;
    public static final int MISC = 2;

    public static final String[] LABEL_KEYS = {
        "bbs.ui.camera.clip_category.cover",
        "bbs.ui.camera.clip_category.modifier",
        "bbs.ui.camera.clip_category.misc"
    };

    private ClipCategory() {
    }

    public static int ofNative(String key) {
        String t = key;
        int i = t.indexOf(':');
        if (i >= 0) {
            t = t.substring(i + 1);
        }
        switch (t) {
            case "static":
            case "path":
            case "keyframe":
            case "tracker":
            case "spline":
            case "follow":
            case "idle":
                return COVER;
            case "translate":
            case "angle":
            case "drag":
            case "shake":
            case "math":
            case "remapper":
            case "look":
            case "orbit":
            case "dolly_zoom":
                return MODIFIER;
            default:
                return MISC;
        }
    }

    public static String labelKey(int category) {
        return LABEL_KEYS[category < 0 || category > 2 ? MISC : category];
    }
}