package perspective.better_camera_perspective.mixin.client;

import mchorse.bbs_mod.camera.clips.misc.Subtitle;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import perspective.better_camera_perspective.api.BcpSubtitleAccess;

/**
 * V1.8.1-Alpha：为 BBS 原生 {@link Subtitle} 织入「文本渐变 / 文本发光」扩展字段。
 *
 * <p>BBS 的字幕渲染缓存 {@code Subtitle} 是纯数据类（label / color / shadow / ...），
 * 这里只添加 BCP 私有字段，不改动任何原生字段与行为；当扩展字段保持默认值
 * （不渐变、不发光）时，渲染仍走 BBS 原生路径（{@code UISubtitleRenderer}）。</p>
 */
@Environment(EnvType.CLIENT)
@Mixin(Subtitle.class)
public class SubtitleMixin implements BcpSubtitleAccess {
    /* 文本渐变（默认关） */
    @Unique
    private boolean bcp$textGradient;
    @Unique
    private int bcp$textGrad1 = -1;
    @Unique
    private int bcp$textGrad2 = -1;
    @Unique
    private boolean bcp$textGradVertical;

    /* 文本发光（默认关） */
    @Unique
    private boolean bcp$glow;
    @Unique
    private boolean bcp$glowFollow = true;
    @Unique
    private boolean bcp$glowGradient;
    @Unique
    private int bcp$glowSingle = -1;
    @Unique
    private int bcp$glowGrad1 = -1;
    @Unique
    private int bcp$glowGrad2 = -1;
    @Unique
    private boolean bcp$glowVertical;
    @Unique
    private int bcp$glowType;
    @Unique
    private float bcp$glowIntensity = 1.0F;
    @Unique
    private float bcp$glowRange = 10.0F;
    @Unique
    private float bcp$glowAngleV = 0.0F;
    @Unique
    private float bcp$glowAngleH = 0.0F;

    @Override
    public void bcp$setTextGradient(boolean gradient, int grad1, int grad2, boolean vertical) {
        this.bcp$textGradient = gradient;
        this.bcp$textGrad1 = grad1;
        this.bcp$textGrad2 = grad2;
        this.bcp$textGradVertical = vertical;
    }

    @Override
    public boolean bcp$isTextGradient() {
        return this.bcp$textGradient;
    }

    @Override
    public int bcp$getTextGrad1() {
        return this.bcp$textGrad1;
    }

    @Override
    public int bcp$getTextGrad2() {
        return this.bcp$textGrad2;
    }

    @Override
    public boolean bcp$isTextGradVertical() {
        return this.bcp$textGradVertical;
    }

    @Override
    public void bcp$setGlow(boolean enabled, boolean follow, int single, int grad1, int grad2,
                            boolean gradient, boolean vertical, int glowType,
                            float intensity, float range, float angleV, float angleH) {
        this.bcp$glow = enabled;
        this.bcp$glowFollow = follow;
        this.bcp$glowSingle = single;
        this.bcp$glowGrad1 = grad1;
        this.bcp$glowGrad2 = grad2;
        this.bcp$glowGradient = gradient;
        this.bcp$glowVertical = vertical;
        this.bcp$glowType = glowType;
        this.bcp$glowIntensity = intensity;
        this.bcp$glowRange = range;
        this.bcp$glowAngleV = angleV;
        this.bcp$glowAngleH = angleH;
    }

    @Override
    public boolean bcp$isGlow() {
        return this.bcp$glow;
    }

    @Override
    public boolean bcp$isGlowFollow() {
        return this.bcp$glowFollow;
    }

    @Override
    public boolean bcp$isGlowGradient() {
        return this.bcp$glowGradient;
    }

    @Override
    public int bcp$getGlowSingle() {
        return this.bcp$glowSingle;
    }

    @Override
    public int bcp$getGlowGrad1() {
        return this.bcp$glowGrad1;
    }

    @Override
    public int bcp$getGlowGrad2() {
        return this.bcp$glowGrad2;
    }

    @Override
    public boolean bcp$isGlowVertical() {
        return this.bcp$glowVertical;
    }

    @Override
    public int bcp$getGlowType() {
        return this.bcp$glowType;
    }

    @Override
    public float bcp$getGlowIntensity() {
        return this.bcp$glowIntensity;
    }

    @Override
    public float bcp$getGlowRange() {
        return this.bcp$glowRange;
    }

    @Override
    public float bcp$getGlowAngleV() {
        return this.bcp$glowAngleV;
    }

    @Override
    public float bcp$getGlowAngleH() {
        return this.bcp$glowAngleH;
    }
}