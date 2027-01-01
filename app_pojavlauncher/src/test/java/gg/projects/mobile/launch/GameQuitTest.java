package gg.projects.mobile.launch;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The launcher's cases of {@code failed_after_quit} (crates/pl-mc, CRASH-EXIT) with the phone's log lines. */
public class GameQuitTest {
    private static final String SAVED = "[20:10:00] [Render thread/INFO] [net.minecraft.client.Minecraft]: Stopping!\n"
            + "[20:10:00] [Server thread/INFO] [net.minecraft.server.MinecraftServer]: Stopping server\n"
            + "[20:10:00] [Server thread/INFO] [net.minecraft.server.MinecraftServer]: Saving worlds\n"
            + "[20:10:02] [Server thread/INFO] [net.minecraft.server.MinecraftServer]: ThreadedAnvilChunkStorage: All dimensions are saved\n"
            + "Java Exit code: 1\n";

    private static void assertTrue(boolean quit) {
        assertEquals(true, quit);
    }

    private static void assertFalse(boolean quit) {
        assertEquals(false, quit);
    }

    private static boolean failedAfterQuit(String log) {
        return GameQuit.close(log) == GameQuit.Close.SAVED;
    }

    @Test
    public void aFailureWhileClosingIsAQuit() {
        assertTrue(failedAfterQuit(SAVED));
        assertTrue(failedAfterQuit("[19:00:00] [Client thread/INFO]: Connecting to example.org, 25565\r\n"
                + "[19:30:00] [Client thread/INFO]: Stopping!\r\nJava Exit code: 1\r\n"));
        // A world left and saved earlier, then "Quit Game" from the menu.
        assertTrue(failedAfterQuit("[19:00:00] [Server thread/INFO]: Stopping server\n[19:00:00] [Server thread/INFO]: Saving worlds\n"
                + "[19:00:01] [Server thread/INFO]: ThreadedAnvilChunkStorage: All dimensions are saved\n[19:05:00] [Render thread/INFO]: Stopping!\n"));
    }

    @Test
    public void aCrashOrAnUnfinishedSaveIsNot() {
        assertFalse(failedAfterQuit(SAVED.replace("All dimensions are saved", "")));
        assertFalse(failedAfterQuit("#@!@# Game crashed! Crash report saved to: #@!@# /sdcard/crash-reports/crash.txt\n"
                + "[20:00:01] [Render thread/INFO]: Stopping!\n"));
        assertFalse(failedAfterQuit("[20:00:00] [Worker-Main-3/INFO] [somemod]: Stopping!\n"));
        assertFalse(failedAfterQuit("[20:00:00] [Render thread/INFO]: Loaded 12 advancements\nJava Exit code: 1\n"));
        assertFalse(failedAfterQuit(""));
        assertFalse(failedAfterQuit((String) null));
    }
}
