package perspective.better_camera_perspective.client.ui;

import java.util.Locale;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.settings.values.base.BaseValue;
import mchorse.bbs_mod.ui.Keys;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.UIClipsPanel;
import mchorse.bbs_mod.ui.film.clips.UIClip;
import mchorse.bbs_mod.ui.film.replays.UIReplaysEditor;
import mchorse.bbs_mod.ui.film.utils.keyframes.UIFilmKeyframes;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeEditor;
import mchorse.bbs_mod.ui.framework.elements.input.keyframes.UIKeyframeSheet;
import mchorse.bbs_mod.ui.framework.elements.utils.UILabel;
import mchorse.bbs_mod.utils.clips.Clips;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.BBSAddonEntry;
import perspective.better_camera_perspective.clips.SceneSpeedClip;

/** 「场景变速」剪辑面板：内嵌单条场景速度摄影表与值域读数。 */
@Environment(EnvType.CLIENT)
public class UISceneSpeedClip extends UIClip<SceneSpeedClip> {
    public UIKeyframeEditor keyframes;
    public UIButton edit;
    public UIButton defaultCurve;
    private UILabel rangeLabel;
    private UILabel hintLabel;

    public UISceneSpeedClip(SceneSpeedClip clip, IUIClipsDelegate editor) {
        super(clip, editor);
    }

    @Override
    protected void addEnvelopes() {
        // 场景变速忽略 envelope，面板不提供误导性控件。
    }

    @Override
    protected void registerUI() {
        super.registerUI();
        BcpKeyframeFactories.register();

        this.keyframes = new UIKeyframeEditor(consumer -> new UIFilmKeyframes(this.editor, consumer));
        this.keyframes.view.rulerRenderer(context -> UIReplaysEditor.renderRuler(
            context, this.keyframes.view, (UIClipsPanel) this.editor,
            (Clips) this.clip.getParent(), this.clip.tick.get()));
        this.keyframes.view.duration(() -> this.clip.duration.get());
        this.keyframes.setUndoId("scene_speed_keyframes");
        this.keyframes.view.changed(this::refreshStats);

        this.edit = new UIButton(L10n.lang("bcp.scene_speed.edit"), button -> {
            this.editor.embedView(this.keyframes);
            this.keyframes.view.resetView();
            this.keyframes.view.getGraph().clearSelection();
        });
        this.edit.keys().register(Keys.FORMS_EDIT, () -> this.edit.clickItself());

        this.defaultCurve = new UIButton(L10n.lang("bcp.scene_speed.default_curve"), button -> {
            BaseValue.edit(this.clip.speed, channel -> {
                channel.insert(0.0F, SceneSpeedClip.DEFAULT_SPEED);
                channel.insert(this.clip.duration.get(), SceneSpeedClip.DEFAULT_SPEED);
            });
            this.keyframes.view.triggerChange();
            this.keyframes.view.resetView();
        });

        this.rangeLabel = new UILabel(L10n.lang("bcp.scene_speed.range"));
        this.hintLabel = new UILabel(L10n.lang("bcp.scene_speed.hint"));
    }

    @Override
    protected void registerPanels() {
        super.registerPanels();
        this.panels.add(this.section(L10n.lang("bcp.scene_speed.name"),
            this.edit, this.defaultCurve, this.rangeLabel, this.hintLabel));
    }

    @Override
    public void fillData() {
        super.fillData();
        this.keyframes.view.removeAllSheets();
        this.keyframes.view.addSheet(new UIKeyframeSheet(
            SceneSpeedClip.CHANNEL_ID,
            L10n.lang("bcp.scene_speed.channel"),
            BBSAddonEntry.SCENE_SPEED_COLOR,
            this.clip.speed,
            null));
        this.refreshStats();
    }

    @Override
    public void render(UIContext context) {
        this.refreshStats();
        super.render(context);
    }

    private void refreshStats() {
        if (this.rangeLabel == null) {
            return;
        }
        float[] range = this.clip.speedRange();
        this.rangeLabel.label = L10n.lang("bcp.scene_speed.range").format(
            String.format(Locale.ROOT, "%.2f", range[0]),
            String.format(Locale.ROOT, "%.2f", range[1]));
    }
}