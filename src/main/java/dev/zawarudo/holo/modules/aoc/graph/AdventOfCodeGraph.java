package dev.zawarudo.holo.modules.aoc.graph;

import dev.zawarudo.holo.modules.aoc.data.Leaderboard;
import dev.zawarudo.holo.utils.FontUtils;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;

/**
 * Renders a {@link Leaderboard} as an image. The base class draws the frame (title, legends, grid and axes),
 * subclasses draw the data inside the grid and can change the columns, the y-axis and the labels.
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

    /**
     * Candidate values per grid row, see {@link #niceStep(int)}.
     */
    private static final int[] STEPS = {5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000};

    protected final Leaderboard leaderboard;

    /**
     * The number of grid columns, by default one per puzzle day.
     */
    protected final int columns;
    /**
     * The y-axis value per grid row.
     */
    protected final int step;
    /**
     * The y-axis maximum, a multiple of {@link #step}.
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

    protected final Font font;
    protected Theme theme;

    /**
     * One column per puzzle day, y-axis from 0 to the number of participants.
     */
    protected AdventOfCodeGraph(Leaderboard leaderboard) {
        this(leaderboard, leaderboard.days().size(), leaderboard.participants());
    }

    protected AdventOfCodeGraph(Leaderboard leaderboard, int columns, int maxValue) {
        this.leaderboard = leaderboard;
        this.columns = columns;
        step = niceStep(maxValue);

        maxCount = Math.max(step, (maxValue + step - 1) / step * step);
        rows = maxCount / step;

        colWidth = (IMAGE_WIDTH - OFFSET_X1 - OFFSET_X2) / columns;
        rowHeight = (IMAGE_HEIGHT - OFFSET_Y1 - OFFSET_Y2) / rows;
        graphWidth = colWidth * columns;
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
            case STACKED_BAR_CHART -> new StackedBarChart(leaderboard);
            case SOLVE_TIMING -> new SolveTimingChart(leaderboard);
            case PART2_EFFORT -> new Part2EffortChart(leaderboard);
            case STARS_OVER_TIME -> new StarsOverTimeChart(leaderboard);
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
        drawXAxisValues(g2d);
        drawYAxisValues(g2d);
        drawAxisLabels(g2d);
        drawLegendMarkers(g2d);

        drawData(g2d);

        g2d.dispose();
        return image;
    }

    /**
     * Draws the data inside the grid.
     */
    protected abstract void drawData(Graphics2D g2d);

    /**
     * The chart's name, shown after the year in the title. Null shows the year only.
     */
    protected String chartName() {
        return null;
    }

    /**
     * The label below the given column, or null for none.
     */
    protected String columnLabel(int column) {
        return String.valueOf(column + 1);
    }

    protected String xAxisLabel() {
        return "Day";
    }

    protected String yAxisLabel() {
        return "People";
    }

    protected List<LegendEntry> legendEntries() {
        return List.of(
            new LegendEntry("Two Stars", theme.getTwoStarsColor()),
            new LegendEntry("One Star", theme.getOneStarColor()),
            new LegendEntry("No Star", theme.getNoStarsColor())
        );
    }

    /**
     * How a legend entry shows its color: a filled square, a hollow square, or a whisker with a line across its middle.
     */
    protected enum Marker {
        SQUARE, BOX, WHISKER
    }

    protected record LegendEntry(String label, Color color, Marker marker) {
        protected LegendEntry(String label, Color color) {
            this(label, color, Marker.SQUARE);
        }
    }

    protected void drawTitle(Graphics2D g2d) {
        g2d.setFont(font.deriveFont(FONT_SIZE * 2));
        g2d.setPaint(theme.getTextColor());

        String titleString = chartName() == null
            ? String.format("Advent of Code %d", leaderboard.year())
            : String.format("Advent of Code %d: %s", leaderboard.year(), chartName());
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
        for (int col = 0; col <= columns; col++) {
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

    /**
     * Draws the column labels, centered below each column.
     */
    protected void drawXAxisValues(Graphics2D g2d) {
        g2d.setFont(font);
        g2d.setPaint(theme.getTextColor());

        FontMetrics metrics = g2d.getFontMetrics(font);

        int labelY = IMAGE_HEIGHT - OFFSET_Y2 / 3 * 2 - metrics.getHeight() / 2;
        for (int col = 0; col < columns; col++) {
            String text = columnLabel(col);
            if (text == null) {
                continue;
            }
            int centerX = OFFSET_X1 + col * colWidth + colWidth / 2;
            g2d.drawString(text, centerX - metrics.stringWidth(text) / 2, labelY);
        }
    }

    /**
     * Draws the y-axis values next to each row line.
     */
    protected void drawYAxisValues(Graphics2D g2d) {
        g2d.setFont(font);
        g2d.setPaint(theme.getTextColor());

        FontMetrics metrics = g2d.getFontMetrics(font);

        int valueX = OFFSET_X1 / 4 * 3;
        int bottomY = OFFSET_Y1 + graphHeight;
        for (int row = 0; row <= rows; row++) {
            String text = String.valueOf(row * step);
            g2d.drawString(text, valueX - metrics.stringWidth(text) / 2, bottomY - row * rowHeight - metrics.getHeight() / 2 + metrics.getAscent());
        }
    }

    protected void drawAxisLabels(Graphics2D g2d) {
        g2d.setFont(font);
        g2d.setPaint(theme.getTextColor());

        FontMetrics metrics = g2d.getFontMetrics();

        String text = xAxisLabel();
        int startX = graphWidth / 2 + OFFSET_X1 - metrics.stringWidth(text) / 2;
        int startY = IMAGE_HEIGHT - OFFSET_Y2 / 2;

        g2d.drawString(text, startX, startY);

        text = yAxisLabel();
        startX =OFFSET_X1 / 3 - metrics.getHeight() / 2 + metrics.getAscent();
        startY = graphHeight / 2 + OFFSET_Y1 + metrics.stringWidth(text) / 2;

        g2d.setFont(FontUtils.rotate(font, -90));
        g2d.drawString(text, startX, startY);
    }

    protected void drawLegendMarkers(Graphics2D g2d) {
        g2d.setFont(font);
        FontMetrics metrics = g2d.getFontMetrics();

        int lineHeight = IMAGE_HEIGHT - OFFSET_Y2 / 4;
        int textHeight = lineHeight - metrics.getHeight() / 2 + metrics.getAscent();

        int squareSize = (int) FONT_SIZE;
        int squareHeight = lineHeight - squareSize / 2;

        List<LegendEntry> entries = legendEntries();

        // Each square + text is centered in its share of the grid width
        for (int i = 0; i < entries.size(); i++) {
            LegendEntry entry = entries.get(i);
            int elementWidth = 2 * squareSize + metrics.stringWidth(entry.label());
            int positionX = OFFSET_X1 + graphWidth / (2 * entries.size()) + i * (graphWidth / entries.size()) - elementWidth / 2;

            g2d.setColor(entry.color());
            drawMarker(g2d, entry.marker(), positionX, squareHeight, squareSize);
            g2d.drawString(entry.label(), positionX + 2 * squareSize, textHeight);
        }
    }

    private void drawMarker(Graphics2D g2d, Marker marker, int x, int y, int size) {
        Stroke stroke = g2d.getStroke();
        g2d.setStroke(new BasicStroke(3));
        switch (marker) {
            case SQUARE -> g2d.fillRect(x, y, size, size);
            case BOX -> g2d.drawRect(x, y, size, size);
            case WHISKER -> {
                drawWhisker(g2d, x + size / 2, y, y + size, size / 2);
                g2d.drawLine(x, y + size / 2, x + size, y + size / 2);
            }
        }
        g2d.setStroke(stroke);
    }

    /**
     * Draws a vertical line with caps from {@code top} to {@code bottom}, centered on {@code x}, in the current paint.
     */
    protected void drawWhisker(Graphics2D g2d, int x, int top, int bottom, int capWidth) {
        g2d.drawLine(x, top, x, bottom);
        g2d.drawLine(x - capWidth / 2, top, x + capWidth / 2, top);
        g2d.drawLine(x - capWidth / 2, bottom, x + capWidth / 2, bottom);
    }

    /**
     * Picks the smallest value per row that keeps the grid at 20 rows or fewer.
     * For leaderboards (at most 200 members) that is 5 or 10 people per row.
     */
    private static int niceStep(int maxValue) {
        for (int candidate : STEPS) {
            if (maxValue <= candidate * 20) {
                return candidate;
            }
        }
        return STEPS[STEPS.length - 1];
    }
}
