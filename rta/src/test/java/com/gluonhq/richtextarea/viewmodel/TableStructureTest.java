/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea.viewmodel;

import com.gluonhq.richtextarea.Selection;
import com.gluonhq.richtextarea.model.DecorationModel;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.PieceTable;
import com.gluonhq.richtextarea.model.TableDecoration;
import com.gluonhq.richtextarea.model.TextBuffer;
import com.gluonhq.richtextarea.model.TextDecoration;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TableStructureTest {
    private static final ActionCmdFactory ACTIONS = new ActionCmdFactory();
    private static final TextDecoration NORMAL = TextDecoration.builder().presets().build();
    private static final TextDecoration BOLD = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
    private static final ParagraphDecoration PLAIN = ParagraphDecoration.builder().presets().build();

    private static RichTextAreaViewModel open(Document document) {
        var model = new RichTextAreaViewModel((x, down) -> 0, forward -> 0);
        model.setEditable(true);
        model.setTextBuffer(new PieceTable(document));
        model.addChangeListener(model::updateParagraphs);
        model.setDocument(document);
        model.setCaretPosition(model.getTextBuffer().getInternalPosition(document.getCaretPosition()));
        return model;
    }

    private static String cells(String text) {
        return text.replace('|', TextBuffer.ZERO_WIDTH_TABLE_SEPARATOR);
    }

    private static RichTextAreaViewModel table(String contents, int rows, int columns) {
        var paragraph = ParagraphDecoration.builder().presets().tableDecoration(new TableDecoration(rows, columns)).build();
        return open(new Document(cells(contents), List.of(new DecorationModel(0, contents.length(), NORMAL, paragraph)),
                contents.length()));
    }

    private static RichTextAreaViewModel example() {
        String text = cells("P\nA😀|B|C|D");
        TextAlignment[] row = {TextAlignment.LEFT, TextAlignment.RIGHT};
        var table = new TableDecoration(2, 2, new TextAlignment[][] {row, row.clone()}, new double[] {1, 3});
        var paragraph = ParagraphDecoration.builder().presets().spacing(2).tableDecoration(table).build();
        int c = text.indexOf('C');
        return open(new Document(text, List.of(
                new DecorationModel(0, 2, NORMAL, PLAIN),
                new DecorationModel(2, c - 2, NORMAL, paragraph),
                new DecorationModel(c, 1, BOLD, paragraph),
                new DecorationModel(c + 1, text.length() - c - 1, NORMAL, paragraph)), text.length()));
    }

    private static TableDecoration current(RichTextAreaViewModel model) {
        var paragraph = model.getParagraphWithCaret().orElseThrow().getDecoration();
        assertTrue(paragraph.hasTableDecoration());
        return paragraph.getTableDecoration();
    }

    private static void assertState(RichTextAreaViewModel model, String textWithCaret) {
        assertEquals(cells(textWithCaret.replace("^", "")), model.getTextBuffer().getText());
        assertEquals(textWithCaret.indexOf('^'), model.getTextBuffer().getExportedPosition(model.getCaretPosition()));
    }

    private static void assertStyledCell(RichTextAreaViewModel model) {
        TextBuffer buffer = model.getTextBuffer();
        int position = buffer.getInternalPosition(buffer.getText().indexOf('C') + 1);
        assertEquals(BOLD, buffer.getDecorationAtCaret(position));
        assertEquals(2, buffer.getParagraphDecorationAtCaret(position - 1).getSpacing());
    }

    @Test void insertColumnAfterKeepsCurrentRowAndCharacterStylesThroughUndoRedo() {
        var model = example();
        ACTIONS.insertTableColumnAfter().apply(model);
        assertState(model, "P\nA😀|B||C|D|^");
        assertStyledCell(model);
        assertArrayEquals(new double[] {1, 3, 3}, current(model).getColumnWidths());
        assertEquals(TextAlignment.RIGHT, current(model).getCellAlignment()[1][2]);
        assertEquals(1, model.getUndoStackSize());
        ACTIONS.undo().apply(model);
        assertState(model, "P\nA😀|B|C|D^");
        assertStyledCell(model);
        assertArrayEquals(new double[] {1, 3}, current(model).getColumnWidths());
        ACTIONS.redo().apply(model);
        assertState(model, "P\nA😀|B||C|D|^");
        assertStyledCell(model);
    }

    @Test void insertColumnBeforeAndDeleteItKeepsEmptyCellsAndRowBoundaries() {
        var model = table("A||B|", 2, 2);
        model.setCaretPosition(3);
        ACTIONS.insertTableColumnBefore().apply(model);
        assertState(model, "|A||^|B|");
        assertEquals(3, current(model).getColumns());
        ACTIONS.deleteTableColumn().apply(model);
        assertState(model, "A||^B|");
        assertEquals(2, current(model).getColumns());
    }

    @Test void deletingLastColumnKeepsStyledCellsAndMovesToPreviousColumnInSameRow() {
        var model = example();
        ACTIONS.deleteTableColumn().apply(model);
        assertState(model, "P\nA😀|^C");
        assertStyledCell(model);
        assertArrayEquals(new double[] {1}, current(model).getColumnWidths());
        ACTIONS.undo().apply(model);
        assertState(model, "P\nA😀|B|C|D^");
        ACTIONS.redo().apply(model);
        assertState(model, "P\nA😀|^C");
        assertStyledCell(model);
    }

    @Test void addRowBelowSelectedLastCellRestoresSelectionAndCaretOnUndo() {
        var model = example();
        var selected = new Selection(model.getTextLength() - 1, model.getTextLength());
        model.setSelection(selected);
        ACTIONS.insertTableRowBelow().apply(model);
        assertState(model, "P\nA😀|B|C|D|^|");
        assertFalse(model.hasSelection());
        assertEquals(3, current(model).getRows());
        assertEquals(TextAlignment.RIGHT, current(model).getCellAlignment()[2][1]);
        ACTIONS.undo().apply(model);
        assertState(model, "P\nA😀|B|C|D^");
        assertEquals(selected, model.getSelection());
        assertEquals(2, current(model).getRows());
        ACTIONS.redo().apply(model);
        assertState(model, "P\nA😀|B|C|D|^|");
        assertFalse(model.hasSelection());
    }

    @Test void insertAboveAndDeleteMiddleAndLastRowsStayInTheTable() {
        var model = example();
        ACTIONS.insertTableRowAbove().apply(model);
        assertState(model, "P\nA😀|B|^||C|D");
        ACTIONS.deleteTableRow().apply(model);
        assertState(model, "P\nA😀|B|^C|D");
        assertStyledCell(model);
        ACTIONS.deleteTableRow().apply(model);
        assertState(model, "P\n^A😀|B");
        assertEquals(1, current(model).getRows());
        ACTIONS.undo().apply(model);
        assertState(model, "P\nA😀|B|^C|D");
    }

    @Test void deletingOnlyCellContentPreservesAOneCellTableEvenAtDocumentEnd() {
        var model = table("😀|", 1, 2);
        ACTIONS.deleteTableColumn().apply(model);
        assertState(model, "^😀");
        ACTIONS.deleteTableCell().apply(model);
        assertState(model, "^");
        assertEquals(1, current(model).getColumns());
        assertTrue(model.getTextBuffer().getDecorationModelList(0, 0).getFirst()
                .getParagraphDecoration().hasTableDecoration());
        ACTIONS.undo().apply(model);
        assertState(model, "^😀");
        ACTIONS.undo().apply(model);
        assertState(model, "😀|^");
    }

    @Test void deletingColumnDownToOneEmptyCellKeepsItsDecoration() {
        var model = table("|", 1, 2);
        ACTIONS.deleteTableColumn().apply(model);
        assertState(model, "^");
        assertEquals(1, current(model).getColumns());
        ACTIONS.undo().apply(model);
        assertState(model, "|^");
        assertEquals(2, current(model).getColumns());
    }

    @Test void alignmentDoesNotMutateTheOriginalDocument() {
        var model = example();
        TableDecoration original = current(model);
        ACTIONS.alignTableCell(TextAlignment.CENTER).apply(model);
        assertEquals(TextAlignment.CENTER, current(model).getCellAlignment()[1][1]);
        assertEquals(TextAlignment.RIGHT, original.getCellAlignment()[1][1]);
        ACTIONS.undo().apply(model);
        assertEquals(original, current(model));
        ACTIONS.redo().apply(model);
        assertEquals(TextAlignment.CENTER, current(model).getCellAlignment()[1][1]);
        assertArrayEquals(new double[] {1, 3}, current(model).getColumnWidths());
    }

    @Test void removeTablePreservesFollowingParagraphAndDoesNotLeaveFinalCharacters() {
        var paragraph = ParagraphDecoration.builder().presets().tableDecoration(new TableDecoration(1, 2)).build();
        var after = ParagraphDecoration.builder().presets().alignment(TextAlignment.RIGHT).build();
        var model = open(new Document(cells("P\nX|Y\nZ"), List.of(
                new DecorationModel(0, 2, NORMAL, PLAIN),
                new DecorationModel(2, 4, NORMAL, paragraph),
                new DecorationModel(6, 1, BOLD, after)), 4));
        ACTIONS.deleteTable().apply(model);
        assertState(model, "P\n^Z");
        assertEquals(after, model.getParagraphWithCaret().orElseThrow().getDecoration());
        assertEquals(BOLD, model.getTextBuffer().getDecorationAtCaret(3));
        ACTIONS.undo().apply(model);
        assertState(model, "P\nX|^Y\nZ");
        assertEquals(2, current(model).getColumns());
        var last = example();
        ACTIONS.deleteTable().apply(last);
        assertState(last, "P\n^");
        assertFalse(last.getParagraphWithCaret().orElseThrow().getDecoration().hasTableDecoration());
        ACTIONS.undo().apply(last);
        assertState(last, "P\nA😀|B|C|D^");
    }

    @Test void insertTableSeparatesSingleCharacterParagraphsOnEitherSide() {
        for (int caret : List.of(0, 1)) {
            var model = open(new Document("X", caret));
            ACTIONS.insertTable(new TableDecoration(1, 1)).apply(model);
            assertState(model, caret == 0 ? "^\nX" : "X\n^\n");
            assertEquals(1, current(model).getRows());
            ACTIONS.undo().apply(model);
            assertState(model, caret == 0 ? "^X" : "X^");
        }
    }

    @Test void typingOverASelectedCellUsesThatCellsCharacterStyle() {
        var model = example();
        int c = model.getTextBuffer().getInternalPosition(model.getTextBuffer().getText().indexOf('C'));
        model.setCaretPosition(c);
        model.setSelection(new Selection(c, c + 1));
        ACTIONS.replaceText("xxx").apply(model);
        assertState(model, "P\nA😀|B|xxx^|D");
        assertEquals(BOLD, model.getTextBuffer().getDecorationAtCaret(c + 3));
        ACTIONS.undo().apply(model);
        assertStyledCell(model);
        assertEquals(new Selection(c, c + 1), model.getSelection());
    }

    @Test void pasteStyledTextIntoSelectedCellAndUndoInOneStep() {
        var model = table("ab|cd", 1, 2);
        model.setSelection(new Selection(3, 5));
        Document contents = new Document("Xy", List.of(new DecorationModel(0, 1, BOLD, PLAIN),
                new DecorationModel(1, 1, NORMAL, PLAIN)), 0);
        ACTIONS.pasteDocument(contents).apply(model);
        assertState(model, "ab|Xy^");
        assertEquals(BOLD, model.getTextBuffer().getDecorationAtCaret(4));
        assertEquals(NORMAL, model.getTextBuffer().getDecorationAtCaret(5));
        assertEquals(2, current(model).getColumns());
        ACTIONS.undo().apply(model);
        assertState(model, "ab|cd^");
        assertEquals(new Selection(3, 5), model.getSelection());
        ACTIONS.redo().apply(model);
        assertState(model, "ab|Xy^");
    }

    @Test void deletingFirstTableLeavesFollowingTableIntact() {
        var one = ParagraphDecoration.builder().presets().tableDecoration(new TableDecoration(1, 1)).build();
        var two = ParagraphDecoration.builder().presets().tableDecoration(new TableDecoration(1, 2)).build();
        var model = open(new Document(cells("A\nB|C"), List.of(
                new DecorationModel(0, 2, NORMAL, one),
                new DecorationModel(2, 3, BOLD, two)), 0));
        ACTIONS.deleteTable().apply(model);
        assertState(model, "^B|C");
        assertEquals(2, current(model).getColumns());
        assertEquals(BOLD, model.getTextBuffer().getDecorationAtCaret(1));
        ACTIONS.undo().apply(model);
        assertState(model, "^A\nB|C");
        assertEquals(1, current(model).getColumns());
    }

    @Test void disabledCommandsLeaveHistoryAndSelectionIntact() {
        var model = example();
        var selected = new Selection(model.getTextLength() - 1, model.getTextLength());
        model.setSelection(selected);
        var action = ACTIONS.insertTableRowBelow();
        var disabled = action.getDisabledBinding(model);
        assertFalse(disabled.get());
        model.setTableAllowed(false);
        assertTrue(disabled.get());
        action.apply(model);
        model.setTableAllowed(true);
        model.setEditable(false);
        action.apply(model);
        assertEquals(0, model.getUndoStackSize());
        assertEquals(selected, model.getSelection());
        assertState(model, "P\nA😀|B|C|D^");
    }
}
