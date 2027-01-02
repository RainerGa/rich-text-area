/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea;

import com.gluonhq.richtextarea.model.DecorationModel;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.PageFormat;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TableDecoration;
import com.gluonhq.richtextarea.model.TextDecoration;
import com.gluonhq.richtextarea.viewmodel.RichTextAreaViewModel;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.Path;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class TableCellInteractionTest {
    private static final String BEFORE = "Before\n";
    private static final String TABLE = "wide ".repeat(11) + "word\u200bNext word\u200bwide end\u200b\u200bLower\u200bFinal\n";
    private static final String AFTER = "After";
    private static final int NEXT = BEFORE.length() + TABLE.indexOf("Next");
    private static final int EMPTY = BEFORE.length() + TABLE.indexOf("\u200bLower");
    private Stage stage;
    private RichTextArea control;
    private RichTextAreaViewModel model;

    @BeforeAll static void toolkit() throws Exception {
        var started = new CountDownLatch(1);
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            started.countDown();
        });
        assertTrue(started.await(30, TimeUnit.SECONDS));
    }

    private static void fx(Runnable action) throws Exception {
        var task = new FutureTask<Void>(action, null);
        Platform.runLater(task);
        task.get(30, TimeUnit.SECONDS);
    }

    @BeforeEach void open() throws Exception {
        fx(() -> {
            control = new RichTextArea();
            control.enableViewportLayout();
            control.setContentAreaWidth(480);
            stage = new Stage();
            stage.setScene(new Scene(new StackPane(control), 560, 500));
            stage.show();
            control.applyCss();
            control.layout();
            model = ((RichTextAreaSkin) control.getSkin()).getViewModel();
            var text = TextDecoration.builder().presets().build();
            var plain = ParagraphDecoration.builder().presets().build();
            var table = ParagraphDecoration.builder().presets().insets(4, 3, 4, 6)
                    .tableDecoration(new TableDecoration(3, 2, null, new double[]{1, 3})).build();
            model.openImmediately(new Document(BEFORE + TABLE + AFTER, List.of(
                    new DecorationModel(0, BEFORE.length(), text, plain),
                    new DecorationModel(BEFORE.length(), TABLE.length(), text, table),
                    new DecorationModel(BEFORE.length() + TABLE.length(), AFTER.length(), text, plain)), BEFORE.length()));
            control.requestFocus();
            control.applyCss();
            control.layout();
        });
    }

    @AfterEach void close() throws Exception {
        fx(() -> {
            if (stage != null) stage.close();
            if (control != null && control.getSkin() != null) control.getSkin().dispose();
        });
    }

    private TextFlow flow(int row, int column) {
        return flow((GridPane) control.lookup(".table"), row, column);
    }

    private static TextFlow flow(GridPane grid, int row, int column) {
        var cell = grid.getChildren().stream().filter(node -> Integer.valueOf(row).equals(GridPane.getRowIndex(node))
                && Integer.valueOf(column).equals(GridPane.getColumnIndex(node))).findFirst().orElseThrow();
        return (TextFlow) cell.lookup(".text-flow");
    }

    private void click(int row, int column, MouseButton button, int count) {
        TextFlow flow = flow(row, column);
        var first = flow.getLayoutInfo().caretInfoAt(0, true).getSegmentAt(0);
        double x = first.getMinX() + 0.25;
        double y = first.getMinY() + first.getHeight() / 2;
        var scene = flow.localToScene(x, y);
        var screen = flow.localToScreen(x, y);
        flow.fireEvent(new MouseEvent(MouseEvent.MOUSE_PRESSED, scene.getX(), scene.getY(),
                screen.getX(), screen.getY(), button, count, false, false, false, false,
                button == MouseButton.PRIMARY, false, button == MouseButton.SECONDARY, false, false, true, null));
    }

    private void press(KeyCode key) throws Exception {
        fx(() -> control.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key,
                false, false, false, false)));
    }

    @Test void doubleClickSelectsOnlyTheWordUnderThePointerAndNothingInAnEmptyCell() throws Exception {
        fx(() -> click(0, 1, MouseButton.PRIMARY, 2));
        fx(() -> {
            assertEquals(new Selection(NEXT, NEXT + 4), model.getSelection());
            var highlighted = control.lookupAll(".table .selection").stream()
                    .filter(node -> node instanceof Path path && !path.getElements().isEmpty()).toList();
            assertEquals(List.of(flow(0, 1).getParent().lookup(".selection")), highlighted);
            click(1, 1, MouseButton.PRIMARY, 2);
            assertEquals(EMPTY, model.getCaretPosition());
            assertFalse(model.getSelection().isDefined());
        });
    }

    @Test void rightClickPreservesASelectionInsideItAndTargetsTheClickedCellOutsideIt() throws Exception {
        fx(() -> {
            click(0, 1, MouseButton.PRIMARY, 2);
            click(0, 1, MouseButton.SECONDARY, 1);
            assertEquals(new Selection(NEXT, NEXT + 4), model.getSelection());
            click(1, 1, MouseButton.SECONDARY, 1);
            assertEquals(EMPTY, model.getCaretPosition());
            assertFalse(model.getSelection().isDefined());
        });
    }

    @Test void tripleClickReplacementRetainsCellAndParagraphDelimiters() throws Exception {
        fx(() -> {
            click(0, 1, MouseButton.PRIMARY, 3);
            assertEquals(new Selection(NEXT, NEXT + "Next word".length()), model.getSelection());
            click(2, 1, MouseButton.PRIMARY, 3);
            assertEquals(BEFORE.length() + TABLE.length() - 1, model.getSelection().getEnd());
            control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "x", "", KeyCode.UNDEFINED,
                    false, false, false, false));
            assertEquals(BEFORE + TABLE.replace("Final", "x") + AFTER, model.getTextBuffer().getText());
        });
    }

    @Test void textAndCaretFitTheConfiguredColumnEvenWithCellInsets() throws Exception {
        fx(() -> click(0, 0, MouseButton.PRIMARY, 1));
        fx(() -> {
            TextFlow flow = flow(0, 0);
            var cell = flow.getParent();
            assertEquals(120, cell.getLayoutBounds().getWidth(), 1);
            assertEquals(360, flow(0, 1).getParent().getLayoutBounds().getWidth(), 1);
            assertTrue(flow.getBoundsInParent().getMaxX() <= cell.getLayoutBounds().getWidth());
            assertTrue(flow.getBoundsInParent().getMaxY() <= cell.getLayoutBounds().getHeight() + 1);
            var caret = (Path) cell.lookup(".caret");
            var expected = new Path(flow.getCaretShape(0, true)).getLayoutBounds();
            // Compare the insertion point independently of the stroke and its halo.
            var actual = caret.getLayoutBounds();
            assertEquals(expected.getCenterX() + flow.getLayoutX(), actual.getCenterX() + caret.getLayoutX(), 0.1);
            assertEquals(expected.getCenterY() + flow.getLayoutY(), actual.getCenterY() + caret.getLayoutY(), 0.1);
        });
    }

    @Test void typingInRebuiltCellUsesTheActualWrappedLineForTheCaret() throws Exception {
        fx(() -> {
            click(0, 0, MouseButton.PRIMARY, 1);
            model.setCaretPosition(BEFORE.length() + 8);
        });
        for (int i = 1; i <= 4; i++) {
            int offset = 8 + i;
            fx(() -> control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "x", "", KeyCode.UNDEFINED,
                    false, false, false, false)));
            fx(() -> {
                control.layout();
                assertEquals(BEFORE.length() + offset, model.getCaretPosition());
                TextFlow flow = flow(0, 0);
                var caret = (Path) flow.getParent().lookup(".caret");
                var expected = new Path(flow.getCaretShape(offset, true)).getLayoutBounds();
                assertEquals(expected.getCenterY() + flow.getLayoutY(),
                        caret.getLayoutBounds().getCenterY() + caret.getLayoutY(), 0.1);
            });
        }
    }

    @Test void aWidthChangeRepositionsTheExistingCaretAfterWrapping() throws Exception {
        fx(() -> model.setCaretPosition(NEXT + 8));
        fx(() -> {
            TextFlow flow = flow(0, 1);
            flow.setPrefWidth(42);
            flow.resize(42, flow.prefHeight(42));
        });
        fx(() -> {
            TextFlow flow = flow(0, 1);
            var caret = (Path) flow.getParent().lookup(".caret");
            var expected = new Path(flow.getCaretShape(8, true)).getLayoutBounds();
            assertTrue(expected.getMinY() > 0);
            assertEquals(expected.getCenterY() + flow.getLayoutY(),
                    caret.getLayoutBounds().getCenterY() + caret.getLayoutY(), 0.1);
        });
    }

    @Test void arrowsVisitWrappedLinesBeforeMovingToAnotherRowInTheSameColumn() throws Exception {
        fx(() -> model.setCaretPosition(BEFORE.length() + 1));
        press(KeyCode.DOWN);
        fx(() -> {
            var lines = flow(0, 0).getLayoutInfo().getTextLines(false);
            assertTrue(lines.size() > 2);
            assertEquals(BEFORE.length() + lines.get(1).start() + 1, model.getCaretPosition());
        });
        press(KeyCode.UP);
        fx(() -> {
            assertEquals(BEFORE.length() + 1, model.getCaretPosition());
            click(1, 0, MouseButton.PRIMARY, 1);
        });
        press(KeyCode.UP);
        fx(() -> {
            var last = flow(0, 0).getLayoutInfo().getTextLines(false).getLast();
            assertEquals(BEFORE.length() + last.start(), model.getCaretPosition());
        });
        press(KeyCode.DOWN);
        fx(() -> assertEquals(BEFORE.length() + TABLE.indexOf("wide end"), model.getCaretPosition()));
    }

    @Test void pageViewShowsTheWholeGridAndHandlesTabOnlyOnce() throws Exception {
        fx(() -> {
            var root = (StackPane) stage.getScene().getRoot();
            root.getChildren().clear();
            var view = new DocumentView();
            view.setPageFormat(PageFormat.builder().build());
            view.setEditor(control);
            root.getChildren().add(view);
            view.relayout();
            root.applyCss();
            root.layout();
            control.requestFocus();
        });
        fx(() -> {
            var view = (DocumentView) control.getParent();
            var tile = view.tableTile(model.getParagraphWithCaret().orElseThrow());
            assertNotNull(tile);
            var grid = (GridPane) tile.lookup(".table");
            assertEquals(6, grid.lookupAll(".text-flow").size());
            assertTrue(grid.isGridLinesVisible());
            assertEquals("Next word\u200b", ((Text) flow(grid, 0, 1).getChildren().getFirst()).getText());
            assertTrue(((Text) flow(grid, 2, 1).getChildren().getFirst()).getText().startsWith("Final"));
            var after = tile.getParent().getChildrenUnmodifiable().getLast();
            assertTrue(tile.getLayoutY() + grid.getHeight() <= after.getLayoutY() + 1);
            model.setCaretPosition(BEFORE.length() + 1);
        });
        press(KeyCode.DOWN);
        fx(() -> {
            var view = (DocumentView) control.getParent();
            var tile = view.tableTile(model.getParagraphWithCaret().orElseThrow());
            var flow = flow((GridPane) tile.lookup(".table"), 0, 0);
            int nextLine = flow.getLayoutInfo().getTextLine(1, false).start();
            assertEquals(BEFORE.length() + nextLine + 1, model.getCaretPosition());
        });
        press(KeyCode.TAB);
        fx(() -> {
            control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "\t", "", KeyCode.UNDEFINED,
                    false, false, false, false));
            assertEquals(new Selection(NEXT, NEXT + "Next word".length()), model.getSelection());
            assertEquals(BEFORE + TABLE + AFTER, model.getTextBuffer().getText());
            control.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, "x", "", KeyCode.UNDEFINED,
                    false, false, false, false));
            assertEquals(BEFORE + TABLE.replace("Next word", "x") + AFTER, model.getTextBuffer().getText());
        });
    }
}
