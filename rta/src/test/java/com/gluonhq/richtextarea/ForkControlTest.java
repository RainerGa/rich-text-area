/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea;

import com.gluonhq.richtextarea.model.*;
import com.gluonhq.richtextarea.viewmodel.ActionCmdFactory;
import java.util.*;
import java.util.concurrent.*;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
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
    private void freshHeights() {
        for (var paragraph : skin().getParagraphs()) {
            double cached = skin().measureParagraphHeight(paragraph, 0);
            skin().measureParagraphHeight(paragraph, 180);
            assertEquals(cached, skin().measureParagraphHeight(paragraph, 0), .01);
        }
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
