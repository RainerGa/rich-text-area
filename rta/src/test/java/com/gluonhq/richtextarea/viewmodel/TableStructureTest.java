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

    private record Context(String name, ParagraphDecoration style) {
        @Override public String toString() { return name; }
    }

    private record Edit(String name, ActionCmd action, String expected, int rows, int columns) {
        @Override public String toString() { return name; }
    }

    @org.junit.jupiter.api.TestFactory
    java.util.stream.Stream<org.junit.jupiter.api.DynamicTest> tableEdits() {
        var contexts = List.of(
                new Context("Absatz", PLAIN),
                new Context("Aufzählung", ParagraphDecoration.builder().presets().indentationLevel(1)
                        .graphicType(ParagraphDecoration.GraphicType.BULLETED_LIST).build()),
                new Context("Nummerierung", ParagraphDecoration.builder().presets().indentationLevel(2)
                        .graphicType(ParagraphDecoration.GraphicType.NUMBERED_LIST).startNumber(7).build()),
                new Context("Seitenumbruch", ParagraphDecoration.builder().presets().pageBreakBefore(true)
                        .alignment(TextAlignment.RIGHT).build()));
        var edits = List.of(
                new Edit("Zeile davor", ACTIONS.insertTableRowAbove(), "A😀|B|||C|D", 3, 2),
                new Edit("Zeile danach", ACTIONS.insertTableRowBelow(), "A😀|B|C|D||", 3, 2),
                new Edit("Spalte davor", ACTIONS.insertTableColumnBefore(), "A😀||B|C||D", 2, 3),
                new Edit("Spalte danach", ACTIONS.insertTableColumnAfter(), "A😀|B||C|D|", 2, 3),
                new Edit("Zeile entfernen", ACTIONS.deleteTableRow(), "A😀|B", 1, 2),
                new Edit("Spalte entfernen", ACTIONS.deleteTableColumn(), "A😀|C", 2, 1),
                new Edit("Zelle leeren", ACTIONS.deleteTableCell(), "A😀|B|C|", 2, 2),
                new Edit("Zelle zentrieren", ACTIONS.alignTableCell(TextAlignment.CENTER), "A😀|B|C|D", 2, 2),
                new Edit("Tabelle löschen", ACTIONS.deleteTable(), "", 0, 0));
        return contexts.stream().flatMap(before -> contexts.stream().flatMap(after -> edits.stream()
                .map(edit -> org.junit.jupiter.api.DynamicTest.dynamicTest(before + " → " + edit + " → " + after,
                        () -> tableCommandsPreserveNeighborStylesAndUndo(before, after, edit)))));
    }

    private static void tableCommandsPreserveNeighborStylesAndUndo(Context before, Context after, Edit edit) {
        String prefix = "Start😀\n";
        String grid = cells("A😀|B|C|D\n");
        String suffix = "Ende";
        String text = prefix + grid + suffix;
        var style = ParagraphDecoration.builder().presets().tableDecoration(new TableDecoration(2, 2)).build();
        var model = open(new Document(text, List.of(
                new DecorationModel(0, prefix.length(), BOLD, before.style()),
                new DecorationModel(prefix.length(), grid.length(), NORMAL, style),
                new DecorationModel(prefix.length() + grid.length(), suffix.length(), BOLD, after.style())),
                text.indexOf('D') + 1));
        int initialCaret = model.getCaretPosition();
        edit.action().apply(model);
        String expected = prefix + (edit.expected().isEmpty() ? "" : cells(edit.expected()) + "\n") + suffix;
        assertNeighbors(model, expected, before, after);
        assertEquals(1, model.getUndoStackSize());
        int changedCaret = model.getCaretPosition();
        if (edit.rows() > 0) {
            assertEquals(edit.rows(), current(model).getRows());
            assertEquals(edit.columns(), current(model).getColumns());
            if (edit.name().equals("Zelle zentrieren")) {
                assertEquals(TextAlignment.CENTER, current(model).getCellAlignment()[1][1]);
            }
        }
        ACTIONS.undo().apply(model);
        assertNeighbors(model, text, before, after);
        assertEquals(initialCaret, model.getCaretPosition());
        assertEquals(style.getTableDecoration(), current(model));
        ACTIONS.redo().apply(model);
        assertNeighbors(model, expected, before, after);
        assertEquals(changedCaret, model.getCaretPosition());
    }

    private static void assertNeighbors(RichTextAreaViewModel model, String expected, Context before, Context after) {
        var buffer = model.getTextBuffer();
        assertEquals(expected, buffer.getText());
        int last = buffer.getTextLength() - 1;
        assertEquals(before.style(), buffer.getParagraphDecorationAtCaret(1));
        assertEquals(after.style(), buffer.getParagraphDecorationAtCaret(last));
        assertEquals(BOLD, buffer.getDecorationAtCaret(1));
        assertEquals(BOLD, buffer.getDecorationAtCaret(last));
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
        assertEquals(2, current(model).getRows());
        assertStyledCell(model);
        ACTIONS.redo().apply(model);
        assertState(model, "P\n^A😀|B");
        assertEquals(1, current(model).getRows());
        assertArrayEquals(new TextAlignment[] {TextAlignment.LEFT, TextAlignment.RIGHT},
                current(model).getCellAlignment()[0]);
        var buffer = model.getTextBuffer();
        int firstCell = model.getCaretPosition();
        assertEquals(NORMAL, buffer.getDecorationAtCaret(firstCell + 1));
        assertEquals(2, buffer.getParagraphDecorationAtCaret(firstCell).getSpacing());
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

    private static void assertDisabledWithoutEdit(RichTextAreaViewModel model, ActionCmd action) {
        var text = model.getTextBuffer().getText();
        var caret = model.getCaretPosition();
        var selection = model.getSelection();
        var revision = model.getTextBuffer().getRevision();
        var undo = model.getUndoStackSize();
        var redo = model.getRedoStackSize();
        assertTrue(action.getDisabledBinding(model).get());
        action.apply(model);
        assertEquals(text, model.getTextBuffer().getText());
        assertEquals(caret, model.getCaretPosition());
        assertEquals(selection, model.getSelection());
        assertEquals(revision, model.getTextBuffer().getRevision());
        assertEquals(undo, model.getUndoStackSize());
        assertEquals(redo, model.getRedoStackSize());
    }

    @Test void invalidDimensionsNestedTablesAndNonTableCommandsAreRejected() {
        var plain = open(new Document("text"));
        assertDisabledWithoutEdit(plain, ACTIONS.insertTable(null));
        assertDisabledWithoutEdit(plain, ACTIONS.insertTable(new TableDecoration(0, 2)));
        assertDisabledWithoutEdit(plain, ACTIONS.insertTable(new TableDecoration(2, 0)));
        assertDisabledWithoutEdit(plain, ACTIONS.deleteTable());
        assertDisabledWithoutEdit(plain, ACTIONS.insertTableColumnAfter());
        assertDisabledWithoutEdit(example(), ACTIONS.insertTable(new TableDecoration(2, 2)));
        plain.setCaretPosition(-1);
        assertDisabledWithoutEdit(plain, ACTIONS.insertTable(new TableDecoration(2, 2)));
        assertDisabledWithoutEdit(plain, ACTIONS.deleteTableCell());
    }

    @Test void deletingTheLastDimensionOrApplyingAnUnchangedAlignmentIsANoOp() {
        var model = table("A|", 1, 2);
        assertDisabledWithoutEdit(model, ACTIONS.deleteTableRow());
        assertDisabledWithoutEdit(model, ACTIONS.deleteTableCell());
        assertDisabledWithoutEdit(model, ACTIONS.alignTableCell(TextAlignment.LEFT));
        var align = ACTIONS.alignTableCell(TextAlignment.RIGHT);
        var disabled = align.getDisabledBinding(model);
        assertFalse(disabled.get());
        align.apply(model);
        assertTrue(disabled.get());
        assertEquals(TextAlignment.RIGHT, current(model).getCellAlignment()[0][1]);
        ACTIONS.undo().apply(model);
        assertFalse(disabled.get());
        assertDisabledWithoutEdit(model, ACTIONS.alignTableCell(TextAlignment.LEFT));
        assertDisabledWithoutEdit(table("A|B", 2, 1), ACTIONS.deleteTableColumn());
    }

    @Test void inconsistentCellCountsPreventStructuralChangesAndCellCommands() {
        for (String text : List.of("A|B|C", "A|B|C|D|E")) {
            var model = table(text, 2, 2);
            assertDisabledWithoutEdit(model, ACTIONS.deleteTableCell());
            assertDisabledWithoutEdit(model, ACTIONS.alignTableCell(TextAlignment.CENTER));
            for (var operation : List.of(ACTIONS.insertTableRowBelow(), ACTIONS.deleteTableColumn())) {
                operation.apply(model);
                assertState(model, text + "^");
                assertEquals(0, model.getUndoStackSize());
                assertEquals(2, current(model).getRows());
                assertEquals(2, current(model).getColumns());
            }
        }
    }

    @Test void aFailedSecondEditRestoresTheWholeTransactionAndPreservesUndoHistory() {
        var model = example();
        ACTIONS.insertTableColumnAfter().apply(model);
        var selection = new Selection(2, 4);
        model.setSelection(selection);
        var previous = current(model);
        var edits = List.of(ReplaceAndDecorateTableCmd.Edit.insert(-1, "invalid"),
                ReplaceAndDecorateTableCmd.Edit.insert(2, TextBuffer.ZERO_WIDTH_TEXT));
        var command = new ReplaceAndDecorateTableCmd(edits, 2, PLAIN);
        assertThrows(IllegalArgumentException.class, () -> model.getCommandManager().execute(command));
        assertState(model, "P\nA😀|B||C|D|^");
        assertEquals(selection, model.getSelection());
        assertEquals(previous, current(model));
        assertStyledCell(model);
        assertTrue(model.attachedProperty().get());
        assertEquals(1, model.getUndoStackSize());
        assertEquals(0, model.getRedoStackSize());
        ACTIONS.undo().apply(model);
        assertState(model, "P\nA😀|B|C|D^");
        ACTIONS.redo().apply(model);
        assertState(model, "P\nA😀|B||C|D|^");
    }

    @Test void addingAParagraphAfterTheTableIsReversible() {
        var model = example();
        ACTIONS.insertAndDecorate("\n", PLAIN).apply(model);
        assertState(model, "P\nA😀|B|C|D\n^");
        assertFalse(model.getParagraphWithCaret().orElseThrow().getDecoration().hasTableDecoration());
        ACTIONS.undo().apply(model);
        assertState(model, "P\nA😀|B|C|D^");
        assertEquals(2, current(model).getRows());
        ACTIONS.redo().apply(model);
        assertState(model, "P\nA😀|B|C|D\n^");
    }

    @Test void typingAcrossCellsPreservesSeparatorsAndRestoresEmojiAndStylesOnUndo() {
        var model = example();
        var original = new Selection(2, model.getTextLength());
        model.setSelection(original);
        ACTIONS.replaceText("x\r\ny\u200bz").apply(model);
        assertState(model, "P\nx y z^|||");
        assertEquals(2, current(model).getColumns());
        assertEquals(2, current(model).getRows());
        assertFalse(model.hasSelection());
        ACTIONS.undo().apply(model);
        assertState(model, "P\nA😀|B|C|D^");
        assertEquals(original, model.getSelection());
        assertStyledCell(model);
        ACTIONS.redo().apply(model);
        assertState(model, "P\nx y z^|||");
    }

    @Test void pastingMultipleLinesDoesNotCreateRowsOrColumns() {
        var model = table("ab|cd", 1, 2);
        model.setSelection(new Selection(3, 5));
        ACTIONS.pasteDocument(new Document("x\ry\nz")).apply(model);
        assertState(model, "ab|x y z^");
        assertEquals(1, current(model).getRows());
        assertEquals(2, current(model).getColumns());
        ACTIONS.undo().apply(model);
        assertState(model, "ab|cd^");
        assertEquals(new Selection(3, 5), model.getSelection());
    }

    @Test void deletingAcrossAParagraphBoundaryPreservesTheNewlineBeforeTheTable() {
        var model = example();
        model.setSelection(new Selection(0, 4));
        ACTIONS.removeText(0).apply(model);
        assertState(model, "^\n|B|C|D");
        assertEquals(2, model.getParagraphList().size());
        assertTrue(model.getParagraphList().getLast().getDecoration().hasTableDecoration());
        ACTIONS.undo().apply(model);
        assertState(model, "P\nA😀|B|C|D^");
        assertEquals(new Selection(0, 4), model.getSelection());
        assertStyledCell(model);
    }

    @Test void wordAndLineDeletionStopAtCellBoundaries() {
        var model = table("one|two|three", 1, 3);
        model.setCaretPosition(4);
        ACTIONS.removeText(0, RichTextAreaViewModel.Remove.WORD).apply(model);
        assertState(model, "one|^two|three");
        assertEquals(0, model.getUndoStackSize());
        model.setCaretPosition(7);
        ACTIONS.removeText(0, RichTextAreaViewModel.Remove.LINE).apply(model);
        assertState(model, "one|^|three");
        ACTIONS.removeText(0).apply(model);
        ACTIONS.removeText(-1).apply(model);
        assertState(model, "one|^|three");
        assertEquals(1, model.getUndoStackSize());
        ACTIONS.undo().apply(model);
        assertState(model, "one|two^|three");
        model.setSelection(new Selection(4, 7));
        model.moveCaret(com.gluonhq.richtextarea.Direction.BACK, false, false, false, false);
        assertState(model, "one|^two|three");
        model.setSelection(new Selection(4, 7));
        model.moveCaret(com.gluonhq.richtextarea.Direction.FORWARD, false, false, false, false);
        assertState(model, "one|two^|three");
    }
}
