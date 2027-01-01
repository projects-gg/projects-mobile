package gg.projects.mobile.launch;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** Every way a game ends on the phone and the step the player is given for it. */
public class GameEndTest {
    private static final String PLAYED = "[19:58:10] [Render thread/INFO]: Sound engine started\n"
            + "[20:09:00] [Render thread/INFO]: Loaded 12 advancements\n";
    private static final String STOPPING = "[20:10:00] [Render thread/INFO]: Stopping!\n";
    private static final String SAVING = "[20:10:00] [Server thread/INFO]: Stopping server\n[20:10:00] [Server thread/INFO]: Saving worlds\n";
    private static final String SAVED = "[20:10:02] [Server thread/INFO]: ThreadedAnvilChunkStorage: All dimensions are saved\n";

    /** What Minecraft's watchdog over a slow close prints and saves, 15 seconds after the quit. */
    private static String slowClose(String description) {
        return "---- Minecraft Crash Report ----\n// Sorry :(\n\nTime: 2026-12-28 20:10:15\nDescription: " + description + "\n\n"
                + "java.lang.Error: Watchdog\n\tat java.base@25.0.1/java.lang.Thread.join(Thread.java:1887)\n"
                + "\tat knot//com.example.voice.VoiceThread.close(VoiceThread.java:88)\n"
                + "\n-- System Details --\nDetails:\n\tMinecraft Version: 26.3\n";
    }

    private static String saved(String report) {
        return report + "#@!@# Game crashed! Crash report saved to: #@!@# /sdcard/games/crash-reports/crash-2026-12-28_20.10.15-client.txt\n";
    }

    private static GameEnd.End end(String log) {
        return GameEnd.diagnose(log, false, null, null);
    }

    private static GameEnd.Step first(GameEnd.End end) {
        return GameEnd.step(end, new GameEnd.Facts());
    }

    @Test
    public void aSlowCloseAfterTheWorldWasSavedIsAQuit() {
        for (String description : new String[]{"Client shutdown", "Client shutdown from post-main", "Client shutdown from window close callback"}) {
            String report = slowClose(description);
            GameEnd.End end = GameEnd.diagnose(PLAYED + STOPPING + SAVING + SAVED + saved(report) + "Java Exit code: -8\n", false, report, null);
            assertEquals(description, GameEnd.Kind.QUIT, end.kind);
            assertEquals(GameEnd.Step.LAUNCHER, first(end));
            // On a server there is no world of the player's to save.
            assertEquals(description, GameEnd.Kind.QUIT, GameEnd.diagnose(PLAYED + STOPPING + saved(report), false, report, null).kind);
            // "Bağlan" asks the window to close: the 15 seconds can pass before the game's own shutdown begins.
            assertEquals(description, GameEnd.Kind.QUIT, GameEnd.diagnose(PLAYED + saved(report) + STOPPING + SAVING + SAVED, false, report, null).kind);
        }
    }

    @Test
    public void aSlowCloseWhileTheGameStillLoadsIsAQuitToo() {
        String loading = "[19:58:10] [Render thread/INFO]: Reloading ResourceManager: vanilla\n";
        String report = slowClose("Client shutdown from post-main");
        assertEquals(GameEnd.Kind.QUIT, GameEnd.diagnose(loading + STOPPING + saved(report) + "Java Exit code: -8\n", false, report, null).kind);
        // Without the watchdog's word a shutdown that early may be the renderer's doing.
        assertEquals(GameEnd.Kind.UNKNOWN, end(loading + STOPPING).kind);
    }

    @Test
    public void aCloseThatCutTheSaveOffSaysSo() {
        String report = slowClose("Client shutdown from post-main");
        GameEnd.End end = GameEnd.diagnose(PLAYED + STOPPING + SAVING + saved(report), false, report, null);
        assertEquals(GameEnd.Kind.SAVE_CUT, end.kind);
        assertEquals(GameEnd.Step.START_AGAIN, first(end));
    }

    @Test
    public void aCrashIsNoQuit() {
        // The game stops itself after a real crash, and its report comes first.
        String report = "---- Minecraft Crash Report ----\nDescription: Ticking entity\n\njava.lang.NullPointerException: oops\n"
                + "\tat knot//com.example.zoom.Zoom.tick(Zoom.java:42)\n\tat knot//net.minecraft.class_310.method_1574(class_310.java:1)\n"
                + "\n-- System Details --\n";
        GameEnd.End end = GameEnd.diagnose(PLAYED + saved(report) + STOPPING + SAVING + SAVED, false, report, null);
        assertEquals(GameEnd.Kind.UNKNOWN, end.kind);
        assertEquals(Collections.singletonList("com.example.zoom.Zoom"), end.classes);
        // A slow close's report after a real one does not hide it.
        assertEquals(GameEnd.Kind.UNKNOWN, end(PLAYED + saved(report) + STOPPING + saved(slowClose("Client shutdown"))).kind);
        // A slow close alone, without the shutdown's own line, names nobody: its stack is whatever was still running.
        end = GameEnd.diagnose(PLAYED + saved(slowClose("Client shutdown from post-main")), false, slowClose("Client shutdown from post-main"), null);
        assertEquals(GameEnd.Kind.UNKNOWN, end.kind);
        assertTrue(end.mods.isEmpty());
    }

    @Test
    public void memory() {
        String report = "---- Minecraft Crash Report ----\nDescription: Exception generating new chunk\n\n"
                + "java.lang.OutOfMemoryError: Java heap space\n\tat java.base/java.util.Arrays.copyOf(Arrays.java:1)\n\n-- System Details --\n";
        assertEquals(GameEnd.Kind.HEAP_FULL, GameEnd.diagnose(PLAYED, false, report, null).kind);
        assertEquals(GameEnd.Kind.HEAP_FULL, end(PLAYED + "Exception in thread \"Render thread\" java.lang.OutOfMemoryError: GC overhead limit exceeded\n"
                + "\tat knot//com.example.Mod.a(Mod.java:1)\n").kind);
        // Threads and the JVM's own memory are the phone's, not the heap's.
        assertEquals(GameEnd.Kind.MEMORY_SHORT, end(PLAYED + "java.lang.OutOfMemoryError: unable to create native thread: possibly out of memory\n"
                + "\tat java.base/java.lang.Thread.start0(Native Method)\n").kind);
        assertEquals(GameEnd.Kind.MEMORY_SHORT, GameEnd.diagnose(PLAYED, false, null, "#\n# There is insufficient memory for the Java Runtime Environment to continue.\n"
                + "# Native memory allocation (mmap) failed to map 65536 bytes. Error detail: committing reserved memory.\n").kind);
        assertEquals(GameEnd.Kind.MEMORY_SHORT, end("Error occurred during initialization of VM\nCould not reserve enough space for 4194304KB object heap\n").kind);

        GameEnd.Facts facts = new GameEnd.Facts();
        facts.canRaiseMemory = facts.canLowerMemory = true;
        assertEquals(GameEnd.Step.MORE_MEMORY, GameEnd.step(GameEnd.End.of(GameEnd.Kind.HEAP_FULL), facts));
        assertEquals(GameEnd.Step.LESS_MEMORY, GameEnd.step(GameEnd.End.of(GameEnd.Kind.MEMORY_SHORT), facts));
        assertEquals(GameEnd.Step.START_AGAIN, first(GameEnd.End.of(GameEnd.Kind.HEAP_FULL)));
    }

    @Test
    public void memorySteps() {
        assertEquals(2560, GameEnd.moreMemory(2048, 7600, false));
        assertEquals(1950, GameEnd.moreMemory(1536, 3900, false));
        assertEquals("half the phone is the limit", 0, GameEnd.moreMemory(2048, 4000, false));
        assertEquals("a 32-bit game cannot use more", 0, GameEnd.moreMemory(1000, 6000, true));
        assertEquals(2048, GameEnd.lessMemory(4096, 2048));
        assertEquals(1536, GameEnd.lessMemory(2048, 2048));
        assertEquals(0, GameEnd.lessMemory(600, 656));
    }

    @Test
    public void diskAndArguments() {
        GameEnd.End full = end(PLAYED + "java.io.IOException: No space left on device\n\tat java.base/sun.nio.ch.FileDispatcherImpl.write0(Native Method)\n");
        assertEquals(GameEnd.Kind.DISK_FULL, full.kind);
        assertEquals(GameEnd.Step.STORAGE, first(full));

        GameEnd.End args = end("Info: Allocated RAM: 2048MB\nUnrecognized VM option 'UseFoo'\nError: Could not create the Java Virtual Machine.\n");
        assertEquals(GameEnd.Kind.JAVA_ARGS, args.kind);
        GameEnd.Facts facts = new GameEnd.Facts();
        facts.hasOwnArgs = true;
        assertEquals(GameEnd.Step.RESET_ARGS, GameEnd.step(args, facts));
        assertEquals("nothing of the player's to reset", GameEnd.Step.START_AGAIN, first(args));
    }

    private static final String FABRIC = "[20:00:01] [main/ERROR]: Incompatible mods found!\n"
            + "net.fabricmc.loader.impl.FormattedException: Some of your mods are incompatible with the game or each other!\n"
            + "A potential solution has been determined, this may resolve your problem:\n\t - Install malilib, any version.\nMore details:\n";
    private static final String FABRIC_END = "\tat net.fabricmc.loader.impl.FormattedException.ofLocalized(FormattedException.java:51)\n"
            + "\tat net.fabricmc.loader.impl.FabricLoaderImpl.load(FabricLoaderImpl.java:192)\n";

    @Test
    public void fabricSaysWhatIsMissing() {
        GameEnd.End end = end(FABRIC + "\t - Mod 'Litematica' (litematica) 0.22.5 requires any version of malilib, which is missing!\n" + FABRIC_END);
        assertEquals(GameEnd.Kind.MOD_MISSING, end.kind);
        assertEquals("litematica", end.mods.get(0).id);
        assertEquals("Litematica", end.mods.get(0).name);
        assertEquals("malilib", end.other);

        end = end(FABRIC + "\t - Mod 'Zoomify' (zoomify) 2.14 requires version 1.21.1 of 'Minecraft' (minecraft), but only the wrong version is present: 26.1.2!\n"
                + "\t - Mod 'Ok Zoomer' (ok_zoomer) 9 requires version 0.100.0 or later of mod 'Fabric API' (fabric-api), but only the wrong version is present: 0.92!\n" + FABRIC_END);
        assertEquals(GameEnd.Kind.MOD_WRONG, end.kind);
        assertEquals(2, end.mods.size());
        assertEquals("ok_zoomer", end.mods.get(1).id);

        end = end(FABRIC + "\t - Mod 'Sodium' (sodium) 0.8 is incompatible with any version of mod 'OptiFabric' (optifabric), but a matching version is present: 1.14!\n" + FABRIC_END);
        assertEquals(GameEnd.Kind.MOD_CLASH, end.kind);
        assertEquals("OptiFabric", end.other);

        end = end(FABRIC + "\t - Mod 'New Mod' (newmod) 1.0 requires version 25 or later of 'OpenJDK 64-Bit Server VM' (java), but only the wrong version is present: 21!\n" + FABRIC_END);
        assertEquals(GameEnd.Kind.JAVA_OLD, end.kind);
        assertEquals(25, end.java);
    }

    @Test
    public void aWarningAboutModsIsNoRefusal() {
        GameEnd.End end = end("[20:00:01] [main/WARN]: Warnings were found!\n\t - Mod 'A' (a) 1 requires any version of b, which is missing!\n"
                + PLAYED + "java.lang.IllegalStateException: later\n\tat knot//net.minecraft.class_310.method_1(class_310.java:1)\n");
        assertEquals(GameEnd.Kind.UNKNOWN, end.kind);
    }

    @Test
    public void forgeSaysWhatIsMissingOrFailed() {
        GameEnd.End end = end("[20:00:01] [main/ERROR]: Missing or unsupported mandatory dependencies:\n"
                + "\tMod ID: 'geckolib', Requested by: 'examplemod', Expected range: '[4.0,)', Actual version: '[MISSING]'\n");
        assertEquals(GameEnd.Kind.MOD_MISSING, end.kind);
        assertEquals("examplemod", end.mods.get(0).id);
        assertEquals("geckolib", end.other);

        String report = "---- Minecraft Crash Report ----\nDescription: Mod loading error has occurred\n\njava.lang.Exception: Mod Loading has failed\n"
                + "\tat net.minecraftforge.logging.CrashReportExtender.dumpModLoadingCrashReport(CrashReportExtender.java:1)\n\n"
                + "-- MOD examplemod --\nDetails:\n\tMod File: /sdcard/mods/example-1.0.jar\n\tFailure message: Example Mod (examplemod) has failed to load correctly\n"
                + "\n-- System Details --\n";
        end = GameEnd.diagnose("", false, report, null);
        assertEquals(GameEnd.Kind.MOD_FAILED, end.kind);
        assertEquals("Example Mod", end.mods.get(0).name);
        assertEquals(1, end.mods.size());
    }

    @Test
    public void theLoaderNamesTheModThatFailed() {
        GameEnd.End end = end(PLAYED + "[20:00:03] [Render thread/ERROR]: Mixin apply for mod examplemod failed examplemod.mixins.json:MinecraftMixin from mod examplemod"
                + " -> net.minecraft.client.Minecraft: InvalidInjectionException\n"
                + "org.spongepowered.asm.mixin.injection.throwables.InvalidInjectionException: Critical injection failure\n"
                + "\tat org.spongepowered.asm.mixin.injection.struct.InjectionInfo.postInject(InjectionInfo.java:1)\n");
        assertEquals(GameEnd.Kind.MOD_FAILED, end.kind);
        assertEquals("examplemod", end.mods.get(0).id);

        end = end("java.lang.RuntimeException: Could not execute entrypoint stage 'client' due to errors, provided by 'wi_zoom' at 'com.wizoom.Zoom'!\n"
                + "\tat net.fabricmc.loader.impl.FabricLoaderImpl.lambda$invokeEntrypoints$0(FabricLoaderImpl.java:1)\n"
                + "Caused by: java.lang.NoSuchMethodError: 'void net.minecraft.class_310.method_1()'\n\tat knot//com.wizoom.Zoom.onInitializeClient(Zoom.java:5)\n");
        assertEquals(GameEnd.Kind.MOD_FAILED, end.kind);
        assertEquals("wi_zoom", end.mods.get(0).id);

        // Fabric API is what every mod leans on: it is not the one to turn off.
        end = end("java.lang.RuntimeException: Mixin transformation failed\n"
                + "\tat knot//net.minecraft.class_1.handler$zbk000$fabric-screen-api-v1$init(class_1.java:9)\n"
                + "\tat knot//net.minecraft.class_1.handler$zbk001$okzoomer$tick(class_1.java:10)\n");
        assertEquals(GameEnd.Kind.UNKNOWN, end.kind);
        assertEquals(Collections.singletonList("okzoomer"), end.mixinIds);
    }

    @Test
    public void anotherJava() {
        GameEnd.End end = end("java.lang.UnsupportedClassVersionError: com/example/Mod has been compiled by a more recent version of the Java Runtime"
                + " (class file version 65.0), this version of the Java Runtime only recognizes class file versions up to 61.0\n\tat java.base/java.lang.ClassLoader.defineClass1(Native Method)\n");
        assertEquals(GameEnd.Kind.JAVA_OLD, end.kind);
        assertEquals(21, end.java);
        assertEquals(Collections.singletonList("com.example.Mod"), end.classes);
        GameEnd.Facts facts = new GameEnd.Facts();
        facts.hasNewerJava = true;
        assertEquals(GameEnd.Step.NEWER_JAVA, GameEnd.step(end, facts));
    }

    @Test
    public void graphics() {
        String fatal = "#\n# A fatal error has been detected by the Java Runtime Environment:\n#\n#  SIGSEGV (0xb) at pc=0x0000007a1b2c3d4e, pid=4242, tid=4290\n#\n"
                + "# Problematic frame:\n# C  [libGLESv2_adreno.so+0x5a1c4]  glDrawElements+0x44\n#\n";
        GameEnd.End end = GameEnd.diagnose(PLAYED, false, null, fatal);
        assertEquals(GameEnd.Kind.GRAPHICS, end.kind);
        GameEnd.Facts facts = new GameEnd.Facts();
        facts.ownRenderer = true;
        assertEquals("a driver may trip once", GameEnd.Step.START_AGAIN, GameEnd.step(end, facts));
        facts.repeated = 2;
        assertEquals(GameEnd.Step.DEFAULT_RENDERER, GameEnd.step(end, facts));
        facts.ownRenderer = false;
        assertEquals(GameEnd.Step.START_AGAIN, GameEnd.step(end, facts));
    }

    @Test
    public void aModGoesOffOnlyWhenNothingElseNeedsIt() {
        GameEnd.End end = GameEnd.End.mods(GameEnd.Kind.MOD_FAILED, Collections.singletonList(new GameEnd.Mod("examplemod", "Example")), null);
        GameEnd.Facts facts = new GameEnd.Facts();
        assertEquals(GameEnd.Step.START_AGAIN, GameEnd.step(end, facts));
        facts.packMod = true;
        assertEquals(GameEnd.Step.MODS_SCREEN, GameEnd.step(end, facts));
        facts.canTurnOff = true;
        assertEquals(GameEnd.Step.TURN_OFF, GameEnd.step(end, facts));

        // A mod the stack only hints at waits for the second time.
        GameEnd.End unknown = GameEnd.End.of(GameEnd.Kind.UNKNOWN);
        facts = new GameEnd.Facts();
        facts.canTurnOff = true;
        assertEquals(GameEnd.Step.START_AGAIN, GameEnd.step(unknown, facts));
        facts.repeated = 2;
        assertEquals(GameEnd.Step.TURN_OFF, GameEnd.step(unknown, facts));
    }

    @Test
    public void stacks() {
        assertEquals(Arrays.asList("com.cause.Deep", "com.outer.Mod"), GameEnd.classes("java.lang.RuntimeException: x\n"
                + "\tat knot//com.outer.Mod$1.run(Mod.java:1)\n\tat java.base/java.lang.Thread.run(Thread.java:1)\n"
                + "Caused by: java.lang.NullPointerException\n\tat TRANSFORMER/deep@1.2.0/com.cause.Deep.lambda$a$0(Deep.java:2)\n\t... 3 more\n"));
        assertEquals(Collections.singletonList("com.example.Gl"), GameEnd.classes("j  org.lwjgl.opengl.GL11C.nglDrawElements(IIIJ)V+0\nj  com.example.Gl.draw()V+12\n"));
        assertTrue(GameEnd.classes("").isEmpty());
    }

    @Test
    public void nothingToReadIsUnknown() {
        assertEquals(GameEnd.Kind.UNKNOWN, GameEnd.diagnose(null, false, null, null).kind);
        assertNull(GameEnd.diagnose("", false, null, null).other);
        assertFalse(GameEnd.isSlowClose("---- Minecraft Crash Report ----\nDescription: Client shutdowns everywhere are fine\n"));
    }
}
