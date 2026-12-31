/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea;

import com.gluonhq.richtextarea.model.DecorationModel;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.HeaderFooter;
import com.gluonhq.richtextarea.model.ImageDecoration;
import com.gluonhq.richtextarea.model.PageFormat;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TextDecoration;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.image.ImageView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.QuadCurveTo;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ForkVisualTest {
    private Stage stage;
    private RichTextArea editor;
    private RichTextAreaSkin skin;
    private final List<RichTextArea> controls = new ArrayList<>();

    @BeforeAll
    static void startToolkit() {
        Platform.startup(() -> Platform.setImplicitExit(false));
    }

    @AfterAll
    static void stopToolkit() {
        Platform.exit();
    }

    private static void fx(Runnable runnable) throws Exception {
        var task = new FutureTask<Void>(runnable, null);
        Platform.runLater(task);
        task.get(30, TimeUnit.SECONDS);
    }

    @BeforeEach
    void open() throws Exception {
        fx(() -> {
            stage = new Stage();
            editor = new RichTextArea();
            controls.add(editor);
            stage.setScene(new Scene(new StackPane(editor), 800, 600));
            stage.show();
            layout();
            skin = (RichTextAreaSkin) editor.getSkin();
        });
    }

    @AfterEach
    void close() throws Exception {
        fx(() -> {
            stage.close();
            for (var control : controls) {
                if (control.getSkin() != null) control.getSkin().dispose();
            }
        });
    }

    private void layout() {
        stage.getScene().getRoot().applyCss();
        stage.getScene().getRoot().layout();
    }

    private void show(Document document) {
        skin.getViewModel().openImmediately(document);
        layout();
    }

    private List<Text> textNodes() {
        return stage.getScene().getRoot().lookupAll("*").stream().filter(Text.class::isInstance)
                .map(Text.class::cast).toList();
    }

    @Test
    void headersRespectPageParityAndRefreshOnZoomOrPageChange() throws Exception {
        fx(() -> {
            var page = new PageView();
            var format = PageFormat.builder().margins(new Insets(60, 35, 40, 25)).build();
            page.setPageFormat(format);
            page.setPageNumber(1);
            page.setTotalPages(3);
            stage.getScene().setRoot(new StackPane(page));
            var sections = List.of(
                    HeaderFooter.builder().content("all").build(),
                    HeaderFooter.builder().content("first").scope(HeaderFooter.Scope.FIRST_PAGE).build(),
                    HeaderFooter.builder().content("left").scope(HeaderFooter.Scope.LEFT_PAGES).build(),
                    HeaderFooter.builder().content("right").scope(HeaderFooter.Scope.RIGHT_PAGES).build(),
                    HeaderFooter.builder().content("footer").type(HeaderFooter.Type.FOOTER).build());
            page.renderHeadersFooters(sections, 1);
            layout();
            assertEquals(format.getWidth(), page.getPageWidth());
            assertEquals(format.getHeight(), page.getPageHeight());
            assertEquals(format.getContentHeight(), page.getContentHeight());
            assertEquals(format.getContentWidth(), page.getContentWidth());
            assertEquals(format.getMargins(), page.getMargins());
            assertEquals(3, page.getTotalPages());
            assertTrue(page.containsPoint(new Point2D(page.getPageBounds().getCenterX(), page.getPageBounds().getCenterY())));
            assertFalse(page.containsPoint(new Point2D(-10, -10)));
            assertTrue(page.getContentAreaBounds().getWidth() > 0);
            var first = textNodes().stream().map(Text::getText).toList();
            assertTrue(first.containsAll(List.of("all", "first", "right", "footer")));
            assertFalse(first.contains("left"));
            page.renderHeadersFooters(sections, 1);
            assertEquals(first, textNodes().stream().map(Text::getText).toList());
            page.setPageNumber(2);
            page.setZoom(1.5);
            page.renderHeadersFooters(sections, 1.5);
            layout();
            var second = textNodes().stream().map(Text::getText).toList();
            assertTrue(second.containsAll(List.of("all", "left", "footer")));
            assertFalse(second.contains("first"));
            assertFalse(second.contains("right"));
            assertEquals(15, textNodes().stream().filter(t -> t.getText().equals("left")).findFirst().orElseThrow().getFont().getSize());
            page.renderHeadersFooters(null, 1.5);
            assertFalse(textNodes().stream().anyMatch(t -> t.getText().equals("left")));
        });
    }

    @Test
    void pagePropertiesAndCanvasClicksFollowTheActiveDocument() throws Exception {
        var panel = new DocumentView[1];
        fx(() -> {
            var view = new DocumentView();
            panel[0] = view;
            controls.add(view.getEditor());
            view.setEditor(editor);
            stage.getScene().setRoot(new StackPane(view));
            layout();
            view.setPageFormat(PageFormat.builder().margins(new Insets(60)).build());
            var document = new Document("first\nsecond");
            view.documentProperty().set(document);
            view.getViewModel().openImmediately(document);
            assertSame(document, view.documentProperty().get());
            assertSame(view.getPageFormat(), view.pageFormatProperty().get());
            assertEquals(view.getHeadersFooters(), view.headersFootersProperty().get());
            assertEquals(view.getZoom(), view.zoomProperty().get());
            assertEquals(view.getPageGap(), view.pageGapProperty().get());
        });
        fx(() -> {
            var view = panel[0];
            view.relayout();
            layout();
            assertEquals(view.getPageCount(), view.totalPagesProperty().get());
            var page = view.getPages().getFirst();
            assertEquals(page.getPageFormat(), page.pageFormatProperty().get());
            assertEquals(page.getPageNumber(), page.pageNumberProperty().get());
            assertEquals(page.getTotalPages(), page.totalPagesProperty().get());
            assertEquals(page.getZoom(), page.zoomProperty().get());
            assertTrue(page.getFooterAreaBounds().getWidth() >= 0);
            assertNotEquals(page, editor);
            var model = view.getViewModel();
            model.setCaretPosition(0);
            var canvas = page.getParent();
            canvas.fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 1, 1, 1, 1, MouseButton.PRIMARY, 1,
                    false, false, false, false, true, false, false, false, false, true, null));
            assertEquals(model.getTextLength(), model.getCaretPosition());
            assertTrue(editor.isFocused());
            for (String invalid : List.of("", "\u0000", javafx.scene.input.KeyEvent.CHAR_UNDEFINED, "\uFFFD")) {
                editor.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_TYPED,
                        invalid, "", javafx.scene.input.KeyCode.UNDEFINED, false, false, false, false));
            }
            assertEquals("first\nsecond", model.getTextBuffer().getText());
            assertEquals(model.getTextLength(), model.getCaretPosition());
        });
        fx(() -> {
            var model = panel[0].getViewModel();
            assertEquals(model.getTextLength(), model.getCaretPosition());
            editor.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_TYPED,
                    "!", "", javafx.scene.input.KeyCode.UNDEFINED, false, false, false, false));
        });
        fx(() -> {
            var model = panel[0].getViewModel();
            assertEquals("first\nsecond!", model.getTextBuffer().getText());
            editor.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,
                    "", "", javafx.scene.input.KeyCode.LEFT, false, false, false, false));
            assertEquals("first\nsecond".length(), model.getCaretPosition());
        });
    }

    @Test
    void editorReplacementRebindsPageLayoutAndIgnoresDetachedContent() throws Exception {
        var view = new DocumentView[1];
        fx(() -> {
            view[0] = new DocumentView();
            var panel = view[0];
            controls.add(panel.getEditor());
            stage.getScene().setRoot(new StackPane(panel));
            layout();
            panel.setEditor(panel.getEditor());
            panel.setEditor(null);
            assertNotNull(panel.getEditor());
            controls.add(panel.getEditor());
            panel.setEditor(editor);
            assertSame(editor, panel.getEditor());
            panel.setZoom(0);
            assertEquals(0.1, panel.getZoom());
            panel.setZoom(6);
            assertEquals(5, panel.getZoom());
            panel.setZoom(1.25);
            panel.setPageGap(-1);
            assertEquals(0, panel.getPageGap());
            panel.setPageGap(20);
            var format = PageFormat.builder().margins(new Insets(60)).build();
            panel.setPageFormat(format);
            assertSame(format, editor.getPageFormat());
            panel.setHeadersFooters(List.of(HeaderFooter.builder().content("Title").build()));
            assertEquals("Title", panel.getHeadersFooters().getFirst().getContent());
            panel.setHeadersFooters(null);
            assertTrue(panel.getHeadersFooters().isEmpty());
            var document = new Document("Long wrapped line ".repeat(120) + "\n\nLast paragraph");
            panel.setDocument(document);
            assertSame(document, panel.getDocument());
        });
        fx(() -> {
            var panel = view[0];
            panel.relayout();
            layout();
            assertTrue(panel.getPageCount() >= 1);
            assertNotNull(panel.getViewModel());
            assertEquals(-1, panel.hitTest(new Point2D(-1, -1)));
            var first = panel.getPages().getFirst();
            assertNotNull(panel.getPageAtPoint(new Point2D(first.getLayoutX() + 10, first.getLayoutY() + 10)));
            var tile = panel.getTileNodes(first).getFirst();
            var point = tile.localToScene(5, 5);
            var canvas = first.getParent();
            panel.hitTest(canvas.sceneToLocal(point));
            panel.setEditor(null);
            assertNotSame(skin.getViewModel(), panel.getViewModel());
            controls.add(panel.getEditor());
        });
    }

    @Test
    void numberedGraphicsRestartAtNewStartNumbersAndAdditionalGraphicsCompose() throws Exception {
        fx(() -> {
            var text = TextDecoration.builder().presets().build();
            var numbered = ParagraphDecoration.builder().presets()
                    .indentationLevel(1).graphicType(ParagraphDecoration.GraphicType.NUMBERED_LIST).startNumber(4).build();
            var restart = ParagraphDecoration.builder().presets()
                    .indentationLevel(1).graphicType(ParagraphDecoration.GraphicType.NUMBERED_LIST).startNumber(7).build();
            var plain = ParagraphDecoration.builder().presets().build();
            editor.setParagraphGraphicFactory((level, type) -> level == 0 ? null : new Label("#."));
            show(new Document("a\nb\nc\nd\ne", List.of(
                    new DecorationModel(0, 2, text, numbered), new DecorationModel(2, 2, text, numbered),
                    new DecorationModel(4, 2, text, restart), new DecorationModel(6, 2, text, plain),
                    new DecorationModel(8, 1, text, numbered)), 0));
            var labels = editor.lookupAll(".label").stream().filter(Label.class::isInstance)
                    .map(Label.class::cast).map(Label::getText).toList();
            assertTrue(labels.containsAll(List.of("4.", "5.", "7.")),
                    () -> labels + " " + skin.getParagraphs());
            editor.setParagraphGraphicFactory((level, type) -> level == 0 ? null : new Text("#)"));
            editor.getPresentation().setParagraphGraphic("test", start -> start == 0 ? new Label("extra") : null);
            show(new Document("a\nb", List.of(new DecorationModel(0, 2, text, numbered),
                    new DecorationModel(2, 1, text, numbered)), 0));
            assertTrue(editor.lookupAll(".label").stream().filter(Label.class::isInstance)
                    .map(Label.class::cast).anyMatch(label -> "extra".equals(label.getText())));
            assertTrue(textNodes().stream().anyMatch(t -> t.getText().equals("5)")),
                    () -> textNodes().stream().map(Text::getText).toList().toString());
        });
    }

    @Test
    void overlaysRenderBackgroundsAndDistinctUnderlineShapesWithoutEditingDocument() throws Exception {
        fx(() -> {
            var ranges = new ArrayList<EditorPresentation.OverlayRange>();
            int start = 0;
            for (var style : EditorPresentation.UnderlineStyle.values()) {
                ranges.add(new EditorPresentation.OverlayRange(start, start + 3, 0,
                        Color.DARKRED, Color.YELLOW, style, false, 0.75, "tip"));
                start += 3;
            }
            editor.getPresentation().replaceLayer("test", false, ranges);
            show(new Document("abcdefghijklmnop"));
        });
        fx(() -> {
            var paths = editor.lookupAll("*").stream().filter(javafx.scene.shape.Path.class::isInstance)
                    .map(javafx.scene.shape.Path.class::cast).toList();
            assertTrue(paths.stream().anyMatch(path -> Color.YELLOW.equals(path.getFill())));
            assertTrue(paths.stream().anyMatch(path -> !path.getStrokeDashArray().isEmpty()));
            assertTrue(paths.stream().flatMap(path -> path.getElements().stream()).anyMatch(QuadCurveTo.class::isInstance));
            assertEquals("abcdefghijklmnop", skin.getViewModel().getTextBuffer().getText());
            editor.getPresentation().clearLayer("test");
            layout();
        });
    }

    private static void click(Node node, MouseButton button) {
        node.fireEvent(new MouseEvent(MouseEvent.MOUSE_CLICKED, 1, 1, 1, 1, button, 1,
                false, false, false, false, false, false, false, false, false, true, null));
    }

    @Test
    void linksAndLocalImagesUseTheirOwnCallbacksAndImageDimensions(@TempDir Path temp) throws Exception {
        var imageFile = temp.resolve("pixel.png");
        Files.write(imageFile, java.util.Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="));
        var url = imageFile.toUri().toString();
        var loaded = new CompletableFuture<Void>();
        fx(() -> {
            var image = skin.loadImage(url);
            assertSame(image, skin.loadImage(url));
            if (image.getProgress() == 1) loaded.complete(null);
            image.progressProperty().addListener((o, old, progress) -> {
                if (progress.doubleValue() == 1) loaded.complete(null);
            });
        });
        loaded.get(15, TimeUnit.SECONDS);
        fx(() -> {
            assertFalse(skin.loadImage(url).isError());
            var callbacks = new ArrayList<String>();
            editor.setLinkCallbackFactory(node -> callbacks::add);
            var text = TextDecoration.builder().presets().url("https://example.org/text").build();
            var paragraph = ParagraphDecoration.builder().presets().build();
            var image = new ImageDecoration(url, 48, 24, "https://example.org/image");
            show(new Document("link" + url + url, List.of(
                    new DecorationModel(0, 4, text, paragraph),
                    new DecorationModel(4, url.length(), image, paragraph),
                    new DecorationModel(4 + url.length(), url.length(), new ImageDecoration(url), paragraph)), 0));
            var link = textNodes().stream().filter(node -> "link".equals(node.getText())).findFirst().orElseThrow();
            assertTrue(link.isUnderline());
            click(link, MouseButton.SECONDARY);
            assertTrue(callbacks.isEmpty());
            click(link, MouseButton.PRIMARY);
            var images = editor.lookupAll("*").stream().filter(ImageView.class::isInstance)
                    .map(ImageView.class::cast).filter(node -> url.equals(node.getProperties().get("rta.object"))).toList();
            assertEquals(2, images.size());
            var sized = images.stream().filter(node -> node.getFitWidth() == 48).findFirst().orElseThrow();
            assertEquals(24, sized.getFitHeight());
            click(sized, MouseButton.PRIMARY);
            assertEquals(List.of("https://example.org/text", "https://example.org/image"), callbacks);
            var automatic = images.stream().filter(node -> node != sized).findFirst().orElseThrow();
            assertTrue(automatic.isPreserveRatio());
            assertTrue(automatic.getFitWidth() > 0 && automatic.getFitWidth() <= 200);
            skin.measureParagraphHeight(skin.getParagraphs().getFirst(), 160);
        });
    }

    @Test
    void dragLifecycleResetsTheInsertionMarkerOnExitAndCompletion() throws Exception {
        fx(() -> {
            for (var type : List.of(DragEvent.DRAG_EXITED, DragEvent.DRAG_DONE)) {
                editor.fireEvent(new DragEvent(DragEvent.DRAG_ENTERED, null, 0, 0, 0, 0, null, null, null, null));
                assertEquals(1, skin.dragAndDropStart);
                editor.fireEvent(new DragEvent(type, null, 0, 0, 0, 0, null, null, null, null));
                assertEquals(-1, skin.dragAndDropStart);
            }
        });
    }

    @Test
    void pageLayoutWrapsLongParagraphsAndKeepsTheTableOnOnePage() throws Exception {
        fx(() -> {
            var panel = new DocumentView();
            controls.add(panel.getEditor());
            stage.getScene().setRoot(new StackPane(panel));
            layout();
            panel.setPageFormat(PageFormat.builder().margins(new Insets(72)).build());
            var plain = ParagraphDecoration.builder().presets().build();
            var text = TextDecoration.builder().presets().build();
            var table = ParagraphDecoration.builder().presets()
                    .tableDecoration(new com.gluonhq.richtextarea.model.TableDecoration(1, 2)).build();
            var prefix = "Long wrapped line ".repeat(450) + "\n";
            var cells = "AlphaBeta\u200bValue\n";
            var document = new Document(prefix + cells + "End", List.of(
                    new DecorationModel(0, prefix.length(), text, plain),
                    new DecorationModel(prefix.length(), cells.length(), text, table),
                    new DecorationModel(prefix.length() + cells.length(), 3, text, plain)), 0);
            var model = panel.getViewModel();
            model.openImmediately(document);
            panel.relayout();
            layout();
            assertTrue(panel.getPageCount() >= 2);
            var paragraph = model.getParagraphList().get(1);
            assertTrue(paragraph.getDecoration().hasTableDecoration());
            model.setCaretPosition(prefix.length() + 5);
            panel.getScrollPane().setVvalue(1);
            layout();
            assertNotNull(panel.tableTile(paragraph));
            assertEquals(1, panel.getPages().stream().flatMap(page -> panel.getTileNodes(page).stream())
                    .filter(ParagraphTile.class::isInstance).map(ParagraphTile.class::cast)
                    .filter(tile -> tile.getRangeStart() == prefix.length()).count());
            panel.getEditor().requestFocus();
            assertTrue(panel.getEditor().isFocused());
            panel.getEditor().fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_TYPED,
                    " ", "", javafx.scene.input.KeyCode.UNDEFINED, false, false, false, false));
            assertTrue(model.getTextBuffer().getText().contains("Alpha Beta\u200bValue"));
            panel.relayout();
            layout();
            assertNotNull(panel.tableTile(model.getParagraphList().get(1)));
            var canvas = panel.getPages().getFirst().getParent();
            canvas.fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, 1, 1, 1, 1, MouseButton.PRIMARY, 1,
                    false, false, false, false, true, false, false, false, false, true, null));
            assertEquals(model.getTextLength(), model.getCaretPosition());
        });
    }
}
