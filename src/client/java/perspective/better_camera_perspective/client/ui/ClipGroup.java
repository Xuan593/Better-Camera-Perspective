package perspective.better_camera_perspective.client.ui;

import java.util.ArrayList;
import java.util.List;

import mchorse.bbs_mod.ui.utils.context.ContextAction;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;

/**
 * V1.8.0-Alpha：预新建剪辑「分组」模式下的一个分组。
 *
 * 原版三组（覆盖 / 修改器 / 杂项）id 为 native:0..2，组名同色；
 * 其余按来源模组分组，id 为 mod:<modId>，颜色取自 {@link BcpClipOrigin}。
 */
@Environment(EnvType.CLIENT)
public class ClipGroup {
    public final String id;
    public String label;
    public final String fullName;
    public final int color;
    public final boolean nativeBbs;
    public final List<ContextAction> actions = new ArrayList<>();

    public ClipGroup(String id, String label, String fullName, int color, boolean nativeBbs) {
        this.id = id;
        this.label = label;
        this.fullName = fullName;
        this.color = color;
        this.nativeBbs = nativeBbs;
    }

    /**
     * 排序权重：原版三组按 覆盖 / 修改器 / 杂项，随后 Cubed、BCP，其余按短名字母序。
     */
    public int rank() {
        return switch (this.id) {
            case "native:0" -> 0;
            case "native:1" -> 1;
            case "native:2" -> 2;
            case "mod:bbsplusplus" -> 3;
            case "mod:better_camera_perspective" -> 4;
            default -> 5;
        };
    }

    /** 短名撞车时追加序号。 */
    public void rename(String label) {
        this.label = label;
    }
}