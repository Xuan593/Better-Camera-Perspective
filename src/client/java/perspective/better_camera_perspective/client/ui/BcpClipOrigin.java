package perspective.better_camera_perspective.client.ui;

import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.l10n.L10n;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.utils.clips.Clip;
import mchorse.bbs_mod.utils.factory.IFactory;
import mchorse.bbs_mod.utils.factory.MapFactory;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModMetadata;

/**
 * V1.8.0-Alpha：预新建剪辑「分组」模式的来源识别。
 *
 * 不能靠 Link 判断：BBS 附加插件统一用 Link.bbs(...) 注册（Cubed 的 hotbar / cinematic / replay、
 * BCP 的 multi_tracker / multi_subtitle 都是 bbs: 前缀），Link 的 source 不携带来源信息。
 *
 * 可靠口径是「剪辑实现类由哪个 jar 提供」：
 *   类 → ProtectionDomain.CodeSource → jar 路径 → FabricLoader 模组根路径 → mod id / 全名。
 * 三级兜底：目录向上找 fabric.mod.json → 包名前缀表 → 「其他」。
 * 结果按 Class 缓存，模组表启动后只扫描一次。
 */
@Environment(EnvType.CLIENT)
public final class BcpClipOrigin {
    public static final String BBS_ID = "bbs";
    /** 原版三组统一色：低饱和蓝灰，作为「BBS 自带」的视觉标识。 */
    public static final int NATIVE_COLOR = 0xFFB0BEC5;
    public static final String UNKNOWN_ID = "other";

    private static final Map<Class<?>, Origin> CACHE = new HashMap<>();
    private static final Map<String, String> ROOT_TO_MOD = new LinkedHashMap<>();
    private static final Map<String, String> MOD_NAMES = new HashMap<>();
    private static boolean modsLoaded;

    private static final Map<String, String> ID_ALIASES = new HashMap<>();
    private static final Map<String, Integer> SHORT_COLORS = new HashMap<>();
    /** 未登记模组的取色盘：不含原版灰，也避开已登记的固定色。 */
    private static final int[] EXTRA_COLORS = {
        0xFF7986CB, 0xFF4DB6AC, 0xFFC0CA33, 0xFF8D6E63,
        0xFF5C6BC0, 0xFF26A69A, 0xFFEF5350, 0xFF7E57C2
    };
    private static final Pattern ID_PATTERN = Pattern.compile("\"id\"\\s*:\\s*\"([^\"]+)\"");

    static {
        ID_ALIASES.put("better_camera_perspective", "BCP");
        ID_ALIASES.put("bbsplusplus", "Cubed");
        ID_ALIASES.put("bbs_pov", "POV");
        ID_ALIASES.put("bbsvfx", "VFX");
        ID_ALIASES.put("bbslezy", "Lezy");
        ID_ALIASES.put("bbsae", "BBSAE");
        ID_ALIASES.put("bbs-posecurve-addon", "PoseCurve");
        ID_ALIASES.put("irlite", "IRLite");

        SHORT_COLORS.put("BCP", 0xFF64B5F6);
        SHORT_COLORS.put("Cubed", 0xFFBA68C8);
        SHORT_COLORS.put("POV", 0xFFFF8A65);
        SHORT_COLORS.put("VFX", 0xFF4DD0E1);
        SHORT_COLORS.put("Lezy", 0xFF81C784);
        SHORT_COLORS.put("BBSAE", 0xFFFFD54F);
        SHORT_COLORS.put("PoseCurve", 0xFFF06292);
        SHORT_COLORS.put("IRLite", 0xFF9575CD);
    }

    private BcpClipOrigin() {
    }

    public static final class Origin {
        public final String modId;
        public final String fullName;
        public final String shortName;
        public final int color;
        public final boolean nativeBbs;

        Origin(String modId, String fullName, String shortName, int color, boolean nativeBbs) {
            this.modId = modId;
            this.fullName = fullName;
            this.shortName = shortName;
            this.color = color;
            this.nativeBbs = nativeBbs;
        }
    }

    public static Origin of(IFactory<Clip, ClipFactoryData> factory, Link key) {
        Class<?> cls = typeClass(factory, key);
        if (cls == null) {
            return unknown();
        }
        synchronized (CACHE) {
            Origin cached = CACHE.get(cls);
            if (cached == null) {
                cached = detect(cls);
                CACHE.put(cls, cached);
            }
            return cached;
        }
    }

    private static Class<?> typeClass(IFactory<Clip, ClipFactoryData> factory, Link key) {
        try {
            if (factory instanceof MapFactory<?, ?> map) {
                Class<?> cls = map.getTypeClass(key);
                if (cls != null) {
                    return cls;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            Clip clip = factory.create(key);
            return clip == null ? null : clip.getClass();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Origin detect(Class<?> cls) {
        Path location = codeSource(cls);
        if (location != null) {
            String modId = modForPath(location);
            if (modId == null && Files.isDirectory(location)) {
                modId = modIdFromDir(location);
            }
            if (modId != null) {
                return originOf(modId);
            }
        }

        String name = cls.getName();
        if (name.startsWith("mchorse.bbs_mod.")) {
            return originOf(BBS_ID);
        }
        if (name.startsWith("perspective.better_camera_perspective.")) {
            return originOf("better_camera_perspective");
        }
        if (name.startsWith("gbeic.bbsplusplus.")) {
            return originOf("bbsplusplus");
        }
        return unknown();
    }

    private static Path codeSource(Class<?> cls) {
        try {
            CodeSource source = cls.getProtectionDomain().getCodeSource();
            if (source == null) {
                return null;
            }
            URL url = source.getLocation();
            if (url == null || !"file".equalsIgnoreCase(url.getProtocol())) {
                return null;
            }
            URI uri = url.toURI();
            return Paths.get(uri);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ensureMods() {
        if (modsLoaded) {
            return;
        }
        modsLoaded = true;
        try {
            for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
                ModMetadata meta = container.getMetadata();
                String id = meta.getId();
                String name = meta.getName();
                if (name == null || name.isEmpty()) {
                    name = id;
                }
                MOD_NAMES.put(id, name);
                for (Path root : container.getRootPaths()) {
                    if (root != null) {
                        ROOT_TO_MOD.put(normalize(root), id);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static String modForPath(Path path) {
        ensureMods();
        return ROOT_TO_MOD.get(normalize(path));
    }

    private static String normalize(Path path) {
        Path value = path;
        try {
            value = path.toRealPath();
        } catch (Throwable ignored) {
        }
        return value.toAbsolutePath().normalize().toString()
            .replace('\\', '/')
            .toLowerCase(Locale.ROOT);
    }

    private static String modIdFromDir(Path dir) {
        Path current = dir;
        for (int i = 0; i < 8 && current != null; i++) {
            Path json = current.resolve("fabric.mod.json");
            if (Files.isRegularFile(json)) {
                String id = readModId(json);
                if (id != null && !id.isEmpty()) {
                    return id;
                }
            }
            current = current.getParent();
        }
        return null;
    }

    private static String readModId(Path json) {
        try {
            String text = new String(Files.readAllBytes(json), StandardCharsets.UTF_8);
            Matcher matcher = ID_PATTERN.matcher(text);
            if (matcher.find()) {
                return matcher.group(1);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Origin originOf(String modId) {
        boolean nativeBbs = BBS_ID.equals(modId);
        String fullName = MOD_NAMES.getOrDefault(modId, modId);
        if (nativeBbs) {
            return new Origin(modId, fullName, fullName, NATIVE_COLOR, true);
        }
        String shortName = shortName(modId, fullName);
        return new Origin(modId, fullName, shortName, colorOf(modId, shortName), false);
    }

    private static String shortName(String modId, String name) {
        String alias = ID_ALIASES.get(modId);
        if (alias != null) {
            return alias;
        }

        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.contains("better camera perspective")) {
            return "BCP";
        }
        if (lower.contains("cubed")) {
            return "Cubed";
        }
        if (lower.contains("pov")) {
            return "POV";
        }
        if (lower.contains("vfx")) {
            return "VFX";
        }
        if (lower.contains("lezy")) {
            return "Lezy";
        }

        String[] parts = name.split("[\\s\\-_.]+");
        int words = 0;
        for (String part : parts) {
            if (!part.isEmpty()) {
                words++;
            }
        }
        if (words > 1) {
            StringBuilder builder = new StringBuilder();
            for (String part : parts) {
                if (part.isEmpty() || builder.length() >= 5) {
                    continue;
                }
                builder.append(Character.toUpperCase(part.charAt(0)));
            }
            if (builder.length() > 0) {
                return builder.toString();
            }
        }

        String single = name.replaceAll("[\\s\\-_.]+", "");
        if (!single.isEmpty()) {
            return single.substring(0, Math.min(4, single.length()));
        }
        String id = modId.replaceAll("[^A-Za-z0-9]", "");
        return id.length() <= 4 ? id : id.substring(0, 4);
    }

    private static int colorOf(String modId, String shortName) {
        Integer fixed = SHORT_COLORS.get(shortName);
        if (fixed != null) {
            return fixed;
        }
        int index = Math.abs(modId.hashCode()) % EXTRA_COLORS.length;
        return EXTRA_COLORS[index];
    }

    private static Origin unknown() {
        return new Origin(UNKNOWN_ID,
            L10n.lang("bbs.ui.camera.clip_category.other").get(),
            L10n.lang("bbs.ui.camera.clip_category.other").get(),
            0xFFA1887F, false);
    }
}