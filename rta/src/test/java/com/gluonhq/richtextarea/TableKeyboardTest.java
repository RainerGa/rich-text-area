/*
 * Copyright (C) 2026 Rainer Garbotz
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.gluonhq.richtextarea;

import com.gluonhq.richtextarea.model.DecorationModel;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TableDecoration;
import com.gluonhq.richtextarea.model.TextDecoration;
import com.gluonhq.richtextarea.viewmodel.ActionCmdFactory;
import com.gluonhq.richtextarea.viewmodel.RichTextAreaViewModel;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class TableKeyboardTest {

    private static final ActionCmdFactory ACTIONS = new ActionCmdFactory();
    private Stage stage;
    private RichTextArea editor;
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

    @BeforeEach void setup() throws Exception {
        fx(() -> {
            editor = new RichTextArea();
            stage = new Stage();
            stage.setScene(new Scene(new StackPane(editor), 520, 360));
            stage.show();
            editor.applyCss();
            editor.layout();
            model = ((RichTextAreaSkin) editor.getSkin()).getViewModel();
        });
    }

    @AfterEach void close() throws Exception {
        fx(() -> {
            if (stage != null) stage.close();
            if (editor != null && editor.getSkin() != null) editor.getSkin().dispose();
        });
    }

    private void open(String before, String cells, String after, int columns) {
        var text = TextDecoration.builder().presets().build();
        var plain = ParagraphDecoration.builder().presets().build();
        var table = ParagraphDecoration.builder().presets().tableDecoration(new TableDecoration(1, columns)).build();
        var runs = new ArrayList<DecorationModel>();
        if (!before.isEmpty()) runs.add(new DecorationModel(0, before.length(), text, plain));
        runs.add(new DecorationModel(before.length(), cells.length(), text, table));
        if (!after.isEmpty()) runs.add(new DecorationModel(before.length() + cells.length(), after.length(), text, plain));
        model.openImmediately(new Document(before + cells.replace('|', '\u200b') + after, runs, before.length()));
        editor.applyCss();
        editor.layout();
    }

    private void press(KeyCode key, boolean shift, boolean ctrl) {
        editor.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key, shift, ctrl, false, false));
    }

    private void press(KeyCode key) {
        press(key, false, false);
    }

    private void type(String text) {
        editor.fireEvent(new KeyEvent(KeyEvent.KEY_TYPED, text, "", KeyCode.UNDEFINED, false, false, false, false));
    }

    private String text() {
        return model.getTextBuffer().getText().replace('\u200b', '|');
    }

    private int rows() {
        var style = model.getParagraphWithCaret().orElseThrow().getDecoration();
        assertTrue(style.hasTableDecoration());
        return style.getTableDecoration().getRows();
    }

    @Test void tabVisitsEmptyAndFinalCellsThenAddsExactlyOneUndoableRow() throws Exception {
        fx(() -> {
            open("P\n", "a||last", "", 3);
            press(KeyCode.TAB, true, false);
            assertEquals(2, model.getCaretPosition());
            press(KeyCode.TAB);
            type("\t");
            assertEquals(4, model.getCaretPosition());
            assertFalse(model.getSelection().isDefined());
            press(KeyCode.TAB);
            var selected = new Selection(5, 9);
            assertEquals(selected, model.getSelection());
            press(KeyCode.TAB);
            type("\t");
            assertEquals("P\na||last|||", text());
            assertEquals(10, model.getCaretPosition());
            assertEquals(2, rows());
            assertEquals(1, model.getUndoStackSize());
            ACTIONS.undo().apply(model);
            assertEquals("P\na||last", text());
            assertEquals(selected, model.getSelection());
            assertEquals(1, rows());
            ACTIONS.redo().apply(model);
            type("b");
            assertEquals("P\na||last|b||", text());
        });
    }

    @Test void backspaceAfterTabDeletesOnlySelectedContents() throws Exception {
        fx(() -> {
            open("", "abc|xyz\n", "End", 2);
            press(KeyCode.TAB);
            press(KeyCode.BACK_SPACE);
            assertEquals("abc|\nEnd", text());
            ACTIONS.undo().apply(model);
            assertEquals(new Selection(4, 7), model.getSelection());
            type("q");
            assertEquals("abc|q\nEnd", text());
            ACTIONS.undo().apply(model);
            assertEquals("abc|xyz\nEnd", text());
        });
    }

    @Test void noDeleteOrWordEraseCanMergeCellsOrAdjacentParagraphs() throws Exception {
        fx(() -> {
            open("P\n", "ab||cd\n", "Z", 3);
            for (int position : new int[]{1, 4, 5, 8}) {
                model.setCaretPosition(position);
                press(KeyCode.DELETE);
                model.setCaretPosition(position + 1);
                press(KeyCode.BACK_SPACE, false, true);
            }
            assertEquals("P\nab||cd\nZ", text());
            assertEquals(0, model.getUndoStackSize());
            model.setCaretPosition(8);
            press(KeyCode.BACK_SPACE, false, true);
            assertEquals("P\nab||\nZ", text());
        });
    }

    @Test void multiCellDeletionAndPasteUseInternalPositionsAndOneUndoStep() throws Exception {
        fx(() -> {
            open("", "a😀|b||c\n", "End", 4);
            var selection = new Selection(1, 8);
            model.setSelection(selection);
            press(KeyCode.DELETE);
            assertEquals("a|||\nEnd", text());
            ACTIONS.undo().apply(model);
            assertEquals("a😀|b||c\nEnd", text());
            assertEquals(selection, model.getSelection());
            model.pasteText("1\r\n2\u200b3");
            assertEquals("a1 2 3|||\nEnd", text());
            ACTIONS.undo().apply(model);
            assertEquals("a😀|b||c\nEnd", text());
        });
    }

    @Test void clearingFinalSingleCellAllowsTypingAndAddingARow() throws Exception {
        fx(() -> {
            open("", "x", "", 1);
            press(KeyCode.DELETE);
            assertEquals("", text());
            assertEquals(1, rows());
            type("a");
            assertEquals("a", text());
            assertEquals(1, rows());
            press(KeyCode.BACK_SPACE);
            press(KeyCode.TAB);
            assertEquals("|", text());
            assertEquals(2, rows());
        });
    }

    @Test void enterOutsideTableKeepsLastCellAndUsesOnlyOneParagraphBreak() throws Exception {
        fx(() -> {
            open("", "ab|cd", "", 2);
            press(KeyCode.TAB);
            press(KeyCode.ENTER);
            assertEquals("ab|cd\n", text());
            assertEquals(6, model.getCaretPosition());
            assertFalse(model.getParagraphWithCaret().orElseThrow().getDecoration().hasTableDecoration());
            assertTrue(model.getParagraphList().getFirst().getDecoration().hasTableDecoration());
            model.setCaretPosition(3);
            press(KeyCode.ENTER);
            assertEquals("ab|cd\n", text());
        });
    }

    @Test void arrowsCollapseATabSelectionAtItsOwnEdges() throws Exception {
        fx(() -> {
            open("", "abc|xyz", "", 2);
            press(KeyCode.TAB);
            press(KeyCode.RIGHT);
            assertEquals(7, model.getCaretPosition());
            assertFalse(model.getSelection().isDefined());
            press(KeyCode.TAB, true, false);
            press(KeyCode.LEFT);
            assertEquals(0, model.getCaretPosition());
        });
    }

    @Test void cutAcrossCellsLeavesTheGridAndRestoresTheSelectionOnUndo() throws Exception {
        fx(() -> {
            open("P\n", "a|b\n", "After", 2);
            var selection = new Selection(2, 6);
            model.setSelection(selection);
            ACTIONS.cut().apply(model);
            assertEquals("P\n|\nAfter", text());
            ACTIONS.undo().apply(model);
            assertEquals("P\na|b\nAfter", text());
            assertEquals(selection, model.getSelection());
        });
    }

    @Test void deletingWholeDocumentStartingWithTableDoesNotLeaveAnEmptyGrid() throws Exception {
        fx(() -> {
            open("", "a|b\n", "After", 2);
            model.setSelection(new Selection(0, model.getTextLength()));
            press(KeyCode.DELETE);
            assertEquals("", text());
            assertFalse(model.getParagraphWithCaret().orElseThrow().getDecoration().hasTableDecoration());
            ACTIONS.undo().apply(model);
            assertEquals("a|b\nAfter", text());
        });
    }

    @Test void navigationInReadOnlyTablesCannotCreateRows() throws Exception {
        fx(() -> {
            open("", "a|b", "", 2);
            editor.setEditable(false);
            press(KeyCode.TAB);
            assertEquals(new Selection(2, 3), model.getSelection());
            press(KeyCode.TAB);
            press(KeyCode.DELETE);
            type("z");
            assertEquals("a|b", text());
            assertEquals(0, model.getUndoStackSize());
        });
    }
}
