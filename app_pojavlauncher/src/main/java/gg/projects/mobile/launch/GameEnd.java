package gg.projects.mobile.launch;

import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Why a game that ended with an error ended, read from its log, its crash report and the JVM's own error
 * file, and what the phone can do about it (the launcher's {@code crash} and {@code next_step} in pl-mc,
 * cut down to the steps this app really has). Pure Java: {@link EndInspector} gathers the files and the
 * phone's facts, {@link EndSteps} takes the step.
 */
public final class GameEnd {
    private GameEnd() {}

    public enum Kind {
        /** The player quit; whatever failed afterwards, or a close that took too long, costs them nothing. */
        QUIT,
        /** The player quit and the game ended before its world was saved. */
        SAVE_CUT,
        /** The game's own memory (the heap) was too small. */
        HEAP_FULL,
        /** The phone had no memory left for what the game was given. */
        MEMORY_SHORT,
        /** Android ended the game to free memory ({@link GameDeath}). */
        KILLED,
        DISK_FULL,
        /** The JVM did not take the arguments the player wrote. */
        JAVA_ARGS,
        /** A mod is built for a newer Java than the one the game ran on ({@link End#java}). */
        JAVA_OLD,
        /** A mod needs another one that is not there ({@link End#other}). */
        MOD_MISSING,
        /** A mod is not made for this Minecraft, loader or version of another mod. */
        MOD_WRONG,
        /** Two mods refuse each other ({@link End#other}). */
        MOD_CLASH,
        /** The loader or the game's report names the mod that failed. */
        MOD_FAILED,
        /** The graphics driver or the renderer crashed. */
        GRAPHICS,
        UNKNOWN
    }

    /** A mod the evidence names; the name is the loader's own, or the id when it gives none. */
    public static final class Mod {
        public final String id;
        public final String name;

        public Mod(String id, @Nullable String name) {
            this.id = id.toLowerCase(Locale.ROOT);
            this.name = name == null || name.trim().isEmpty() ? id : name.trim();
        }
    }

    public static final class End {
        public final Kind kind;
        /** The mods to blame, for the MOD kinds (and JAVA_OLD, when the loader names them). */
        public final List<Mod> mods;
        /** The other mod of MOD_MISSING and MOD_CLASH, as shown to the player. */
        @Nullable public final String other;
        /** JAVA_OLD: the Java version the mod needs. */
        public final int java;
        /**
         * UNKNOWN: classes of the failing stack that are not the game's, nearest first, and mod ids its mixin
         * frames carry. They only hint at a mod. JAVA_OLD: the class the old Java refused.
         */
        public final List<String> classes;
        public final List<String> mixinIds;

        End(Kind kind, List<Mod> mods, @Nullable String other, int java, List<String> classes, List<String> mixinIds) {
            this.kind = kind;
            this.mods = mods;
            this.other = other;
            this.java = java;
            this.classes = classes;
            this.mixinIds = mixinIds;
        }

        static End of(Kind kind) {
            return new End(kind, Collections.<Mod>emptyList(), null, 0, Collections.<String>emptyList(), Collections.<String>emptyList());
        }

        static End mods(Kind kind, List<Mod> mods, @Nullable String other) {
            return new End(kind, mods, other, 0, Collections.<String>emptyList(), Collections.<String>emptyList());
        }
    }

    /** The exception near the end of the log that is searched, as in {@link SodiumCrash}. */
    private static final int LAST_LINES = 400;
    private static final String CRASH_SAVED = "Crash report saved to: #@!@#";
    /**
     * Minecraft's own watchdog over a slow close (1.21.2 and newer): 15 seconds after the quit it writes a crash
     * report named "Client shutdown" ("Client shutdown from post-main" since 26.2, which then exits with -8).
     */
    private static final Pattern SHUTDOWN_REPORT = Pattern.compile("^Description: Client shutdown\\b", Pattern.MULTILINE);

    private static final Pattern DISK = Pattern.compile("No space left on device|\\bENOSPC\\b|There is not enough space on the disk");
    private static final Pattern HEAP = Pattern.compile("java\\.lang\\.OutOfMemoryError|java/lang/OutOfMemoryError");
    /** Memory outside the heap: a larger heap would only make it worse. */
    private static final Pattern NATIVE_MEMORY = Pattern.compile(
            "OutOfMemoryError: unable to create (?:new )?native thread|There is insufficient memory for the Java Runtime Environment"
                    + "|Native memory allocation \\(\\w+\\) failed|Could not reserve enough space for|Failed to reserve .{0,40}heap"
                    + "|Unable to allocate .{0,80}heap|Out of swap space|Failed to (?:start|create) .{0,60}pthread_create failed");
    private static final Pattern BAD_ARGS = Pattern.compile(
            "^(?:Error: )?(?:Unrecognized VM option|Unrecognized option:|Improperly specified VM option|Conflicting collector combinations"
                    + "|Multiple garbage collectors selected|Missing \\+/- setting for VM option|VM option '[^']+' is experimental"
                    + "|Invalid (?:maximum|initial) heap size|Error opening zip file or JAR manifest missing|Error occurred during initialization of VM)",
            Pattern.MULTILINE);

    /** "Mod 'Litematica' (litematica) 0.19 requires any version of malilib, which is missing!" and its siblings (Fabric, Quilt's fork of it). */
    private static final Pattern FABRIC_REQUIRES = Pattern.compile(
            "Mod '([^'\n]+)' \\(([\\w-]+)\\) ?\\S* requires (.{1,160}?) of (?:mod )?(?:'([^'\n]+)' \\(([\\w-]+)\\)|([\\w-]+)), (which is missing|but )",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FABRIC_CLASH = Pattern.compile(
            "Mod '([^'\n]+)' \\(([\\w-]+)\\) ?\\S* (?:is incompatible with|breaks) (.{1,160}?) of (?:mod )?(?:'([^'\n]+)' \\(([\\w-]+)\\)|([\\w-]+)),",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern FORGE_REQUIRES = Pattern.compile(
            "Mod ID: '([\\w-]+)', Requested by: '([\\w-]+)', Expected range: '([^']*)', Actual version: '([^']*)'");
    private static final Pattern FORGE_FAILED = Pattern.compile("Failure message: (.{1,80}?) \\(([a-z][\\w-]*)\\)");
    private static final Pattern FORGE_SECTION = Pattern.compile("^-- (?:Mod loading issue for: |MOD )([a-z][\\w-]*) --", Pattern.MULTILINE);
    private static final Pattern ENTRYPOINT = Pattern.compile("due to errors, provided by '([\\w-]+)'");
    private static final Pattern MIXIN_FOR = Pattern.compile("Mixin apply (?:for mod ([\\w-]+) )?failed \\S+(?: from mod ([\\w-]+))?");
    private static final Pattern MIXIN_FROM = Pattern.compile("\\.json:\\S+ from mod ([\\w-]+)");
    private static final Pattern SUSPECTED = Pattern.compile("Suspected Mods?:([^\n]*)");
    private static final Pattern SUSPECT = Pattern.compile("([^,()]+) \\(([a-z][\\w-]*)\\)");

    /** Above these words the loader only warns; below them it lists what keeps the game from opening. */
    private static final Pattern REFUSED = Pattern.compile("Incompatible mods? (?:set )?found|incompatible with the game or each other"
            + "|Mod resolution (?:encountered|failed)|Missing or unsupported mandatory dependencies", Pattern.CASE_INSENSITIVE);

    private static final Pattern CLASS_VERSION = Pattern.compile("([\\w/$]+) has been compiled by a more recent version of the Java Runtime \\(class file version (\\d+)(?:\\.\\d+)?\\), this version of the Java Runtime");
    private static final Pattern VERSION_WANTED = Pattern.compile("version (\\d+)(?:\\.\\S+)? or later");

    /** A frame of a Java stack ("at knot//com.example.Mod.tick(Mod.java:3)") or of the JVM's own error file ("j  com.example.Mod.tick()V+3"). */
    private static final Pattern FRAME = Pattern.compile("^\\s*(?:at (?:[\\w.-]+/{1,2})?(?:[\\w.@+-]+/)*|[jJ] +(?:\\d+ )?(?:c\\d )?)([\\w$.]+)\\.([\\w$<>]+)\\(", Pattern.MULTILINE);
    /** The mod's id inside a mixin handler's name: {@code handler$zza000$examplemod$onTick}. */
    private static final Pattern HANDLER = Pattern.compile("\\$[a-z]{3}\\d{3}\\$([a-z][\\w-]*?)\\$");
    /** Packages of the game, its loaders and libraries: a frame there names no mod. */
    private static final String[] PLATFORM = {
            "java.", "javax.", "jdk.", "sun.", "com.sun.", "net.minecraft.", "com.mojang.", "org.lwjgl.", "net.fabricmc.", "org.quiltmc.",
            "net.minecraftforge.", "net.neoforged.", "cpw.mods.", "org.spongepowered.", "com.llamalad7.mixinextras.", "org.objectweb.",
            "it.unimi.", "io.netty.", "com.google.", "org.apache.", "org.slf4j.", "com.ibm.", "oshi.", "org.joml.", "kotlin.", "kotlinx.",
            "org.angelauramc.", "net.kdt.", "git.artdeell."};
    /** Ids that are the game, a loader or what every mod leans on: never a suspect. */
    private static final Set<String> PLATFORM_IDS = new HashSet<>(Arrays.asList(
            "minecraft", "java", "fabricloader", "fabric-loader", "quilt_loader", "fabric", "fabric-api", "fabric-api-base", "forge", "neoforge",
            "mixinextras", "mcp", "fml", "javafml"));
    private static final int MAX_CLASSES = 6;

    /**
     * {@code log}: the end of the launcher's game log; {@code crashReport} and {@code fatalReport}: the crash report and
     * the JVM's error file this start wrote, or null; {@code logTruncated}: the log is longer than what was read.
     */
    public static End diagnose(@Nullable String log, boolean logTruncated, @Nullable String crashReport, @Nullable String fatalReport) {
        String text = log == null ? "" : log;
        GameQuit.Close close = GameQuit.close(log);
        String report = crashReport != null ? crashReport : SodiumCrash.crashReportIn(text);
        boolean slowClose = report != null && isSlowClose(report);
        // A shutdown while the game still loads may be the renderer's doing, unless the slow close's own report says
        // that the game got through its normal end.
        if (close != GameQuit.Close.NONE && (logTruncated || slowClose || SodiumCrash.soundWasUp(text))) {
            return End.of(close == GameQuit.Close.SAVED ? Kind.QUIT : Kind.SAVE_CUT);
        }
        if (slowClose) report = null;
        String fatal = fatalReport != null ? fatalReport : SodiumCrash.fatalIn(text);
        String error = report != null ? SodiumCrash.failureOf(report) : lastError(text);
        // What the failure says, and around it: the loader's own words come right before or after the exception.
        String around = error + '\n' + lastLines(text, LAST_LINES);

        if (DISK.matcher(around).find()) return End.of(Kind.DISK_FULL);
        if (NATIVE_MEMORY.matcher(around).find() || (fatal != null && NATIVE_MEMORY.matcher(head(fatal)).find())) return End.of(Kind.MEMORY_SHORT);
        if (HEAP.matcher(error).find() || (report == null && HEAP.matcher(around).find())) return End.of(Kind.HEAP_FULL);
        // The JVM never ran: no line of the game's.
        if (report == null && fatal == null && !text.contains("/INFO]") && BAD_ARGS.matcher(around).find()) return End.of(Kind.JAVA_ARGS);

        End mods = requirements(around);
        if (mods != null) return mods;

        Matcher newer = CLASS_VERSION.matcher(report != null ? error : around);
        if (newer.find()) return new End(Kind.JAVA_OLD, Collections.<Mod>emptyList(), null, Integer.parseInt(newer.group(2)) - 44,
                Collections.singletonList(newer.group(1).replace('/', '.')), Collections.<String>emptyList());

        List<Mod> named = named(error);
        if (!named.isEmpty()) return End.mods(Kind.MOD_FAILED, named, null);

        if (fatal != null && SodiumCrash.inGraphics(fatal)) return End.of(Kind.GRAPHICS);

        String stack = fatal != null && report == null ? SodiumCrash.javaFrames(fatal) : error;
        return new End(Kind.UNKNOWN, Collections.<Mod>emptyList(), null, 0, classes(stack), mixinIds(stack));
    }

    /** A crash report the slow close's watchdog wrote: the game did not crash. */
    static boolean isSlowClose(String report) {
        return SHUTDOWN_REPORT.matcher(SodiumCrash.failureOf(report)).find();
    }

    /** The first crash report the log says was saved, slow closes apart; -1 when there is none. */
    static int firstCrash(String log) {
        int from = 0;
        while (true) {
            int saved = log.indexOf(CRASH_SAVED, from);
            if (saved < 0) return -1;
            int report = log.lastIndexOf(SodiumCrash.CRASH_REPORT_START, saved);
            if (report < from || !isSlowClose(log.substring(report, saved))) return saved;
            from = saved + CRASH_SAVED.length();
        }
    }

    /** What the loader says about mods that need something else, or null. */
    @Nullable
    private static End requirements(String around) {
        Matcher refusal = REFUSED.matcher(around);
        if (!refusal.find()) return null;
        String text = around.substring(refusal.start());
        Map<String, Mod> missing = new LinkedHashMap<>();
        Map<String, Mod> wrong = new LinkedHashMap<>();
        Map<String, Mod> clash = new LinkedHashMap<>();
        String lacking = null;
        String refused = null;
        int java = 0;
        List<Mod> newer = new ArrayList<>();
        Matcher m = FABRIC_REQUIRES.matcher(text);
        while (m.find()) {
            Mod mod = new Mod(m.group(2), m.group(1));
            String otherId = (m.group(5) != null ? m.group(5) : m.group(6)).toLowerCase(Locale.ROOT);
            if (otherId.equals("java")) {
                Matcher version = VERSION_WANTED.matcher(m.group(3));
                if (version.find()) java = Math.max(java, Integer.parseInt(version.group(1)));
                newer.add(mod);
                continue;
            }
            if (m.group(7).toLowerCase(Locale.ROOT).startsWith("which")) {
                missing.put(mod.id, mod);
                if (lacking == null) lacking = m.group(4) != null ? m.group(4) : m.group(6);
            } else {
                wrong.put(mod.id, mod);
            }
        }
        m = FORGE_REQUIRES.matcher(text);
        while (m.find()) {
            Mod mod = new Mod(m.group(2), null);
            if (m.group(4).contains("MISSING") || m.group(4).isEmpty()) {
                missing.put(mod.id, mod);
                if (lacking == null) lacking = m.group(1);
            } else {
                wrong.put(mod.id, mod);
            }
        }
        m = FABRIC_CLASH.matcher(text);
        while (m.find()) {
            Mod mod = new Mod(m.group(2), m.group(1));
            clash.put(mod.id, mod);
            if (refused == null) refused = m.group(4) != null ? m.group(4) : m.group(6);
        }
        if (!missing.isEmpty()) {
            // Everything that keeps the game from opening goes together, or the next start stops on the rest.
            missing.putAll(wrong);
            return End.mods(Kind.MOD_MISSING, new ArrayList<>(missing.values()), lacking);
        }
        if (!wrong.isEmpty()) return End.mods(Kind.MOD_WRONG, new ArrayList<>(wrong.values()), null);
        if (!clash.isEmpty()) return End.mods(Kind.MOD_CLASH, new ArrayList<>(clash.values()), refused);
        if (java > 0) return new End(Kind.JAVA_OLD, newer, null, java, Collections.<String>emptyList(), Collections.<String>emptyList());
        return null;
    }

    /** The mods the failure itself names, in the loader's or the report's words. */
    private static List<Mod> named(String error) {
        Map<String, Mod> mods = new LinkedHashMap<>();
        Matcher m = FORGE_FAILED.matcher(error);
        while (m.find()) add(mods, m.group(2), m.group(1));
        m = FORGE_SECTION.matcher(error);
        while (m.find()) if (!mods.containsKey(m.group(1))) add(mods, m.group(1), null);
        if (!mods.isEmpty()) return new ArrayList<>(mods.values());
        m = ENTRYPOINT.matcher(error);
        if (m.find()) add(mods, m.group(1), null);
        m = MIXIN_FOR.matcher(error);
        while (mods.isEmpty() && m.find()) {
            String id = m.group(1) != null ? m.group(1) : m.group(2);
            if (id != null) add(mods, id, null);
        }
        m = MIXIN_FROM.matcher(error);
        while (mods.isEmpty() && m.find()) add(mods, m.group(1), null);
        m = SUSPECTED.matcher(error);
        if (mods.isEmpty() && m.find()) {
            Matcher suspect = SUSPECT.matcher(m.group(1));
            // The first one is the nearest to the failure; the others are on the way.
            while (mods.isEmpty() && suspect.find()) add(mods, suspect.group(2), suspect.group(1));
        }
        return new ArrayList<>(mods.values());
    }

    private static void add(Map<String, Mod> mods, String id, @Nullable String name) {
        Mod mod = new Mod(id, name);
        if (!PLATFORM_IDS.contains(mod.id) && !mod.id.startsWith("fabric-")) mods.put(mod.id, mod);
    }

    /** The classes on a stack that belong to neither the game nor its libraries; the deepest cause's first. */
    static List<String> classes(String stack) {
        Set<String> found = new LinkedHashSet<>();
        int cause = stack.lastIndexOf("Caused by:");
        for (String part : cause > 0 ? new String[]{stack.substring(cause), stack.substring(0, cause)} : new String[]{stack}) {
            Matcher m = FRAME.matcher(part);
            while (m.find() && found.size() < MAX_CLASSES) {
                String name = m.group(1);
                if (name.indexOf('.') < 0 || platform(name)) continue;
                int inner = name.indexOf('$');
                found.add(inner > 0 ? name.substring(0, inner) : name);
            }
        }
        return new ArrayList<>(found);
    }

    /** The mod ids inside the stack's mixin handler names, nearest first. */
    static List<String> mixinIds(String stack) {
        Set<String> found = new LinkedHashSet<>();
        Matcher m = HANDLER.matcher(stack);
        while (m.find() && found.size() < MAX_CLASSES) {
            String id = m.group(1).toLowerCase(Locale.ROOT);
            if (!PLATFORM_IDS.contains(id) && !id.startsWith("fabric_") && !id.startsWith("fabric-")) found.add(id);
        }
        return new ArrayList<>(found);
    }

    private static boolean platform(String className) {
        for (String prefix : PLATFORM) if (className.startsWith(prefix)) return true;
        return false;
    }

    private static String lastError(String log) {
        String block = SodiumCrash.lastErrorBlock(log);
        return block == null ? "" : block;
    }

    private static String lastLines(String log, int lines) {
        int at = log.length();
        for (int i = 0; i < lines && at > 0; i++) at = log.lastIndexOf('\n', at - 1);
        return at <= 0 ? log : log.substring(at);
    }

    /** The part of a JVM error file before its process details, which list the whole memory map. */
    private static String head(String fatal) {
        return fatal.substring(0, Math.min(fatal.length(), 8 * 1024));
    }

    // ---- the step ----

    public enum Step {
        /** No message: the launcher opens. */
        LAUNCHER,
        START_AGAIN,
        /** The named mods' jars off, then start. */
        TURN_OFF,
        /** The mod is the pack's: its switch is on the mods screen. */
        MODS_SCREEN,
        MORE_MEMORY,
        LESS_MEMORY,
        RESET_ARGS,
        /** Start on the newer Java the phone has. */
        NEWER_JAVA,
        /** The profile's own renderer back to the default. */
        DEFAULT_RENDERER,
        /** Android's storage settings. */
        STORAGE
    }

    /** What the phone can do for this end. */
    public static final class Facts {
        /** The mods to blame have jars of the player's that no other mod needs. */
        public boolean canTurnOff;
        /** It is a mod of the Projects pack, which the mods screen can switch off. */
        public boolean packMod;
        public boolean canRaiseMemory;
        public boolean canLowerMemory;
        public boolean hasOwnArgs;
        public boolean hasNewerJava;
        /** The profile runs on a renderer the player picked. */
        public boolean ownRenderer;
        /** It ended before the menu had settled. */
        public boolean startup;
        /** Times in a row it ended like this (1 for the first). */
        public int repeated = 1;
    }

    public static Step step(End end, Facts f) {
        switch (end.kind) {
            case QUIT:
                return Step.LAUNCHER;
            case HEAP_FULL:
                return f.canRaiseMemory ? Step.MORE_MEMORY : Step.START_AGAIN;
            case MEMORY_SHORT:
            case KILLED:
                return f.canLowerMemory ? Step.LESS_MEMORY : Step.START_AGAIN;
            case DISK_FULL:
                return Step.STORAGE;
            case JAVA_ARGS:
                return f.hasOwnArgs ? Step.RESET_ARGS : Step.START_AGAIN;
            case JAVA_OLD:
                if (f.hasNewerJava) return Step.NEWER_JAVA;
                return mod(f);
            case MOD_MISSING:
            case MOD_WRONG:
            case MOD_CLASH:
            case MOD_FAILED:
                return mod(f);
            case GRAPHICS:
                // A driver can trip once, hours into play; a renderer that does not fit fails at the start or again.
                return f.ownRenderer && (f.startup || f.repeated > 1) ? Step.DEFAULT_RENDERER : Step.START_AGAIN;
            case UNKNOWN:
                // A stack only hints at a mod: it is not blamed before the second time.
                return f.repeated > 1 ? mod(f) : Step.START_AGAIN;
            default:
                return Step.START_AGAIN;
        }
    }

    private static Step mod(Facts f) {
        if (f.canTurnOff) return Step.TURN_OFF;
        return f.packMod ? Step.MODS_SCREEN : Step.START_AGAIN;
    }

    /** The heap to try next, in MB: half a gigabyte more, at most half of the phone's memory; 0 when there is no room. */
    public static int moreMemory(int current, int device, boolean is32Bit) {
        int limit = is32Bit ? Math.min(1024, device / 2) : device / 2;
        int next = Math.min(limit, current + 512);
        return next - current >= 128 ? next : 0;
    }

    /** The heap to try next when the phone could not spare {@code current}: its default, else a quarter less; 0 when it is small already. */
    public static int lessMemory(int current, int recommended) {
        int next = current > recommended ? recommended : current / 4 * 3;
        return next >= 512 && next < current ? next : 0;
    }
}
