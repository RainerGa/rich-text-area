/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea;

import com.gluonhq.richtextarea.model.*;
import com.gluonhq.richtextarea.viewmodel.ActionCmdFactory;
import java.util.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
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
}
