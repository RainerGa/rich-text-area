/*
 * Copyright (c) 2022, 2024, Gluon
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
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL GLUON BE LIABLE FOR ANY
 * DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.gluonhq.richtextarea.model;

import com.gluonhq.richtextarea.Selection;
import java.text.CharacterIterator;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

public class PieceTableTests {

    @Test
    void rangeExportMergesEqualStylesAndPreservesAtomicUnits() {
        // Empty documents previously returned empty text even for an outlying range.
        Assertions.assertEquals("", new PieceTable(new Document()).getText(-Integer.MAX_VALUE, Integer.MAX_VALUE));
        var plain = TextDecoration.builder().presets().build();
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        var paragraph = ParagraphDecoration.builder().presets().build();
        var table = new PieceTable(new Document("ab😀cd\n", java.util.List.of(
                new DecorationModel(0, 1, plain, paragraph),
                new DecorationModel(1, 3, plain, paragraph),
                new DecorationModel(4, 3, bold, paragraph)), 0));
        table.insert("XYZ", 1);
        Assertions.assertEquals("aXYZb😀cd\n", table.getText());
        // The middle range starts in the addition buffer and ends in original text.
        Assertions.assertEquals("YZb😀c", table.getText(2, 7));
        var runs = table.getDecorationModelList(2, 7);
        Assertions.assertEquals(java.util.List.of(
                new DecorationModel(0, 5, plain, paragraph),
                new DecorationModel(5, 1, bold, paragraph)), runs);
        var original = table.getText();
        table.undo();
        Assertions.assertEquals("ab😀cd\n", table.getText());
        table.redo();
        Assertions.assertEquals(original, table.getText());
        Assertions.assertEquals(runs, table.getDecorationModelList(2, 7));
    }

    @Test
    void fullExportTracksTextEditsBeforeLengthNotificationsAndSurvivesFormatting() {
        var table = new PieceTable(new Document("abc"));
        String first = table.getText();
        table.decorate(0, 2, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        Assertions.assertSame(first, table.getText());
        var observed = new java.util.ArrayList<String>();
        table.textLengthProperty().addListener((value, before, after) -> observed.add(table.getText()));
        table.insert("X", 1);
        table.delete(2, 1);
        table.undo();
        table.redo();
        table.append("!");
        table.decorate(0, 0, new ImageDecoration("image.png"));
        table.undo();
        table.redo();
        Assertions.assertEquals(java.util.List.of("aXbc", "aXc", "aXbc", "aXc", "aXc!",
                "image.pngaXc!", "aXc!", "image.pngaXc!"), observed);
        Assertions.assertEquals(table.getText(0, table.getTextLength()), table.getText());
    }

    @Test
    void fullExportRefreshesOffsetsAfterEmojiSpellingChanges() {
        var table = new PieceTable(new Document("a😀b"));
        var emoji = ((EmojiUnit) table.originalText.getUnitList().get(1)).getEmoji();
        String original = emoji.getUnified();
        try {
            Assertions.assertEquals("a😀b", table.getText());
            emoji.setUnified("1F602-200D-1F600");
            Assertions.assertEquals("a" + emoji.character() + "b", table.getText());
            int start = 1 + emoji.character().length();
            Assertions.assertEquals(start, table.getExportedPosition(2));
            Assertions.assertEquals(2, table.getInternalPosition(start));
        } finally {
            emoji.setUnified(original);
        }
    }

    @Test
    void deterministicEditsKeepCoordinatesAndHistory() {
        var random = new java.util.Random(0x5EED);
        for (int round = 0; round < 100; round++) {
            var buffer = new PieceTable(new Document("abc\ndef"));
            var expected = new StringBuilder("abc\ndef");
            for (int step = 0; step < 1000; step++) {
                String before = expected.toString();
                if (expected.isEmpty() || random.nextBoolean()) {
                    int at = random.nextInt(expected.length() + 1);
                    String text = random.nextInt(8) == 0 ? "\n" : "x";
                    buffer.insert(text, at);
                    expected.insert(at, text);
                } else {
                    int at = random.nextInt(expected.length());
                    int count = 1 + random.nextInt(Math.min(3, expected.length() - at));
                    buffer.delete(at, count);
                    expected.delete(at, at + count);
                }
                if (step % 11 == 0) {
                    buffer.undo();
                    Assertions.assertEquals(before, buffer.getText());
                    buffer.redo();
                }
                Assertions.assertEquals(expected.toString(), buffer.getText());
                Assertions.assertEquals(expected.length(), buffer.getExportedPosition(expected.length()));
                for (int i = 0; i < expected.length(); i++) {
                    Assertions.assertEquals(expected.charAt(i), buffer.charAt(i));
                    Assertions.assertEquals(i, buffer.getInternalPosition(i));
                }
            }
        }
    }

    @Test
    void exportedOffsetsAcrossAtomicUnitsSurviveSplices() {
        var buffer = new PieceTable(new Document("a😀b😀c"));
        buffer.insert("xx", 1);
        Assertions.assertEquals(5, buffer.getExportedPosition(4));
        buffer.delete(1, 3);
        Assertions.assertEquals("ab😀c", buffer.getText());
        Assertions.assertEquals(4, buffer.getExportedPosition(3));
        buffer.undo();
        buffer.undo();
        Assertions.assertEquals(5, buffer.getInternalPosition(7));
        Assertions.assertEquals("a😀b😀c", buffer.getText());
    }

    @Test
    void formattingSplicesPreserveExportedCoordinatesAndHistory() {
        var plain = TextDecoration.builder().presets().build();
        var paragraph = ParagraphDecoration.builder().presets().build();
        var bold = TextDecoration.builder().fontWeight(FontWeight.BOLD).build();
        var centered = ParagraphDecoration.builder().alignment(javafx.scene.text.TextAlignment.CENTER).build();
        String text = "a😀b\nsecond\n";
        var table = new PieceTable(new Document(text, java.util.List.of(
                new DecorationModel(0, 4, plain, paragraph),
                new DecorationModel(4, text.length() - 4, plain, paragraph),
                new DecorationModel(text.length(), 0, plain, paragraph)), 0));
        table.insert("x", 1);
        String expected = table.getText();
        int length = table.getTextLength();
        int[] positions = java.util.stream.IntStream.rangeClosed(0, length)
                .map(table::getExportedPosition).toArray();
        var random = new java.util.Random(0xFA7);
        for (int step = 0; step < 100; step++) {
            int start = random.nextInt(length + 1);
            int end = start + random.nextInt(length - start + 1);
            var before = table.getDecorationModelList(0, length);
            table.decorate(start, end, step % 2 == 0 ? bold : centered);
            var after = table.getDecorationModelList(0, length);
            verifyFormattingCoordinates(table, expected, positions);
            table.undo();
            Assertions.assertEquals(before, table.getDecorationModelList(0, length));
            verifyFormattingCoordinates(table, expected, positions);
            table.redo();
            Assertions.assertEquals(after, table.getDecorationModelList(0, length));
            verifyFormattingCoordinates(table, expected, positions);
        }
    }

    private static void verifyFormattingCoordinates(PieceTable table, String expected, int[] positions) {
        Assertions.assertEquals(expected, table.getText());
        Assertions.assertEquals(positions.length - 1, table.getTextLength());
        for (int i = 0; i < positions.length; i++) {
            Assertions.assertEquals(positions[i], table.getExportedPosition(i));
            Assertions.assertEquals(i, table.getInternalPosition(positions[i]));
        }
    }

    private static final Document FACE_MODEL = new Document("Original Text");

    @Test
    void compactedAdditionsSurviveUndoRedoAndReplacementOfRedoHistory() {
        var table = new PieceTable(new Document("ab"));
        for (int i = 0; i < 256; i++) table.insert("x", i + 1);
        Assertions.assertEquals(4, table.additionBuffer.getUnitList().size());
        for (int i = 0; i < 70; i++) table.undo();
        Assertions.assertEquals(186, table.additionBuffer.length());
        Assertions.assertEquals("a" + "x".repeat(186) + "b", table.getText());
        for (int i = 0; i < 70; i++) table.redo();
        Assertions.assertEquals("a" + "x".repeat(256) + "b", table.getText());
        table.decorate(2, 2, new ImageDecoration("image.png"));
        table.insert("😀", 3);
        String mixed = table.getText();
        table.undo();
        table.undo();
        Assertions.assertEquals(256, table.additionBuffer.length());
        table.redo();
        table.redo();
        Assertions.assertEquals(mixed, table.getText());
        table.undo();
        table.undo();
        table.append("😀" + "z".repeat(20000));
        table.undo();
        table.append("new");
        table.redo();
        Assertions.assertEquals(259, table.additionBuffer.length());
        Assertions.assertEquals("a" + "x".repeat(256) + "bnew", table.getText());
        table.delete(1, 200);
        table.undo();
        Assertions.assertEquals("a" + "x".repeat(256) + "bnew", table.getText());
    }

    @Test
    void lineIndexAndRangeSurviveStructuralEditsAndAtomicUnits() {
        var table = new PieceTable(new Document("abc\ndef 😀 ghi\n"));
        Assertions.assertEquals(java.util.List.of(3, 13), table.getLineFeeds());
        table.insert("X\nY\n", 2);
        Assertions.assertEquals(java.util.List.of(3, 5, 7, 17), table.getLineFeeds());
        Assertions.assertEquals("Y\nc\nde", table.getText(4, 10));
        int emojiStart = table.getInternalPosition(table.getText().indexOf("😀"));
        Assertions.assertEquals("😀", table.getText(emojiStart, emojiStart + 1));
        Assertions.assertEquals(emojiStart, table.getInternalPosition(table.getExportedPosition(emojiStart) + 1));

        table.delete(2, 9);
        Assertions.assertEquals(java.util.List.of(8), table.getLineFeeds());
        table.undo();
        Assertions.assertEquals(java.util.List.of(3, 5, 7, 17), table.getLineFeeds());
        table.undo();
        Assertions.assertEquals(java.util.List.of(3, 13), table.getLineFeeds());
        table.redo();
        Assertions.assertEquals(java.util.List.of(3, 5, 7, 17), table.getLineFeeds());
        table.append("tail\n");
        Assertions.assertEquals(java.util.List.of(3, 5, 7, 17, 22), table.getLineFeeds());
        table.undo();
        Assertions.assertEquals(table.getTextLength(), table.getCharacterIterator().getEndIndex());
        Assertions.assertEquals(java.util.List.of(3, 5, 7, 17), table.getLineFeeds());
    }

    @Test
    void redoRestoresTheSameAppendedPiecesWithoutGrowingTheBuffer() {
        var table = new PieceTable(new Document("abc"));
        table.insert("😀\n", table.getTextLength());
        int appendedSize = table.additionBuffer.length();
        for (int i = 0; i < 10; i++) {
            table.undo();
            Assertions.assertEquals("abc", table.getText());
            table.redo();
            Assertions.assertEquals("abc😀\n", table.getText());
            Assertions.assertEquals(appendedSize, table.additionBuffer.length());
        }
    }

    @Test
    @DisplayName("Original text is intact")
    public void originalTextIntact() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertEquals(FACE_MODEL.getText(), pt.getText());
    }

    @Test
    @DisplayName("Text append")
    public void textAppend() {
        String appended = " and some";
        PieceTable pt = new PieceTable(FACE_MODEL);
        pt.append(appended);
        Assertions.assertEquals(FACE_MODEL.getText() + appended, pt.getText());
    }

    @Test
    @DisplayName("Text insert")
    public void textInsert() {
        String insert = "Bigger ";
        PieceTable pt = new PieceTable(FACE_MODEL);
        pt.insert(insert, 9);
        //"Original Bigger Text"
        Assertions.assertEquals(
            new StringBuilder(FACE_MODEL.getText()).insert(9, insert).toString(),
            pt.getText()
        );
    }

    @Test
    @DisplayName("Text insert at the end is converted to append")
    public void insertAtTheEnd() {
        String insert = " and more";
        PieceTable pt = new PieceTable(FACE_MODEL);
        pt.insert(insert, 13);
        Assertions.assertEquals(FACE_MODEL.getText() + insert, pt.getText());
    }

    @Test
    @DisplayName("Text insert at wrong position throws exception")
    public void insertAtInvalidPositionFails() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertThrows(IllegalArgumentException.class, () -> pt.insert("xxx", 100));
        Assertions.assertThrows(IllegalArgumentException.class, () -> pt.insert("xxx", -1));
    }

    @Test
    @DisplayName("Same block delete")
    public void sameBlockDelete() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.delete(9, 7);
        Assertions.assertEquals(
            new StringBuilder(text).delete(9, 9+7).toString(),
            pt.getText()
        );
    }

    @Test
    @DisplayName("Multi block delete")
    public void multiBlockDelete() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        String append = "um";
        String insert = "Bigger ";
        pt.append(append); // 'Original Textum'
        pt.insert(insert, 9); // 'Original Bigger Textum'
        pt.insert(insert, 9); // 'Original Bigger Bigger Textum'
        pt.delete(9, 14);
        Assertions.assertEquals(
                new StringBuilder(FACE_MODEL.getText())
                        .append(append)
                        .insert(9, insert)
                        .insert(9, insert)
                        .delete(9, 9+14)
                        .toString(),
            pt.getText());
    }


    @Test
    @DisplayName("Text delete beyond text length")
    public void deleteBeyondLength() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.delete(8,107);
        Assertions.assertEquals(
                new StringBuilder(text).delete(8, 8+107).toString(),
                pt.getText());
    }

    @Test
    @DisplayName("Text delete at wrong position throws exception")
    public void deleteAtInvalidPositionFails() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertThrows(IllegalArgumentException.class, () -> pt.delete(-1, 100));
    }

//    @Test
//    @DisplayName("Block line stops generated correctly")
//    public void lineStopsGeneratedCorrectly() {
//        PieceTable pt = new PieceTable(originalText);
//        Piece piece = pt.appendTextInternal(" \n \n \n   ");
//        Assertions.assertArrayEquals(new int[]{1,3,5}, piece.lineStops );
//    }

    @Test
    @DisplayName("Events are fired")
    public void eventsAreFired() {

        final int[] insertCount = {0};
        final int[] deleteCount = {0};

        final Consumer<TextBuffer.Event> changeListener = e -> {

            if (e instanceof TextBuffer.InsertEvent) {
                insertCount[0]++;
            } else if (e instanceof TextBuffer.DeleteEvent) {
                deleteCount[0]++;
            }
        };

        PieceTable pt = new PieceTable(FACE_MODEL);
        pt.addChangeListener(changeListener::accept);
        pt.addChangeListener(changeListener::accept);

        pt.insert("XXX", 9);
        pt.delete(9, 3);

        Assertions.assertTrue(insertCount[0] == 2 && deleteCount[0] == 2);

    }

    @Test
    @DisplayName("Change listeners are removed")
    public void changeListenerRemoved() {

        final int[] insertCount = {0};
        final int[] deleteCount = {0};

        final Consumer<TextBuffer.Event> changeListener = e -> {

            if (e instanceof TextBuffer.InsertEvent) {
                insertCount[0]++;
            } else if (e instanceof TextBuffer.DeleteEvent) {
                deleteCount[0]++;
            }
        };

        PieceTable pt = new PieceTable(FACE_MODEL);
        Consumer<TextBuffer.Event> listener = changeListener::accept;
        pt.addChangeListener(listener);
        pt.addChangeListener(changeListener::accept);
        pt.insert("XXX", 9);
        pt.removeChangeListener(listener);
        pt.delete(9, 3);

        Assertions.assertTrue(insertCount[0] == 2 && deleteCount[0] == 1);

    }

    @Test
    @DisplayName("Partial text from one piece")
    public void getPartialTextFromOnePiece() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertEquals("Text", pt.getText(9,13));
    }

    @Test
    @DisplayName("Partial text from multiple pieces")
    public void getPartialTextFromMultiplePieces() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        pt.insert("Even ", 0);
//        System.out.println(pt.getText());

        pt.insert("More ", 5);
//        "Even More Original Text"

        Assertions.assertEquals("More Original", pt.getText(5,18));
    }

    @Test
    @DisplayName("Same block decorate weight")
    public void sameBlockDecorateWeight() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(1, 2, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("r"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
    }

    @Test
    @DisplayName("Same block decorate posture")
    public void sameBlockDecoratePosture() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(1, 2, TextDecoration.builder().fontPosture(FontPosture.ITALIC).build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("r"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontPosture() == FontPosture.ITALIC)
        );
    }

    @Test
    @DisplayName("Same block decorate foreground color")
    public void sameBlockDecorateForegroundColor() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(1, 2, TextDecoration.builder().foreground("aqua").build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("r"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getForeground().equals("aqua"))
        );
    }

    @Test
    @DisplayName("Same block decorate background color")
    public void sameBlockDecorateBackgroundColor() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(1, 2, TextDecoration.builder().background("aqua").build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("r"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getBackground().equals("aqua"))
        );
    }

    @Test
    @DisplayName("Same block decorate size")
    public void sameBlockDecorateSize() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(1, 2, TextDecoration.builder().fontSize(10).build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("r"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontSize() == 10)
        );
    }

    @Test
    @DisplayName("Same block decorate family")
    public void sameBlockDecorateFamily() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(1, 2, TextDecoration.builder().fontFamily("Serif").build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("r"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontFamily().equals("Serif"))
        );
    }

    @Test
    @DisplayName("Same block decorate first character")
    public void sameBlockDecorateFirstCharacter() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(0, 1, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("O"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
    }

    @Test
    @DisplayName("Same block decorate last character")
    public void sameBlockDecorateLastCharacter() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(text.length() - 1, text.length(), TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("t"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
    }

    @Test
    @DisplayName("Same block decorate weight and posture")
    public void sameBlockDecorateWeightAndPosture() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(1, 2, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        pt.decorate(1, 2, TextDecoration.builder().fontPosture(FontPosture.ITALIC).build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("r"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD &&
                        ((TextDecoration) piece.getDecoration()).getFontPosture() == FontPosture.ITALIC)
                
        );
    }

    @Test
    @DisplayName("Same block decorate weight and size")
    public void sameBlockDecorateWeightAndSize() {
        String text = "Original Bigger Text";
        PieceTable pt = new PieceTable(new Document(text));
        pt.decorate(1, 2, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        pt.decorate(1, 2, TextDecoration.builder().fontSize(20).build());
        Assertions.assertEquals(text, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("r"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD &&
                        ((TextDecoration) piece.getDecoration()).getFontSize() == 20)

        );
    }

    @Test
    @DisplayName("Same block multiple decoration across pieces")
    public void sameBlockMultiDecorateSpanningMultiplePieces() {
        PieceTable pt = new PieceTable(new Document(FACE_MODEL.getText() + " One Two Three"));
        pt.decorate(14, 27, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        pt.decorate(18, 21, TextDecoration.builder().fontPosture(FontPosture.ITALIC).build());
        Assertions.assertEquals("Original Text One Two Three", pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("One "))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("Two"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD &&
                        ((TextDecoration) piece.getDecoration()).getFontPosture() == FontPosture.ITALIC)
        );
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals(" Three"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
    }

    @Test
    @DisplayName("Multi block decorate")
    public void multiBlockDecorate() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        String insert = "Bigger ";
        pt.insert(insert, 9); // 'Original Bigger Text'
        pt.insert(insert, 9); // 'Original Bigger Bigger Text'
        pt.decorate(9, 15, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        Assertions.assertEquals("Original Bigger Bigger Text", pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("Bigger"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
    }

    @Test
    @DisplayName("Multi block decorate across pieces")
    public void multiBlockDecorateSpanningMultiplePieces() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        String insert = "Bigger ";
        pt.insert(insert, 9); // 'Original Bigger Text'
        pt.decorate(6, 18, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        Assertions.assertEquals("Original Bigger Text", pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("al "))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("Bigger "))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("Te"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
    }

    @Test
    @DisplayName("Multi block multiple decoration across pieces")
    public void multiBlockMultiDecorateSpanningMultiplePieces() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        String insert = "Bigger ";
        pt.insert(insert, 9); // 'Original Bigger Text'
        pt.decorate(6, 18, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        pt.decorate(9, 15, TextDecoration.builder().fontPosture(FontPosture.ITALIC).build());
        Assertions.assertEquals("Original Bigger Text", pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("al "))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("Bigger"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD &&
                                   ((TextDecoration) piece.getDecoration()).getFontPosture() == FontPosture.ITALIC)
        );
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("Te"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD)
        );
    }

    @Test
    @DisplayName("Multi block decorate weight and posture")
    public void multiBlockDecorateWeightAndPosture() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        String insert = "Bigger ";
        pt.insert(insert, 9); // 'Original Bigger Text'
        pt.insert(insert, 9); // 'Original Bigger Bigger Text'
        pt.decorate(9, 15, TextDecoration.builder().fontWeight(FontWeight.BOLD).build());
        pt.decorate(9, 15, TextDecoration.builder().fontPosture(FontPosture.ITALIC).build());
        Assertions.assertEquals("Original Bigger Bigger Text", pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("Bigger"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontWeight() == FontWeight.BOLD &&
                                   ((TextDecoration) piece.getDecoration()).getFontPosture() == FontPosture.ITALIC)
        );
    }

    @Test
    @DisplayName("Multi block decorate size and foreground color")
    public void multiBlockDecorateSizeAndColor() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        String insert = "Bigger ";
        pt.insert(insert, 9); // 'Original Bigger Text'
        pt.insert(insert, 9); // 'Original Bigger Bigger Text'
        pt.decorate(9, 15, TextDecoration.builder().fontSize(20).build());
        pt.decorate(9, 15, TextDecoration.builder().foreground("aqua").build());
        Assertions.assertEquals("Original Bigger Bigger Text", pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals("Bigger"))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontSize() == 20 &&
                        ((TextDecoration) piece.getDecoration()).getForeground().equals("aqua"))
        );
    }

    @Test
    @DisplayName("Appended text should use existing decoration")
    public void textAppendDecoration() {
        String appended = " and some";
        PieceTable pt = new PieceTable(FACE_MODEL);
        pt.decorate(0, FACE_MODEL.getText().length(), TextDecoration.builder().fontSize(20).build());
        pt.append(appended);
        Assertions.assertEquals(FACE_MODEL.getText() + appended, pt.getText());
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals(appended))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontSize() == 20));
    }

    @Test
    @DisplayName("Inserted text after decorated text")
    public void textInsertAfterDecoration() {
        String insert = "Bigger ";
        PieceTable pt = new PieceTable(FACE_MODEL);
        pt.decorate(0, FACE_MODEL.getText().length(), TextDecoration.builder().fontSize(20).build());
        pt.insert(insert, 9); // "Original Bigger Text"
        Assertions.assertEquals(
                new StringBuilder(FACE_MODEL.getText()).insert(9, insert).toString(),
                pt.getText()
        );
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals(insert))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontSize() == 20));
    }

    @Test
    @DisplayName("Inserted text after default decorated text")
    public void textInsertAfterDefaultDecoratedText() {
        String insert = "Bigger";
        PieceTable pt = new PieceTable(FACE_MODEL);
        double defaultFontSize = TextDecoration.builder().presets().build().getFontSize();
        pt.decorate(0, 8, TextDecoration.builder().fontSize(20).build());
        pt.insert(insert, 11); // "Original TeBiggerxt"
        Assertions.assertEquals(
                new StringBuilder(FACE_MODEL.getText()).insert(11, insert).toString(),
                pt.getText()
        );
        Assertions.assertTrue(pt.pieces.stream()
                .filter(piece -> piece.getInternalText().equals(insert))
                .anyMatch(piece -> ((TextDecoration) piece.getDecoration()).getFontSize() == defaultFontSize));
    }



    @Test void iteratorSupportsForwardBackwardAndClonedTraversalAcrossPieces() {
        var table = new PieceTable(new Document("a\nb"));
        table.insert("X", 1);
        var iterator = table.getCharacterIterator();
        assertEquals('a', iterator.first());
        assertEquals('X', iterator.next());
        var copy = (CharacterIterator) iterator.clone();
        assertEquals(iterator, copy);
        assertEquals(iterator.hashCode(), copy.hashCode());
        assertNotEquals(iterator, null);
        assertNotEquals(iterator, "X");
        assertEquals('\n', iterator.next());
        assertEquals('X', copy.current());
        assertNotEquals(iterator, copy);
        assertEquals('b', iterator.last());
        assertEquals(CharacterIterator.DONE, iterator.next());
        assertEquals(4, iterator.getIndex());
        assertEquals('b', iterator.previous());
        assertEquals('a', iterator.setIndex(0));
        assertEquals(CharacterIterator.DONE, iterator.previous());
        assertThrows(IllegalArgumentException.class, () -> iterator.setIndex(5));
        assertThrows(IllegalArgumentException.class, () -> table.charAt(-1));
        assertThrows(IllegalArgumentException.class, () -> table.charAt(4));
        assertEquals(CharacterIterator.DONE, new PieceTable(new Document()).getCharacterIterator().last());
    }

    @Test void invalidRangesAndDecorationsDoNotAlterContent() {
        var table = new PieceTable(new Document("abc", List.of(), 0));
        assertEquals("abc", table.getText());
        assertEquals(Selection.UNDEFINED, table.getInternalSelection(Selection.UNDEFINED));
        assertThrows(IllegalArgumentException.class, () -> table.getInternalSelection(null));
        assertThrows(IllegalArgumentException.class, () -> table.getText(-1, 2));
        assertThrows(IllegalArgumentException.class, () -> table.getText(0, -1));
        assertThrows(IllegalArgumentException.class, () -> table.getDecorationModelList(3, 4));
        assertThrows(IllegalArgumentException.class, () -> table.getDecorationModelList(0, -1));
        assertThrows(IllegalArgumentException.class, () -> table.decorate(0, 1, null));
        assertThrows(IllegalArgumentException.class, () -> table.decorate(-1, 1, TextDecoration.builder().build()));
        assertThrows(IllegalArgumentException.class, () -> table.decorate(4, 5, ParagraphDecoration.builder().build()));
        assertThrows(IllegalArgumentException.class, () -> table.decorate(4, 5, new ImageDecoration("file:///img")));
        table.insert("", 1);
        assertEquals("abc", table.getText());
        assertTrue(table.toString().contains("abc"));
    }

    @Test void imageAtEndKeepsTheLastCharacterAndCanBeReinsertedAfterUndo() {
        var table = new PieceTable(new Document("abc"));
        var image = new ImageDecoration("file:///img");
        table.decorate(3, 0, image);
        assertEquals(4, table.getTextLength());
        assertEquals("abc", table.getText(0, 3));
        assertEquals(image, table.getDecorationAtCaret(4));
        table.undo();
        assertEquals("abc", table.getText());
        table.redo();
        assertEquals(image, table.getDecorationAtCaret(4));
        assertEquals("abc", table.getText(0, 3));
    }

    @Test void imageInsertionAtStartRetainsSurroundingTextThroughUndoAndRedo() {
        var table = new PieceTable(new Document("abc"));
        var image = new ImageDecoration("file:///img");
        table.decorate(0, 0, image);
        assertEquals(4, table.getTextLength());
        assertEquals(image, table.getDecorationAtCaret(1));
        assertEquals("abc", table.getText(1, 4));
        table.undo();
        assertEquals("abc", table.getText());
        table.redo();
        assertEquals(image, table.getDecorationAtCaret(1));
        assertEquals("abc", table.getText(1, 4));
    }

    @Test void pieceOffsetsAndNonTextDecorationsStayBoundToTheirSource() {
        var table = new PieceTable(new Document("abc"));
        var piece = new Piece(table, Piece.BufferType.ORIGINAL, 0, 3);
        assertEquals("abc", piece.getInternalText());
        piece.validateOffset(2);
        assertThrows(IllegalArgumentException.class, () -> piece.validateOffset(-1));
        assertThrows(IllegalArgumentException.class, () -> piece.validateOffset(3));
        var image = new ImageDecoration("file:///img");
        var imagePiece = new Piece(table, Piece.BufferType.ORIGINAL, 0, 1, image);
        assertSame(image, imagePiece.copy(0, 1, TextDecoration.builder().presets().build()).getDecoration());
    }

    @Test void partialFinalParagraphDecorationInheritsSpacingAndInsetsThroughHistory() {
        var paragraph = ParagraphDecoration.builder().presets().spacing(5).leftInset(10).build();
        var text = TextDecoration.builder().presets().build();
        var table = new PieceTable(new Document("abc\n", List.of(
                new DecorationModel(0, 4, text, paragraph),
                new DecorationModel(4, 0, text, paragraph)), 0));
        var centered = ParagraphDecoration.builder().alignment(javafx.scene.text.TextAlignment.CENTER).build();
        table.decorate(4, 4, centered);
        var result = table.getParagraphDecorationAtCaret(4);
        assertEquals(javafx.scene.text.TextAlignment.CENTER, result.getAlignment());
        assertEquals(5, result.getSpacing());
        assertEquals(10, result.getLeftInset());
        assertEquals(paragraph, table.getParagraphDecorationAtCaret(0));
        table.undo();
        assertEquals(paragraph, table.getParagraphDecorationAtCaret(4));
        table.redo();
        assertEquals(result, table.getParagraphDecorationAtCaret(4));
        assertEquals("abc\n", table.getText());
    }

    @Test void largeDeletionsRetainIndexedCharacterPositionsOnUndoAndRedo() {
        var text = "😀".repeat(1100) + "tail";
        var table = new PieceTable(new Document(text));
        assertEquals(2200, table.getExportedPosition(1100));
        table.delete(0, 1099);
        assertEquals("😀tail", table.getText());
        assertEquals(2, table.getExportedPosition(1));
        assertEquals('t', table.charAt(1));
        table.undo();
        assertEquals(text, table.getText());
        assertEquals(1100, table.getInternalPosition(2200));
        table.redo();
        assertEquals("😀tail", table.getText());
        assertEquals(5, table.getTextLength());
    }
}
