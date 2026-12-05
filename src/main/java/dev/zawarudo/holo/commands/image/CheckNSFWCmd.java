package dev.zawarudo.holo.commands.image;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.zawarudo.holo.commands.CommandMetadata;
import dev.zawarudo.holo.commands.CommandCategory;
import dev.zawarudo.holo.core.Bootstrap;
import dev.zawarudo.holo.core.command.CommandContext;
import dev.zawarudo.holo.core.command.ResponseLifetime;
import dev.zawarudo.holo.core.command.ExecutableCommand;
import dev.zawarudo.holo.utils.ImageOperations;
import dev.zawarudo.holo.utils.ImageResolver;
import dev.zawarudo.holo.utils.annotations.CommandInfo;
import dev.zawarudo.holo.utils.annotations.Deactivated;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.utils.FileUpload;
import org.jetbrains.annotations.NotNull;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.util.Optional;
import java.util.stream.Collectors;

@Deactivated
@CommandInfo(name = "check",
    description = "Checks an image for NSFW elements and returns the likelihood of " +
        "such elements being present. The image can be provided as a URL or as " +
        "an attachment. Replying to a message with an image also works. To get " +
        "more information on the evaluation, use `advanced` (or `adv` for short) " +
        "as an additional argument.",
    usage = "[advanced | adv] [<image url>]",
    category = CommandCategory.IMAGE)
public class CheckNSFWCmd implements CommandMetadata, ExecutableCommand {

    /**
     * The url of the NSFW Detector API.
     */
    public static final String API_URL = "https://api.deepai.org/api/nsfw-detector";

    private final ImageResolver imageResolver;

    public CheckNSFWCmd(ImageResolver imageResolver) {
        this.imageResolver = imageResolver;
    }

    @Override
    public void execute(@NotNull CommandContext ctx) {
        Message reply = ctx.message().map(Message::getReferencedMessage).orElse(null);
        boolean advanced = ctx.hasArgs() && (ctx.args().getFirst().equals("advanced") || ctx.args().getFirst().equals("adv"));

        // The advanced check posts a lasting image, so it keeps the invoke to reply to
        if (reply != null || !advanced) {
            ctx.invocation().deleteInvokeIfPossible();
        }

        Optional<String> imageUrl = reply != null
            ? imageResolver.resolveImageUrl(reply)
            : imageResolver.resolveImageUrl(ctx.message().orElseThrow());

        if (imageUrl.isEmpty()) {
            ctx.reply().errorEmbed("Use `" + ctx.prefix().orElse("") + "help check` to see the correct usage of this command.");
            return;
        }

        ctx.reply().typing();
        JsonObject obj;

        try {
            obj = getEvaluation(imageUrl.get());
        } catch (IOException _) {
            ctx.reply().errorEmbed("Something went wrong while communicating with the API");
            return;
        }

        // Advanced Check
        if (advanced) {
            try {
                double score = obj.getAsJsonObject("output").get("nsfw_score").getAsDouble();
                String scoreString = String.format("%.2f", score * 100.0);

                EmbedBuilder builder = new EmbedBuilder();
                builder.setTitle("Advanced NSFW Check");
                builder.setDescription("Your image is `" + scoreString + "` likely to contain NSFW elements");
                builder.setImage("attachment://check.png");

                // Get url as a BufferedImage to draw the boxes into it
                BufferedImage img = ImageIO.read(URI.create(imageUrl.get()).toURL());

                int boxes = obj.getAsJsonObject("output").getAsJsonArray("detections").size();

                // Draw nsfw boxes
                for (int i = 0; i < boxes; i++) {
                    JsonObject detection = obj.getAsJsonObject("output").getAsJsonArray("detections").get(i).getAsJsonObject();
                    JsonArray boundingBox = detection.getAsJsonArray("bounding_box");

                    // Values of the box
                    int x = boundingBox.get(0).getAsInt();
                    int y = boundingBox.get(1).getAsInt();
                    int width = boundingBox.get(2).getAsInt();
                    int height = boundingBox.get(3).getAsInt();

                    int sizeClass = Math.max(img.getWidth(), img.getHeight()) / 1000;
                    // For tiny images
                    if (sizeClass == 0) {
                        sizeClass = 1;
                    }

                    // Draw the box into the image
                    drawBox(img, x, y, width, height, i + 1, sizeClass);

                    // Display box information
                    String reason = detection.get("name").getAsString();
                    double confidence = detection.get("confidence").getAsDouble();
                    String s = String.format("**Reason:** %s%n**Confidence:** %s", reason, confidence);
                    builder.addField("Box " + (i + 1), s, false);
                }

                InputStream input = ImageOperations.toInputStream(img);
                (reply != null ? ctx.reply().to(reply) : ctx.reply()).embed(builder, FileUpload.fromData(input, "check.png"));
                input.close();
            } catch (IOException _) {
                ctx.reply().errorEmbed("Something went wrong while processing and evaluating your image. Please try again in a few minutes!");
            }
        }

        // Normal Check
        else {
            double score = obj.getAsJsonObject("output").get("nsfw_score").getAsDouble();
            String scoreString = String.format("%.2f", score * 100.0);

            EmbedBuilder builder = new EmbedBuilder();
            builder.setTitle("NSFW Check");
            builder.setDescription("Your image is `" + scoreString + "` likely to contain NSFW elements");

            if (reply != null) {
                ctx.reply().to(reply).embed(builder);
            } else {
                ctx.reply().embed(builder.build(), ResponseLifetime.STATUS);
            }
        }
    }

    /**
     * Draw a box into the image with the given properties.
     */
    private static void drawBox(BufferedImage img, int x, int y, int width, int height, int boxNumber, int sizeClass) {
        Graphics2D g2d = img.createGraphics();
        g2d.setColor(Color.RED);
        g2d.setStroke(new BasicStroke(5 * sizeClass));
        g2d.drawRect(x, y, width, height);
        g2d.setFont(new Font("Comic Sans MS", Font.BOLD, 25 * sizeClass));
        g2d.drawString(String.valueOf(boxNumber), x + 12 * sizeClass, y + 30 * sizeClass);
        g2d.dispose();
    }

    /**
     * Makes an API request to evaluate the image.
     */
    @NotNull
    public static JsonObject getEvaluation(String imageUrl) throws IOException {
        String token = Bootstrap.holo.getConfig().getDeepAIKey();
        Process pr = Runtime.getRuntime().exec("curl -F image=" + imageUrl + " -H api-key:" + token + " " + API_URL);
        String result = new BufferedReader(new InputStreamReader(pr.getInputStream())).lines().collect(Collectors.joining("\n"));

        // DeepAI answers errors and outages with a body that has no score
        try {
            JsonObject obj = JsonParser.parseString(result).getAsJsonObject();
            obj.getAsJsonObject("output").get("nsfw_score").getAsDouble();
            return obj;
        } catch (RuntimeException e) {
            throw new IOException("Unexpected response from DeepAI: " + result, e);
        }
    }
}
