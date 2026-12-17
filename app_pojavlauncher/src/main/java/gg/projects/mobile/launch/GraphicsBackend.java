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
 * PHONE-058: which of its two renderers a 26.x game tries first. Left to itself Minecraft 26.2 and 26.3 try OpenGL and
 * then Vulkan, 26.4 Vulkan and then OpenGL ({@code PreferredGraphicsApi.getBackendsToTry}). Up to 0.5.7 their OpenGL
 * could not start on Android at all (a second window), so every 26.2 and 26.3 game drew with Vulkan. Now that it can
 * start, the order would turn those games over to OpenGL, which reaches the phone's GPU through a translation
 * (MobileGlues); so they are told Vulkan first, as 26.4 has it, and OpenGL stays what a phone without a fit Vulkan gets.
 *
 * <p>The game's own argument says it ({@code --graphicsBackend}), never {@code options.txt}: that is the player's, and
 * one who picked OpenGL in the video settings gets OpenGL. Plain Java, JVM-tested.
 */
public final class GraphicsBackend {
    private GraphicsBackend() {}

    static final String ARGUMENT = "--graphicsBackend";
    static final String VULKAN = "vulkan";
    /** 26.2 and 26.3 with their fixes, previews and snapshots ({@code 26.3.1}, {@code 26.3-pre-2}). */
    private static final Pattern OPENGL_FIRST = Pattern.compile("26\\.[23](?:[.-].*)?");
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
