package gg.projects.mobile.launch;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertSame;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class GraphicsBackendTest {
    private static final String[] ARGS = {"--username", "AshWarden", "--version", "x"};
    private static final String[] VULKAN_FIRST = {"--username", "AshWarden", "--version", "x", "--graphicsBackend", "vulkan"};

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void theVersionsThatTryOpenGlFirstAreToldVulkanFirst() {
        for (String version : new String[] {"26.3", "26.3.2", "26.3-pre-2", "26.3-snapshot-4"}) {
            assertArrayEquals(version, VULKAN_FIRST, GraphicsBackend.apply(ARGS, version, ""));
        }
    }

    @Test
    public void everyOtherVersionIsLeftAlone() {
        for (String version : new String[] {"26.2", "26.2.1", "26.1.2", "26.4", "26.4.1", "26.20", "26.30.1", "27.2", "1.21.11", "1.8.9", "25w41a", ""}) {
            assertSame(version, ARGS, GraphicsBackend.apply(ARGS, version, ""));
        }
        assertSame(ARGS, GraphicsBackend.apply(ARGS, null, ""));
    }

    @Test
    public void thePlayersOwnChoiceOfOpenGlStays() {
        assertSame(ARGS, GraphicsBackend.apply(ARGS, "26.3", "version:5000\r\npreferredGraphicsBackend:\"opengl\"\r\nlang:tr_tr\r\n"));
        assertSame(ARGS, GraphicsBackend.apply(ARGS, "26.3", "preferredGraphicsBackend:opengl"));
        assertArrayEquals(VULKAN_FIRST, GraphicsBackend.apply(ARGS, "26.3", "preferredGraphicsBackend:\"default\"\nlang:tr_tr\n"));
        assertArrayEquals(VULKAN_FIRST, GraphicsBackend.apply(ARGS, "26.3", "preferredGraphicsBackend:\"vulkan\"\n"));
        assertArrayEquals(VULKAN_FIRST, GraphicsBackend.apply(ARGS, "26.3", "lang:opengl\n"));
    }

    @Test
    public void theFolderOfTheGameIsAsked() throws Exception {
        File game = folder.newFolder("game");
        assertArrayEquals(VULKAN_FIRST, GraphicsBackend.apply(ARGS, "26.3", game));
        Files.write(new File(game, "options.txt").toPath(), "preferredGraphicsBackend:\"opengl\"\n".getBytes(StandardCharsets.UTF_8));
        assertSame(ARGS, GraphicsBackend.apply(ARGS, "26.3", game));
    }

    @Test
    public void anArgumentThatIsThereIsNotRepeated() {
        String[] told = {"--graphicsBackend", "opengl"};
        assertSame(told, GraphicsBackend.apply(told, "26.3", ""));
    }
}
