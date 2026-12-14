package perspective.better_camera_perspective.client.ui;

import java.net.URL;
import java.net.URLDecoder;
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
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * V1.8.0-Alpha：预新建剪辑「分组」模式的来源识别。
 *
 * 不能靠 Link 判断：BBS 附加插件统一用 Link.bbs(...) 注册剪辑（Cubed 的 hotbar / replay、
 * BCP 的 multi_tracker / multi_subtitle 都是 bbs: 前缀），Link 的 source 不携带来源信息。
 *
 * 也不能靠 ProtectionDomain：Fabric 的 Knot 类加载器不给模组类设置 CodeSource，
 * 生产环境里 getCodeSource() 恒为 null（V1.8.0-Alpha 首批分组实测「其他」9 个剪辑即由此而来）。
 *
 * 可靠口径是「类文件位于哪个容器」：Class.getResource("/x/y/Z.class") 返回的 jar:/file: URL。
 * 拿到 jar 后直接读该 jar 内的 fabric.mod.json 取 id / name，不依赖 Fabric 是否登记过根路径；
 * 开发环境（目录）则向上找 fabric.mod.json；最后才用包名前缀兜底。结果按 Class 缓存。
 */
@Environment(EnvType.CLIENT)
public final class BcpClipOrigin {
    public static final String BBS_ID = "bbs";
    /** 原版三组统一色：低饱和蓝灰，作为「BBS 自带」的视觉标识。 */
    public static final int NATIVE_COLOR = 0xFFB0BEC5;
    public static final String UNKNOWN_ID = "other";

    private static final Logger LOGGER = LoggerFactory.getLogger("BCP-ClipOrigin");

    private static final Map<Class<?>, Origin> CACHE = new HashMap<>();
    private static final Map<String, Meta> JAR_META = new HashMap<>();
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
    private static final Pattern NAME_PATTERN = Pattern.compile("\"name\"\\s*:\\s*\"([^\"]+)\"");

    static {
        ID_ALIASES.put("better_camera_perspective", "BCP");
        ID_ALIASES.put("bbsplusplus", "Cubed");
        ID_ALIASES.put("bbs_pov", "POV");
        ID_ALIASES.put("bbsvfx", "VFX");
        ID_ALIASES.put("bbslezy", "Lezy");
        ID_ALIASES.put("bbsae", "BBSAE");
        ID_ALIASES.put("bbs-posecurve-addon", "PoseCurve");
        ID_ALIASES.put("irlite", "IRLite");
        ID_ALIASES.put("lumencore", "Lumen");
        ID_ALIASES.put("cool_pack", "CoolPack");

        SHORT_COLORS.put("BCP", 0xFF64B5F6);
        SHORT_COLORS.put("Cubed", 0xFFBA68C8);
        SHORT_COLORS.put("POV", 0xFFFF8A65);
        SHORT_COLORS.put("VFX", 0xFF4DD0E1);
        SHORT_COLORS.put("Lezy", 0xFF81C784);
        SHORT_COLORS.put("BBSAE", 0xFFFFD54F);
        SHORT_COLORS.put("PoseCurve", 0xFFF06292);
        SHORT_COLORS.put("IRLite", 0xFF9575CD);
        SHORT_COLORS.put("Lumen", 0xFF9CCC65);
        SHORT_COLORS.put("CoolPack", 0xFFFFAB91);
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

    private static final class Meta {
        final String id;
        final String name;

        Meta(String id, String name) {
            this.id = id;
            this.name = name;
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
        Path container = classContainer(cls);
        if (container != null) {
            String modId;
            if (Files.isDirectory(container)) {
                modId = modIdFromDir(container);
            } else {
                modId = modIdFromJar(container);
            }
            if (modId != null) {
                return originOf(modId);
            }
        }

        /* 资源 URL 也拿不到时，遍历已登记模组的根路径，按类文件条目反查归属 */
        String scanned = modIdByScan(cls);
        if (scanned != null) {
            return originOf(scanned);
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
        if (name.startsWith("bbslezy.")) {
            return originOf("bbslezy");
        }
        if (name.startsWith("dev.bbsae.")) {
            return originOf("bbsae");
        }
        if (name.startsWith("com.bbsvfx.")) {
            return originOf("bbsvfx");
        }
        if (name.startsWith("com.ylf.cool_pack.")) {
            return originOf("cool_pack");
        }

        LOGGER.warn("BCP 剪辑来源未识别：{}（容器：{}）", cls.getName(), container);
        return unknown();
    }

    /**
     * 类文件所在容器：jar 返回 jar 路径，目录返回类路径根目录。资源 URL 不依赖 CodeSource。
     */
    private static Path classContainer(Class<?> cls) {
        String entry = cls.getName().replace('.', '/') + ".class";
        try {
            URL url = cls.getResource("/" + entry);
            if (url == null && cls.getClassLoader() != null) {
                url = cls.getClassLoader().getResource(entry);
            }
            if (url != null) {
                String text = url.toExternalForm();
                if (text.startsWith("jar:")) {
                    int bang = text.indexOf("!/");
                    if (bang > 4) {
                        return toPath(text.substring(4, bang));
                    }
                } else if (text.startsWith("file:")) {
                    Path file = toPath(text);
                    if (file != null) {
                        Path root = file;
                        int depth = cls.getName().split("\\.").length;
                        for (int i = 0; i < depth && root != null; i++) {
                            root = root.getParent();
                        }
                        return root;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return codeSource(cls);
    }

    private static Path codeSource(Class<?> cls) {
        try {
            CodeSource source = cls.getProtectionDomain().getCodeSource();
            if (source == null || source.getLocation() == null) {
                return null;
            }
            return toPath(source.getLocation().toExternalForm());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Path toPath(String urlText) {
        try {
            String text = urlText;
            if (text.startsWith("file:")) {
                text = text.substring(5);
            }
            int bang = text.indexOf("!/");
            if (bang >= 0) {
                text = text.substring(0, bang);
            }
            /* URLDecoder 会把 '+' 当空格，先保护掉文件名里的加号 */
            text = URLDecoder.decode(text.replace("+", "%2B"), StandardCharsets.UTF_8);
            if (text.length() > 2 && text.charAt(0) == '/'
                && Character.isLetter(text.charAt(1)) && text.charAt(2) == ':') {
                text = text.substring(1);
            }
            return Paths.get(text);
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

    private static String modIdFromJar(Path jar) {
        ensureMods();
        String key = normalize(jar);
        String id = ROOT_TO_MOD.get(key);
        if (id != null) {
            return id;
        }

        Meta meta = metaForJar(key, jar);
        if (meta == null) {
            return null;
        }
        ROOT_TO_MOD.put(key, meta.id);
        MOD_NAMES.putIfAbsent(meta.id, meta.name);
        return meta.id;
    }

    private static Meta metaForJar(String key, Path jar) {
        if (JAR_META.containsKey(key)) {
            return JAR_META.get(key);
        }
        Meta meta = null;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry != null) {
                String text = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
                String id = firstGroup(text, ID_PATTERN);
                if (id != null && !id.isEmpty()) {
                    String name = firstGroup(text, NAME_PATTERN);
                    meta = new Meta(id, name == null || name.isEmpty() ? id : name);
                }
            }
        } catch (Throwable ignored) {
        }
        JAR_META.put(key, meta);
        return meta;
    }

    private static String firstGroup(String text, Pattern pattern) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1) : null;
    }

    private static String modIdFromDir(Path dir) {
        Path current = dir;
        for (int i = 0; i < 8 && current != null; i++) {
            Path json = current.resolve("fabric.mod.json");
            if (Files.isRegularFile(json)) {
                try {
                    String text = new String(Files.readAllBytes(json), StandardCharsets.UTF_8);
                    String id = firstGroup(text, ID_PATTERN);
                    String name = firstGroup(text, NAME_PATTERN);
                    if (id != null && !id.isEmpty()) {
                        MOD_NAMES.putIfAbsent(id, name == null || name.isEmpty() ? id : name);
                        return id;
                    }
                } catch (Throwable ignored) {
                }
            }
            current = current.getParent();
        }
        return null;
    }

    private static String modIdByScan(Class<?> cls) {
        ensureMods();
        String entry = cls.getName().replace('.', '/') + ".class";
        try {
            for (ModContainer container : FabricLoader.getInstance().getAllMods()) {
                for (Path root : container.getRootPaths()) {
                    if (root == null) {
                        continue;
                    }
                    if (Files.isDirectory(root) && Files.isRegularFile(root.resolve(entry))) {
                        return container.getMetadata().getId();
                    }
                    if (Files.isRegularFile(root) && jarContains(root, entry)) {
                        return container.getMetadata().getId();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean jarContains(Path jar, String entry) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            return zip.getEntry(entry) != null;
        } catch (Throwable ignored) {
            return false;
        }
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
        if (lower.contains("compositor")) {
            return "BBSAE";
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