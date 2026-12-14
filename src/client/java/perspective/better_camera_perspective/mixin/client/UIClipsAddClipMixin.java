package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.UIKeys;
import mchorse.bbs_mod.ui.film.UIClips;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.events.UIRemovedEvent;
import mchorse.bbs_mod.ui.utils.context.ColorfulContextAction;
import mchorse.bbs_mod.ui.utils.context.ContextAction;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.factory.IFactory;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.joml.Vector3i;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import perspective.better_camera_perspective.client.BcpClipProcessing;
import perspective.better_camera_perspective.client.BcpPovTrackTranslator;
import perspective.better_camera_perspective.client.BcpVisibility;
import perspective.better_camera_perspective.client.ui.BcpAdaptiveClipMenu;
import perspective.better_camera_perspective.client.ui.BcpClipOrigin;
import perspective.better_camera_perspective.client.ui.BcpGroupedClipMenu;
import perspective.better_camera_perspective.client.ui.ClipCategory;
import perspective.better_camera_perspective.client.ui.ClipGroup;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 接管右键添加剪辑菜单：插入「可视性设置」项、按可见性过滤、按可视化模式换菜单；关闭时清掉预览白框 */
@Environment(EnvType.CLIENT)
@Mixin(UIClips.class)
public class UIClipsAddClipMixin {
    @Shadow
    @Final
    private IFactory<Clip, ClipFactoryData> factory;

    @Shadow
    private Vector3i addPreview;

    @Shadow
    public void addClip(Link type, int tick, int layer, int duration) {
        throw new AssertionError();
    }

    @Inject(method = "showAddClips", at = @At("HEAD"), cancellable = true)
    private void bcp$showAddClips(UIContext context, Vector3i preview, CallbackInfo ci) {
        if (preview == null) {
            this.addPreview = null;
            context.notifyError(UIKeys.CAMERA_TIMELINE_CANT_FIT_NOTIFICATION);
        } else {
            // 「可视性设置」伪条目：恒定排在菜单最前（列1 第一格 = 1 号位）
            // V1.7.20-Alpha：把当前编辑器的剪辑工厂一起传下去，面板只列本编辑器的剪辑
            ContextAction visibilityAction = new ContextAction(
                Icons.SETTINGS,
                L10n.lang("bbs.ui.camera.visibility_settings"),
                () -> BcpVisibility.openVisibilityPanel(context, this.factory)
            );

            int mode = BcpClipProcessing.getClipMenuLayoutMode();
            List<ContextAction> clipActions = new ArrayList<>();
            Map<String, ClipGroup> groups = mode == BcpClipProcessing.LAYOUT_OVERRIDE_IDX
                ? new LinkedHashMap<>() : null;
            for (Link key : this.factory.getKeys()) {
                if (!BcpVisibility.isClipVisible(this.factory, key)) {
                    continue;
                }
                ClipFactoryData data = this.factory.getData(key);
                Runnable run = () -> this.addClip(key, preview.x, preview.y, preview.z);
                // V1.7.20-Alpha：剪辑类型名过一遍翻译表（POV 动作名走 L10n 键，不经 StringKey.get）
                IKey nameKey = BcpPovTrackTranslator.localized(UIKeys.C_CLIP.get(key));
                ContextAction action = data.color != 0
                    ? new ColorfulContextAction(data.icon, nameKey, run, data.color)
                    : new ContextAction(data.icon, nameKey, run);
                clipActions.add(action);

                if (groups == null) {
                    continue;
                }
                // V1.8.0-Alpha：按剪辑实现类的 CodeSource 判断来源，BBS 自带进原版三组，其余按模组分组
                BcpClipOrigin.Origin origin = BcpClipOrigin.of(this.factory, key);
                ClipGroup group;
                if (origin.nativeBbs) {
                    int category = ClipCategory.ofNative(key.toString());
                    String id = "native:" + category;
                    group = groups.get(id);
                    if (group == null) {
                        String label = L10n.lang(ClipCategory.labelKey(category)).get();
                        group = new ClipGroup(id, label, label, BcpClipOrigin.NATIVE_COLOR, true);
                        groups.put(id, group);
                    }
                } else {
                    String id = "mod:" + origin.modId;
                    group = groups.get(id);
                    if (group == null) {
                        group = new ClipGroup(id, origin.shortName, origin.fullName, origin.color, false);
                        groups.put(id, group);
                    }
                }
                group.actions.add(action);
            }

            if (mode == BcpClipProcessing.LAYOUT_OVERRIDE_IDX) {
                // 「分组」模式：搜索框 + 可视性设置行 + 纵向分组滚动区（原版三组同色，外来组按模组取色）
                BcpGroupedClipMenu menu = new BcpGroupedClipMenu(
                    BcpGroupedClipMenu.sort(new ArrayList<>(groups.values())), visibilityAction);
                context.replaceContextMenu(menu);
                menu.getEvents().register(UIRemovedEvent.class, (e) -> this.addPreview = null);
            } else {
                // 「原始」模式：自适应多列菜单（原版顺序）
                List<ContextAction> actions = new ArrayList<>();
                actions.add(visibilityAction);
                actions.addAll(clipActions);
                BcpAdaptiveClipMenu menu = new BcpAdaptiveClipMenu(actions);
                context.replaceContextMenu(menu);
                // 菜单关闭时清掉预览占位框，否则会残留在原右键位置
                menu.getEvents().register(UIRemovedEvent.class, (e) -> this.addPreview = null);
            }
            this.addPreview = preview;
        }

        ci.cancel();
    }
}
