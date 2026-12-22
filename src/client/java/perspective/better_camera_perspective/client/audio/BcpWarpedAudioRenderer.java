package perspective.better_camera_perspective.client.audio;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import mchorse.bbs_mod.audio.AudioRenderer;
import mchorse.bbs_mod.audio.Wave;
import mchorse.bbs_mod.audio.wav.WaveReader;
import mchorse.bbs_mod.audio.wav.WaveWriter;
import mchorse.bbs_mod.camera.clips.misc.AudioClip;
import mchorse.bbs_mod.utils.clips.Clips;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import perspective.better_camera_perspective.time.BcpTimeWarp;

/** 导出音频：先按 BBS 原逻辑生成 1x WAV，再按源时间逆映射做 varispeed 重采样。 */
@Environment(EnvType.CLIENT)
public final class BcpWarpedAudioRenderer {
    private static final double SOURCE_STEP_TICKS = 0.25D;

    private BcpWarpedAudioRenderer() {
    }

    public static boolean renderAudio(File output, List<AudioClip> audioClips, Clips camera,
                                      int sourceDuration, int sampleRate, float startSeconds, float endSeconds) {
        if (!BcpTimeWarp.hasSpeedClips(camera)) {
            return AudioRenderer.renderAudio(output, audioClips, sourceDuration, sampleRate, startSeconds, endSeconds);
        }
        if (sourceDuration <= 0) {
            return false;
        }

        File temporary = null;
        try {
            File parent = output.getAbsoluteFile().getParentFile();
            temporary = File.createTempFile("bcp-warp-source-", ".wav", parent);
            if (!AudioRenderer.renderAudio(temporary, audioClips, sourceDuration, sampleRate, 0.0F, 0.0F)) {
                return false;
            }

            Wave source;
            try (InputStream stream = new FileInputStream(temporary)) {
                source = new WaveReader().read(stream).convertTo16();
            }
            InverseMap inverse = new InverseMap(camera, sourceDuration);
            double outputSeconds = BcpTimeWarp.outputDurationSeconds(camera, sourceDuration);
            double from = Math.max(0.0D, startSeconds);
            double to = endSeconds > startSeconds ? Math.min(outputSeconds, endSeconds) : outputSeconds;
            int rate = source.sampleRate;
            int channels = source.numChannels;
            int firstFrame = Math.max(0, (int) Math.floor(from * rate));
            int lastFrame = Math.min((int) Math.ceil(outputSeconds * rate), (int) Math.ceil(to * rate));
            if (lastFrame <= firstFrame || channels <= 0) {
                return false;
            }

            byte[] data = new byte[(lastFrame - firstFrame) * channels * 2];
            int sourceFrames = source.data.length / (channels * 2);
            int outputIndex = 0;
            for (int frame = firstFrame; frame < lastFrame; frame++) {
                double outputTick = frame * 20.0D / rate;
                double sourceTick = inverse.sourceAtOutput(outputTick);
                double sourceSample = sourceTick * rate / 20.0D;
                for (int channel = 0; channel < channels; channel++) {
                    short sample = sample(source, sourceSample, channel, sourceFrames);
                    data[outputIndex++] = (byte) (sample & 0xFF);
                    data[outputIndex++] = (byte) ((sample >>> 8) & 0xFF);
                }
            }

            Wave result = new Wave(source.audioFormat, channels, rate, 16, data);
            WaveWriter.write(output, result);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        } finally {
            if (temporary != null && temporary.exists()) {
                temporary.delete();
            }
        }
    }

    private static short sample(Wave wave, double position, int channel, int frames) {
        if (frames <= 0) {
            return 0;
        }
        double clamped = Math.max(0.0D, Math.min(frames - 1.0D, position));
        int a = (int) Math.floor(clamped);
        int b = Math.min(frames - 1, a + 1);
        float t = (float) (clamped - a);
        int av = readSample(wave.data, (a * wave.numChannels + channel) * 2);
        int bv = readSample(wave.data, (b * wave.numChannels + channel) * 2);
        int value = Math.round(av + (bv - av) * t);
        return (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, value));
    }

    private static int readSample(byte[] data, int index) {
        return (short) ((data[index] & 0xFF) | (data[index + 1] << 8));
    }

    /** 顺序积分构建一次 LUT，避免逐采样点重复做全片积分。 */
    private static final class InverseMap {
        private final double[] outputTicks;
        private final double[] sourceTicks;
        private final double step;

        private InverseMap(Clips clips, double sourceDuration) {
            this.step = SOURCE_STEP_TICKS;
            int intervals = Math.max(1, (int) Math.ceil(sourceDuration / this.step));
            this.outputTicks = new double[intervals + 1];
            this.sourceTicks = new double[intervals + 1];
            double previousSource = 0.0D;
            for (int i = 1; i <= intervals; i++) {
                double source = Math.min(sourceDuration, i * this.step);
                this.sourceTicks[i] = source;
                this.outputTicks[i] = this.outputTicks[i - 1]
                    + BcpTimeWarp.outputDeltaTicks(clips, previousSource, source);
                previousSource = source;
            }
        }

        private double sourceAtOutput(double output) {
            if (output <= 0.0D) {
                return 0.0D;
            }
            int index = Arrays.binarySearch(this.outputTicks, output);
            if (index >= 0) {
                return this.sourceTicks[index];
            }
            int insertion = -index - 1;
            if (insertion <= 0) {
                return 0.0D;
            }
            if (insertion >= this.outputTicks.length) {
                return this.sourceTicks[this.sourceTicks.length - 1];
            }
            double outA = this.outputTicks[insertion - 1];
            double outB = this.outputTicks[insertion];
            double t = outB == outA ? 0.0D : (output - outA) / (outB - outA);
            double sourceA = this.sourceTicks[insertion - 1];
            return sourceA + (this.sourceTicks[insertion] - sourceA) * t;
        }
    }
}
