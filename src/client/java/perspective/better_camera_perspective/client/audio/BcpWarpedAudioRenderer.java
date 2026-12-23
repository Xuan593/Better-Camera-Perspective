package perspective.better_camera_perspective.client.audio;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import mchorse.bbs_mod.audio.AudioRenderer;
import mchorse.bbs_mod.audio.Wave;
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

            return writeWarped(output, readWave(temporary), camera, sourceDuration, startSeconds, endSeconds);
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        } finally {
            deleteTemporary(temporary);
        }
    }

    /**
     * 重采样 BBS 或其他插件已经生成的 WAV，并原位替换。
     * 世界导出使用此入口，避免与 Lezy 等插件争抢 AudioRenderer.renderAudio 的 Redirect。
     * 失败时不覆盖原文件。
     */
    public static boolean warpExistingAudio(File audio, Clips camera, int sourceDuration) {
        if (!BcpTimeWarp.hasSpeedClips(camera)) {
            return true;
        }
        if (audio == null || !audio.isFile() || sourceDuration <= 0) {
            return false;
        }

        File temporary = null;
        try {
            Wave source = readWave(audio);
            File parent = audio.getAbsoluteFile().getParentFile();
            temporary = File.createTempFile("bcp-warp-output-", ".wav", parent);
            if (!writeWarped(temporary, source, camera, sourceDuration, 0.0F, 0.0F)) {
                return false;
            }

            Files.move(temporary.toPath(), audio.toPath(), StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        } finally {
            deleteTemporary(temporary);
        }
    }

    /** 读取标准 RIFF WAV 块，避免 BBS WaveReader 在正常 EOF 时打印异常堆栈。 */
    private static Wave readWave(File file) throws Exception {
        byte[] bytes = Files.readAllBytes(file.toPath());
        if (bytes.length < 12 || !"RIFF".equals(ascii(bytes, 0)) || !"WAVE".equals(ascii(bytes, 8))) {
            throw new IllegalStateException("不是有效的 RIFF WAV: " + file.getAbsolutePath());
        }

        int[] format = null;
        byte[] pcm = null;
        int offset = 12;
        while (offset + 8 <= bytes.length) {
            String id = ascii(bytes, offset);
            long size = readI32(bytes, offset + 4) & 0xFFFFFFFFL;
            int start = offset + 8;
            if (size > bytes.length - start) {
                throw new IllegalStateException("WAV 块超出文件长度: " + id);
            }
            if ("fmt ".equals(id) && size >= 16) {
                format = new int[]{
                    readU16(bytes, start), readU16(bytes, start + 2), readI32(bytes, start + 4),
                    readI32(bytes, start + 8), readU16(bytes, start + 12), readU16(bytes, start + 14)
                };
            } else if ("data".equals(id)) {
                pcm = Arrays.copyOfRange(bytes, start, start + (int) size);
            }
            offset = start + (int) size + (int) (size & 1L);
        }
        if (format == null || pcm == null || format[1] <= 0 || format[2] <= 0 || format[5] <= 0) {
            throw new IllegalStateException("WAV 缺少有效 fmt / data 块: " + file.getAbsolutePath());
        }

        Wave wave = new Wave(format[0], format[1], format[2], format[3], format[4], format[5], pcm);
        // BBS 的 convertTo16 对已经 16-bit 的输入会少填一个字节并触发 BufferUnderflow。
        return wave.bitsPerSample == 16 ? wave : wave.convertTo16();
    }

    private static String ascii(byte[] data, int offset) {
        return new String(data, offset, 4, StandardCharsets.US_ASCII);
    }

    private static int readU16(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8);
    }

    private static int readI32(byte[] data, int offset) {
        return (data[offset] & 0xFF) | ((data[offset + 1] & 0xFF) << 8)
            | ((data[offset + 2] & 0xFF) << 16) | ((data[offset + 3] & 0xFF) << 24);
    }

    private static boolean writeWarped(File output, Wave source, Clips camera, int sourceDuration,
                                       float startSeconds, float endSeconds) throws Exception {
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
    }

    private static void deleteTemporary(File file) {
        if (file != null && file.exists()) {
            file.delete();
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
