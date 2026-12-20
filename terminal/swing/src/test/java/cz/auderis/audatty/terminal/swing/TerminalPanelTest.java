package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.swing.SwingUtilities;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal panel test behavior for Swing terminal code.
 */

class TerminalPanelTest {
    @ParameterizedTest
    @CsvSource({"0,20,6", "4,19,5"})
    void reservesPaddingAndBorderWhenSizingTheTerminalGrid(int padding, int columns, int rows) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 6), 10));
            var defaults = panel.preferences();
            panel.applyPreferences(new TerminalPanelPreferences(defaults.fontFamily(), defaults.fontSize(),
                    defaults.theme(), defaults.cursorStyle(), defaults.fontRendering(), defaults.pastePolicy(),
                    Color.RED, 2, null, 0, padding));
            var metrics = panel.getFontMetrics(panel.getFont());
            var scroll = Arrays.stream(panel.getComponents()).filter(javax.swing.JScrollBar.class::isInstance)
                    .findFirst().orElseThrow();
            panel.setSize(metrics.charWidth('W') * 20 + scroll.getPreferredSize().width + 4, metrics.getHeight() * 6 + 4);
            assertThat(panel.estimateTerminalSize()).isEqualTo(new TerminalSize(columns, rows));
        });
    }

    @ParameterizedTest
    @CsvSource({"false,false", "false,true", "true,false", "true,true"})
    void sendsEditorTextWithoutPasteReviewAndWithEnterOutsideTheMarkers(boolean bracketed, boolean enter) {
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 4), 10));
        if (bracketed) {
            panel.acceptOutput("\u001B[?2004h".getBytes(StandardCharsets.UTF_8));
        }
        panel.setPastePolicyEvaluator(context -> { throw new AssertionError("Editor send requested paste policy"); });
        List<String> writes = new ArrayList<>();
        panel.addInputListener(bytes -> writes.add(new String(bytes, StandardCharsets.UTF_8)));

        String text = "echo one\necho two\n";
        String payload = bracketed ? "\u001B[200~" + text + "\u001B[201~" : text;
        assertThat(panel.sendEditorText(text, enter)).isTrue();
        assertThat(writes).containsExactly(payload + (enter ? "\r" : ""));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void sendsInspectedEditorTextOnlyWhileTheReviewedTargetIsCurrent(boolean remainsCurrent) {
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 4), 10));
        var current = new java.util.concurrent.atomic.AtomicBoolean(true);
        List<String> writes = new ArrayList<>();
        panel.setEditablePasteReviewer(request -> {
            assertThat(request.allowEditorHandoff()).isFalse();
            assertThat(request.enter()).isTrue();
            current.set(remainsCurrent);
            return java.util.Optional.of(new TerminalPasteReviewRequest.Draft(PasteInspectionAction.PASTE_AS_IS, request.text()));
        });

        String draft = "echo one\necho \u001b[31mtwo";
        boolean sent = panel.emitInspectedEditorText(draft, true, current::get,
                bytes -> writes.add(new String(bytes, StandardCharsets.UTF_8)));
        assertThat(sent).isEqualTo(remainsCurrent);
        assertThat(writes).containsExactlyElementsOf(remainsCurrent ? List.of(draft + "\r") : List.of());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void reviewedSnippetUsesTheEditorAsConfirmationForLineBreaks(boolean allowMultiline) {
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 4), 10));
        if (!allowMultiline) {
            panel.setPastePolicyEvaluator(context ->
                    TerminalPastePolicyDecision.deny("paste.multiline.rejected", List.of("paste.multiline")));
        }
        panel.setEditablePasteReviewer(request -> { throw new AssertionError("Repeated paste review"); });
        var writes = new ArrayList<String>();
        String text = "echo one\necho two\n";
        assertThat(panel.emitInspectedEditorText(text, false, () -> true,
                bytes -> writes.add(new String(bytes, StandardCharsets.UTF_8)))).isEqualTo(allowMultiline);
        assertThat(writes).containsExactlyElementsOf(allowMultiline ? List.of(text) : List.of());
    }

    @Test
    void pasteReportsListenerRejection() {
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        panel.addInputListener(new TerminalInputListener() {
            public void onInput(byte[] bytes) {}
            public boolean acceptInput(TerminalInputSource source, byte[] bytes) { return false; }
        });
        assertThat(panel.emitPasteText("abc")).isFalse();
    }

    /**
     * Coordinates the should render accepted output into visible text helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRenderAcceptedOutputIntoVisibleText() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));

        // When
        panel.acceptOutput("AB".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(panel.visibleText()).startsWith("AB");
    }

    /**
     * Coordinates the should report whether accepted output displayed printable text helper behavior.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            printable-text, AB, true
            cursor-mode, cursor-mode-sequence, false
            """)
    void shouldReportWhetherAcceptedOutputDisplayedPrintableText(String scenario, String output, boolean expectedDisplayed) {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));

        // When
        final String terminalOutput = terminalOutput(scenario, output);
        boolean displayed = panel.acceptOutput(terminalOutput.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(displayed).isEqualTo(expectedDisplayed);
    }

    private static String terminalOutput(String scenario, String output) {
        if ("cursor-mode".equals(scenario)) {
            return "\u001B[?1h";
        }
        return output;
    }

    /**
     * Coordinates the should estimate terminal size from component dimensions helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEstimateTerminalSizeFromComponentDimensions() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        panel.setSize(120, 60);

        // When
        TerminalSize size = panel.estimateTerminalSize();

        // Then
        assertThat(size.columns()).isGreaterThan(1);
        assertThat(size.rows()).isGreaterThan(1);
    }

    /**
     * Coordinates the should use model size before component is laid out helper behavior for the surrounding workflow.
     */
    @Test
    void shouldUseModelSizeBeforeComponentIsLaidOut() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 10));

        // When
        TerminalSize size = panel.estimateTerminalSize();

        // Then
        assertThat(size).isEqualTo(new TerminalSize(80, 24));
    }

    /**
     * Coordinates the should notify special key presentation listeners helper behavior for the surrounding workflow.
     */
    @Test
    void shouldNotifySpecialKeyPresentationListeners() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<String> labels = new ArrayList<>();
        panel.addSpecialKeyPresentationListener(labels::add);
        panel.setPresentationKeystrokeMode(PresentationKeystrokeMode.SPECIAL_ONLY);

        // When
        panel.handleTerminalSpecialKey(KeyEvent.VK_ENTER, 0);

        // Then
        assertThat(labels).containsExactly("Enter");
    }

    /**
     * Coordinates the should notify size listeners when component size changes helper behavior for the surrounding workflow.
     */
    @Test
    void shouldNotifySizeListenersWhenComponentSizeChanges() throws Exception {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<TerminalSize> sizes = new ArrayList<>();
        panel.addSizeListener(sizes::add);

        // When
        panel.setSize(120, 60);
        panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
        awaitCondition(() -> !sizes.isEmpty());

        // Then
        assertThat(sizes).isNotEmpty();
    }

    /**
     * Coordinates the await condition helper behavior for the surrounding workflow.
     */
    private static void awaitCondition(BooleanSupplier condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) {
            javax.swing.SwingUtilities.invokeAndWait(() -> {
            });
            Thread.sleep(10);
        }
    }

    private static void assumeFontFamilyAvailable(String fontFamily) {
        String[] availableFontFamilies = GraphicsEnvironment.getLocalGraphicsEnvironment()
                                                            .getAvailableFontFamilyNames();
        boolean available = Arrays.stream(availableFontFamilies)
                                  .anyMatch(name -> name.equalsIgnoreCase(fontFamily));
        org.junit.jupiter.api.Assumptions.assumeTrue(available, () -> fontFamily + " is not available");
    }

    private static int countForegroundPixels(BufferedImage image, int y, int height) {
        int foregroundPixels = 0;
        int maxY = Math.min(image.getHeight(), y + height);
        for (int row = y; row < maxY; row++) {
            for (int column = 0; column < image.getWidth(); column++) {
                Color pixel = new Color(image.getRGB(column, row), true);
                if (isForegroundPixel(pixel)) {
                    foregroundPixels++;
                }
            }
        }
        return foregroundPixels;
    }

    private static boolean isForegroundPixel(Color pixel) {
        return pixel.getRed() > 80 || pixel.getGreen() > 80 || pixel.getBlue() > 80;
    }

    /**
     * Coordinates the should debounce repeated size listener notifications helper behavior for the surrounding workflow.
     */
    @Test
    void shouldDebounceRepeatedSizeListenerNotifications() throws Exception {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<TerminalSize> sizes = new ArrayList<>();
        panel.addSizeListener(sizes::add);

        // When
        panel.setSize(120, 60);
        panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
        panel.setSize(240, 120);
        panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
        panel.setSize(360, 180);
        panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
        awaitCondition(() -> !sizes.isEmpty());

        // Then
        assertThat(sizes).hasSize(1);
        assertThat(sizes.getFirst()).isEqualTo(panel.currentTerminalSize());
    }

    @ParameterizedTest
    @CsvSource({"4,8", "20,2"})
    void shouldPreserveScreenContentsThroughIntermediateViewportSizes(int columns, int rows) throws Exception {
        var originalSize = new TerminalSize(20, 8);
        var finalSize = new TerminalSize(22, 9);
        var sizes = new LinkedBlockingQueue<TerminalSize>();
        var screen = new TerminalScreen(originalSize, 10);
        SwingUtilities.invokeAndWait(() -> {
            var panel = new TerminalPanel(screen);
            var metrics = panel.getFontMetrics(panel.getFont());
            int cellWidth = metrics.charWidth('W');
            int cellHeight = metrics.getHeight();
            int scrollbarWidth = panel.getComponent(0).getPreferredSize().width;
            int inset = 2 * panel.contentInset();
            panel.setSize(20 * cellWidth + scrollbarWidth + inset, 8 * cellHeight + inset);
            panel.addSizeListener(sizes::add);
            panel.acceptOutput("\u001B[8;16Hedge".getBytes(StandardCharsets.UTF_8));

            panel.setSize(columns * cellWidth + scrollbarWidth + inset, rows * cellHeight + inset);
            panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
            assertThat(panel.currentTerminalSize()).isEqualTo(originalSize);
            panel.setSize(22 * cellWidth + scrollbarWidth + inset, 9 * cellHeight + inset);
            panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));
        });

        assertThat(sizes.poll(2, TimeUnit.SECONDS)).isEqualTo(finalSize);
        SwingUtilities.invokeAndWait(() -> assertThat(screen.lineText(7)).contains("edge"));
    }

    @ParameterizedTest
    @CsvSource({"1,120", "240,1"})
    void shouldKeepExistingGridWhenTheViewportCannotFitACell(int width, int height) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var originalSize = new TerminalSize(80, 24);
            var panel = new TerminalPanel(new TerminalScreen(originalSize, 10));
            panel.setSize(width, height);

            assertThat(panel.estimateTerminalSize()).isEqualTo(originalSize);
        });
    }

    @Test
    void shouldApplyInitialTerminalSizeWithoutWaitingForAResizeEvent() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
            panel.setSize(240, 120);
            var size = panel.prepareInitialTerminalSize();
            assertThat(size).isEqualTo(panel.estimateTerminalSize());
            assertThat(panel.screen().size()).isEqualTo(size);
        });
    }

    /**
     * Coordinates the should apply preferences helper behavior for the surrounding workflow.
     */
    @Test
    void shouldApplyPreferences() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        Dimension originalPreferredSize = panel.getPreferredSize();
        TerminalPanelPreferences preferences = new TerminalPanelPreferences(
                "DialogInput",
                18,
                TerminalTheme.light(),
                TerminalCursorStyle.BAR,
                TerminalPastePolicy.PASTE_IMMEDIATELY);

        // When
        panel.applyPreferences(preferences);

        // Then
        assertThat(panel.preferences()).isEqualTo(preferences);
        assertThat(panel.getFont()
                        .getFamily()).isNotBlank();
        assertThat(panel.getFont()
                        .getSize()).isEqualTo(18);
        assertThat(panel.getBackground()).isEqualTo(new Color(250, 250, 250));
        assertThat(panel.getPreferredSize()).isNotEqualTo(originalPreferredSize);
    }

    /**
     * Coordinates the should apply visual decoration preferences helper behavior for the surrounding workflow.
     */
    @Test
    void shouldApplyVisualDecorationPreferences() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        TerminalPanelPreferences preferences = new TerminalPanelPreferences(
                "DialogInput",
                18,
                TerminalTheme.light(),
                TerminalCursorStyle.BAR,
                TerminalFontRendering.CLEAR_TYPE,
                TerminalPastePolicy.PASTE_IMMEDIATELY,
                new Color(128, 0, 0),
                3,
                new Color(255, 0, 0),
                40);

        // When
        panel.applyPreferences(preferences);

        // Then
        assertThat(panel.preferences()).isEqualTo(preferences);
        assertThat(panel.preferences()
                        .fontRendering()).isEqualTo(TerminalFontRendering.CLEAR_TYPE);
        assertThat(panel.getBorder()).isNull();
        assertThat(panel.getPreferredSize().width).isGreaterThan(0);
    }

    /**
     * Verifies that low descenders are not erased by later row background paints.
     */
    @Test
    void shouldRenderClearTypeUnderscoresOnEveryRow() {
        // Given
        assumeFontFamilyAvailable("DejaVu Sans Mono");
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(6, 4), 10));
        TerminalPanelPreferences preferences = new TerminalPanelPreferences(
                "DejaVu Sans Mono",
                12,
                TerminalTheme.dark(),
                TerminalCursorStyle.BLOCK,
                TerminalFontRendering.CLEAR_TYPE,
                TerminalPastePolicy.CONFIRM_MULTILINE);
        panel.applyPreferences(preferences);
        panel.acceptOutput("_____\r\n_____\r\n_____\r\n_____".getBytes(StandardCharsets.UTF_8));
        FontMetrics metrics = panel.getFontMetrics(panel.getFont());
        int cellWidth = Math.max(1, metrics.charWidth('W'));
        int cellHeight = Math.max(1, metrics.getHeight());
        panel.setSize(cellWidth * 6, cellHeight * 4);
        BufferedImage image = new BufferedImage(panel.getWidth(), panel.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();

        // When
        try {
            panel.paint(graphics);
        } finally {
            graphics.dispose();
        }

        // Then
        for (int row = 0; row < 4; row++) {
            assertThat(countForegroundPixels(image, row * cellHeight, cellHeight)).isPositive();
        }
    }

    /**
     * Coordinates the should treat visual border as outer area when estimating terminal size helper behavior for the surrounding workflow.
     */
    @Test
    void shouldTreatVisualBorderAsOuterAreaWhenEstimatingTerminalSize() {
        // Given
        TerminalPanel plainPanel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 10));
        plainPanel.setSize(200, 100);
        TerminalSize plainSize = plainPanel.estimateTerminalSize();
        TerminalPanel borderedPanel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 10));
        borderedPanel.applyPreferences(new TerminalPanelPreferences(
                "Monospaced",
                14,
                TerminalTheme.dark(),
                TerminalCursorStyle.BLOCK,
                TerminalPastePolicy.CONFIRM_MULTILINE,
                new Color(128, 0, 0),
                20,
                null,
                0));
        borderedPanel.setSize(200, 100);

        // When
        TerminalSize borderedSize = borderedPanel.estimateTerminalSize();

        // Then
        assertThat(borderedSize.columns()).isLessThan(plainSize.columns());
        assertThat(borderedSize.rows()).isLessThan(plainSize.rows());
    }

    @Test
    void shouldRecalculateTerminalSizeWhenFontSizeChanges() throws Exception {
        var sizes = new LinkedBlockingQueue<TerminalSize>();
        SwingUtilities.invokeAndWait(() -> {
            var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 10));
            panel.setSize(800, 400);
            var originalSize = panel.prepareInitialTerminalSize();
            panel.addSizeListener(sizes::add);
            panel.applyPreferences(new TerminalPanelPreferences(
                    "Monospaced", 28, TerminalTheme.dark(), TerminalCursorStyle.BLOCK,
                    TerminalPastePolicy.CONFIRM_MULTILINE));
            assertThat(panel.estimateTerminalSize()).isNotEqualTo(originalSize);
            assertThat(panel.currentTerminalSize()).isEqualTo(originalSize);
        });
        assertThat(sizes.poll(2, TimeUnit.SECONDS)).isNotNull();
    }

    /**
     * Coordinates the should reject multiline paste when policy requires it helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRejectMultilinePasteWhenPolicyRequiresIt() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.applyPreferences(new TerminalPanelPreferences(
                "Monospaced",
                14,
                TerminalTheme.dark(),
                TerminalCursorStyle.BLOCK,
                TerminalPastePolicy.REJECT_MULTILINE));

        // When
        boolean pasted = panel.emitPasteText("a\nb");

        // Then
        assertThat(pasted).isFalse();
        assertThat(emitted).isEmpty();
    }

    /**
     * Coordinates the should use paste policy evaluator before emitting input helper behavior for the surrounding workflow.
     */
    @Test
    void shouldUsePastePolicyEvaluatorBeforeEmittingInput() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        List<TerminalPastePolicyContext> contexts = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.setPastePolicyEvaluator(context -> {
            contexts.add(context);
            return TerminalPastePolicyDecision.deny("test.denied", List.of());
        });

        // When
        boolean pasted = panel.emitPasteText("abc");

        // Then
        assertThat(pasted).isFalse();
        assertThat(emitted).isEmpty();
        assertThat(contexts).singleElement()
                            .satisfies(context -> {
                                assertThat(context.characterCount()).isEqualTo(3);
                                assertThat(context.lineCount()).isEqualTo(1);
                            });
    }

    /**
     * Coordinates the should confirm multiline paste before emitting input helper behavior for the surrounding workflow.
     */
    @Test
    void shouldConfirmMultilinePasteBeforeEmittingInput() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.setEditablePasteReviewer(request -> java.util.Optional.of(
                new TerminalPasteReviewRequest.Draft(PasteInspectionAction.CANCEL, request.text())));

        // When
        boolean pasted = panel.emitPasteText("a\nb");

        // Then
        assertThat(pasted).isFalse();
        assertThat(emitted).isEmpty();
    }

    /**
     * Coordinates the should review trailing newline paste before emitting input helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReviewTrailingNewlinePasteBeforeEmittingInput() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        List<TerminalPasteReviewRequest> requests = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.setEditablePasteReviewer(request -> {
            requests.add(request);
            return java.util.Optional.of(new TerminalPasteReviewRequest.Draft(PasteInspectionAction.CANCEL, request.text()));
        });

        // When
        boolean pasted = panel.emitPasteText("danger\n");

        // Then
        assertThat(pasted).isFalse();
        assertThat(emitted).isEmpty();
        assertThat(requests).singleElement()
                            .satisfies(request -> assertThat(request.inspectionResult()
                                                                    .findings())
                                    .extracting(finding -> finding.code())
                                    .contains("paste.trailing-newline"));
    }

    /**
     * Coordinates the should apply paste reviewer action before emitting input helper behavior for the surrounding workflow.
     */
    @Test
    void shouldApplyPasteReviewerActionBeforeEmittingInput() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.setEditablePasteReviewer(request -> java.util.Optional.of(new TerminalPasteReviewRequest.Draft(PasteInspectionAction.STRIP_FINAL_NEWLINE, request.text())));

        // When
        boolean pasted = panel.emitPasteText("danger\n");

        // Then
        assertThat(pasted).isTrue();
        assertThat(emitted).containsExactly("danger".getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should paste reviewed text line by line helper behavior for the surrounding workflow.
     */
    @Test
    void shouldPasteReviewedTextLineByLine() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        List<TerminalPasteActivity> activities = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.addPasteActivityListener(activities::add);
        panel.setEditablePasteReviewer(request -> java.util.Optional.of(new TerminalPasteReviewRequest.Draft(PasteInspectionAction.PASTE_LINE_BY_LINE, request.text())));

        // When
        boolean pasted = panel.emitPasteText("first\r\nsecond\nthird\r");

        // Then
        assertThat(pasted).isTrue();
        assertThat(emitted).containsExactly("first\rsecond\rthird\r".getBytes(StandardCharsets.UTF_8));
        assertThat(activities).singleElement()
                              .satisfies(activity -> {
                                  assertThat(activity.selectedAction()).contains(PasteInspectionAction.PASTE_LINE_BY_LINE);
                                  assertThat(activity.originalLineCount()).isEqualTo(4);
                                  assertThat(activity.emittedLineCount()).isEqualTo(4);
                              });
    }

    /**
     * Coordinates the should emit sanitized paste activity helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitSanitizedPasteActivity() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<TerminalPasteActivity> activities = new ArrayList<>();
        panel.addPasteActivityListener(activities::add);
        panel.setEditablePasteReviewer(request -> java.util.Optional.of(new TerminalPasteReviewRequest.Draft(PasteInspectionAction.STRIP_FINAL_NEWLINE, request.text())));

        // When
        boolean pasted = panel.emitPasteText("secret\n");

        // Then
        assertThat(pasted).isTrue();
        assertThat(activities).singleElement()
                              .satisfies(activity -> {
                                  assertThat(activity.outcome()).isEqualTo(TerminalPastePolicyOutcome.REVIEW);
                                  assertThat(activity.selectedAction()).contains(PasteInspectionAction.STRIP_FINAL_NEWLINE);
                                  assertThat(activity.originalCharacterCount()).isEqualTo(7);
                                  assertThat(activity.emittedCharacterCount()).isEqualTo(6);
                                  assertThat(activity.findingCodes()).contains("paste.trailing-newline");
                              });
    }

    /**
     * Coordinates the should wrap paste when bracketed paste mode is enabled helper behavior for the surrounding workflow.
     */
    @Test
    void shouldWrapPasteWhenBracketedPasteModeIsEnabled() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.acceptOutput("\u001B[?2004h".getBytes(StandardCharsets.UTF_8));

        // When
        boolean pasted = panel.emitPasteText("abc");

        // Then
        assertThat(pasted).isTrue();
        assertThat(emitted).containsExactly("\u001B[200~abc\u001B[201~".getBytes(StandardCharsets.UTF_8));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"allowed", "denied", "lost", "late"})
    void editedPasteIsReinspectedAndEnterFollowsTheClosingBracket(String scenario) {
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        var current = new java.util.concurrent.atomic.AtomicBoolean(true);
        List<byte[]> emitted = new ArrayList<>();
        List<String> checked = new ArrayList<>();
        List<Integer> inspectedLengths = new ArrayList<>();
        List<TerminalPasteActivity> activities = new ArrayList<>();
        panel.addPasteActivityListener(activity -> {
            activities.add(activity);
            if (scenario.equals("late")) current.set(false);
        });
        panel.acceptOutput("\u001B[?2004h".getBytes(StandardCharsets.UTF_8));
        panel.setPastePolicyEvaluator(context -> {
            inspectedLengths.add(context.characterCount());
            return context.characterCount() == 2
                    ? TerminalPastePolicyDecision.allow("edited", List.of())
                    : TerminalPastePolicyDecision.review("original", List.of("review"));
        });
        panel.setEditablePasteReviewer(request -> {
            if (scenario.equals("lost")) current.set(false);
            return java.util.Optional.of(new TerminalPasteReviewRequest.Draft(PasteInspectionAction.PASTE_AS_IS, "ok"));
        });

        boolean result = panel.emitPasteText("original", true, current::get, text -> {
            checked.add(text);
            return !scenario.equals("denied");
        }, bytes -> { emitted.add(bytes.clone()); return true; });

        assertThat(result).isEqualTo(scenario.equals("allowed"));
        if (scenario.equals("allowed") || scenario.equals("late")) {
            if (scenario.equals("allowed")) {
                assertThat(emitted).containsExactly("\u001B[200~ok\u001B[201~\r".getBytes(StandardCharsets.UTF_8));
            } else {
                assertThat(emitted).isEmpty();
            }
            assertThat(activities).singleElement().satisfies(activity -> {
                assertThat(activity.originalCharacterCount()).isEqualTo(8);
                assertThat(activity.emittedCharacterCount()).isEqualTo(2);
                assertThat(activity.findingCodes()).contains("review");
            });
        } else {
            assertThat(emitted).isEmpty();
            assertThat(activities).isEmpty();
        }
        assertThat(checked).containsExactlyElementsOf(scenario.equals("lost") ? List.of() : List.of("ok"));
        assertThat(inspectedLengths).containsExactlyElementsOf(scenario.equals("lost") ? List.of(8) : List.of(8, 2));
    }

    /**
     * Coordinates the should report terminal input source helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            keyboard, KEYBOARD
            mouse, MOUSE
            paste, OTHER
            focus, OTHER
            """)
    void shouldReportTerminalInputSource(String scenario, TerminalInputSource expectedSource) {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<TerminalInputSource> sources = new ArrayList<>();
        panel.addInputListener(new TerminalInputListener() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void onInput(byte[] bytes) {
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void onInput(TerminalInputSource source, byte[] bytes) {
                sources.add(source);
            }
        });

        // When
        emitInputForScenario(panel, scenario);

        // Then
        assertThat(sources).contains(expectedSource);
    }

    private static void emitInputForScenario(TerminalPanel panel, String scenario) {
        switch (scenario) {
            case "keyboard" -> panel.handleTerminalSpecialKey(KeyEvent.VK_UP, 0);
            case "mouse" -> {
                panel.setSize(120, 60);
                panel.acceptOutput("\u001B[?1000h\u001B[?1006h".getBytes(StandardCharsets.UTF_8));
                dispatchMouse(panel, MouseEvent.MOUSE_PRESSED, 1, 1);
            }
            case "paste" -> panel.emitPasteText("abc");
            case "focus" -> {
                panel.acceptOutput("\u001B[?1004h".getBytes(StandardCharsets.UTF_8));
                dispatchFocus(panel, FocusEvent.FOCUS_GAINED);
            }
            default -> throw new IllegalArgumentException("Unsupported terminal input source scenario: " + scenario);
        }
    }

    /**
     * Coordinates the should not emit control key when special keys are not sent to server helper behavior for the surrounding workflow.
     */
    @Test
    void shouldNotEmitControlKeyWhenSpecialKeysAreNotSentToServer() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.setSpecialKeysSentToServer(false);
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_PRESSED, 0, KeyEvent.CTRL_DOWN_MASK, KeyEvent.VK_D, KeyEvent.CHAR_UNDEFINED);

        // When
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyPressed(event);
        }

        // Then
        assertThat(emitted).isEmpty();
    }

    /**
     * Coordinates the should emit control key when special keys are sent to server helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitControlKeyWhenSpecialKeysAreSentToServer() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_PRESSED, 0, KeyEvent.CTRL_DOWN_MASK, KeyEvent.VK_D, KeyEvent.CHAR_UNDEFINED);

        // When
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyPressed(event);
        }

        // Then
        assertThat(emitted).containsExactly(new byte[] { 0x04 });
    }

    /**
     * Coordinates the should return selected text from mouse drag helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReturnSelectedTextFromMouseDrag() throws Exception {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        panel.setSize(120, 60);
        SwingUtilities.invokeAndWait(() -> {
        });
        panel.acceptOutput("hello".getBytes(StandardCharsets.UTF_8));

        // When
        dispatchMouse(panel, MouseEvent.MOUSE_PRESSED, 1, 1);
        dispatchMouse(panel, MouseEvent.MOUSE_DRAGGED, 32, 1);
        dispatchMouse(panel, MouseEvent.MOUSE_RELEASED, 32, 1);

        // Then
        assertThat(panel.selectedText()).startsWith("hel");
    }

    private static void dispatchMouse(TerminalPanel panel, int id, int x, int y) {
        dispatchMouse(panel, id, x, y, 0);
    }

    /**
     * Coordinates the dispatch mouse helper behavior for the surrounding workflow.
     */
    private static void dispatchMouse(TerminalPanel panel, int id, int x, int y, int modifiers) {
        MouseEvent event = id == MouseEvent.MOUSE_DRAGGED
                ? new MouseEvent(panel, id, 0, modifiers, x, y, 1, false)
                : new MouseEvent(panel, id, 0, modifiers, x, y, 1, false, MouseEvent.BUTTON1);
        if (id == MouseEvent.MOUSE_DRAGGED) {
            for (java.awt.event.MouseMotionListener listener : panel.getMouseMotionListeners()) {
                listener.mouseDragged(event);
            }
        } else {
            for (java.awt.event.MouseListener listener : panel.getMouseListeners()) {
                if (id == MouseEvent.MOUSE_PRESSED) {
                    listener.mousePressed(event);
                } else if (id == MouseEvent.MOUSE_RELEASED) {
                    listener.mouseReleased(event);
                }
            }
        }
    }

    /**
     * Coordinates the should activate osc8 hyperlink on control click helper behavior for the surrounding workflow.
     */
    @Test
    void shouldActivateOsc8HyperlinkOnControlClick() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 2), 10));
        List<TerminalHyperlinkActivation> activations = new ArrayList<>();
        panel.setHyperlinkActivationHandler(activation -> {
            activations.add(activation);
            return true;
        });
        panel.acceptOutput("\u001B]8;;https://example.test\u0007link\u001B]8;;\u0007".getBytes(StandardCharsets.UTF_8));
        panel.setSize(240, 60);

        // When
        dispatchMouse(panel, MouseEvent.MOUSE_PRESSED, 1, 1, InputEvent.CTRL_DOWN_MASK);

        // Then
        assertThat(activations).singleElement()
                               .satisfies(activation -> {
                                   assertThat(activation.uri()).isEqualTo("https://example.test");
                                   assertThat(activation.column()).isEqualTo(0);
                                   assertThat(activation.row()).isEqualTo(0);
                               });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"\u001B[1;1HX", "\u001B[?1049hX", "\u001BcX"})
    void shouldRejectHyperlinkAfterItsGlyphIsReplaced(String replacement) throws Exception {
        var activations = new ArrayList<TerminalHyperlinkActivation>();
        SwingUtilities.invokeAndWait(() -> {
            var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 2), 10));
            panel.setSize(240, 60);
            panel.setHyperlinkActivationHandler(activation -> activations.add(activation));
            panel.acceptOutput(("\u001B]8;id=source;https://example.test\u0007link\u001B]8;;\u0007" + replacement)
                    .getBytes(StandardCharsets.UTF_8));
            dispatchMouse(panel, MouseEvent.MOUSE_PRESSED, 1, 1, InputEvent.CTRL_DOWN_MASK);
        });
        assertThat(activations).isEmpty();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true, true, true", "true, false, false", "false, true, false"})
    void shouldOfferUsableTerminalPopupActions(boolean connected, boolean hasText, boolean pasteEnabled) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 2), 10));
            panel.setSize(240, 60);
            panel.setPasteTargetGuard(() -> () -> connected);
            var clipboard = new java.awt.datatransfer.Clipboard("Terminal popup fixture");
            if (hasText) clipboard.setContents(new java.awt.datatransfer.StringSelection("fixture paste"), null);
            panel.useClipboard(clipboard);
            var writes = new ArrayList<String>();
            panel.addInputListener(bytes -> writes.add(new String(bytes, StandardCharsets.UTF_8)));
            panel.acceptOutput("visible fixture".getBytes(StandardCharsets.UTF_8));
            var popup = panel.localPopupAt(new java.awt.Point(6, 6));
            var copy = (javax.swing.JMenuItem) popup.getComponent(0);
            var paste = (javax.swing.JMenuItem) popup.getComponent(1);
            assertThat(copy.getText()).isEqualTo("Copy Visible Text");
            assertThat(copy.isEnabled()).isTrue();
            assertThat(paste.isEnabled()).isEqualTo(pasteEnabled);
            paste.doClick(0);
            assertThat(writes).containsExactlyElementsOf(pasteEnabled ? List.of("fixture paste") : List.of());
        });
    }

    @Test
    void shouldPublishOnlyTheFinalViewportAfterReparenting() throws Exception {
        var sizes = new LinkedBlockingQueue<TerminalSize>();
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(20, 2), 10));
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            panel.addSizeListener(sizes::add);
            panel.setViewportResizeSuspended(true);
            panel.setSize(110, 60);
        });
        assertThat(sizes.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS)).isNull();
        var expected = new java.util.concurrent.atomic.AtomicReference<TerminalSize>();
        javax.swing.SwingUtilities.invokeAndWait(() -> {
            panel.setSize(450, 140);
            expected.set(panel.estimateTerminalSize());
            panel.setViewportResizeSuspended(false);
        });
        assertThat(sizes.poll(2, java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(expected.get());
        assertThat(sizes.poll(300, java.util.concurrent.TimeUnit.MILLISECONDS)).isNull();
    }

    /**
     * Coordinates the should emit cursor key through focused key binding helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitCursorKeyThroughFocusedKeyBinding() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);

        // When
        boolean handled = panel.handleTerminalSpecialKey(KeyEvent.VK_UP, 0);

        // Then
        assertThat(handled).isTrue();
        assertThat(emitted).containsExactly("\u001B[A".getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should emit modified cursor key through focused key binding helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitModifiedCursorKeyThroughFocusedKeyBinding() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.addSpecialKeyPresentationListener(labels::add);
        panel.setPresentationKeystrokeMode(PresentationKeystrokeMode.SPECIAL_ONLY);

        // When
        boolean handled = panel.handleTerminalSpecialKey(KeyEvent.VK_LEFT, KeyEvent.CTRL_DOWN_MASK);

        // Then
        assertThat(handled).isTrue();
        assertThat(emitted).containsExactly("\u001B[1;5D".getBytes(StandardCharsets.UTF_8));
        assertThat(labels).containsExactly("Ctrl+←");
    }

    /**
     * Coordinates the should emit alt printable key with presentation label helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitAltPrintableKeyWithPresentationLabel() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.addSpecialKeyPresentationListener(labels::add);
        panel.setPresentationKeystrokeMode(PresentationKeystrokeMode.SPECIAL_ONLY);
        KeyEvent event = new KeyEvent(panel, KeyEvent.KEY_PRESSED, 0, KeyEvent.ALT_DOWN_MASK, KeyEvent.VK_1, KeyEvent.CHAR_UNDEFINED);

        // When
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyPressed(event);
        }

        // Then
        assertThat(emitted).containsExactly("\u001B1".getBytes(StandardCharsets.UTF_8));
        assertThat(labels).containsExactly("Alt+1");
    }

    /**
     * Coordinates the should hide presentation keystrokes when mode is none helper behavior for the surrounding workflow.
     */
    @Test
    void shouldHidePresentationKeystrokesWhenModeIsNone() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<String> labels = new ArrayList<>();
        panel.addSpecialKeyPresentationListener(labels::add);

        // When
        panel.handleTerminalSpecialKey(KeyEvent.VK_ENTER, 0);

        // Then
        assertThat(labels).isEmpty();
    }

    /**
     * Coordinates the should show printable key after special key when following mode is active helper behavior for the surrounding workflow.
     */
    @Test
    void shouldShowPrintableKeyAfterSpecialKeyWhenFollowingModeIsActive() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<String> labels = new ArrayList<>();
        panel.addSpecialKeyPresentationListener(labels::add);
        panel.setPresentationKeystrokeMode(PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING);
        KeyEvent prefix = new KeyEvent(panel, KeyEvent.KEY_PRESSED, 0, KeyEvent.CTRL_DOWN_MASK, KeyEvent.VK_B, KeyEvent.CHAR_UNDEFINED);
        KeyEvent letter = new KeyEvent(panel, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_T, KeyEvent.CHAR_UNDEFINED);
        KeyEvent typed = new KeyEvent(panel, KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, 't');

        // When
        for (java.awt.event.KeyListener listener : panel.getKeyListeners()) {
            listener.keyPressed(prefix);
            listener.keyPressed(letter);
            listener.keyTyped(typed);
        }

        // Then
        assertThat(labels).containsExactly("Ctrl+B", "t");
    }

    /**
     * Coordinates the should emit application cursor key through focused key binding helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitApplicationCursorKeyThroughFocusedKeyBinding() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.acceptOutput("\u001B[?1h".getBytes(StandardCharsets.UTF_8));

        // When
        boolean handled = panel.handleTerminalSpecialKey(KeyEvent.VK_UP, 0);

        // Then
        assertThat(handled).isTrue();
        assertThat(emitted).containsExactly("\u001BOA".getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should emit function key through focused key binding helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitFunctionKeyThroughFocusedKeyBinding() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);

        // When
        boolean handled = panel.handleTerminalSpecialKey(KeyEvent.VK_F5, 0);

        // Then
        assertThat(handled).isTrue();
        assertThat(emitted).containsExactly("\u001B[15~".getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should emit focus events only when remote requested focus reporting helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitFocusEventsOnlyWhenRemoteRequestedFocusReporting() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);

        // When
        dispatchFocus(panel, FocusEvent.FOCUS_GAINED);
        panel.acceptOutput("\u001B[?1004h".getBytes(StandardCharsets.UTF_8));
        dispatchFocus(panel, FocusEvent.FOCUS_GAINED);
        dispatchFocus(panel, FocusEvent.FOCUS_LOST);

        // Then
        assertThat(emitted).containsExactly(
                "\u001B[I".getBytes(StandardCharsets.UTF_8),
                "\u001B[O".getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the dispatch focus helper behavior for the surrounding workflow.
     */
    private static void dispatchFocus(TerminalPanel panel, int id) {
        FocusEvent event = new FocusEvent(panel, id);
        for (java.awt.event.FocusListener listener : panel.getFocusListeners()) {
            if (id == FocusEvent.FOCUS_GAINED) {
                listener.focusGained(event);
            } else if (id == FocusEvent.FOCUS_LOST) {
                listener.focusLost(event);
            }
        }
    }

    /**
     * Coordinates the should release special keys when application mode is selected helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReleaseSpecialKeysWhenApplicationModeIsSelected() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 2), 10));
        List<byte[]> emitted = new ArrayList<>();
        panel.addInputListener(emitted::add);
        panel.setSpecialKeysSentToServer(false);

        // When
        boolean handled = panel.handleTerminalSpecialKey(KeyEvent.VK_F5, 0);

        // Then
        assertThat(handled).isFalse();
        assertThat(emitted).isEmpty();
    }
}
