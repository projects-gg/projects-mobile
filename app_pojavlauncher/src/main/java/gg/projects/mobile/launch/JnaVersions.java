package gg.projects.mobile.launch;

import androidx.annotation.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * M8 (mobile.md "16 KB page size"): the JNA a game version runs on the phone ({@code Tools.preProcessLibraries}). Its
 * Android natives come from the JNA AAR of the same version, which the downloader takes per game version and the game
 * loads through {@code jna.boot.library.path}. Those of JNA 5.12.1 to 5.16.0 are not 16 KB ready (x86_64: 4 KB aligned;
 * arm64: writable data in the last RELRO page, which a 16 KB phone makes read-only, so the first write faults even in
 * compat mode); 5.17.0 and later are. So JNA 5.14 to 5.16, whose native interface is 7.0.x like 5.17's, run as 5.17.0
 * (its jar and its natives). Upstream's rule stays for the old ones: below 5.13, 5.13.0 (LabyMod 1.8.9, Forge 1.12.2,
 * oshi); 5.12 and 5.13 natives keep their RELRO page until a jar update (native interface 6.x). Pure, with tests.
 * PHONE-058: a vendor's build of a JNA ("5.19.1-mojang") takes the natives of the version it was built from.
 */
public final class JnaVersions {
    private JnaVersions() {}

    /** The first JNA whose Android natives are 16 KB ready. */
    public static final String ALIGNED = "5.17.0";
    /** Upstream's JNA for game versions that ask for one older than 5.13. */
    public static final String LEGACY = "5.13.0";

    /** The jar's SHA-1 at Maven Central (checked against the jar on 29 October 2026). */
    private static final String ALIGNED_SHA1 = "33d12735bef894440780fce64f9758d420c7bae2";
    private static final String LEGACY_SHA1 = "1200e7ebeedbe0d10062093f32925a912020e747";

    /** The JNA to run instead of {@code version} ("5.15.0" → "5.17.0"), or null to keep it. */
    @Nullable
    public static String replacement(@Nullable String version) {
        int[] v = majorMinor(version);
        if (v == null) return null;
        if (v[0] < 5 || (v[0] == 5 && v[1] < 13)) return LEGACY;
        if (v[0] == 5 && v[1] >= 14 && v[1] <= 16) return ALIGNED;
        return null;
    }

    /** A vendor's build of a version: "5.19.1-mojang", "5.19.1+build.2". */
    private static final Pattern VENDOR_BUILD = Pattern.compile("(\\d+(?:\\.\\d+)+)[-+].+");

    /**
     * The JNA version whose Android natives go with a {@code version}'s jar. Minecraft 26.4 and later ask for Mojang's
     * own build, "5.19.1-mojang": the same classes and native interface as 5.19.1 with the Windows libraries signed
     * again. It has no AAR anywhere, and the start of every 26.4 game stopped at the missing file (0.5.7 and before);
     * 5.19.1's is the right one.
     */
    public static String nativesVersion(String version) {
        Matcher vendor = VENDOR_BUILD.matcher(version.trim());
        return vendor.matches() ? vendor.group(1) : version.trim();
    }

    /** The path in a Maven repository of the AAR with {@code version}'s Android natives. */
    public static String nativesPath(String version) {
        String natives = nativesVersion(version);
        return "net/java/dev/jna/jna/" + natives + "/jna-" + natives + ".aar";
    }

    /** The SHA-1 of a replacement's jar ({@link #replacement} only gives these two). */
    public static String sha1(String version) {
        return ALIGNED.equals(version) ? ALIGNED_SHA1 : LEGACY.equals(version) ? LEGACY_SHA1 : "";
    }

    /** The jar's path in a Maven repository. */
    public static String path(String version) {
        return "net/java/dev/jna/jna/" + version + "/jna-" + version + ".jar";
    }

    public static String url(String version) {
        return "https://repo1.maven.org/maven2/" + path(version);
    }

    /** "5.15.0" → {5, 15}; null when the version does not start with two numbers. */
    @Nullable
    private static int[] majorMinor(@Nullable String version) {
        if (version == null) return null;
        String[] parts = version.trim().split("\\.");
        if (parts.length < 2) return null;
        try {
            return new int[]{Integer.parseInt(parts[0]), Integer.parseInt(parts[1].replaceAll("[^0-9].*$", ""))};
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
