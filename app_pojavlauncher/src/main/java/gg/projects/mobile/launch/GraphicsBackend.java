package gg.projects.mobile.launch;

import androidx.annotation.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import gg.projects.mobile.content.AtomicFiles;

/**
 * PHONE-058: which of its two renderers a 26.x game tries first. Left to itself Minecraft 26.3 tries OpenGL and then
 * Vulkan, 26.4 Vulkan and then OpenGL ({@code PreferredGraphicsApi.getBackendsToTry}). Up to 0.5.7 26.3's OpenGL could
 * not start on Android (a second window), so every 26.3 game drew with Vulkan. With the window shared it can start
 * where the renderer has no fixed-function wrapper in front (the system's GLES, gl4es; with the default wrapper the
 * game's own {@code glGetError} check still stops it), and it would take those games over to a translation of OpenGL;
 * so 26.3 is told Vulkan first, as 26.4 has it, and OpenGL stays what a phone without a fit Vulkan tries. 26.2 opens
 * its window with GLFW: its OpenGL always started there and stays its first choice.
 *
 * <p>The game's own argument says it ({@code --graphicsBackend}), never {@code options.txt}: that is the player's, and
 * one who picked OpenGL in the video settings gets OpenGL. Plain Java, JVM-tested.
 */
public final class GraphicsBackend {
    private GraphicsBackend() {}

    static final String ARGUMENT = "--graphicsBackend";
    static final String VULKAN = "vulkan";
    /** 26.3 with its fixes, previews and snapshots ({@code 26.3.1}, {@code 26.3-pre-2}). */
    private static final Pattern OPENGL_FIRST = Pattern.compile("26\\.3(?:[.-].*)?");
    private static final Pattern PLAYER_CHOICE = Pattern.compile("(?m)^\\s*preferredGraphicsBackend\\s*:\\s*\"?([A-Za-z_]+)\"?\\s*$");
    private static final long MAX_OPTIONS_BYTES = 1024 * 1024;

    /** {@code args} with the renderer to try first, when {@code minecraft} (the vanilla version) needs to be told. */
    public static String[] apply(String[] args, @Nullable String minecraft, File gameDir) {
        return apply(args, minecraft, options(gameDir));
    }

    static String[] apply(String[] args, @Nullable String minecraft, String options) {
        if (minecraft == null || !OPENGL_FIRST.matcher(minecraft).matches()) return args;
        if (Arrays.asList(args).contains(ARGUMENT) || choseOpenGl(options)) return args;
        String[] more = Arrays.copyOf(args, args.length + 2);
        more[args.length] = ARGUMENT;
        more[args.length + 1] = VULKAN;
        return more;
    }

    private static boolean choseOpenGl(String options) {
        Matcher choice = PLAYER_CHOICE.matcher(options);
        return choice.find() && "opengl".equalsIgnoreCase(choice.group(1));
    }

    private static String options(File gameDir) {
        File file = new File(gameDir, FirstOptions.FILE_NAME);
        try {
            return file.isFile() ? new String(AtomicFiles.read(file, MAX_OPTIONS_BYTES), StandardCharsets.UTF_8) : "";
        } catch (IOException e) {
            return "";
        }
    }
}
