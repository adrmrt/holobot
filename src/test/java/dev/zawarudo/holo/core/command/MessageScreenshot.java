package dev.zawarudo.holo.core.command;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Saves a picture of a message as Discord's dark theme shows it.
 *
 * <p>{@code discord-message.html} draws the message from the JSON that Discord's API returns for it, and headless Chrome captures the page.
 * It is a lookalike: no Discord client is involved.
 *
 * <p>{@code scripts/screenshot.py} runs this file on its own, so it may only use the JDK.
 */
final class MessageScreenshot {

    private static final Path PAGE = Path.of("src/test/resources/discord-message.html");
    private static final int WIDTH = 720;
    /** A taller message is an error. The empty part below a shorter one is cut off. */
    private static final int MAX_HEIGHT = 6000;
    private static final int SCALE = 2;
    private static final int BOTTOM_MARGIN = 16 * SCALE;

    private MessageScreenshot() {
    }

    /** Draws each given JSON file into a PNG next to it. */
    public static void main(String[] args) throws InterruptedException {
        int failed = 0;
        for (String json : args) {
            Path png = Path.of(json.replaceFirst("\\.json$", ".png"));
            try {
                save(Files.readString(Path.of(json)), png);
                System.out.println(png);
            } catch (IOException e) {
                System.err.println("Could not draw " + json + ": " + e.getMessage());
                failed++;
            }
        }
        System.exit(failed == 0 ? 0 : 1);
    }

    /** Returns the installed Chrome: {@code CHROME_PATH} if set, otherwise its usual location. */
    static Optional<String> chrome() {
        return Stream.of(System.getenv("CHROME_PATH"),
                "C:/Program Files/Google/Chrome/Application/chrome.exe",
                "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
                "/usr/bin/google-chrome")
            .filter(path -> path != null && Files.isExecutable(Path.of(path)))
            .findFirst();
    }

    static void save(String messageJson, Path png) throws IOException, InterruptedException {
        String chrome = chrome().orElseThrow(() -> new IOException("Chrome not found. Set CHROME_PATH to its executable."));
        Path dir = Files.createTempDirectory("holo-screenshot");
        try {
            Path page = dir.resolve("message.html");
            Path capture = dir.resolve("capture.png");
            Path log = dir.resolve("chrome.log");
            // Escaping "<" keeps the message from closing the script element it is placed in
            Files.writeString(page, Files.readString(PAGE).replace("{{message}}", messageJson.replace("<", "\\u003c")));

            // A profile of its own, so this works while Chrome is open and never touches the user's profile
            Process process = new ProcessBuilder(List.of(chrome, "--headless=new", "--user-data-dir=" + dir.resolve("profile"),
                "--no-first-run", "--hide-scrollbars", "--force-device-scale-factor=" + SCALE, "--window-size=" + WIDTH + "," + MAX_HEIGHT,
                "--enable-logging=stderr", "--screenshot=" + capture, page.toUri().toString()))
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
            if (!process.waitFor(60, TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor();
                throw new IOException("Chrome did not finish within 60 s");
            }
            BufferedImage image = Files.exists(capture) ? ImageIO.read(capture.toFile()) : null;
            int height = image == null ? 0 : contentHeight(image);
            if (height == 0) {
                throw new IOException("Chrome drew no message:\n" + Files.readString(log));
            }
            if (height == image.getHeight()) {
                throw new IOException("The message is taller than " + MAX_HEIGHT + " px");
            }
            Files.createDirectories(png.toAbsolutePath().getParent());
            ImageIO.write(image.getSubimage(0, 0, image.getWidth(), Math.min(height + BOTTOM_MARGIN, image.getHeight())), "png", png.toFile());
        } finally {
            try (Stream<Path> files = Files.walk(dir)) {
                // Chrome can hold a profile file a moment longer. A leftover in the temp directory is harmless.
                files.sorted(Comparator.reverseOrder()).map(Path::toFile).forEach(File::delete);
            }
        }
    }

    /** Returns the number of rows down to the last one that isn't only background. */
    private static int contentHeight(BufferedImage image) {
        int background = image.getRGB(0, 0);
        for (int y = image.getHeight() - 1; y >= 0; y--) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) != background) {
                    return y + 1;
                }
            }
        }
        return 0;
    }
}
