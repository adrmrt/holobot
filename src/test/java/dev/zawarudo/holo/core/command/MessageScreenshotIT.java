package dev.zawarudo.holo.core.command;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Runs the real page in Chrome. A script error on the page leaves the picture empty, which {@code save} reports. */
class MessageScreenshotIT {

    private static final int EMBED_COLOR = 0xFF12AB34;

    @Test
    void drawsTextEmbedAndButtons(@TempDir Path dir) throws Exception {
        assumeTrue(MessageScreenshot.chrome().isPresent(), "Chrome not found - skipping screenshot test");
        Path png = dir.resolve("message.png");

        MessageScreenshot.save("""
            {"id": "1", "type": 19, "timestamp": "2026-01-01T12:00:00Z", "edited_timestamp": "2026-01-01T12:00:01Z",
             "author": {"id": "1", "username": "bot", "bot": true, "avatar": null}, "referenced_message": null,
             "content": "# Title\\n**bold** </script> `code` <@2> <t:1700000000:R>\\n* item\\n  * nested\\n> quote\\n-# small",
             "embeds": [{"title": "Title", "color": %d, "description": "```java\\nint x;\\n```", "footer": {"text": "Footer"},
                         "fields": [{"name": "A", "value": "1", "inline": true}, {"name": "B", "value": "2", "inline": true}]}],
             "components": [{"type": 1, "components": [{"type": 2, "style": 1, "label": "Yes"}]}]}
            """.formatted(EMBED_COLOR & 0xFFFFFF), png);

        BufferedImage image = ImageIO.read(png.toFile());
        assertTrue(IntStream.range(0, image.getWidth() * image.getHeight())
            .anyMatch(i -> image.getRGB(i % image.getWidth(), i / image.getWidth()) == EMBED_COLOR), "the embed's color is missing");
    }
}
