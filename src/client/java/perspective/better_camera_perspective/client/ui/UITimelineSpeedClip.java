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
import perspective.better_camera_perspective.clips.TimelineSpeedClip;

/** 时间轴变速剪辑面板：内嵌单条速度摄影表与预计输出时长。 */
@Environment(EnvType.CLIENT)
public class UITimelineSpeedClip extends UIClip<TimelineSpeedClip> {
    public UIKeyframeEditor keyframes;
    public UIButton edit;
    public UIButton defaultCurve;
    private UILabel contentLabel;
    private UILabel outputLabel;
    private UILabel rangeLabel;

    public UITimelineSpeedClip(TimelineSpeedClip clip, IUIClipsDelegate editor) {
        super(clip, editor);
    }

    @Override
    protected void addEnvelopes() {
        // 时间轴变速忽略 envelope，面板不提供误导性控件。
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
        this.keyframes.setUndoId("timeline_speed_keyframes");
        this.keyframes.view.changed(this::refreshStats);

        this.edit = new UIButton(L10n.lang("bcp.speed.name"), button -> {
            this.editor.embedView(this.keyframes);
            this.keyframes.view.resetView();
            this.keyframes.view.getGraph().clearSelection();
        });
        this.edit.keys().register(Keys.FORMS_EDIT, () -> this.edit.clickItself());

        this.defaultCurve = new UIButton(L10n.lang("bcp.speed.default_curve"), button -> {
            BaseValue.edit(this.clip.speed, channel -> {
                channel.insert(0.0F, TimelineSpeedClip.DEFAULT_SPEED);
                channel.insert(this.clip.duration.get(), TimelineSpeedClip.DEFAULT_SPEED);
            });
            this.keyframes.view.triggerChange();
            this.keyframes.view.resetView();
        });

        this.contentLabel = new UILabel(L10n.lang("bcp.speed.content_length"));
        this.outputLabel = new UILabel(L10n.lang("bcp.speed.output_length"));
        this.rangeLabel = new UILabel(L10n.lang("bcp.speed.range"));
    }

    @Override
    protected void registerPanels() {
        super.registerPanels();
        this.panels.add(this.section(L10n.lang("bcp.speed.name"), this.edit, this.defaultCurve));
        this.panels.add(this.section(L10n.lang("bcp.speed.output_length"), this.contentLabel, this.outputLabel, this.rangeLabel));
    }

    @Override
    public void fillData() {
        super.fillData();
        this.keyframes.view.removeAllSheets();
        this.keyframes.view.addSheet(new UIKeyframeSheet(
            TimelineSpeedClip.CHANNEL_ID,
            L10n.lang("bcp.speed.name"),
            BBSAddonEntry.TIMELINE_SPEED_COLOR,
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
        if (this.contentLabel == null) {
            return;
        }
        int duration = this.clip.duration.get();
        double output = this.estimateOutput(duration);
        this.contentLabel.label = L10n.lang("bcp.speed.content_length").format(
            String.format(Locale.ROOT, "%.2f", duration / 20.0F), duration);
        this.outputLabel.label = L10n.lang("bcp.speed.output_length").format(
            String.format(Locale.ROOT, "%.2f", output / 20.0D), String.format(Locale.ROOT, "%.2f", output));
        float[] range = this.clip.speedRange();
        this.rangeLabel.label = L10n.lang("bcp.speed.range").format(
            String.format(Locale.ROOT, "%.2f", range[0]), String.format(Locale.ROOT, "%.2f", range[1]));
    }

    /** 单剪辑 Simpson 估算；不使用父 Clips，避免把其他变速剪辑算进本面板。 */
    private double estimateOutput(int duration) {
        if (duration <= 0 || this.clip.speed.isEmpty()) {
            return Math.max(0, duration);
        }
        int steps = Math.max(1, (int) Math.ceil(duration / 0.25D));
        double h = duration / (double) steps;
        double sum = 0.0D;
        for (int i = 0; i < steps; i++) {
            float a = (float) (i * h);
            float b = (float) ((i + 1) * h);
            float m = (a + b) * 0.5F;
            sum += h / 6.0D * (1.0D / this.clip.speedAtRelative(a)
                + 4.0D / this.clip.speedAtRelative(m) + 1.0D / this.clip.speedAtRelative(b));
        }
        return sum;
    }
}
