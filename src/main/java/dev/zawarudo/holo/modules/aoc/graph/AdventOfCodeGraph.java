package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import dev.zawarudo.holo.utils.FontUtils;

import java.awt.*;
import java.awt.image.BufferedImage;

/**
 * Renders a {@link Leaderboard} as an image. The base class draws the frame (title, legends, grid and axes),
 * subclasses draw the data inside the grid.
 */
public abstract class AdventOfCodeGraph {

    /**
     * Width of the whole image.
     */
    protected static final int IMAGE_WIDTH = 1500;
    /**
     * Height of the whole image.
     */
    protected static final int IMAGE_HEIGHT = 1200;
    /**
     * Distance from the left edge.
     */
    protected static final int OFFSET_X1 = 150;
    /**
     * Distance from the right edge.
     */
    protected static final int OFFSET_X2 = 50;
    /**
     * Distance from the top edge.
     */
    protected static final int OFFSET_Y1 = 200;
    /**
     * Distance from the bottom edge.
     */
    protected static final int OFFSET_Y2 = 150;

    protected static final float FONT_SIZE = 25f;

    protected final Leaderboard leaderboard;

    /**
     * The number of puzzle days of the event (25 until 2024, 12 since 2025), one grid column each.
     */
    protected final int numDays;
    /**
     * The number of people per grid row.
     */
    protected final int step;
    /**
     * The number of participants, rounded up to a multiple of {@link #step}.
     */
    protected final int maxCount;
    /**
     * The number of rows the grid should have.
     */
    protected final int rows;

    protected final int colWidth;
    protected final int rowHeight;
    protected final int graphWidth;
    protected final int graphHeight;

    private final Font font;
    protected Theme theme;

    protected AdventOfCodeGraph(Leaderboard leaderboard) {
        this.leaderboard = leaderboard;

        numDays = leaderboard.days().size();
        step = leaderboard.participants() > 100 ? 10 : 5;
        maxCount = (leaderboard.participants() + step - 1) / step * step;
        rows = maxCount / step;

        colWidth = (IMAGE_WIDTH - OFFSET_X1 - OFFSET_X2) / numDays;
        rowHeight = (IMAGE_HEIGHT - OFFSET_Y1 - OFFSET_Y2) / rows;
        graphWidth = colWidth * numDays;
        graphHeight = rowHeight * rows;

        font = FontUtils.loadFontFromFile("ComicSansBold", FONT_SIZE);
        theme = GraphTheme.AOC.load();
    }

    /**
     * Initializes a graph object of the given graph type for the given leaderboard.
     */
    public static AdventOfCodeGraph createGraph(ChartType type, Leaderboard leaderboard) {
        return switch (type) {
            case BAR_CHART -> new BarChart(leaderboard);
            case AREA_CHART -> new AreaChart(leaderboard);
            case STACKED_BAR_CHART -> new StackedBarChart(leaderboard);
        };
    }

    public void setTheme(GraphTheme theme) {
        this.theme = theme.load();
    }

    public BufferedImage generateImage() {
        BufferedImage image = new BufferedImage(IMAGE_WIDTH, IMAGE_HEIGHT, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g2d = image.createGraphics();

        g2d.setPaint(theme.getBackgroundColor());
        g2d.fillRect(0, 0, IMAGE_WIDTH, IMAGE_HEIGHT);
        FontUtils.enableHighQuality(g2d);

        drawTitle(g2d);
        drawLegends(g2d);

        drawGrid(g2d);
        drawAxisValues(g2d);
        drawAxisLabels(g2d);
        drawLegendSquares(g2d);

        drawData(g2d);

        g2d.dispose();
        return image;
    }

    /**
     * Draws the star counts of the leaderboard's days inside the grid.
     */
    protected abstract void drawData(Graphics2D g2d);

    protected void drawTitle(Graphics2D g2d) {
        g2d.setFont(font.deriveFont(FONT_SIZE * 2));
        g2d.setPaint(theme.getTextColor());

        String titleString = String.format("Advent of Code %d", leaderboard.year());
        FontMetrics metrics = g2d.getFontMetrics();

        int textWidth = metrics.stringWidth(titleString);
        int startX = (IMAGE_WIDTH - textWidth) / 2;

        int topArea = OFFSET_Y1 / 4 * 3;
        int startY = topArea / 2 - metrics.getHeight() / 2 + metrics.getAscent();

        g2d.drawString(titleString, startX, startY);
    }

    protected void drawGrid(Graphics2D g2d) {
        g2d.setPaint(theme.getGridColor());

        for (int row = 0; row <= rows; row++) {
            int y = OFFSET_Y1 + row * rowHeight;
            g2d.drawLine(OFFSET_X1, y, OFFSET_X1 + graphWidth, y);
        }
        for (int col = 0; col <= numDays; col++) {
            int x = OFFSET_X1 + col * colWidth;
            g2d.drawLine(x, OFFSET_Y1, x, OFFSET_Y1 + graphHeight);
        }
    }

    protected void drawLegends(Graphics2D g2d) {
        g2d.setFont(font);
        g2d.setPaint(theme.getTextColor());

        FontMetrics metrics = g2d.getFontMetrics(font);

        int legendY = OFFSET_Y1 - OFFSET_Y1 / 5 - metrics.getHeight() / 2 + metrics.getAscent();

        String leaderboardString = String.format("Leaderboard ID: %d", leaderboard.id());
        String participantsString = String.format("Participants: %d", leaderboard.participants());

        g2d.drawString(leaderboardString, IMAGE_WIDTH / 3 - metrics.stringWidth(leaderboardString) / 2, legendY);
        g2d.drawString(participantsString, IMAGE_WIDTH / 3 * 2 - metrics.stringWidth(participantsString) / 2, legendY);
    }

    protected void drawAxisValues(Graphics2D g2d) {
        g2d.setFont(font);
        g2d.setPaint(theme.getTextColor());

        FontMetrics metrics = g2d.getFontMetrics(font);

        // Day numbers, centered below each column
        int daysY = IMAGE_HEIGHT - OFFSET_Y2 / 3 * 2 - metrics.getHeight() / 2;
        for (int day = 1; day <= numDays; day++) {
            String text = String.valueOf(day);
            int centerX = OFFSET_X1 + (day - 1) * colWidth + colWidth / 2;
            g2d.drawString(text, centerX - metrics.stringWidth(text) / 2, daysY);
        }

        // Numbers of people, next to each row line
        int peopleX = OFFSET_X1 / 4 * 3;
        int bottomY = OFFSET_Y1 + graphHeight;
        for (int row = 0; row <= rows; row++) {
            String text = String.valueOf(row * step);
            g2d.drawString(text, peopleX - metrics.stringWidth(text) / 2, bottomY - row * rowHeight - metrics.getHeight() / 2 + metrics.getAscent());
        }
    }

    protected void drawAxisLabels(Graphics2D g2d) {
        g2d.setFont(font);
        g2d.setPaint(theme.getTextColor());

        FontMetrics metrics = g2d.getFontMetrics();

        String text = "Day";
        int startX = graphWidth / 2 + OFFSET_X1 - metrics.stringWidth(text) / 2;
        int startY = IMAGE_HEIGHT - OFFSET_Y2 / 2;

        g2d.drawString(text, startX, startY);

        text = "People";
        startX = OFFSET_X1 / 3 - metrics.getHeight() / 2 + metrics.getAscent();
        startY = graphHeight / 2 + OFFSET_Y1 + metrics.stringWidth(text) / 2;

        g2d.setFont(FontUtils.rotate(font, -90));
        g2d.drawString(text, startX, startY);
    }

    protected void drawLegendSquares(Graphics2D g2d) {
        g2d.setFont(font);
        FontMetrics metrics = g2d.getFontMetrics();

        int lineHeight = IMAGE_HEIGHT - OFFSET_Y2 / 4;
        int textHeight = lineHeight - metrics.getHeight() / 2 + metrics.getAscent();

        int squareSize = (int) FONT_SIZE;
        int squareHeight = lineHeight - squareSize / 2;

        String[] labels = {"Two Stars", "One Star", "No Star"};
        Color[] colors = {theme.getTwoStarsColor(), theme.getOneStarColor(), theme.getNoStarsColor()};

        // Each square + text is centered in its third of the grid width
        for (int i = 0; i < labels.length; i++) {
            int elementWidth = 2 * squareSize + metrics.stringWidth(labels[i]);
            int positionX = OFFSET_X1 + graphWidth / 6 + i * (graphWidth / 3) - elementWidth / 2;

            g2d.setColor(colors[i]);
            g2d.fillRect(positionX, squareHeight, squareSize, squareSize);
            g2d.drawString(labels[i], positionX + 2 * squareSize, textHeight);
        }
    }
}
