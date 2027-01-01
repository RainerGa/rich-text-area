/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea;

import javafx.scene.text.FontPosture;
import javafx.scene.control.Menu;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.HBox;
import com.gluonhq.richtextarea.action.Action;
import com.gluonhq.richtextarea.action.ActionFactory;
import com.gluonhq.richtextarea.action.TextDecorateAction;
import com.gluonhq.richtextarea.action.ParagraphDecorateAction;
import java.util.function.Function;
import javafx.beans.property.SimpleObjectProperty;
import javafx.event.ActionEvent;
import javafx.scene.control.IndexRange;
import javafx.scene.control.Label;
import javafx.scene.shape.Circle;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.PathElement;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import com.gluonhq.richtextarea.model.*;
import com.gluonhq.richtextarea.viewmodel.ActionCmdFactory;
import com.gluonhq.richtextarea.viewmodel.RichTextAreaViewModel;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Platform;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseDragEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Path;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

/** Library-owned GUI contracts; no embedding application is needed. */
class ForkControlTest {
    private RichTextArea control;
    private Stage stage;
    @BeforeAll static void toolkit() throws Exception {
        var started = new CountDownLatch(1);
        Platform.startup(() -> { Platform.setImplicitExit(false); started.countDown(); });
        assertTrue(started.await(30, TimeUnit.SECONDS));
    }
    private static void fx(Runnable action) throws Exception {
        var task = new FutureTask<Void>(action, null); Platform.runLater(task); task.get(30, TimeUnit.SECONDS);
    }
    @BeforeEach void open() throws Exception {
        fx(() -> {
            control = new RichTextArea(); stage = new Stage();
            stage.setScene(new Scene(new StackPane(control), 800, 600)); stage.show();
            control.applyCss(); control.layout();
            skin().getViewModel().openImmediately(new Document("first\nsecond 😀 paragraph that wraps at a narrow width\nthird\n"));
        });
        fx(() -> { });
    }
    @AfterEach void close() throws Exception {
        fx(() -> { if (stage != null) stage.close(); if (control != null && control.getSkin() != null) control.getSkin().dispose(); });
    }
    private RichTextAreaSkin skin() { return (RichTextAreaSkin) control.getSkin(); }

    private static final String BEFORE = "Before\n";
    private static final String TABLE = "One\u200bA\u200bTwo\u200b\u200bThree\u200bC\n";
    private static final String AFTER = "After";
    private static final int THIRD_WORD_END = BEFORE.length() + TABLE.indexOf("\u200bC");

    private void openTable() throws Exception {
        openTable(TABLE, AFTER);
    }

    private void openTable(String contents, String suffix) throws Exception {
        fx(() -> {
            control.enableViewportLayout();
            var text = TextDecoration.builder().presets().build();
            var plain = ParagraphDecoration.builder().presets().build();
            var table = ParagraphDecoration.builder().presets().tableDecoration(new TableDecoration(3, 2)).build();
            var runs = new ArrayList<DecorationModel>();
            runs.add(new DecorationModel(0, BEFORE.length(), text, plain));
            runs.add(new DecorationModel(BEFORE.length(), contents.length(), text, table));
            if (!suffix.isEmpty()) runs.add(new DecorationModel(BEFORE.length() + contents.length(), suffix.length(), text, plain));
            skin().getViewModel().openImmediately(new Document(BEFORE + contents + suffix, runs, 0));
            control.requestFocus();
            control.applyCss();
            control.layout();
        });
    }

    private Node cell(int row, int column) {
        var grid = (GridPane) control.lookup(".table");
        return grid.getChildren().stream().filter(node -> GridPane.getRowIndex(node) == row
                && GridPane.getColumnIndex(node) == column).findFirst().orElseThrow();
    }

    private void pointAfterText(Node cell, boolean drag) {
        var flow = (TextFlow) cell.lookup(".text-flow");
        double x = flow.getChildren().getLast().getBoundsInParent().getMaxX() + 3;
        double y = flow.getHeight() / 2;
        assertTrue(flow.contains(x, y));
        var scene = flow.localToScene(x, y);
        var screen = flow.localToScreen(x, y);
        var event = new MouseEvent(drag ? MouseEvent.MOUSE_DRAGGED : MouseEvent.MOUSE_PRESSED, scene.getX(), scene.getY(),
                screen.getX(), screen.getY(), MouseButton.PRIMARY, 1, false, false, false, false,
                true, false, false, false, false, true, null);
        if (drag) tileOf(cell).mouseDraggedListener(event);
        else flow.fireEvent(event);
    }

    private ParagraphTile tileOf(Node node) {
        while (!(node instanceof ParagraphTile)) node = node.getParent();
        return (ParagraphTile) node;
    }

    @Test void tableClickAfterWordTypesBeforeCellSeparator() throws Exception {
        openTable();
        fx(() -> pointAfterText(cell(2, 0), false));
        fx(() -> {
            var model = skin().getViewModel();
            int clicked = model.getCaretPosition();
            control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "x", "", KeyCode.UNDEFINED, false, false, false, false));
            assertAll(() -> assertEquals(THIRD_WORD_END, clicked),
                    () -> assertEquals(BEFORE + TABLE.replace("Three", "Threex") + AFTER, model.getTextBuffer().getText()));
        });
    }

    @Test void tableOnlyDrawsCaretInItsOwnCell() throws Exception {
        openTable();
        fx(() -> skin().getViewModel().setCaretPosition(THIRD_WORD_END));
        fx(() -> {
            var target = cell(2, 0);
            assertOnlyCaret(target);
            var bounds = tileOf(target).getCaretBounds(target, THIRD_WORD_END);
            assertNotNull(bounds);
            assertTrue(target.getLayoutBounds().contains(bounds.getCenterX(), bounds.getCenterY()));
            assertEquals(BEFORE.length() + TABLE.indexOf("Two") + 3, tileOf(target).getNextTableCellPosition(false));
        });
    }

    private void assertOnlyCaret(Node target) {
        var drawn = control.lookupAll(".caret").stream()
                .filter(node -> node instanceof Path path && !path.getElements().isEmpty()).toList();
        assertEquals(1, drawn.size());
        assertSame(target.lookup(".caret"), drawn.getFirst());
    }

    @Test void tableHomeAndEndStayInClickedCell() throws Exception {
        openTable();
        fx(() -> pointAfterText(cell(2, 0), false));
        fx(() -> control.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.HOME,
                false, false, false, false)));
        fx(() -> {
            assertEquals(BEFORE.length() + TABLE.indexOf("Three"), skin().getViewModel().getCaretPosition());
            control.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.END,
                    false, false, false, false));
        });
        fx(() -> {
            assertEquals(THIRD_WORD_END, skin().getViewModel().getCaretPosition());
            assertOnlyCaret(cell(2, 0));
        });
    }

    @Test void tableAtDocumentEndIncludesLastCellWithOrWithoutText() throws Exception {
        for (String contents : List.of(TABLE.stripTrailing(), TABLE.substring(0, TABLE.indexOf('C')))) {
            openTable(contents, "");
            fx(() -> pointAfterText(cell(2, 0), false));
            fx(() -> {
                assertEquals(THIRD_WORD_END, skin().getViewModel().getCaretPosition());
                assertOnlyCaret(cell(2, 0));
                pointAfterText(cell(2, 1), false);
            });
            fx(() -> {
                assertOnlyCaret(cell(2, 1));
                assertEquals(BEFORE.length() + contents.length(), skin().getViewModel().getCaretPosition());
                control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "x", "", KeyCode.UNDEFINED, false, false, false, false));
                assertEquals(BEFORE + contents + "x", skin().getViewModel().getTextBuffer().getText());
            });
        }
    }

    @Test void tableEmptyCellDragAndLastCellRespectDelimiters() throws Exception {
        openTable();
        fx(() -> {
            var model = skin().getViewModel();
            pointAfterText(cell(1, 1), false);
            int emptyCell = BEFORE.length() + TABLE.indexOf("\u200bThree");
            assertEquals(emptyCell, model.getCaretPosition());
            pointAfterText(cell(2, 0), true);
            assertEquals(emptyCell, model.getSelection().getStart());
            assertEquals(THIRD_WORD_END, model.getSelection().getEnd());
            assertEquals(THIRD_WORD_END, model.getCaretPosition());
            pointAfterText(cell(2, 1), false);
            assertEquals(BEFORE.length() + TABLE.length() - 1, model.getCaretPosition());
            assertFalse(model.getSelection().isDefined());
        });
    }

    private void freshHeights() {
        for (var paragraph : skin().getParagraphs()) {
            double cached = skin().measureParagraphHeight(paragraph, 0);
            skin().measureParagraphHeight(paragraph, 180);
            assertEquals(cached, skin().measureParagraphHeight(paragraph, 0), .01);
        }
    }
    @Test void automaticPaginationYieldsAndDiscardsAnObsoleteDocument() throws Exception {
        var completed = new CompletableFuture<Integer>();
        var view = new DocumentView[1];
        fx(() -> {
            control.getSkin().dispose();
            view[0] = new DocumentView();
            control = view[0].getEditor();
            control.enableViewportLayout();
            stage.getScene().setRoot(new StackPane(view[0]));
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            view[0].setPageFormat(PageFormat.builder().margins(new javafx.geometry.Insets(300, 60, 300, 60)).build());
            skin().getViewModel().openImmediately(new Document("obsolete\n".repeat(3000)));
            Platform.runLater(() -> {
                if (!view[0].isPaginating()) {
                    completed.completeExceptionally(new AssertionError("Expected multiple FX turns"));
                    return;
                }
                skin().getViewModel().openImmediately(new Document("replacement\n".repeat(600)));
                Platform.runLater(new Runnable() {
                    @Override public void run() {
                        if (view[0].isPaginating()) Platform.runLater(this);
                        else completed.complete(view[0].getPageCount());
                    }
                });
            });
        });
        int count = completed.get(20, TimeUnit.SECONDS);
        fx(() -> {
            assertTrue(count > 2);
            assertEquals(601, skin().getParagraphs().size());
            view[0].relayout();
            assertEquals(count, view[0].getPageCount());
        });
    }

    @Test void pagedViewportMaterializesOnlyNearbyPagesAndFollowsFarCaret() throws Exception {
        var view = new DocumentView[1];
        fx(() -> {
            control.getSkin().dispose();
            view[0] = new DocumentView();
            control = view[0].getEditor();
            control.enableViewportLayout();
            stage.getScene().setRoot(new StackPane(view[0]));
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            view[0].setPageFormat(PageFormat.builder().margins(new javafx.geometry.Insets(300, 60, 300, 60)).build());
            var model = skin().getViewModel();
            model.openImmediately(new Document("A short printable paragraph.\n".repeat(1600)));
            view[0].relayout();
            stage.getScene().getRoot().layout();
            assertEquals(1601, model.getParagraphList().size());
            assertTrue(view[0].getPageCount() >= 20, () -> "Pages: " + view[0].getPageCount());
            assertTrue(view[0].getPages().size() <= 6);
            var first = view[0].getPages().getFirst();
            double stride = view[0].getPageFormat().getHeight() + view[0].getPageGap();
            var far = view[0].getPageAtPoint(new javafx.geometry.Point2D(first.getLayoutX() + 10, stride * 12 + 10));
            assertNotNull(far);
            assertEquals(13, far.getPageNumber());
            assertFalse(view[0].getPages().contains(far));
            assertNull(view[0].getPageAtPoint(new javafx.geometry.Point2D(first.getLayoutX() + 10,
                    stride * 12 - view[0].getPageGap() / 2)));
            model.setCaretPosition(model.getTextLength());
        });
        fx(() -> {
            stage.getScene().getRoot().layout();
            assertEquals(view[0].getPageCount(), view[0].getPages().getLast().getPageNumber());
            assertTrue(view[0].getPages().size() <= 6);
            view[0].getScrollPane().setVvalue(0);
            stage.getScene().getRoot().layout();
            assertEquals(1, view[0].getPages().getFirst().getPageNumber());
            assertTrue(view[0].getPages().size() <= 6);
        });
    }

    @Test void scrollingInBothDirectionsKeepsRecycledTextAtTheViewportWidth() throws Exception {
        var finished = new CompletableFuture<Void>();
        fx(() -> {
            control.enableViewportLayout();
            var content = new StringBuilder();
            var runs = new ArrayList<DecorationModel>();
            var plain = ParagraphDecoration.builder().presets().build();
            var bullet = ParagraphDecoration.builder().presets().indentationLevel(1)
                    .graphicType(ParagraphDecoration.GraphicType.BULLETED_LIST).build();
            var style = TextDecoration.builder().presets().build();
            for (int i = 0; i < 180; i++) {
                int start = content.length();
                content.append(i).append(" A line of ordinary text with several words. ".repeat(i % 4 + 1)).append('\n');
                runs.add(new DecorationModel(start, content.length() - start, style, i % 3 == 0 ? bullet : plain));
            }
            skin().getViewModel().openImmediately(new Document(content.toString(), runs, 0));
            control.applyCss();
            control.layout();
            var flow = (javafx.scene.control.skin.VirtualFlow<?>) control.lookup(".virtual-flow");
            var scene = stage.getScene();
            var check = new Runnable() {
                int step;
                @Override public void run() {
                    try {
                        // Inspect the frame before another layout pass can repair the cell.
                        double distance = flow.scrollPixels(step++ < 20 ? 47 : -47);
                        if (step == 20) assertTrue(distance > 0);
                        if (step == 21) assertTrue(distance < 0);
                        for (int index = flow.getFirstVisibleCell().getIndex();
                                index <= flow.getLastVisibleCell().getIndex(); index++) {
                            var cell = flow.getVisibleCell(index);
                            var text = (TextFlow) cell.lookup(".text-flow");
                            assertNotNull(text);
                            assertTrue(text.getWidth() > 0.9 * flow.getWidth(),
                                    "step " + step + ", cell " + index + ", width " + text.getWidth());
                            assertTrue(text.getHeight() <= cell.getHeight() + 1,
                                    "step " + step + ", cell " + index + ", height " + text.getHeight());
                        }
                        if (step == 40) {
                            scene.removePostLayoutPulseListener(this);
                            finished.complete(null);
                            return;
                        }
                        Platform.requestNextPulse();
                    } catch (Throwable failure) {
                        scene.removePostLayoutPulseListener(this);
                        finished.completeExceptionally(failure);
                    }
                }
            };
            scene.addPostLayoutPulseListener(check);
            Platform.requestNextPulse();
        });
        finished.get(15, TimeUnit.SECONDS);
    }

    @Test void viewportUpdatesLocalContentAndShiftsVisibleCaretRanges() throws Exception {
        fx(() -> {
            control.enableViewportLayout();
            var model = skin().getViewModel();
            var buffer = model.getTextBuffer();
            var third = skin().getParagraphs().get(2);
            assertEquals(6, skin().getParagraphs().get(1).getStart());

            model.setCaretPosition(2);
            control.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_TYPED,
                    "X", "", javafx.scene.input.KeyCode.UNDEFINED, false, false, false, false));
            control.layout();
            assertEquals(7, skin().getParagraphs().get(1).getStart());
            assertTrue(control.lookupAll(".text-flow").stream()
                    .filter(javafx.scene.text.TextFlow.class::isInstance)
                    .map(javafx.scene.text.TextFlow.class::cast)
                    .anyMatch(flow -> flow.getChildren().stream().filter(javafx.scene.text.Text.class::isInstance)
                            .map(javafx.scene.text.Text.class::cast).map(javafx.scene.text.Text::getText)
                            .collect(java.util.stream.Collectors.joining()).equals("fiXrst")));
            assertTrue(control.lookupAll(".paragraph-tile").stream().anyMatch(node ->
                    node instanceof ParagraphTile tile && tile.getRangeStart() == third.getStart()));
            model.setCaretPosition(third.getStart());
            assertEquals(buffer.getExportedPosition(third.getStart()), control.getCaretPosition());
        });
    }

    @Test void viewportMeasuresOnFirstReadAndKeepsObserversCurrent() throws Exception {
        fx(() -> {
            control.enableViewportLayout();
            double initial = control.fullHeightProperty.get();
            var buffer = skin().getViewModel().getTextBuffer();
            buffer.insert("first extra line\n", 0);
            assertEquals(initial, control.fullHeightProperty.get());
            double measured = control.getFullHeight();
            assertTrue(measured > initial);
            var changes = new ArrayList<Number>();
            control.fullHeightProperty().addListener((o, old, value) -> changes.add(value));
            buffer.insert("second extra line\n", 0);
            assertFalse(changes.isEmpty());
            assertTrue(changes.getLast().doubleValue() > measured);
            buffer.undo();
            assertEquals(measured, control.getFullHeight(), .01);
        });
    }

    @Test void viewportPaintsTheFinalSelectionAfterFormattingAndClearing() throws Exception {
        fx(() -> {
            control.enableViewportLayout();
            var model = skin().getViewModel();
            model.setSelection(new Selection(0, 5));
            model.getTextBuffer().decorate(0, 5, TextDecoration.builder().presets().fontSize(25).build());
            model.setSelection(Selection.UNDEFINED);
            model.setSelection(new Selection(0, 3));
            control.applyCss(); control.layout();
        });
        fx(() -> {
            assertTrue(hasSelectionShape());
            skin().getViewModel().setSelection(Selection.UNDEFINED);
        });
        fx(() -> assertFalse(hasSelectionShape()));
    }

    private boolean hasSelectionShape() {
        return control.lookupAll(".selection").stream().anyMatch(node ->
                node instanceof javafx.scene.shape.Path path && !path.getElements().isEmpty());
    }

    @Test void viewportRecyclesPlainTextButRebuildsInteractiveFragments() throws Exception {
        fx(() -> {
            control.enableViewportLayout();
            var tile = new ParagraphTile(skin());
            var first = new javafx.scene.text.Text("first");
            tile.setParagraph(skin().getParagraphs().getFirst(), List.of(first), List.of(0), List.of());
            var flow = tile.lookup(".text-flow");
            assertNotNull(flow);
            tile.setParagraph(null, null, null, null);
            var changed = new javafx.scene.text.Text("third");
            changed.setFill(Color.RED);
            changed.setUnderline(true);
            var third = skin().getParagraphs().get(2);
            tile.setParagraph(third, List.of(changed), List.of(third.getStart()), List.of());
            tile.updateLayout();
            assertSame(flow, tile.lookup(".text-flow"));
            assertEquals(third.getStart(), tile.getRangeStart());
            assertEquals("third", first.getText());
            assertEquals(Color.RED, first.getFill());
            assertTrue(first.isUnderline());
            changed.getProperties().put("rta.link", "https://example.org");
            tile.setParagraph(third, List.of(changed), List.of(third.getStart()), List.of());
            assertNotSame(flow, tile.lookup(".text-flow"));
            tile.setParagraph(null, null, null, null);
        });
    }

    @Test void shiftedHeightCacheMatchesFreshLayoutThroughEditsAndHistory() throws Exception {
        fx(() -> {
            var buffer = skin().getViewModel().getTextBuffer(); freshHeights();
            buffer.insert("prefix 😀 ", 2); freshHeights();
            buffer.delete(1, 2); freshHeights();
            buffer.undo(); freshHeights(); buffer.undo(); freshHeights(); buffer.redo(); freshHeights();
            buffer.insert("new\nparagraph\n", 3); freshHeights();
            buffer.delete(0, 25); freshHeights(); buffer.undo(); freshHeights();
            buffer.decorate(0, buffer.getTextLength(), TextDecoration.builder().presets().fontSize(28).build()); freshHeights();
            buffer.undo(); freshHeights();
        });
    }
    @Test void paragraphObserversAlwaysSeeCommittedCoordinates() throws Exception {
        fx(() -> {
            var model = skin().getViewModel(); var buffer = model.getTextBuffer(); var paragraphs = model.getParagraphList();
            var counts = new ArrayList<Integer>();
            javafx.collections.ListChangeListener<Paragraph> observer = change -> {
                int next = 0;
                for (var paragraph : paragraphs) { assertEquals(next, paragraph.getStart()); next = paragraph.getEnd(); }
                assertEquals(buffer.getTextLength(), next); counts.add(paragraphs.size());
            };
            paragraphs.addListener(observer);
            try {
                buffer.insert("prefix ", 1); assertEquals(1, counts.size()); counts.clear();
                buffer.insert("new\nline\n", 2); assertEquals(1, counts.size()); counts.clear();
                buffer.delete(1, 15); assertEquals(1, counts.size()); counts.clear();
                buffer.undo(); assertEquals(1, counts.size()); freshHeights();
            } finally { paragraphs.removeListener(observer); }
        });
    }
    @Test void replacementRestoresMetadataPageAndHeadersOnUndoAndRedo() throws Exception {
        fx(() -> {
            var model = skin().getViewModel(); String before = model.getTextBuffer().getText();
            var attributes = new DocumentAttributes(Map.of("title", "Example"), List.of());
            var page = PageFormat.builder().pageSize(PageFormat.PageSize.LETTER).build();
            var headers = List.of(HeaderFooter.builder().content("Example header").build());
            var replacement = new Document("replacement", List.of(DecorationModel.createDefaultDecorationModel(11)), 0,
                    page, headers, attributes);
            model.replaceDocument(replacement);
            assertEquals(attributes, control.getDocumentAttributes()); assertEquals(page, control.getPageFormat());
            assertEquals(headers, control.getHeadersFooters());
            assertTrue(model.undoImmediately()); assertEquals(before, model.getTextBuffer().getText());
            assertEquals(DocumentAttributes.EMPTY, control.getDocumentAttributes());
            assertTrue(control.getHeadersFooters().isEmpty());
            assertTrue(model.redoImmediately()); assertEquals("replacement", model.getTextBuffer().getText());
            assertEquals(attributes, control.getDocumentAttributes()); assertEquals(page, control.getPageFormat());
            assertEquals(headers, control.getHeadersFooters());
        });
    }
    @Test void revealRangeKeepsVisibleHitAndRestoresHiddenParagraph() throws Exception {
        fx(() -> {
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            var model = skin().getViewModel();
            var selection = model.getSelection();
            int caret = model.getCaretPosition();
            var scrolls = new java.util.concurrent.atomic.AtomicInteger();
            control.addEventHandler(javafx.scene.control.ScrollToEvent.scrollToTopIndex(),
                    event -> scrolls.incrementAndGet());
            skin().revealRangeIfNeeded(0, 5);
            skin().revealRangeIfNeeded(-1, 5);
            skin().revealRangeIfNeeded(1, 1);
            skin().revealRangeIfNeeded(0, Integer.MAX_VALUE);
            assertEquals(0, scrolls.get());
            skin().setParagraphVisibility("hide", start -> start != 6);
            skin().revealRangeIfNeeded(6, 12);
            assertTrue(skin().getVisibleParagraphStarts().contains(6));
            assertEquals(selection, model.getSelection());
            assertEquals(caret, model.getCaretPosition());
        });
    }

    @Test void visibleNavigationPaintsTheCurrentSelectionAndLeavesOtherFiltersActive() throws Exception {
        fx(() -> {
            control.enableViewportLayout();
            skin().setParagraphVisibility("first", start -> start != 0);
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            var model = skin().getViewModel();
            var scrolls = new java.util.concurrent.atomic.AtomicInteger();
            control.addEventHandler(javafx.scene.control.ScrollToEvent.scrollToTopIndex(),
                    event -> scrolls.incrementAndGet());
            model.setSelection(new Selection(6, 12));
            skin().revealRangeIfNeeded(6, 12);
            assertTrue(hasSelectionShape());
            assertEquals(0, scrolls.get());
            assertFalse(skin().getVisibleParagraphStarts().contains(0));
            skin().setParagraphVisibility("second", start -> start != 6);
            skin().revealRangeIfNeeded(6, 12);
            assertFalse(skin().getVisibleParagraphStarts().contains(0));
            assertTrue(skin().getVisibleParagraphStarts().contains(6));
            model.setSelection(Selection.UNDEFINED);
        });
        fx(() -> assertFalse(hasSelectionShape()));
    }

    @Test void clippedAndMultiParagraphHitsUseTheScrollFallback() throws Exception {
        fx(() -> {
            control.enableViewportLayout();
            control.setContentAreaWidth(80);
            skin().getViewModel().openImmediately(new Document("word ".repeat(600) + "\nend"));
        });
        fx(() -> {
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            var scrolls = new java.util.concurrent.atomic.AtomicInteger();
            control.addEventHandler(javafx.scene.control.ScrollToEvent.scrollToTopIndex(),
                    event -> scrolls.incrementAndGet());
            skin().revealRangeIfNeeded(0, 4);
            assertEquals(0, scrolls.get());
            skin().revealRangeIfNeeded(0, 2999);
            assertEquals(1, scrolls.get());
            skin().revealRangeIfNeeded(2995, 3004);
            assertEquals(2, scrolls.get());
        });
    }

    @Test void presentationIsTransientAndIndependentVisibilitySourcesCompose() throws Exception {
        fx(() -> {
            var model = skin().getViewModel(); var buffer = model.getTextBuffer(); String before = buffer.getText();
            long revision = buffer.getRevision(); int undo = model.getUndoStackSize();
            control.getPresentation().replaceLayer("example", true, List.of(new EditorPresentation.OverlayRange(
                    0, 4, 1, Color.RED, Color.YELLOW, EditorPresentation.UnderlineStyle.WAVE, true, .8, "Note")));
            skin().setParagraphVisibility("one", start -> start != 6);
            skin().setParagraphVisibility("two", start -> start == 0);
            assertEquals(List.of(0), skin().getVisibleParagraphStarts());
            skin().setParagraphVisibility("two", null);
            assertFalse(skin().getVisibleParagraphStarts().contains(6));
            assertEquals(before, buffer.getText()); assertEquals(revision, buffer.getRevision()); assertEquals(undo, model.getUndoStackSize());
            buffer.insert("X", 0);
            assertEquals(1, control.getPresentation().ranges(0, 100).getFirst().start());
            control.getPresentation().clearLayer("example"); assertTrue(control.getPresentation().ranges(0, 100).isEmpty());
        });
    }
    @Test void mediatedPasteRejectsStaleContextAndAcceptedPasteIsOneUndoStep() throws Exception {
        var pending = new CompletableFuture<String>();
        fx(() -> { control.setPasteTransform(text -> pending); skin().getViewModel().pasteText("original");
            new ActionCmdFactory().insertText("changed").apply(skin().getViewModel()); });
        pending.complete("stale"); fx(() -> { });
        fx(() -> {
            var model = skin().getViewModel(); String before = model.getTextBuffer().getText();
            assertFalse(before.contains("stale"));
            control.setPasteTransform(text -> CompletableFuture.completedFuture("accepted")); model.pasteText("input");
        });
        fx(() -> { });
        fx(() -> {
            var model = skin().getViewModel(); assertTrue(model.getTextBuffer().getText().contains("accepted"));
            assertTrue(model.undoImmediately()); assertFalse(model.getTextBuffer().getText().contains("accepted"));
        });
    }


    private void runAction(Function<ActionFactory, Action> command) throws Exception {
        fx(() -> command.apply(control.getActionFactory()).execute(new ActionEvent()));
        fx(() -> { });
    }

    private void openWithAction(String text) throws Exception {
        runAction(actions -> actions.open(new Document(text)));
        fx(() -> assertEquals(text, control.getDocument().getText()));
    }

    @Test void publicActionsTrackSelectionHistoryAndSavedContent() throws Exception {
        openWithAction("abc");
        fx(() -> {
            var actions = control.getActionFactory();
            assertSame(actions.undo(), actions.undo());
            assertSame(actions.redo(), actions.redo());
            assertSame(actions.copy(), actions.copy());
            assertSame(actions.cut(), actions.cut());
            assertSame(actions.paste(), actions.paste());
            assertSame(actions.selectAll(), actions.selectAll());
            assertSame(actions.selectNone(), actions.selectNone());
            assertSame(actions.save(), actions.save());
            assertSame(actions.newDocument(), actions.newDocument());
            assertTrue(actions.undo().disabledProperty().get());
            assertTrue(actions.redo().disabledProperty().get());
            assertTrue(actions.copy().disabledProperty().get());
            assertTrue(actions.save().disabledProperty().get());
            assertFalse(control.isModified());
            assertEquals(3, control.getTextLength());
            assertEquals(3, control.textLengthProperty().get());
        });
        runAction(ActionFactory::selectAll);
        fx(() -> {
            var actions = control.getActionFactory();
            assertEquals(new Selection(0, 3), control.getSelection());
            assertEquals(control.getSelection(), control.selectionProperty().get());
            assertFalse(actions.copy().disabledProperty().get());
            assertFalse(actions.cut().disabledProperty().get());
            control.setEditable(false);
            assertTrue(actions.cut().disabledProperty().get());
            assertTrue(actions.insertText("x").disabledProperty().get());
        });
        runAction(actions -> actions.insertText("read-only"));
        fx(() -> {
            assertEquals("abc", skin().getViewModel().getTextBuffer().getText());
            control.setEditable(true);
        });
        runAction(ActionFactory::selectNone);
        runAction(actions -> actions.insertText("x"));
        fx(() -> {
            assertFalse(control.getSelection().isDefined());
            assertTrue(control.isModified());
            assertTrue(control.modifiedProperty().get());
            assertEquals("abc", control.getDocument().getText());
            assertFalse(control.getActionFactory().undo().disabledProperty().get());
            assertFalse(control.getActionFactory().save().disabledProperty().get());
        });
        runAction(ActionFactory::save);
        fx(() -> {
            assertEquals("xabc", control.getDocument().getText());
            assertTrue(control.getActionFactory().save().disabledProperty().get());
            assertFalse(control.isModified());
        });
        runAction(ActionFactory::undo);
        fx(() -> {
            assertTrue(control.isModified());
            assertFalse(control.getActionFactory().redo().disabledProperty().get());
            assertEquals("abc", skin().getViewModel().getTextBuffer().getText());
        });
        runAction(ActionFactory::redo);
        fx(() -> {
            assertFalse(control.isModified());
            control.setAutoSave(true);
            assertTrue(control.isAutoSave());
        });
        runAction(actions -> actions.insertText("y"));
        fx(() -> {
            assertEquals("xyabc", control.getDocument().getText());
            assertFalse(control.isModified());
        });
        runAction(ActionFactory::newDocument);
        fx(() -> {
            assertEquals("", control.getDocument().getText());
            assertEquals(0, control.getTextLength());
            assertEquals(0, skin().getViewModel().getUndoStackSize());
            assertFalse(control.isModified());
            assertTrue(control.getActionFactory().selectAll().disabledProperty().get());
            assertTrue(control.getActionFactory().selectNone().disabledProperty().get());
        });
        openWithAction("new");
        fx(() -> {
            assertFalse(control.getActionFactory().selectAll().disabledProperty().get());
            assertFalse(control.getActionFactory().selectNone().disabledProperty().get());
        });
    }

    @Test void actionsQueuedBeforeSkinInstallationRunOnceWhenTheControlIsReady() throws Exception {
        fx(() -> {
            var next = new RichTextArea();
            var insert = next.getActionFactory().insertText("queued");
            insert.execute(new ActionEvent());
            assertNull(next.getSkin());
            assertEquals(0, next.getTextLength());
            skin().dispose();
            control = next;
            ((StackPane) stage.getScene().getRoot()).getChildren().setAll(next);
            next.applyCss();
            next.layout();
        });
        fx(() -> {
            assertEquals("queued", skin().getViewModel().getTextBuffer().getText());
            assertEquals(1, skin().getViewModel().getUndoStackSize());
            assertEquals(6, control.getCaretPosition());
        });
    }

    @Test void publicInsertionActionsRespectExportedRangesAndCharacterBoundaries() throws Exception {
        openWithAction("ab");
        var emoji = ((EmojiUnit) UnitBuffer.convertTextToUnits("😀").getUnitList().getFirst()).getEmoji();
        runAction(actions -> actions.insertEmoji(emoji));
        fx(() -> assertEquals("😀ab", skin().getViewModel().getTextBuffer().getText()));
        runAction(actions -> actions.selectAndInsertText(new Selection(0, 2), "X"));
        fx(() -> assertEquals("Xab", skin().getViewModel().getTextBuffer().getText()));
        runAction(actions -> actions.selectAndInsertEmoji(new Selection(1, 3), emoji));
        fx(() -> assertEquals("X😀", skin().getViewModel().getTextBuffer().getText()));
        runAction(actions -> actions.selectAndInsertBlock(new Selection(1, 3), new Block("@tag")));
        fx(() -> assertEquals("X\uFEFF@tag\uFEFF", skin().getViewModel().getTextBuffer().getText()));
        runAction(actions -> actions.insertBlock(new Block("#next")));
        fx(() -> {
            assertEquals("X\uFEFF@tag\uFEFF\uFEFF#next\uFEFF", skin().getViewModel().getTextBuffer().getText());
            assertEquals(3, control.getTextLength());
        });
    }

    @Test void publicFormattingActionsPreserveTextAndParagraphStructure() throws Exception {
        openWithAction("*word");
        fx(() -> skin().getViewModel().setCaretPosition(5));
        runAction(actions -> actions.insertText("*"));
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        runAction(actions -> actions.removeExtremesAndDecorate(new Selection(0, 6), bold));
        fx(() -> {
            assertEquals("word", skin().getViewModel().getTextBuffer().getText());
            assertEquals(bold, skin().getViewModel().getTextBuffer().getDecorationAtCaret(1));
        });
        var underlined = TextDecoration.builder().presets().underline(true).build();
        runAction(actions -> actions.selectAndDecorate(new Selection(0, 4), underlined));
        fx(() -> assertTrue(((TextDecoration) skin().getViewModel().getTextBuffer().getDecorationAtCaret(1)).isUnderline()));
        runAction(ActionFactory::selectAll);
        var field = new Fields.VariableField("name", "word");
        runAction(actions -> actions.insertField(field));
        fx(() -> {
            var decoration = skin().getViewModel().getTextBuffer().getDecorationAtCaret(1);
            assertSame(field, assertInstanceOf(FieldDecoration.class, decoration).getField());
        });
        runAction(ActionFactory::selectNone);
        runAction(ActionFactory::insertPageBreak);
        fx(() -> assertTrue(skin().getViewModel().getTextBuffer().getParagraphDecorationAtCaret(0).isPageBreakBefore()));
        runAction(ActionFactory::newDocument);
        fx(() -> control.setTableAllowed(false));
        runAction(actions -> actions.insertTable(new TableDecoration(2, 2)));
        fx(() -> {
            assertEquals(0, control.getTextLength());
            control.setTableAllowed(true);
        });
        runAction(actions -> actions.insertTable(new TableDecoration(2, 2)));
        fx(() -> {
            var table = skin().getViewModel().getParagraphWithCaret().orElseThrow().getDecoration().getTableDecoration();
            assertEquals(2, table.getColumns());
            assertEquals(2, table.getRows());
        });
    }

    @Test void styleActionsMirrorCaretFormattingAndApplyChangesToTheSelection() throws Exception {
        openWithAction("sample");
        var weight = new SimpleObjectProperty<FontWeight>();
        var alignment = new SimpleObjectProperty<TextAlignment>();
        fx(() -> {
            new TextDecorateAction<>(control, weight, TextDecoration::getFontWeight,
                    (builder, value) -> builder.fontWeight(value).build());
            new ParagraphDecorateAction<>(control, alignment, ParagraphDecoration::getAlignment,
                    (builder, value) -> builder.alignment(value).build());
            var model = skin().getViewModel();
            model.setDecorationAtCaret(TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build());
            model.setDecorationAtParagraph(ParagraphDecoration.builder().presets().alignment(TextAlignment.RIGHT).build());
            assertEquals(FontWeight.BOLD, weight.get());
            assertEquals(TextAlignment.RIGHT, alignment.get());
            model.setSelection(new Selection(0, 6));
            weight.set(FontWeight.SEMI_BOLD);
            alignment.set(TextAlignment.CENTER);
        });
        fx(() -> {
            var buffer = skin().getViewModel().getTextBuffer();
            assertEquals(FontWeight.SEMI_BOLD, ((TextDecoration) buffer.getDecorationAtCaret(1)).getFontWeight());
            assertEquals(TextAlignment.CENTER, buffer.getParagraphDecorationAtCaret(0).getAlignment());
            assertEquals(2, skin().getViewModel().getUndoStackSize());
        });
    }

    @Test void controlPropertiesExposeCurrentCaretPromptAndConfiguration() throws Exception {
        fx(() -> {
            var model = skin().getViewModel();
            control.setPromptText("Enter\ntext");
            assertEquals("Entertext", control.getPromptText());
            assertEquals("Entertext", control.promptTextProperty().get());
            control.setPromptText(null);
            assertNull(control.getPromptText());
            var registry = StyleRegistry.createDefault();
            control.setStyleRegistry(registry);
            assertSame(registry, control.getStyleRegistry());
            assertSame(registry, control.styleRegistryProperty().get());
            control.setParagraphGraphicFactory((indent, type) -> new Text("•"));
            assertSame(control.getParagraphGraphicFactory(), control.paragraphGraphicFactoryProperty().get());
            control.setLinkCallbackFactory(node -> url -> { });
            assertSame(control.getLinkCallbackFactory(), control.linkCallbackFactoryProperty().get());
            control.setOnAction(event -> { });
            assertSame(control.getOnAction(), control.onActionProperty().get());
            control.setSkinTone(control.getSkinTone());
            model.setCaretPosition(7);
            assertEquals(7, control.caretPositionProperty().get());
            assertEquals(control.getCaretOrigin(), control.caretOriginProperty().get());
            assertEquals(control.getCaretRowColumn(), control.caretRowColumnProperty().get());
            assertEquals(control.getDecorationAtCaret(), control.decorationAtCaretProperty().get());
            assertEquals(control.getDecorationAtParagraph(), control.decorationAtParagraphProperty().get());
            assertEquals(model.getDecorationAtCaret(), control.getDecorationAtCaret());
            assertEquals(model.getDecorationAtParagraph(), control.getDecorationAtParagraph());
        });
    }

    @Test void graphicAndLinkFactoriesRespectNodeTypesAndListIndentation() throws Exception {
        fx(() -> {
            var factory = DefaultParagraphGraphicFactory.getFactory();
            var bullets = ParagraphDecoration.GraphicType.BULLETED_LIST;
            assertNull(factory.apply(1, null));
            assertNull(factory.apply(0, bullets));
            assertNull(factory.apply(1, ParagraphDecoration.GraphicType.NONE));
            var label = assertInstanceOf(Label.class, factory.apply(1, ParagraphDecoration.GraphicType.NUMBERED_LIST));
            assertEquals("#.", label.getText());
            assertTrue(label.getStyleClass().contains("numbered-list-label"));
            for (int indent = 1; indent <= 5; indent++) {
                int variant = (indent - 1) % 4 + 1;
                var shape = factory.apply(indent, bullets);
                assertTrue(shape.getStyleClass().contains("bulleted-list-shape-" + variant));
                if (variant < 3) assertInstanceOf(Circle.class, shape);
                else assertInstanceOf(Rectangle.class, shape);
            }
            var links = DefaultLinkCallbackFactory.getFactory();
            assertNull(links.apply(new StackPane()));
            var callback = links.apply(new Text("link"));
            assertNotNull(callback);
            callback.accept(null);
            callback.accept("");
        });
    }

    @Test void textUtilitiesMeasureGlyphsAndHandleEmptyOrInvalidRanges() throws Exception {
        fx(() -> {
            assertFalse(Tools.isIndexRangeValid(Tools.NO_SELECTION));
            assertTrue(Tools.isIndexRangeValid(new IndexRange(0, 0)));
            assertEquals("abc", Tools.insertText("ac", 1, "b"));
            assertEquals("ac", Tools.deleteText("abc", 1, 2));
            assertEquals("-", Tools.getFirstLetter(null));
            assertEquals("-", Tools.getFirstLetter(""));
            assertEquals("A", Tools.getFirstLetter("Alpha"));
            assertEquals(0, Tools.clamp(0, -1, 4));
            assertEquals(4, Tools.clamp(0, 5, 4));
            assertEquals(1, Tools.clamp(0, 1, 4));
            assertTrue(Tools.isURL("https://example.test/a?x=3"));
            assertFalse(Tools.isURL("https://example.test/a?x=3."));
            assertFalse(Tools.isURL(null));
            assertEquals(TextBuffer.ZERO_WIDTH_TEXT, Tools.noWidthText().getText());
            assertSame(Tools.noWidthText(), Tools.noWidthText());
            var font = Font.font(16);
            double width = Tools.computeStringWidth(font, "A");
            assertTrue(width > 0);
            assertTrue(Tools.computeStringWidth(font, "AAAA") > width);
            assertEquals(width, Tools.computeStringWidth(font, "A"));
            assertTrue(Tools.computeStringHeight(font, "A\nA") > Tools.computeStringHeight(font, "A"));
        });
    }

    @Test void backgroundShapesCompareByBoundsAndFill() throws Exception {
        fx(() -> {
            var first = new BackgroundColorPath(new PathElement[] {new MoveTo(1, 2), new LineTo(3, 4)});
            var same = new BackgroundColorPath(new PathElement[] {new MoveTo(1, 2), new LineTo(3, 4)});
            first.setFill(Color.RED);
            same.setFill(Color.RED);
            assertEquals(first, same);
            assertEquals(first.hashCode(), same.hashCode());
            assertEquals(first, first);
            assertNotEquals(first, null);
            assertNotEquals(first, new Path());
            same.setFill(Color.BLUE);
            assertNotEquals(first, same);
            var range = new IndexRangeColor(2, 5, Color.RED);
            assertEquals(2, range.getStart());
            assertEquals(5, range.getEnd());
            assertEquals(Color.RED, range.getColor());
        });
    }


    @Test void clipboardCopyCutAndPastePreserveRichTextAndUndo() throws Exception {
        openWithAction("abc");
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        runAction(actions -> actions.selectAndDecorate(new Selection(0, 3), bold));
        runAction(ActionFactory::selectAll);
        try {
            runAction(ActionFactory::copy);
            fx(() -> {
                var clipboard = Clipboard.getSystemClipboard();
                assertEquals("abc", clipboard.getString());
                var document = assertInstanceOf(Document.class, clipboard.getContent(RichTextArea.RTA_DATA_FORMAT));
                assertEquals(bold, document.getDecorations().getFirst().getDecoration());
                var model = skin().getViewModel();
                var disabled = new ActionCmdFactory().pasteDocument(document).getDisabledBinding(model);
                assertFalse(disabled.get());
                model.setEditable(false);
                assertTrue(disabled.get());
                model.setEditable(true);
                assertEquals(3, control.getTextLength());
            });
            runAction(ActionFactory::cut);
            fx(() -> assertEquals(0, control.getTextLength()));
            runAction(ActionFactory::paste);
            fx(() -> {
                var buffer = skin().getViewModel().getTextBuffer();
                assertEquals("abc", buffer.getText());
                assertEquals(bold, buffer.getDecorationAtCaret(1));
            });
            runAction(ActionFactory::undo);
            fx(() -> assertEquals(0, control.getTextLength()));
            runAction(ActionFactory::undo);
            fx(() -> assertEquals("abc", skin().getViewModel().getTextBuffer().getText()));
        } finally {
            fx(() -> Clipboard.getSystemClipboard().clear());
        }
    }

    @Test void clipboardPasteDistinguishesPlainTextUrlsAndUnaddressableImages() throws Exception {
        openWithAction("abc");
        try {
            fx(() -> {
                var content = new ClipboardContent();
                content.putString("X");
                Clipboard.getSystemClipboard().setContent(content);
            });
            runAction(ActionFactory::paste);
            fx(() -> assertEquals("Xabc", skin().getViewModel().getTextBuffer().getText()));
            var url = "https://example.test/a";
            fx(() -> {
                var content = new ClipboardContent();
                content.putUrl(url);
                Clipboard.getSystemClipboard().setContent(content);
            });
            runAction(ActionFactory::paste);
            fx(() -> {
                var model = skin().getViewModel();
                assertEquals("X" + url + "abc", model.getTextBuffer().getText());
                assertEquals(url, ((TextDecoration) model.getTextBuffer().getDecorationAtCaret(2)).getURL());
                model.setSelection(new Selection(0, 1));
            });
            runAction(ActionFactory::paste);
            fx(() -> {
                var buffer = skin().getViewModel().getTextBuffer();
                assertEquals("X" + url + "abc", buffer.getText());
                assertEquals(url, ((TextDecoration) buffer.getDecorationAtCaret(1)).getURL());
                var content = new ClipboardContent();
                content.putImage(new WritableImage(2, 2));
                Clipboard.getSystemClipboard().setContent(content);
            });
            runAction(ActionFactory::paste);
            fx(() -> {
                assertEquals("X" + url + "abc", skin().getViewModel().getTextBuffer().getText());
                Clipboard.getSystemClipboard().clear();
            });
            runAction(ActionFactory::paste);
            fx(() -> assertEquals("X" + url + "abc", skin().getViewModel().getTextBuffer().getText()));
        } finally {
            fx(() -> Clipboard.getSystemClipboard().clear());
        }
    }

    @Test void copyingAUrlUsesTheUrlClipboardFormat() throws Exception {
        String url = "https://example.test/a";
        openWithAction(url);
        runAction(ActionFactory::selectAll);
        try {
            runAction(ActionFactory::copy);
            fx(() -> {
                var clipboard = Clipboard.getSystemClipboard();
                assertEquals(url, clipboard.getUrl());
                assertEquals(url, clipboard.getString());
                assertFalse(clipboard.hasContent(RichTextArea.RTA_DATA_FORMAT));
            });
        } finally {
            fx(() -> Clipboard.getSystemClipboard().clear());
        }
    }

    @Test void failedOrSupersededPasteTransformLeavesDocumentUntouched() throws Exception {
        openWithAction("abc");
        fx(() -> {
            var model = skin().getViewModel();
            control.setPasteTransform(text -> { throw new IllegalArgumentException("veto"); });
            model.pasteText("blocked");
            control.setPasteTransform(text -> CompletableFuture.failedFuture(new IllegalStateException("veto")));
            model.pasteText("blocked");
            control.setPasteTransform(text -> CompletableFuture.completedFuture(null));
            model.pasteText("blocked");
            control.setPasteTransform(text -> CompletableFuture.completedFuture("result"));
            model.pasteText("input");
            model.setSelection(new Selection(0, 1));
        });
        fx(() -> {
            var model = skin().getViewModel();
            assertEquals("abc", model.getTextBuffer().getText());
            assertEquals(0, model.getUndoStackSize());
            control.setPasteTransform(CompletableFuture::completedFuture);
            model.pasteText("same");
        });
        fx(() -> {
            assertEquals("samebc", skin().getViewModel().getTextBuffer().getText());
            assertEquals(1, skin().getViewModel().getUndoStackSize());
        });
    }

    private static EditorPresentation.OverlayRange overlay(int start, int end, int priority) {
        return new EditorPresentation.OverlayRange(start, end, priority, Color.BLUE, Color.WHITE,
                EditorPresentation.UnderlineStyle.WAVE, false, 1, "note");
    }

    @Test void presentationLayersTrackDeletionAndDiscardObsoleteGraphics() throws Exception {
        fx(() -> {
            var presentation = control.getPresentation();
            var buffer = skin().getViewModel().getTextBuffer();
            var tracking = overlay(2, 5, 2);
            var fixed = overlay(0, 4, 1);
            presentation.replaceLayer("tracked", true, List.of(tracking));
            presentation.replaceLayer("fixed", false, List.of(fixed));
            assertEquals(List.of(fixed, tracking), presentation.ranges(0, 5));
            assertEquals(List.of(tracking), presentation.ranges(4, 5));
            presentation.setParagraphGraphic("out", position -> null);
            assertNull(presentation.graphic(0));
            presentation.setParagraphGraphic("label", position -> new Label("Pos " + position));
            var graphic = assertInstanceOf(HBox.class, presentation.graphic(2));
            assertEquals("Pos 2", assertInstanceOf(Label.class, graphic.getChildren().getFirst()).getText());
            var revision = presentation.getRevision();
            buffer.decorate(0, 1, TextDecoration.builder().underline(true).build());
            assertEquals(revision, presentation.getRevision());
            buffer.delete(1, 2);
            assertEquals(List.of(overlay(1, 3, 2)), presentation.ranges(0, 5));
            assertNull(presentation.graphic(0));
            buffer.delete(1, 2);
            assertTrue(presentation.isEmpty());
            assertTrue(presentation.getRevision() > revision);
        });
    }

    @Test void presentationEnforcesRangeAndLayerBudgets() throws Exception {
        fx(() -> {
            assertThrows(IllegalArgumentException.class, () -> overlay(-1, 1, 0));
            assertThrows(IllegalArgumentException.class, () -> overlay(1, 1, 0));
            assertThrows(IllegalArgumentException.class, () -> new EditorPresentation.OverlayRange(0, 1, 0,
                    null, null, EditorPresentation.UnderlineStyle.NONE, false, Double.NaN, ""));
            var presentation = new EditorPresentation(() -> { });
            var range = overlay(1, 2, 1);
            assertThrows(IllegalArgumentException.class,
                    () -> presentation.replaceLayer("overflow", true, Collections.nCopies(1025, range)));
            for (int i = 0; i < 64; i++) {
                presentation.replaceLayer("layer" + i, true, List.of(range));
                presentation.setParagraphGraphic("graphic" + i, start -> null);
            }
            assertThrows(IllegalArgumentException.class,
                    () -> presentation.replaceLayer("overflow", false, List.of(range)));
            assertThrows(IllegalArgumentException.class,
                    () -> presentation.setParagraphGraphic("overflow", start -> null));
            presentation.replaceLayer("layer0", false, List.of(range));
            presentation.setParagraphGraphic("graphic0", null);
            presentation.clearLayer("layer0");
            assertEquals(63, presentation.ranges(0, 2).size());
            presentation.setParagraphGraphic("overflow", start -> null);
            assertNull(presentation.graphic(0));
        });
    }


    @Test void stylesCreatedBeforeSkinInstallationCanBeDetachedWithoutFurtherUpdates() throws Exception {
        fx(() -> {
            var next = new RichTextArea();
            var weight = new SimpleObjectProperty<FontWeight>();
            var alignment = new SimpleObjectProperty<TextAlignment>();
            var textAction = new TextDecorateAction<>(next, weight, TextDecoration::getFontWeight,
                    (builder, value) -> builder.fontWeight(value).build()) {
                private void detach() { unbind(); }
            };
            var paragraphAction = new ParagraphDecorateAction<>(next, alignment, ParagraphDecoration::getAlignment,
                    (builder, value) -> builder.alignment(value).build()) {
                private void detach() { unbind(); }
            };
            skin().dispose();
            control = next;
            ((StackPane) stage.getScene().getRoot()).getChildren().setAll(next);
            next.applyCss();
            next.layout();
            var model = skin().getViewModel();
            model.setDecorationAtCaret(TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build());
            model.setDecorationAtParagraph(ParagraphDecoration.builder().presets().alignment(TextAlignment.RIGHT).build());
            assertEquals(FontWeight.BOLD, weight.get());
            assertEquals(TextAlignment.RIGHT, alignment.get());
            textAction.detach();
            paragraphAction.detach();
            model.setDecorationAtCaret(TextDecoration.builder().presets().build());
            model.setDecorationAtParagraph(ParagraphDecoration.builder().presets().build());
            assertEquals(FontWeight.BOLD, weight.get());
            assertEquals(TextAlignment.RIGHT, alignment.get());
        });
    }

    @Test void typingStyleIsAppliedToNewCharactersWithoutChangingExistingText() throws Exception {
        openWithAction("abc");
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        runAction(actions -> actions.decorate(bold));
        fx(() -> {
            assertEquals(bold, control.getDecorationAtCaret());
            assertEquals("abc", skin().getViewModel().getTextBuffer().getText());
        });
        runAction(actions -> actions.insertText("x"));
        fx(() -> {
            var buffer = skin().getViewModel().getTextBuffer();
            assertEquals("xabc", buffer.getText());
            assertEquals(bold, buffer.getDecorationAtCaret(1));
            assertEquals(FontWeight.NORMAL, ((TextDecoration) buffer.getDecorationAtCaret(2)).getFontWeight());
        });
        runAction(ActionFactory::undo);
        fx(() -> assertEquals("abc", skin().getViewModel().getTextBuffer().getText()));
    }

    private void press(KeyCode key, boolean shift, boolean shortcut) {
        control.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key,
                shift, shortcut && !Tools.MAC, false, shortcut && Tools.MAC));
    }

    private void type(String text) {
        control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, text, "", KeyCode.UNDEFINED,
                false, false, false, false));
    }

    @Test void shortcutsFormatSelectedTextAndReplayHistory() throws Exception {
        openWithAction("abc");
        fx(() -> {
            var model = skin().getViewModel();
            var buffer = model.getTextBuffer();
            press(KeyCode.A, false, true);
            assertEquals(new Selection(0, 3), model.getSelection());
            press(KeyCode.B, false, true);
            assertEquals(FontWeight.BOLD, ((TextDecoration) buffer.getDecorationAtCaret(1)).getFontWeight());
            press(KeyCode.I, false, true);
            assertEquals(FontPosture.ITALIC, ((TextDecoration) buffer.getDecorationAtCaret(1)).getFontPosture());
            press(KeyCode.Z, false, true);
            assertEquals(FontPosture.REGULAR, ((TextDecoration) buffer.getDecorationAtCaret(1)).getFontPosture());
            press(KeyCode.Z, true, true);
            assertEquals(FontPosture.ITALIC, ((TextDecoration) buffer.getDecorationAtCaret(1)).getFontPosture());
            press(KeyCode.A, false, true);
            type("Z");
            assertEquals("Z", buffer.getText());
            assertFalse(model.getSelection().isDefined());
        });
    }

    @Test void keyboardFilteringPreservesTextForControlAndShortcutCharacters() throws Exception {
        openWithAction("abc");
        fx(() -> {
            var buffer = skin().getViewModel().getTextBuffer();
            for (String invalid : List.of("", "\u0000", KeyEvent.CHAR_UNDEFINED, "\uFFFD")) {
                type(invalid);
            }
            control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "x", "", KeyCode.UNDEFINED, false, true, false, false));
            control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "x", "", KeyCode.UNDEFINED, false, false, false, true));
            press(KeyCode.F1, false, false);
            assertEquals("abc", buffer.getText());
            type("\t");
            assertEquals("\tabc", buffer.getText());
            press(KeyCode.DELETE, false, false);
            assertEquals("\tbc", buffer.getText());
            press(KeyCode.BACK_SPACE, false, false);
            assertEquals("bc", buffer.getText());
        });
    }

    @Test void enterDispatchesAnActionUnlessShiftRequestsALineBreak() throws Exception {
        openWithAction("abc");
        fx(() -> {
            var buffer = skin().getViewModel().getTextBuffer();
            var actions = new AtomicInteger();
            control.setOnAction(event -> actions.incrementAndGet());
            press(KeyCode.ENTER, false, false);
            assertEquals(1, actions.get());
            assertEquals("abc", buffer.getText());
            press(KeyCode.ENTER, true, false);
            assertEquals(1, actions.get());
            assertEquals("\nabc", buffer.getText());
            control.setOnAction(null);
            press(KeyCode.ENTER, false, false);
            assertEquals("\n\nabc", buffer.getText());
        });
    }

    @Test void listShortcutsChangeIndentationAndRemoveMarkersBeforeText() throws Exception {
        fx(() -> {
            var model = skin().getViewModel();
            var bullets = ParagraphDecoration.GraphicType.BULLETED_LIST;
            var list = ParagraphDecoration.builder().presets().graphicType(bullets).indentationLevel(2).build();
            var text = TextDecoration.builder().presets().build();
            model.openImmediately(new Document("abc", List.of(new DecorationModel(0, 3, text, list)), 0));
            press(KeyCode.TAB, false, false);
            assertEquals(3, model.getTextBuffer().getParagraphDecorationAtCaret(0).getIndentationLevel());
            type("\t");
            assertEquals("abc", model.getTextBuffer().getText());
            press(KeyCode.TAB, true, false);
            assertEquals(2, model.getTextBuffer().getParagraphDecorationAtCaret(0).getIndentationLevel());
            press(KeyCode.BACK_SPACE, false, false);
            assertEquals(ParagraphDecoration.GraphicType.NONE,
                    model.getTextBuffer().getParagraphDecorationAtCaret(0).getGraphicType());
            assertEquals(1, model.getTextBuffer().getParagraphDecorationAtCaret(0).getIndentationLevel());
            press(KeyCode.BACK_SPACE, false, false);
            assertEquals(0, model.getTextBuffer().getParagraphDecorationAtCaret(0).getIndentationLevel());
            assertEquals("abc", model.getTextBuffer().getText());
            model.openImmediately(new Document("\n", List.of(new DecorationModel(0, 1, text, list)), 0));
            press(KeyCode.ENTER, false, false);
            assertEquals(1, model.getTextBuffer().getParagraphDecorationAtCaret(0).getIndentationLevel());
            press(KeyCode.ENTER, false, false);
            assertEquals(0, model.getTextBuffer().getParagraphDecorationAtCaret(0).getIndentationLevel());
            assertEquals("\n", model.getTextBuffer().getText());
        });
    }

    @Test void mouseContextMenuHonorsEditabilityAndSelectsAllText() throws Exception {
        openWithAction("abc");
        fx(() -> {
            var model = skin().getViewModel();
            var menu = skin().contextMenu;
            assertTrue(menu.getItems().getFirst().isDisable());
            assertInstanceOf(Menu.class, menu.getItems().getLast());
            control.setEditable(false);
            assertEquals(3, menu.getItems().size());
            try {
                control.fireEvent(new ContextMenuEvent(ContextMenuEvent.CONTEXT_MENU_REQUESTED,
                        0, 0, 10, 10, false, null));
                assertTrue(menu.isShowing());
                menu.getItems().getLast().fire();
                assertEquals(new Selection(0, 3), model.getSelection());
                assertFalse(menu.getItems().getFirst().isDisable());
            } finally {
                menu.hide();
            }
            control.setEditable(true);
            assertInstanceOf(Menu.class, menu.getItems().getLast());
        });
    }

    @Test void paragraphDisplayModesLeaveContentAndSelectionIntact() throws Exception {
        fx(() -> {
            var skin = skin();
            var model = skin.getViewModel();
            var original = model.getTextBuffer().getText();
            model.setCaretPosition(2);
            model.setSelection(new Selection(1, 2));
            control.applyCss();
            control.layout();
            skin.setTypewriterMode(true);
            skin.setFocusCurrentParagraph(true);
            assertTrue(skin.isTypewriterMode());
            assertTrue(skin.isFocusCurrentParagraph());
            var cells = control.lookupAll(".list-cell").stream().filter(RichListCell.class::isInstance)
                    .map(RichListCell.class::cast).filter(cell -> cell.getItem() != null).toList();
            assertTrue(cells.size() >= 2);
            for (var cell : cells) {
                assertEquals(cell.getItem().getStart() == 0 ? 1.0 : 0.35, cell.getOpacity());
            }
            skin.setFocusCurrentParagraph(false);
            skin.setTypewriterMode(false);
            assertTrue(cells.stream().allMatch(cell -> cell.getOpacity() == 1));
            skin.setParagraphVisibility(start -> start != 6);
            assertFalse(skin.getVisibleParagraphStarts().contains(6));
            skin.revealParagraph(6);
            assertTrue(skin.getVisibleParagraphStarts().contains(6));
            assertEquals(original, model.getTextBuffer().getText());
            assertEquals(new Selection(1, 2), model.getSelection());
            assertEquals(2, model.getCaretPosition());
        });
    }

    @Test void paragraphMeasurementsAndPromptStylesAreAccessibleBeforeScrolling() throws Exception {
        fx(() -> {
            var skin = skin();
            skin.setPromptTextFill(Color.BLUE);
            assertEquals(Color.BLUE, skin.getPromptTextFill());
            assertEquals(Color.BLUE, skin.promptTextFillProperty().getValue());
            assertEquals(0, skin.measureParagraphHeight(null, 0));
            var heights = skin.getParagraphHeights();
            assertEquals(skin.getViewModel().getParagraphList().size(), heights.size());
            assertTrue(heights.stream().allMatch(height -> height > 0));
            assertEquals(heights, skin.getParagraphHeights());
            skin.restoreTextFlowPrefWidthBinding();
        });
    }

    @Test void tableKeyboardNavigationSkipsSeparatorsAndKeepsEmptyCells() throws Exception {
        openTable();
        fx(() -> {
            var model = skin().getViewModel();
            int start = BEFORE.length();
            int second = start + TABLE.indexOf("A");
            int third = start + TABLE.indexOf("Two");
            int empty = start + TABLE.indexOf("\u200b\u200b") + 1;
            model.setCaretPosition(start);
            press(KeyCode.TAB, false, false);
            assertEquals(new Selection(second, second + 1), model.getSelection());
            press(KeyCode.TAB, true, false);
            assertEquals(new Selection(start, start + 3), model.getSelection());
            press(KeyCode.TAB, true, false);
            assertEquals(new Selection(start, start + 3), model.getSelection());
            model.clearSelection();
            model.setCaretPosition(third);
            press(KeyCode.BACK_SPACE, false, false);
            assertEquals(third, model.getCaretPosition());
            press(KeyCode.TAB, false, false);
            assertEquals(empty, model.getCaretPosition());
            assertFalse(model.getSelection().isDefined());
            type("\t");
            press(KeyCode.BACK_SPACE, false, false);
            assertEquals(empty - 1, model.getCaretPosition());
            press(KeyCode.ENTER, false, false);
            assertEquals(THIRD_WORD_END, model.getCaretPosition());
            press(KeyCode.ENTER, true, false);
            assertEquals(empty - 1, model.getCaretPosition());
            assertEquals(BEFORE + TABLE + AFTER, model.getTextBuffer().getText());
        });
    }

    @Test void tabAfterTheLastCellAddsOneUndoableRow() throws Exception {
        openTable();
        fx(() -> {
            var model = skin().getViewModel();
            model.setCaretPosition(THIRD_WORD_END + 1);
            press(KeyCode.TAB, false, false);
            var paragraph = model.getParagraphList().get(1);
            assertEquals(4, paragraph.getDecoration().getTableDecoration().getRows());
            assertEquals(BEFORE + TABLE.stripTrailing() + "\u200b\u200b\n" + AFTER, model.getTextBuffer().getText());
            press(KeyCode.Z, false, true);
            assertEquals(BEFORE + TABLE + AFTER, model.getTextBuffer().getText());
            assertEquals(3, model.getParagraphList().get(1).getDecoration().getTableDecoration().getRows());
        });
    }

    @Test void backspaceAtTheParagraphAfterATableReturnsToItsLastCell() throws Exception {
        openTable();
        fx(() -> {
            var model = skin().getViewModel();
            int after = BEFORE.length() + TABLE.length();
            model.setCaretPosition(after);
            press(KeyCode.BACK_SPACE, false, false);
            assertEquals(after - 1, model.getCaretPosition());
            assertEquals(BEFORE + TABLE + AFTER, model.getTextBuffer().getText());
            press(KeyCode.ENTER, false, false);
            assertEquals(after, model.getCaretPosition());
            assertEquals(BEFORE + TABLE + AFTER, model.getTextBuffer().getText());
        });
    }

    @Test void immediateHistoryChecksThreadEditabilityAndEmptyStacks() throws Exception {
        openWithAction("abc");
        var model = new AtomicReference<RichTextAreaViewModel>();
        fx(() -> {
            model.set(skin().getViewModel());
            assertFalse(model.get().undoImmediately());
            assertFalse(model.get().redoImmediately());
            type("Z");
            control.setEditable(false);
            assertThrows(IllegalStateException.class, model.get()::undoImmediately);
            assertThrows(IllegalStateException.class, model.get()::redoImmediately);
            assertEquals("Zabc", model.get().getTextBuffer().getText());
            control.setEditable(true);
            assertTrue(model.get().undoImmediately());
            assertEquals("abc", model.get().getTextBuffer().getText());
            assertTrue(model.get().redoImmediately());
            assertEquals("Zabc", model.get().getTextBuffer().getText());
            assertFalse(model.get().redoImmediately());
        });
        assertThrows(IllegalStateException.class, model.get()::undoImmediately);
        assertThrows(IllegalStateException.class, model.get()::redoImmediately);
        assertThrows(IllegalStateException.class, () -> model.get().openImmediately(new Document()));
    }

    @Test void promptAlignmentFollowsTheCaretOnlyInAnEmptyDocument() throws Exception {
        openWithAction("");
        fx(() -> {
            var skin = skin();
            var model = skin.getViewModel();
            control.setPromptText("Enter text");
            var prompt = assertInstanceOf(Text.class, control.lookup(".prompt"));
            assertEquals("Enter text", prompt.getText());
            for (var alignment : List.of(TextAlignment.LEFT, TextAlignment.CENTER, TextAlignment.RIGHT)) {
                model.setDecorationAtParagraph(ParagraphDecoration.builder().presets().alignment(alignment).build());
                skin.caretOriginProperty.set(new Point2D(210, 30));
                assertTrue(prompt.isVisible());
                double expected = switch (alignment) {
                    case CENTER -> 210 - prompt.prefWidth(-1) / 2;
                    case RIGHT -> 210 - prompt.prefWidth(-1);
                    default -> 210;
                };
                assertEquals(expected, prompt.getBoundsInParent().getMinX(), 0.01);
                assertEquals(30, prompt.getBoundsInParent().getMinY(), 0.01);
                skin.caretOriginProperty.set(new Point2D(-1, -1));
                assertFalse(prompt.isVisible());
            }
            skin.caretOriginProperty.set(new Point2D(210, 30));
            assertTrue(prompt.isVisible());
            type("a");
            assertFalse(prompt.isVisible());
        });
    }

    @Test void keyboardShortcutsCopyCutPasteAndUndoTheSameSelection() throws Exception {
        openWithAction("abc");
        fx(() -> {
            var model = skin().getViewModel();
            var clipboard = Clipboard.getSystemClipboard();
            try {
                press(KeyCode.A, false, true);
                press(KeyCode.C, false, true);
                assertEquals("abc", clipboard.getString());
                assertEquals("abc", model.getTextBuffer().getText());
                press(KeyCode.X, false, true);
                assertEquals("", model.getTextBuffer().getText());
                press(KeyCode.V, false, true);
                assertEquals("abc", model.getTextBuffer().getText());
                press(KeyCode.Z, false, true);
                assertEquals("", model.getTextBuffer().getText());
                press(KeyCode.Z, false, true);
                assertEquals("abc", model.getTextBuffer().getText());
                assertEquals(new Selection(0, 3), model.getSelection());
                press(KeyCode.BACK_SPACE, false, false);
                assertEquals("", model.getTextBuffer().getText());
            } finally {
                clipboard.clear();
            }
        });
    }

    @Test void horizontalNavigationAndDeletionUseInternalCharacterPositions() throws Exception {
        openWithAction("A😀B");
        fx(() -> {
            var model = skin().getViewModel();
            press(KeyCode.RIGHT, false, false);
            assertEquals(1, model.getCaretPosition());
            press(KeyCode.RIGHT, true, false);
            assertEquals(2, model.getCaretPosition());
            assertEquals(3, control.getCaretPosition());
            assertEquals(new Selection(1, 2), model.getSelection());
            press(KeyCode.LEFT, true, false);
            assertEquals(1, model.getCaretPosition());
            assertFalse(model.getSelection().isDefined());
            press(KeyCode.DELETE, false, false);
            assertEquals("AB", model.getTextBuffer().getText());
            press(KeyCode.Z, false, true);
            assertEquals("A😀B", model.getTextBuffer().getText());
            assertEquals(1, model.getCaretPosition());
        });
    }

    @Test void annotationOffsetsFollowExportedEmojiEditsThroughUndoAndRedo() throws Exception {
        openWithAction("abc");
        fx(() -> {
            var model = skin().getViewModel();
            var mark = new DocumentAttributes.Annotation("note", 1, 3, "comment", "bc", Map.of());
            var attributes = new DocumentAttributes(Map.of("owner", "writer"), List.of(mark));
            control.setDocumentAttributes(attributes);
            assertEquals(attributes, model.documentAttributesProperty().get());
            type("😀");
            assertEquals(4, model.getTextLength());
            var moved = control.getDocumentAttributes().annotations().getFirst();
            assertEquals(3, moved.start());
            assertEquals(5, moved.end());
            press(KeyCode.Z, false, true);
            assertEquals(attributes, control.getDocumentAttributes());
            press(KeyCode.Z, true, true);
            assertEquals(moved, control.getDocumentAttributes().annotations().getFirst());
            press(KeyCode.BACK_SPACE, false, false);
            assertEquals(attributes, control.getDocumentAttributes());
            assertEquals("abc", model.getTextBuffer().getText());
            press(KeyCode.Z, false, true);
            assertEquals(moved, control.getDocumentAttributes().annotations().getFirst());
            assertEquals("😀abc", model.getTextBuffer().getText());
        });
    }

    private void clickText(TextFlow flow, double x, int count, boolean shift) {
        double y = flow.getHeight() / 2;
        var scene = flow.localToScene(x, y);
        var screen = flow.localToScreen(x, y);
        flow.fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, scene.getX(), scene.getY(),
                screen.getX(), screen.getY(), MouseButton.PRIMARY, count, shift, false, false, false,
                true, false, false, false, false, true, null));
    }

    @Test void plainTextClicksSelectWordsParagraphsAndExtendFromTheOppositeEndpoint() throws Exception {
        openWithAction("alpha beta");
        fx(() -> {
            control.applyCss();
            control.layout();
            var model = skin().getViewModel();
            var flow = (TextFlow) control.lookup(".text-flow");
            var bounds = flow.getChildren().getFirst().getBoundsInParent();
            clickText(flow, bounds.getMinX() + bounds.getWidth() * 0.2, 2, false);
            assertEquals(new Selection(0, 5), model.getSelection());
            clickText(flow, bounds.getMinX() + bounds.getWidth() * 0.2, 3, false);
            assertEquals(new Selection(0, 10), model.getSelection());
            clickText(flow, bounds.getMinX(), 1, false);
            assertFalse(model.getSelection().isDefined());
            assertEquals(0, model.getCaretPosition());
            clickText(flow, bounds.getMaxX(), 1, true);
            assertEquals(new Selection(0, 10), model.getSelection());
            assertEquals(10, model.getCaretPosition());
            assertEquals("alpha beta", model.getTextBuffer().getText());
        });
    }

    @Test void keyboardWordAndLineDeletionUseThePlatformModifiers() throws Exception {
        openWithAction("one two");
        fx(() -> {
            var model = skin().getViewModel();
            model.setCaretPosition(7);
            control.applyCss();
            control.layout();
            control.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.BACK_SPACE,
                    false, false, true, false));
            assertEquals(Tools.MAC ? "one " : "one two", model.getTextBuffer().getText());
            if (!Tools.MAC) {
                press(KeyCode.BACK_SPACE, false, true);
                assertEquals("one ", model.getTextBuffer().getText());
            }
            control.layout();
            press(KeyCode.BACK_SPACE, true, true);
            assertEquals("", model.getTextBuffer().getText());
            press(KeyCode.Z, false, true);
            press(KeyCode.Z, false, true);
            assertEquals("one two", model.getTextBuffer().getText());
        });
    }

    @Test void wrappedBulletsKeepTheVisualColumnAcrossParagraphs() throws Exception {
        String item = "A long bullet item with several words ".repeat(5);
        String content = String.join("\n", item, item, item);
        int third = 2 * (item.length() + 1);
        fx(() -> {
            control.enableViewportLayout();
            var list = ParagraphDecoration.builder().presets()
                    .graphicType(ParagraphDecoration.GraphicType.BULLETED_LIST).indentationLevel(1).build();
            var run = new DecorationModel(0, content.length(), TextDecoration.builder().presets().build(), list);
            skin().getViewModel().openImmediately(new Document(content, List.of(run), third));
            control.requestFocus();
            control.applyCss();
            control.layout();
        });
        fx(() -> {
            var model = skin().getViewModel();
            model.setCaretPosition(third);
            var flow = control.lookupAll(".text-flow").stream().map(TextFlow.class::cast)
                    .filter(f -> f.getLayoutInfo().getTextLineCount() > 1).findFirst().orElseThrow();
            var layout = flow.getLayoutInfo();
            int last = layout.getTextLine(layout.getTextLineCount() - 1, false).start();
            int expected = item.length() + 1 + last;
            press(KeyCode.UP, false, false);
            assertEquals(expected, model.getCaretPosition());
            press(KeyCode.DOWN, true, false);
            assertEquals(third, model.getCaretPosition());
            assertEquals(new Selection(expected, third), model.getSelection());
            press(KeyCode.DOWN, false, false);
            assertEquals(third + layout.getTextLine(1, false).start(), model.getCaretPosition());
            press(KeyCode.UP, false, false);
            assertEquals(third, model.getCaretPosition());
        });
    }

    @Test void verticalNavigationRemembersColumnAcrossShortLinesAndResetsAfterLeft() throws Exception {
        openWithAction("abcdefghij\nx\nabcdefghij");
        fx(() -> {
            control.applyCss();
            control.layout();
            var model = skin().getViewModel();
            model.setCaretPosition(19);
            press(KeyCode.UP, false, false);
            assertEquals(12, model.getCaretPosition());
            press(KeyCode.UP, false, false);
            assertEquals(6, model.getCaretPosition());
            press(KeyCode.LEFT, false, false);
            press(KeyCode.DOWN, false, false);
            press(KeyCode.DOWN, false, false);
            assertEquals(18, model.getCaretPosition());
        });
    }

    @Test void verticalNavigationUsesCurrentGeometryAfterAnExternalCaretMove() throws Exception {
        openWithAction("abcdefghij\n\nabcdefghij");
        fx(() -> {
            control.applyCss();
            control.layout();
            var model = skin().getViewModel();
            model.setCaretPosition(7);
            press(KeyCode.DOWN, false, false);
            assertEquals(11, model.getCaretPosition());
            press(KeyCode.DOWN, false, false);
            assertEquals(19, model.getCaretPosition());
            model.setCaretPosition(14);
            press(KeyCode.UP, false, false);
            press(KeyCode.UP, false, false);
            assertEquals(2, model.getCaretPosition());
        });
    }

    @Test void verticalNavigationUsesTheRenderedPageInsteadOfTheHiddenEditor() throws Exception {
        fx(() -> {
            control.getSkin().dispose();
            var view = new DocumentView();
            control = view.getEditor();
            stage.getScene().setRoot(new StackPane(view));
            view.applyCss();
            view.layout();
            view.setPageFormat(PageFormat.builder().margins(new javafx.geometry.Insets(60)).build());
            skin().getViewModel().openImmediately(new Document("abcdefghij\nabcdefghij\nabcdefghij"));
            view.relayout();
            view.layout();
            assertNotNull(view.tileAt(16));
            control.requestFocus();
        });
        fx(() -> {
            var model = skin().getViewModel();
            model.setCaretPosition(16);
            press(KeyCode.UP, false, false);
            assertEquals(5, model.getCaretPosition());
            press(KeyCode.DOWN, false, false);
            press(KeyCode.DOWN, false, false);
            assertEquals(27, model.getCaretPosition());
        });
    }

    @Test void caretIsThickAndOutlinedForLightAndDarkBackgrounds() throws Exception {
        fx(() -> {
            control.requestFocus();
            control.applyCss();
            control.layout();
            skin().getViewModel().setCaretPosition(2);
        });
        fx(() -> {
            control.applyCss();
            var caret = control.lookupAll(".caret").stream().map(Path.class::cast)
                    .filter(path -> !path.getElements().isEmpty()).findFirst().orElseThrow();
            assertTrue(caret.getStrokeWidth() >= 2.5);
            assertEquals(1, ((Color) caret.getStroke()).getOpacity());
            assertInstanceOf(javafx.scene.effect.DropShadow.class, caret.getEffect());
            assertEquals(1, caret.getOpacity());
            for (Color background : List.of(Color.WHITE, Color.BLACK)) {
                var parameters = new javafx.scene.SnapshotParameters();
                parameters.setFill(background);
                var image = caret.snapshot(parameters, null);
                var pixels = image.getPixelReader();
                int y = (int) image.getHeight() / 2;
                double blueCoverage = 0;
                boolean lightEdge = false;
                for (int x = 0; x < image.getWidth(); x++) {
                    var color = pixels.getColor(x, y);
                    // Sum partial pixels when the caret falls between pixel centers.
                    blueCoverage += Math.max(0, color.getBlue() - color.getRed());
                    if (color.getRed() > 0.3) lightEdge = true;
                }
                assertTrue(blueCoverage >= 1.2, "Blue coverage on " + background + ": " + blueCoverage
                        + ", shape " + caret.getElements() + ", bounds " + caret.getBoundsInParent()
                        + ", image " + image.getWidth() + " x " + image.getHeight());
                assertTrue(lightEdge);
            }
        });
    }

    @Test void verticalNavigationSelectsAcrossParagraphBreaksAndStopsAtDocumentEdges() throws Exception {
        openWithAction("alpha\nbeta\nomega");
        fx(() -> {
            control.applyCss();
            control.layout();
            var model = skin().getViewModel();
            press(KeyCode.UP, false, false);
            assertEquals(0, model.getCaretPosition());
            model.setCaretPosition(5);
            press(KeyCode.DOWN, true, false);
            assertEquals(10, model.getCaretPosition());
            assertEquals(new Selection(5, 10), model.getSelection());
        });
        fx(() -> {
            var model = skin().getViewModel();
            press(KeyCode.UP, true, false);
            assertEquals(5, model.getCaretPosition());
            assertFalse(model.getSelection().isDefined());
            model.setCaretPosition(model.getTextLength());
            press(KeyCode.DOWN, false, false);
            assertEquals(model.getTextLength(), model.getCaretPosition());
        });
    }

    @Test void tableVerticalNavigationStopsAtCellEdgesBeforeLeavingTheTable() throws Exception {
        openTable();
        fx(() -> {
            var model = skin().getViewModel();
            int first = BEFORE.length();
            model.setCaretPosition(first + 1);
            press(KeyCode.UP, false, false);
            assertEquals(first, model.getCaretPosition());
            press(KeyCode.UP, false, false);
            assertEquals(first - 1, model.getCaretPosition());
            model.setCaretPosition(THIRD_WORD_END - 2);
            press(KeyCode.DOWN, false, false);
            assertEquals(THIRD_WORD_END, model.getCaretPosition());
            press(KeyCode.DOWN, false, false);
            assertEquals(first + TABLE.length(), model.getCaretPosition());
            assertEquals(BEFORE + TABLE + AFTER, model.getTextBuffer().getText());
        });
    }

    @Test void clicksOnEmptyCellsClearSelectionAndCloseTheContextMenu() throws Exception {
        openWithAction("alpha");
        fx(() -> {
            var skin = skin();
            var model = skin.getViewModel();
            var empty = new RichListCell(skin);
            var click = new MouseEvent(MouseEvent.MOUSE_PRESSED, 0, 0, 0, 0, MouseButton.PRIMARY,
                    1, false, false, false, false, true, false, false, false, false, true, null);
            model.setSelection(new Selection(0, 3));
            try {
                skin.contextMenu.show(control, 10, 10);
                assertTrue(skin.contextMenu.isShowing());
                empty.fireEvent(click);
                assertFalse(model.getSelection().isDefined());
                assertFalse(skin.contextMenu.isShowing());
                empty.fireEvent(click);
                assertEquals(5, model.getCaretPosition());
                assertEquals(5, skin.mouseDragStart);
                skin.anchorIndex = 0;
                empty.fireEvent(new MouseEvent(MouseEvent.MOUSE_RELEASED, 0, 0, 0, 0,
                        MouseButton.PRIMARY, 1, false, false, false, false, false, false, false,
                        false, false, true, null));
                assertEquals(-1, skin.anchorIndex);
                assertEquals(-1, skin.mouseDragStart);
            } finally {
                skin.contextMenu.hide();
            }
        });
    }

    @Test void dragSelectionContinuesOutsideTheListAndStopsOnRelease() throws Exception {
        openWithAction("alpha beta");
        fx(() -> {
            control.applyCss();
            control.layout();
            var skin = skin();
            var model = skin.getViewModel();
            var list = control.lookup(".paragraph-list-view");
            var flow = (TextFlow) control.lookup(".text-flow");
            var text = flow.getChildren().getFirst().getBoundsInParent();
            clickText(flow, text.getMaxX(), 1, false);
            assertEquals(10, model.getCaretPosition());
            skin.anchorIndex = 0;
            double y = list.sceneToLocal(flow.localToScene(0, flow.getHeight() / 2)).getY();
            var scene = list.localToScene(-8, y);
            var screen = list.localToScreen(-8, y);
            list.fireEvent(new MouseEvent(MouseEvent.MOUSE_DRAGGED, scene.getX(), scene.getY(),
                    screen.getX(), screen.getY(), MouseButton.PRIMARY, 1, false, false, false, false,
                    true, false, false, false, false, true, null));
            assertEquals(new Selection(0, 10), model.getSelection());
            assertEquals(0, model.getCaretPosition());
            flow.fireEvent(new MouseEvent(MouseEvent.MOUSE_RELEASED, scene.getX(), scene.getY(),
                    screen.getX(), screen.getY(), MouseButton.PRIMARY, 1, false, false, false, false,
                    false, false, false, false, false, true, null));
            assertEquals(-1, skin.anchorIndex);
            assertEquals(-1, skin.mouseDragStart);
        });
    }

    @Test void viewportReusesAFlowWhenTheNumberOfPlainTextRunsChanges() throws Exception {
        fx(() -> {
            control.enableViewportLayout();
            var tile = new ParagraphTile(skin());
            var paragraph = skin().getParagraphs().getFirst();
            try {
                tile.setParagraph(paragraph, List.of(new Text("first")), List.of(0), List.of());
                var flow = (TextFlow) tile.lookup(".text-flow");
                var left = new Text("fi");
                var right = new Text("rst");
                tile.setParagraph(paragraph, List.of(left, right), List.of(0), List.of());
                assertSame(flow, tile.lookup(".text-flow"));
                assertEquals(List.of(left, right), flow.getChildren());
                var replacement = new Text("first");
                tile.setParagraph(paragraph, List.of(replacement), List.of(0), List.of());
                assertSame(flow, tile.lookup(".text-flow"));
                assertEquals(List.of(replacement), flow.getChildren());
            } finally {
                tile.setParagraph(null, null, null, null);
            }
        });
    }

    @Test void separatedHighlightsOfTheSameColorShareOneShapeAndDisappearOnUndo() throws Exception {
        openWithAction("abcde");
        fx(() -> {
            var model = skin().getViewModel();
            var highlight = TextDecoration.builder().background("yellow").build();
            var commands = new ActionCmdFactory();
            model.setSelection(new Selection(0, 2));
            commands.decorate(highlight).apply(model);
            model.setSelection(new Selection(3, 5));
            commands.decorate(highlight).apply(model);
            model.clearSelection();
            control.applyCss();
            control.layout();
        });
        fx(() -> {
            var paths = highlightedPaths();
            assertEquals(1, paths.size());
            assertFalse(paths.getFirst().getElements().isEmpty());
            press(KeyCode.Z, false, true);
            press(KeyCode.Z, false, true);
            control.layout();
        });
        fx(() -> {
            assertTrue(highlightedPaths().isEmpty());
            assertEquals("abcde", skin().getViewModel().getTextBuffer().getText());
        });
    }

    private List<Path> highlightedPaths() {
        return control.lookupAll(".text-flow").stream()
                .flatMap(flow -> flow.getParent().getChildrenUnmodifiable().stream())
                .filter(Path.class::isInstance)
                .map(Path.class::cast)
                .filter(path -> Color.YELLOW.equals(path.getFill()))
                .toList();
    }

    @Test void doubleClickOnAnEmptyParagraphLeavesThePreviousWordUnselected() throws Exception {
        openWithAction("alpha\n\nbeta");
        fx(() -> {
            control.applyCss();
            control.layout();
            var model = skin().getViewModel();
            var empty = control.lookupAll(".list-cell").stream()
                    .filter(RichListCell.class::isInstance)
                    .map(RichListCell.class::cast)
                    .filter(cell -> cell.getItem() == model.getParagraphList().get(1))
                    .findFirst().orElseThrow();
            var flow = (TextFlow) empty.lookup(".text-flow");
            model.setSelection(new Selection(0, 5));
            clickText(flow, 0, 2, false);
            assertEquals(6, model.getCaretPosition());
            assertEquals(6, skin().mouseDragStart);
            assertFalse(model.getSelection().isDefined());
            type("x");
            assertEquals("alpha\nx\nbeta", model.getTextBuffer().getText());
        });
    }

    @Test void fullDragOverTextSelectsFromThePressedPositionUntilRelease() throws Exception {
        openWithAction("alpha beta");
        fx(() -> {
            control.applyCss();
            control.layout();
            var model = skin().getViewModel();
            var flow = (TextFlow) control.lookup(".text-flow");
            var bounds = flow.getChildren().getFirst().getBoundsInParent();
            clickText(flow, bounds.getMinX(), 1, false);
            assertEquals(0, model.getCaretPosition());
            double y = flow.getHeight() / 2;
            var scene = flow.localToScene(bounds.getMaxX(), y);
            var screen = flow.localToScreen(bounds.getMaxX(), y);
            var event = new MouseDragEvent(
                    MouseDragEvent.MOUSE_DRAG_OVER, scene.getX(), scene.getY(),
                    screen.getX(), screen.getY(), MouseButton.PRIMARY, 1, false, false, false, false,
                    true, false, false, false, false, null, flow);
            flow.fireEvent(event);
            assertFalse(model.getSelection().isDefined());
            skin().anchorIndex = 0;
            flow.fireEvent(event);
            assertEquals(new Selection(0, 10), model.getSelection());
            assertEquals(10, model.getCaretPosition());
            flow.fireEvent(new MouseEvent(MouseEvent.MOUSE_RELEASED, scene.getX(), scene.getY(),
                    screen.getX(), screen.getY(), MouseButton.PRIMARY, 1, false, false, false, false,
                    false, false, false, false, false, true, null));
            assertEquals(-1, skin().anchorIndex);
            assertEquals(new Selection(0, 10), model.getSelection());
        });
    }

    @Test void malformedStyleColorsUseReadableFallbacksInRenderingAndMeasurements() throws Exception {
        fx(() -> {
            var text = TextDecoration.builder().presets().background("not-a-color")
                    .foreground("also-not-a-color").build();
            var paragraph = ParagraphDecoration.builder().presets().build();
            var model = skin().getViewModel();
            model.openImmediately(new Document("abc", List.of(new DecorationModel(0, 3, text, paragraph)), 0));
            control.applyCss();
            control.layout();
            var flow = (TextFlow) control.lookup(".text-flow");
            assertEquals(Color.BLACK, ((Text) flow.getChildren().getFirst()).getFill());
            assertTrue(skin().measureParagraphHeight(model.getParagraphList().getFirst(), 160) > 0);
            assertEquals("abc", model.getTextBuffer().getText());
        });
    }
}
