/*
 * Copyright (C) 2025 Gluon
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
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package com.gluonhq.richtextarea.viewmodel;

import com.gluonhq.richtextarea.model.ImageDecoration;
import com.gluonhq.richtextarea.Direction;
import com.gluonhq.richtextarea.Selection;
import com.gluonhq.richtextarea.model.Block;
import com.gluonhq.richtextarea.model.DecorationModel;
import com.gluonhq.richtextarea.model.EmojiUnit;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TextDecoration;
import com.gluonhq.richtextarea.model.UnitBuffer;
import java.util.List;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.Paragraph;
import com.gluonhq.richtextarea.model.PieceTable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

/**
 *
 * @author johan
 */
public class ParagraphTests {

    @Test
    public void testEmptyList() {
        RichTextAreaViewModel viewModel = new RichTextAreaViewModel(this::getNextRowPosition, this::getNextTableCellPosition);
        Document document = new Document();
        PieceTable pieceTable = new PieceTable(document);
        viewModel.setTextBuffer(pieceTable);
        viewModel.updateParagraphList();
        ObservableList<Paragraph> paragraphList1 = viewModel.getParagraphList();
        assertEquals(1, paragraphList1.size());
        Paragraph first1 = paragraphList1.get(0);
        assertEquals(0, first1.getStart());
        assertEquals(0, first1.getEnd());
        assertEquals(paragraphList1.get(0), viewModel.lastParagraph);
    }

    @Test
    public void testAddElements() {
        RichTextAreaViewModel viewModel = new RichTextAreaViewModel(this::getNextRowPosition, this::getNextTableCellPosition);
        Document document = new Document();
        PieceTable pieceTable = new PieceTable(document);
        viewModel.setTextBuffer(pieceTable);
        for (int i = 0; i < 10; i++) {
            appendAndUpdate(pieceTable, viewModel, Integer.toString(i));
        }
        assertEquals(1, viewModel.getParagraphList().size());
        assertEquals(viewModel.getParagraphList().get(0), viewModel.lastParagraph);

        pieceTable.append("\n");
        pieceTable.resetCharacterIterator();
        assertEquals(1, viewModel.getParagraphList().size());
        assertEquals(viewModel.getParagraphList().get(0), viewModel.lastParagraph);
        viewModel.updateParagraphList();
        assertEquals(2, viewModel.getParagraphList().size());
        for (int i = 0; i < 10; i++) {
            appendAndUpdate(pieceTable, viewModel, Integer.toString(i));
        }
        assertEquals(2, viewModel.getParagraphList().size());
        assertEquals(viewModel.getParagraphList().get(1), viewModel.lastParagraph);
    }

    @Test
    public void testAddRemoveLineBreaks() {
        RichTextAreaViewModel viewModel = new RichTextAreaViewModel(this::getNextRowPosition, this::getNextTableCellPosition);
        Document document = new Document();
        PieceTable pieceTable = new PieceTable(document);
        viewModel.setTextBuffer(pieceTable);
        appendAndUpdate(pieceTable, viewModel, "Hello\n");
        assertEquals(2, viewModel.getParagraphList().size());
        assertEquals(viewModel.getParagraphList().get(1), viewModel.lastParagraph);

        pieceTable.delete(5, 1);
        pieceTable.resetCharacterIterator();
        viewModel.updateParagraphList();
        assertEquals(1, viewModel.getParagraphList().size());
        assertEquals(viewModel.getParagraphList().get(0), viewModel.lastParagraph);
    }

    @Test
    public void testUpdate() {
        RichTextAreaViewModel viewModel = new RichTextAreaViewModel(this::getNextRowPosition, this::getNextTableCellPosition);
        Document document = new Document();
        PieceTable pieceTable = new PieceTable(document);
        viewModel.setTextBuffer(pieceTable);
        viewModel.updateParagraphList();
        ObservableList<Paragraph> paragraphList1 = viewModel.getParagraphList();
        Paragraph first1 = paragraphList1.get(0);

        String text = "Hello";
        pieceTable.append(text);
        pieceTable.resetCharacterIterator();
        viewModel.updateParagraphList();
        ObservableList<Paragraph> paragraphList2 = viewModel.getParagraphList();
        assertEquals(1, paragraphList1.size());
        Paragraph first2 = paragraphList2.get(0);
        assertEquals(0, first2.getStart());
        assertEquals(text.length(), first2.getEnd());

        pieceTable.append("\nWorld");
        pieceTable.resetCharacterIterator();
        viewModel.updateParagraphList();
        ObservableList<Paragraph> paragraphList3 = viewModel.getParagraphList();
        Paragraph first3 = paragraphList3.get(0);
        assertEquals(first1, first3, "A new paragraph was created instead of reused");

        pieceTable.delete(2, 6);
        pieceTable.resetCharacterIterator();
        viewModel.updateParagraphList();
        ObservableList<Paragraph> paragraphList4 = viewModel.getParagraphList();
        assertEquals(1, paragraphList4.size());
        assertEquals(viewModel.getParagraphList().get(0), viewModel.lastParagraph);
    }

    @Test
    public void testInternalUpdate() throws InterruptedException {
        RichTextAreaViewModel viewModel = new RichTextAreaViewModel(this::getNextRowPosition, this::getNextTableCellPosition);
        Document document = new Document();
        PieceTable pieceTable = new PieceTable(document);
        viewModel.setTextBuffer(pieceTable);
        viewModel.updateParagraphList();
        ObservableList<Paragraph> paragraphList1 = viewModel.getParagraphList();
        assertEquals(1, paragraphList1.size());
        Paragraph first1 = paragraphList1.get(0);
        assertEquals(0, first1.getStart());
        assertEquals(0, first1.getEnd());

        pieceTable.append("Hello\nWorld\nLine 3");
        pieceTable.resetCharacterIterator();
        viewModel.updateParagraphList();
        ObservableList<Paragraph> paragraphList3 = viewModel.getParagraphList();
        assertEquals(3, paragraphList3.size());
        assertEquals(6, paragraphList3.get(0).getEnd());

        pieceTable.insert("Z", 1);
        pieceTable.resetCharacterIterator();
        viewModel.updateParagraphList();
        assertEquals(7, paragraphList3.get(0).getEnd());

        CountDownLatch cdl = new CountDownLatch(1);
        AtomicInteger ai = new AtomicInteger(0);
        paragraphList3.addListener(new ListChangeListener<Paragraph>() {
            @Override
            public void onChanged(ListChangeListener.Change<? extends Paragraph> change) {
                ai.incrementAndGet();
                cdl.countDown();
            }
        });
        pieceTable.insert("Y", 10);
        pieceTable.resetCharacterIterator();
        viewModel.updateParagraphList();
        boolean await = cdl.await(1, TimeUnit.SECONDS);
        assertTrue(await, "No callback received after making changes to paragraphs");
        assertEquals(1, ai.get(), "Shifted paragraphs must be published as a single change");
        assertEquals(7, paragraphList3.get(1).getStart());
        assertEquals(14, paragraphList3.get(2).getStart());
    }

    private void appendAndUpdate(PieceTable pieceTable, RichTextAreaViewModel viewModel, String text) {
        pieceTable.append(text);
        pieceTable.resetCharacterIterator();
        viewModel.updateParagraphList();
    }

    private int getNextRowPosition(double x, Boolean down) {
        return -1;
    }

    private int getNextTableCellPosition(Boolean down) {
        return -1;
    }


    private static final ActionCmdFactory ACTIONS = new ActionCmdFactory();

    private static RichTextAreaViewModel editor(String text) {
        var model = new RichTextAreaViewModel((x, down) -> x == 0 ? 0 : 6, down -> -1);
        model.setEditable(true);
        var document = new Document(text);
        model.setTextBuffer(new PieceTable(document));
        model.addChangeListener(model::updateParagraphs);
        model.setDocument(document);
        model.setCaretPosition(0);
        return model;
    }

    @Test void selectingAndReplacingUsesExportedOffsetsForEmoji() {
        var model = editor("a😀b");
        var buffer = model.getTextBuffer();
        assertEquals(3, model.getTextLength());
        ACTIONS.selectAll().apply(model);
        assertEquals(new Selection(0, 3), model.getSelection());
        ACTIONS.selectNone().apply(model);
        assertFalse(model.hasSelection());
        ACTIONS.selectAndInsertText(new Selection(1, 3), "x").apply(model);
        assertEquals("axb", buffer.getText());
        assertEquals(2, model.getCaretPosition());
        ACTIONS.undo().apply(model);
        assertEquals("a😀b", buffer.getText());
        assertEquals(0, model.getCaretPosition());
        ACTIONS.redo().apply(model);
        assertEquals("axb", buffer.getText());
        ACTIONS.selectCell(new Selection(1, 2)).apply(model);
        assertEquals(new Selection(1, 2), model.getSelection());
        ACTIONS.replaceText("YZ").apply(model);
        assertEquals("aYZb", buffer.getText());
        ACTIONS.selectAll().apply(model);
        ACTIONS.replaceText("").apply(model);
        assertEquals("", buffer.getText());
        assertTrue(ACTIONS.selectCell(new Selection(0, 1)).getDisabledBinding(model).get());
        ACTIONS.undo().apply(model);
        assertEquals("aYZb", buffer.getText());
        assertEquals(new Selection(0, 4), model.getSelection());
    }

    @Test void typingAndDeletionRespectReadOnlyAndDocumentBoundaries() {
        var model = editor("abc");
        model.setEditable(false);
        for (ActionCmd command : List.of(ACTIONS.insertText("x"), ACTIONS.replaceText("x"),
                ACTIONS.selectAndInsertText(new Selection(0, 1), "x"), ACTIONS.removeText(0),
                ACTIONS.insertBlock(new Block("@x")))) {
            assertTrue(command.getDisabledBinding(model).get(), command.getClass().getSimpleName());
            command.apply(model);
        }
        ACTIONS.pasteDocument(new Document("x")).apply(model);
        model.setEditable(true);
        ACTIONS.removeText(-1).apply(model);
        model.setCaretPosition(3);
        ACTIONS.removeText(0).apply(model);
        ACTIONS.pasteDocument(new Document()).apply(model);
        ACTIONS.selectAndInsertText(null, null).apply(model);
        assertEquals("abc", model.getTextBuffer().getText());
        assertEquals(0, model.getUndoStackSize());
        ACTIONS.selectAndInsertText(null, "d").apply(model);
        assertEquals("abcd", model.getTextBuffer().getText());
        ACTIONS.removeText(-1).apply(model);
        assertEquals("abc", model.getTextBuffer().getText());
        assertEquals(3, model.getCaretPosition());
    }

    @Test void wordAndLineDeletionUseDifferentBoundaries() {
        var model = editor("one two");
        model.setCaretPosition(7);
        ACTIONS.removeText(-1, RichTextAreaViewModel.Remove.WORD).apply(model);
        assertEquals("one ", model.getTextBuffer().getText());
        assertEquals(4, model.getCaretPosition());
        ACTIONS.removeText(-1, RichTextAreaViewModel.Remove.LINE).apply(model);
        assertEquals("", model.getTextBuffer().getText());
        ACTIONS.undo().apply(model);
        ACTIONS.undo().apply(model);
        assertEquals("one two", model.getTextBuffer().getText());
        assertEquals(7, model.getCaretPosition());
    }

    @Test void wordNavigationStopsAtDocumentBoundsEvenWithoutAnotherWord() {
        var empty = editor("");
        empty.moveCaret(Direction.BACK, false, true, false, false);
        assertEquals(0, empty.getCaretPosition());
        for (String text : List.of("word", "word   \t  ")) {
            var model = editor(text);
            model.moveCaret(Direction.FORWARD, false, true, false, false);
            assertEquals(text.length(), model.getCaretPosition());
            model.moveCaret(Direction.BACK, false, true, false, false);
            assertEquals(0, model.getCaretPosition());
            model.selectCurrentWord();
            assertEquals(new Selection(0, 4), model.getSelection());
        }
    }

    @Test void selectionsHaveStableValueSemanticsWhenEndpointsAreReversed() {
        var selection = new Selection(6, 2);
        assertEquals(new Selection(2, 6), selection);
        assertEquals(4, selection.getLength());
        assertTrue(java.util.Set.of(selection).contains(new Selection(2, 6)));
        assertEquals("Selection {start=2, end=6}", selection.toString());
    }

    @Test void genericBufferNotificationRefreshesAllParagraphs() {
        var model = editor("first\nsecond");
        model.getParagraphList().clear();
        model.updateParagraphs(new com.gluonhq.richtextarea.model.TextBuffer.Event() {});
        assertEquals(2, model.getParagraphList().size());
        assertEquals(6, model.getParagraphList().getLast().getStart());
        assertEquals(12, model.getParagraphList().getLast().getEnd());
    }

    @Test void selectingWordsAndParagraphsStopsAtLineFeeds() {
        var model = editor("one two\nthree");
        model.setCaretPosition(5);
        model.selectCurrentWord();
        assertEquals(new Selection(4, 7), model.getSelection());
        model.selectCurrentParagraph();
        assertEquals(new Selection(0, 7), model.getSelection());
        model.setCaretPosition(9);
        model.selectCurrentParagraph();
        assertEquals(new Selection(8, 13), model.getSelection());
        var empty = editor("");
        empty.selectCurrentWord();
        empty.selectCurrentParagraph();
        assertFalse(empty.hasSelection());
    }

    @Test void caretNavigationExtendsAndReversesSelectionAroundTheOriginalAnchor() {
        var model = editor("one two\nthree");
        model.setCaretPosition(1);
        ACTIONS.caretMove(Direction.FORWARD, true, true, false).apply(model);
        assertEquals(new Selection(1, 4), model.getSelection());
        ACTIONS.caretMove(Direction.BACK, true, true, false).apply(model);
        assertEquals(0, model.getCaretPosition());
        assertEquals(new Selection(0, 1), model.getSelection());
        ACTIONS.caretMove(Direction.BACK, false, false, false).apply(model);
        assertFalse(model.hasSelection());
        model.moveCaret(Direction.DOWN, false, false, false, false);
        assertEquals(6, model.getCaretPosition());
        model.moveCaret(Direction.UP, false, true, false, false);
        assertEquals(0, model.getCaretPosition());
        model.moveCaret(Direction.DOWN, false, true, false, false);
        assertEquals(7, model.getCaretPosition());
        model.moveCaret(Direction.DOWN, false, false, true, false);
        assertEquals(13, model.getCaretPosition());
        model.moveCaret(Direction.UP, false, false, true, false);
        assertEquals(0, model.getCaretPosition());
        model.moveCaret(Direction.FORWARD, false, false, true, false);
        assertEquals(6, model.getCaretPosition());
        model.moveCaret(Direction.BACK, false, false, true, false);
        assertEquals(0, model.getCaretPosition());
    }

    @Test void homeAndEndUseVisualLineBoundariesWhenNewlineIsSeparate() {
        var model = new RichTextAreaViewModel((x, down) -> x == 0 ? 0 : 4, down -> -1);
        model.setTextBuffer(new PieceTable(new Document("abc\ndef")));
        model.updateParagraphList();
        model.setCaretPosition(1);
        model.moveCaret(Direction.FORWARD, false, false, true, false);
        assertEquals(3, model.getCaretPosition());
        model.moveCaret(Direction.BACK, false, false, true, false);
        assertEquals(0, model.getCaretPosition());
    }

    @Test void replacingRangeMapsResultSelectionAndRestoresOldStateOnUndo() {
        var model = editor("a😀b");
        model.setCaretPosition(1);
        model.setSelection(new Selection(1, 2));
        model.replaceRange(1, 3, new Document("Z", 2), new Selection(1, 2));
        assertEquals("aZb", model.getTextBuffer().getText());
        assertEquals(2, model.getCaretPosition());
        assertEquals(new Selection(1, 2), model.getSelection());
        ACTIONS.undo().apply(model);
        assertEquals("a😀b", model.getTextBuffer().getText());
        assertEquals(1, model.getCaretPosition());
        assertEquals(new Selection(1, 2), model.getSelection());
        ACTIONS.redo().apply(model);
        assertEquals("aZb", model.getTextBuffer().getText());
        model.replaceDocument(new Document("😀!", 2), new Selection(0, 2));
        assertEquals("😀!", model.getTextBuffer().getText());
        assertEquals(1, model.getCaretPosition());
        assertEquals(new Selection(0, 1), model.getSelection());
        ACTIONS.undo().apply(model);
        assertEquals("aZb", model.getTextBuffer().getText());
    }

    @Test void invalidReplacementLeavesTextSelectionAndHistoryIntact() {
        var model = editor("text");
        model.setCaretPosition(2);
        model.setSelection(new Selection(1, 2));
        var empty = new Document();
        assertThrows(IllegalArgumentException.class, () -> model.replaceRange(-1, 0, empty, Selection.UNDEFINED));
        assertThrows(IllegalArgumentException.class, () -> model.replaceRange(2, 1, empty, Selection.UNDEFINED));
        assertThrows(IllegalArgumentException.class, () -> model.replaceRange(2, 5, empty, Selection.UNDEFINED));
        assertThrows(IllegalArgumentException.class,
                () -> model.replaceRange(0, 4, new Document("x", 2), Selection.UNDEFINED));
        assertThrows(IllegalArgumentException.class, () -> model.replaceRange(0, 4, empty, new Selection(0, 1)));
        assertThrows(IllegalArgumentException.class, () -> model.replaceDocument(empty, new Selection(0, 1)));
        var malformed = new Document("x", List.of(DecorationModel.createDefaultDecorationModel(2)), 0);
        assertThrows(IndexOutOfBoundsException.class, () -> model.replaceDocument(malformed));
        model.setEditable(false);
        assertThrows(IllegalStateException.class, () -> model.replaceDocument(empty));
        assertThrows(IllegalStateException.class, () -> model.replaceRange(0, 1, empty, Selection.UNDEFINED));
        assertEquals("text", model.getTextBuffer().getText());
        assertEquals(2, model.getCaretPosition());
        assertEquals(new Selection(1, 2), model.getSelection());
        assertEquals(0, model.getUndoStackSize());
    }

    @Test void pastedRunsKeepTextStylesAndUndoAsOneEdit() {
        var model = editor("abc");
        model.setSelection(new Selection(1, 2));
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        var plain = ParagraphDecoration.builder().presets().build();
        var paste = new Document("😀X", List.of(new DecorationModel(0, 2, bold, plain),
                new DecorationModel(2, 1, TextDecoration.builder().presets().build(), plain)), 0);
        ACTIONS.pasteDocument(paste).apply(model);
        assertEquals("a😀Xc", model.getTextBuffer().getText());
        assertEquals(bold, model.getTextBuffer().getDecorationAtCaret(2));
        assertEquals(3, model.getCaretPosition());
        ACTIONS.undo().apply(model);
        assertEquals("abc", model.getTextBuffer().getText());
        assertEquals(new Selection(1, 2), model.getSelection());
    }

    @Test void emojiShortcutsRemoveTheLastTypedCharacterBeforeReplacingTheToken() {
        var model = editor(":smile");
        model.setCaretPosition(6);
        var emoji = ((EmojiUnit) UnitBuffer.convertTextToUnits("😀").getUnitList().getFirst()).getEmoji();
        ACTIONS.insertText(":").apply(model);
        ACTIONS.selectAndInsertEmoji(new Selection(0, 7), emoji, true).apply(model);
        assertEquals("😀", model.getTextBuffer().getText());
        assertEquals(1, model.getTextLength());
        ACTIONS.undo().apply(model);
        assertEquals(":smile", model.getTextBuffer().getText());
        ACTIONS.insertEmoji(emoji).apply(model);
        assertEquals(":smile😀", model.getTextBuffer().getText());
        ACTIONS.selectAll().apply(model);
        ACTIONS.insertEmoji(emoji).apply(model);
        assertEquals("😀", model.getTextBuffer().getText());
    }

    @Test void blockInsertionAndReplacementAreAtomic() {
        var model = editor("abc");
        var block = new Block("@name");
        var encoded = "\uFEFF@name\uFEFF";
        ACTIONS.insertBlock(block).apply(model);
        assertEquals(encoded + "abc", model.getTextBuffer().getText());
        assertEquals(1, model.getCaretPosition());
        ACTIONS.selectAndInsertBlock(new Selection(encoded.length(), encoded.length() + 3), block).apply(model);
        assertEquals(encoded + encoded, model.getTextBuffer().getText());
        assertEquals(2, model.getTextLength());
        ACTIONS.selectAll().apply(model);
        ACTIONS.insertBlock(block).apply(model);
        assertEquals(encoded, model.getTextBuffer().getText());
        ACTIONS.undo().apply(model);
        assertEquals(encoded + encoded, model.getTextBuffer().getText());
    }

    @Test void selectedFormattingAndPageBreaksCanBeUndoneIndependently() {
        var model = editor("one\ntwo");
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        var centered = ParagraphDecoration.builder().presets().alignment(TextAlignment.CENTER).build();
        ACTIONS.selectAll().apply(model);
        ACTIONS.decorate(centered, bold).apply(model);
        assertEquals(bold, model.getTextBuffer().getDecorationAtCaret(1));
        assertEquals(TextAlignment.CENTER, model.getTextBuffer().getParagraphDecorationAtCaret(4).getAlignment());
        ACTIONS.undo().apply(model);
        assertEquals(FontWeight.NORMAL, ((TextDecoration) model.getTextBuffer().getDecorationAtCaret(1)).getFontWeight());
        ACTIONS.selectNone().apply(model);
        model.setCaretPosition(5);
        ACTIONS.insertPageBreak().apply(model);
        assertTrue(model.getTextBuffer().getParagraphDecorationAtCaret(4).isPageBreakBefore());
        assertFalse(model.getTextBuffer().getParagraphDecorationAtCaret(0).isPageBreakBefore());
        ACTIONS.undo().apply(model);
        assertFalse(model.getTextBuffer().getParagraphDecorationAtCaret(4).isPageBreakBefore());
        ACTIONS.selectAndDecorate(new Selection(0, 3), bold).apply(model);
        assertFalse(model.hasSelection());
        assertEquals(bold, model.getTextBuffer().getDecorationAtCaret(2));
        ACTIONS.undo().apply(model);
        assertEquals(FontWeight.NORMAL, ((TextDecoration) model.getTextBuffer().getDecorationAtCaret(2)).getFontWeight());
    }

    @Test void inlineMarkupRemovesBothDelimitersAndRetainsFormatting() {
        var model = editor("*word");
        model.setCaretPosition(5);
        ACTIONS.insertText("*").apply(model);
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        ACTIONS.removeExtremesAndDecorate(new Selection(0, 6), bold).apply(model);
        assertEquals("word", model.getTextBuffer().getText());
        assertEquals(bold, model.getTextBuffer().getDecorationAtCaret(2));
        ACTIONS.undo().apply(model);
        assertEquals("*word", model.getTextBuffer().getText());
    }


    @Test void imageInsertionAndUndoRestoreCaretAndSurroundingText() {
        var model = editor("ab");
        var image = new ImageDecoration("file:///img");
        model.setCaretPosition(1);
        ACTIONS.decorate(image).apply(model);
        assertEquals(3, model.getTextLength());
        assertEquals(2, model.getCaretPosition());
        assertEquals(image, model.getTextBuffer().getDecorationAtCaret(2));
        ACTIONS.undo().apply(model);
        assertEquals("ab", model.getTextBuffer().getText());
        assertEquals(1, model.getCaretPosition());
        ACTIONS.redo().apply(model);
        assertEquals(image, model.getTextBuffer().getDecorationAtCaret(2));
    }

    @Test void emptyParagraphsAndUninitializedBuffersAreDistinctStates() {
        var detached = new RichTextAreaViewModel((x, down) -> -1, down -> -1);
        assertThrows(RuntimeException.class, detached::getTextBuffer);
        var model = editor("\ntext\n");
        assertTrue(model.isEmptyParagraph(null));
        assertTrue(model.isEmptyParagraph(model.getParagraphList().getFirst()));
        assertFalse(model.isEmptyParagraph(model.getParagraphList().get(1)));
        assertTrue(model.isEmptyParagraph(model.getParagraphList().getLast()));
        assertEquals("\ntext\n", model.getDocument().getText());
        model.setAutoSave(true);
        assertTrue(model.isAutoSave());
    }

    @Test void replacingWithAnIncompleteStyleListKeepsUnstyledGapsAndTrailingText() {
        var model = editor("old");
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        var plain = ParagraphDecoration.builder().presets().build();
        var replacement = new Document("new", List.of(new DecorationModel(1, 1, bold, plain)), 2);
        model.replaceDocument(replacement);
        assertEquals("new", model.getTextBuffer().getText());
        assertEquals(2, model.getCaretPosition());
        assertEquals(FontWeight.NORMAL, ((TextDecoration) model.getTextBuffer().getDecorationAtCaret(1)).getFontWeight());
        assertEquals(bold, model.getTextBuffer().getDecorationAtCaret(2));
        assertEquals(FontWeight.NORMAL, ((TextDecoration) model.getTextBuffer().getDecorationAtCaret(3)).getFontWeight());
        ACTIONS.undo().apply(model);
        assertEquals("old", model.getTextBuffer().getText());
        ACTIONS.redo().apply(model);
        assertEquals("new", model.getTextBuffer().getText());
        assertEquals(bold, model.getTextBuffer().getDecorationAtCaret(2));
    }

    @Test void replacingTheWholeDocumentPreservesAnExplicitlyStyledEmptyLastParagraph() {
        var model = editor("old");
        var style = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        var paragraph = ParagraphDecoration.builder().presets().alignment(TextAlignment.RIGHT).build();
        var replacement = new Document("", List.of(new DecorationModel(0, 0, style, paragraph)), 0);
        model.replaceDocument(replacement);
        assertEquals(0, model.getTextLength());
        assertEquals(style, model.getTextBuffer().getDecorationAtCaret(0));
        assertEquals(paragraph, model.getTextBuffer().getParagraphDecorationAtCaret(0));
        assertEquals(paragraph, model.getParagraphList().getFirst().getDecoration());
        ACTIONS.undo().apply(model);
        assertEquals("old", model.getTextBuffer().getText());
        assertEquals(TextAlignment.LEFT, model.getParagraphList().getFirst().getDecoration().getAlignment());
        ACTIONS.redo().apply(model);
        assertEquals(paragraph, model.getParagraphList().getFirst().getDecoration());
        assertEquals(style, model.getTextBuffer().getDecorationAtCaret(0));
    }

    @Test void finalParagraphStylesUndoIndependentlyOfThePrecedingText() {
        var model = editor("line\n");
        var buffer = model.getTextBuffer();
        var original = buffer.getParagraphDecorationAtCaret(5);
        var right = ParagraphDecoration.builder().presets().alignment(TextAlignment.RIGHT).build();
        var centered = ParagraphDecoration.builder().presets().alignment(TextAlignment.CENTER).build();
        buffer.decorate(5, 5, right);
        buffer.decorate(5, 5, centered);
        assertEquals(centered, model.getParagraphList().getLast().getDecoration());
        assertEquals(original, model.getParagraphList().getFirst().getDecoration());
        buffer.undo();
        assertEquals(right, model.getParagraphList().getLast().getDecoration());
        buffer.undo();
        assertEquals(original, model.getParagraphList().getLast().getDecoration());
        buffer.redo();
        assertEquals(right, model.getParagraphList().getLast().getDecoration());
        assertEquals("line\n", buffer.getText());
    }

    @Test void lengthObserversAndCachedActionsFollowTheCurrentBufferOnly() {
        var model = editor("old");
        var old = model.getTextBuffer();
        var length = model.textLengthProperty();
        var all = ACTIONS.selectAll().getDisabledBinding(model);
        var none = ACTIONS.selectNone().getDisabledBinding(model);
        var cell = ACTIONS.selectCell(new Selection(0, 1)).getDisabledBinding(model);
        assertEquals(3, length.get());
        assertFalse(all.get());
        var replacement = new PieceTable(new Document());
        model.setTextBuffer(replacement);
        assertSame(length, model.textLengthProperty());
        assertEquals(0, length.get());
        assertTrue(all.get());
        assertTrue(none.get());
        assertTrue(cell.get());
        old.append("obsolete");
        assertEquals(0, length.get());
        replacement.append("new");
        assertEquals(3, length.get());
        assertFalse(all.get());
        assertFalse(none.get());
        assertFalse(cell.get());
        model.setTextBuffer(null);
        assertEquals(0, length.get());
        assertTrue(all.get());
        replacement.append("detached");
        assertEquals(0, length.get());
    }
}
