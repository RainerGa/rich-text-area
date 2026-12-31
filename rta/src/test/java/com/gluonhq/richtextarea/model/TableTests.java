/*
 * Copyright (c) 2023, Gluon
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

import com.gluonhq.richtextarea.Direction;
import com.gluonhq.richtextarea.Selection;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

public class TableTests {

    @Test
    void diagnosticsShowRowsAndEmojiWithoutChangingTheTable() {
        var logger = Table.LOGGER;
        var originalLevel = logger.getLevel();
        var messages = new java.util.ArrayList<String>();
        var handler = new java.util.logging.Handler() {
            @Override public void publish(java.util.logging.LogRecord record) {
                messages.add(record.getMessage());
            }
            @Override public void flush() {}
            @Override public void close() {}
        };
        logger.addHandler(handler);
        try {
            for (String ending : List.of("", "\n")) {
                var buffer = new PieceTable(new Document("😀\u200bB\u200bC\u200bD" + ending)).originalText;
                var table = new Table(buffer, 7, 2, 2);
                String original = buffer.getInternalText();
                logger.setLevel(java.util.logging.Level.INFO);
                table.printTable();
                Assertions.assertTrue(messages.isEmpty());
                logger.setLevel(java.util.logging.Level.FINE);
                table.printTable();
                Assertions.assertEquals(List.of("Table:\nⓔ|B|\nC|D]"), messages);
                Assertions.assertEquals(original, buffer.getInternalText());
                messages.clear();
            }
        } finally {
            logger.removeHandler(handler);
            logger.setLevel(originalLevel);
        }
    }

    @Test
    void rowNavigationUsesInternalOffsetsAndPreservesTheColumnAcrossEmptyCells() {
        var buffer = new PieceTable(new Document("😀\u200b\u200bC\u200bDE\n")).originalText;
        var table = new Table(buffer, 5, 2, 2);
        Assertions.assertEquals(List.of(6, 7, 9, 12), table.getTablePositions());
        Assertions.assertEquals(1, table.getNextRow(6, Direction.DOWN));
        Assertions.assertEquals(0, table.getNextRow(6, Direction.UP));
        Assertions.assertEquals(1, table.getNextColumn(6, Direction.FORWARD));
        Assertions.assertEquals(0, table.getNextColumn(6, Direction.BACK));
        Assertions.assertEquals(5, table.getCaretAt(7, Direction.UP));
        Assertions.assertEquals(7, table.getCaretAt(6, Direction.DOWN));
        Assertions.assertEquals(7, table.getCaretAt(11, Direction.UP));
        Assertions.assertEquals(12, table.getCaretAt(8, Direction.DOWN));
        Assertions.assertEquals(3, table.getRowLength(5));
        Assertions.assertEquals(5, table.getRowLength(10));
        Assertions.assertEquals(9, table.getCaretAtNextRow(6, Direction.DOWN));
        Assertions.assertEquals(12, table.getCaretAtNextRow(7, Direction.DOWN));
        Assertions.assertEquals(6, table.getCaretAtNextRow(9, Direction.UP));
        Assertions.assertEquals(7, table.getCaretAtNextRow(11, Direction.UP));
        Assertions.assertEquals(4, table.getCaretAtNextRow(7, Direction.UP));
        Assertions.assertEquals(13, table.getCaretAtNextRow(11, Direction.DOWN));
        Assertions.assertTrue(table.isCaretAtEmptyCell(7));
        Assertions.assertFalse(table.isCaretAtEmptyCell(6));
        Assertions.assertTrue(table.isCaretAtStartOfCell(8));
        Assertions.assertFalse(table.isCaretAtStartOfCell(9));
        Assertions.assertEquals(new Selection(5, 6), table.getCellSelection(6));
        Assertions.assertEquals(new Selection(10, 12), table.getCellSelection(12));
        Assertions.assertEquals(List.of(5, 6), table.selectNextCell(7, Direction.BACK));
        Assertions.assertEquals(List.of(7, 7), table.selectNextCell(8, Direction.BACK));
        Assertions.assertEquals(List.of(8, 9), table.selectNextCell(10, Direction.BACK));
        Assertions.assertEquals(List.of(8, 9), table.selectNextCell(7, Direction.FORWARD));
    }

    @Test
    void singleCellWithoutNewlineClampsStartAndEndsAtDocumentBoundary() {
        var table = new Table(new UnitBuffer(new TextUnit("end")), 0, 1, 1);
        Assertions.assertEquals(0, table.getCaretAtNextRow(0, Direction.UP));
        Assertions.assertEquals(3, table.getCaretAtNextRow(3, Direction.DOWN));
        Assertions.assertEquals(List.of(0), table.selectNextCell(0, Direction.BACK));
        Assertions.assertEquals(List.of(3), table.selectNextCell(3, Direction.FORWARD));
        Assertions.assertEquals(4, table.getRowLength(3));
    }

    @Test
    void widthsMustMatchTheColumnsAndBeFiniteAndPositive() {
        Assertions.assertThrows(IllegalArgumentException.class,
                () -> new TableDecoration(1, 2, null, new double[] {1}));
        for (double width : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            Assertions.assertThrows(IllegalArgumentException.class,
                    () -> new TableDecoration(1, 2, null, new double[] {1, width}));
        }
        var original = new TableDecoration(1, 2, null, new double[] {1, 3});
        var equal = new TableDecoration(1, 2, null, new double[] {1, 3});
        Assertions.assertEquals(original, equal);
        Assertions.assertEquals(original.hashCode(), equal.hashCode());
        Assertions.assertNotEquals(original, new TableDecoration(1, 2, null, new double[] {3, 1}));
        Assertions.assertNotEquals(original, new TableDecoration(2, 2));
        Assertions.assertNotEquals(original, new TableDecoration(1, 1));
        Assertions.assertNotEquals(original, null);
        Assertions.assertNotEquals(original, "table");
    }

    private static final TableDecoration tableDecoration = new TableDecoration(1, 3);
    private static final Document FACE_MODEL = new Document(
            "One\u200bText\u200bname!\u200bend\n",
            List.of(new DecorationModel(0, 19,
                    TextDecoration.builder().presets().build(),
                    ParagraphDecoration.builder().tableDecoration(tableDecoration).build())),
            0);

    private static final Document FACE_MODEL_WITH_EMOJI = new Document(
            "One \ud83d\ude00\u200bText\u200bname!\u200bend\n",
            List.of(new DecorationModel(0, 22,
                    TextDecoration.builder().presets().build(),
                    ParagraphDecoration.builder().tableDecoration(tableDecoration).build())),
            0);

    @Test
    @DisplayName("Table: table with text")
    public void originalTextIntact() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertEquals(FACE_MODEL.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 1, 4);
        Assertions.assertEquals(pt.getTextLength() - 1, table.getTableTextLength()); // 18
    }

    @Test
    @DisplayName("Table: table with text and emoji")
    public void originalTextIntactWithEmoji() {
        PieceTable pt = new PieceTable(FACE_MODEL_WITH_EMOJI);
        Assertions.assertEquals(FACE_MODEL_WITH_EMOJI.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 1, 4);
        Assertions.assertEquals(pt.getTextLength() - 1, table.getTableTextLength()); // 21
    }

    @Test
    void insertingAtEitherSideOfEachColumnPreservesEveryRowAtNonzeroOffsets() {
        for (String ending : List.of("", "\n")) {
            String text = "😀\u200bB\u200bC\u200bD\u200b\u200bF\u200bG\u200bH\u200bI" + ending;
            var buffer = new PieceTable(new Document(text)).originalText;
            var table = new Table(buffer, 17, 3, 3);
            var expected = List.of(
                    "|😀|B|C||D||F||G|H|I",
                    "😀||B|C|D|||F|G||H|I",
                    "😀|B||C|D|||F|G|H||I",
                    "😀|B|C||D||F||G|H|I|");
            for (int cell = 0; cell < 9; cell++) {
                int caret = table.getTablePositions().get(cell);
                int column = cell % 3;
                Assertions.assertEquals(expected.get(column).replace('|', '\u200b'),
                        table.addColumnAndGetTableText(caret, Direction.BACK).getText());
                Assertions.assertEquals(expected.get(column + 1).replace('|', '\u200b'),
                        table.addColumnAndGetTableText(caret, Direction.FORWARD).getText());
                Assertions.assertEquals(text, buffer.getText());
            }
        }
    }

    @org.junit.jupiter.api.TestFactory
    java.util.stream.Stream<org.junit.jupiter.api.DynamicTest> insertedColumnsCanBeRemovedFromAnyRow() {
        var grids = List.of("😀|A|B|C|D|😀", "|A||B||", "A|😀|C|D|😀|F", "😀|😀|😀|😀|😀|😀");
        return grids.stream().flatMap(grid -> java.util.stream.Stream.of("", "\n").flatMap(ending ->
                java.util.stream.IntStream.range(0, 6).boxed().flatMap(cell ->
                        java.util.stream.Stream.of(Direction.BACK, Direction.FORWARD).map(direction ->
                                org.junit.jupiter.api.DynamicTest.dynamicTest(grid + " " + cell + " " + direction
                                        + (ending.isEmpty() ? " EOF" : " LF"),
                                        () -> assertColumnRoundTrip(grid, ending, cell, direction))))));
    }

    private static void assertColumnRoundTrip(String grid, String ending, int cell, Direction direction) {
        String text = grid.replace('|', '\u200b');
        var buffer = new PieceTable(new Document(text + ending)).originalText;
        int offset = 13;
        var table = new Table(buffer, offset, 2, 3);
        int caret = table.getTablePositions().get(cell);
        int column = cell % 3 + (direction == Direction.FORWARD ? 1 : 0);
        var added = table.addColumnAndGetTableText(caret, direction);
        var expected = new java.util.ArrayList<>(List.of(grid.split("\\|", -1)));
        expected.add(3 + column, "");
        expected.add(column, "");
        Assertions.assertEquals(String.join("\u200b", expected), added.getText());
        var expanded = new Table(added, offset, 2, 4);
        int target = expanded.getTablePositions().get(cell / 3 * 4 + column);
        Assertions.assertTrue(expanded.isCaretAtEmptyCell(target));
        Assertions.assertEquals(text, expanded.removeColumnAndGetText(target).getText());
        Assertions.assertEquals(text + ending, buffer.getText());
    }

    @Test
    void removingAColumnHandlesAnEmptyBufferAndAnEmojiAsTheLastUnit() {
        var single = new Table(new UnitBuffer(new TextUnit("A")), 4, 1, 1);
        Assertions.assertEquals("", single.removeColumnAndGetText(4).getText());
        var buffer = new PieceTable(new Document("A\u200b😀")).originalText;
        var table = new Table(buffer, 4, 1, 2);
        Assertions.assertEquals("😀", table.removeColumnAndGetText(4).getText());
        Assertions.assertEquals("A\u200b😀", buffer.getText());
    }

    @Test
    @DisplayName("Table: table with four columns")
    public void tablePositions1x4() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertEquals(FACE_MODEL.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 1, 4);
        List<Integer> tablePositions = table.getTablePositions();
        Assertions.assertEquals(table.getRows() * table.getColumns(), tablePositions.size()); // 4
        Assertions.assertEquals("[3, 8, 14, 18]", tablePositions.toString());
        int col = 0;
        for (int i = 0; i <= 18; i++) {
            Assertions.assertEquals(0, table.getCurrentRow(i));
            Assertions.assertEquals(col, table.getCurrentColumn(i));
            if (i == tablePositions.get(col)) {
                col++;
            }
        }
    }

    @Test
    @DisplayName("Table: table with four columns and emoji")
    public void tableEmojiPositions1x4() {
        PieceTable pt = new PieceTable(FACE_MODEL_WITH_EMOJI);
        Assertions.assertEquals(FACE_MODEL_WITH_EMOJI.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 1, 4);
        List<Integer> tablePositions = table.getTablePositions();
        Assertions.assertEquals(table.getRows() * table.getColumns(), tablePositions.size()); // 4
        Assertions.assertEquals("[5, 10, 16, 20]", tablePositions.toString());
        int col = 0;
        for (int i = 0; i <= 20; i++) {
            Assertions.assertEquals(0, table.getCurrentRow(i));
            Assertions.assertEquals(col, table.getCurrentColumn(i));
            if (i == tablePositions.get(col)) {
                col++;
            }
        }
    }

    @Test
    @DisplayName("Table: 2x2 table")
    public void tablePositions2x2() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertEquals(FACE_MODEL.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 2, 2);
        List<Integer> tablePositions = table.getTablePositions();
        Assertions.assertEquals(table.getRows() * table.getColumns(), tablePositions.size()); // 4
        Assertions.assertEquals("[3, 8, 14, 18]", tablePositions.toString());
        for (int i = 0; i <= 18; i++) {
            Assertions.assertEquals(i <= tablePositions.get(1) ? 0 : 1, table.getCurrentRow(i));
            Assertions.assertEquals(i <= tablePositions.get(0) ||
                    (tablePositions.get(1) < i && i <= tablePositions.get(2)) ? 0 : 1, table.getCurrentColumn(i));
        }
    }

    @Test
    @DisplayName("Table: 2x2 table with emoji")
    public void tableEmojiPositions2x2() {
        PieceTable pt = new PieceTable(FACE_MODEL_WITH_EMOJI);
        Assertions.assertEquals(FACE_MODEL_WITH_EMOJI.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 2, 2);
        List<Integer> tablePositions = table.getTablePositions();
        Assertions.assertEquals(table.getRows() * table.getColumns(), tablePositions.size()); // 4
        Assertions.assertEquals("[5, 10, 16, 20]", tablePositions.toString());
        for (int i = 0; i <= 21; i++) {
            Assertions.assertEquals(i <= tablePositions.get(1) ? 0 : 1, table.getCurrentRow(i));
            Assertions.assertEquals(i <= tablePositions.get(0) ||
                    (tablePositions.get(1) < i && i <= tablePositions.get(2)) ? 0 : 1, table.getCurrentColumn(i));
        }
    }

    @Test
    @DisplayName("Table: 2x2 table + column")
    public void addColumnToTable2x2() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertEquals(FACE_MODEL.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 2, 2);
        UnitBuffer newBuffer = table.addColumnAndGetTableText(0, Direction.BACK);
        Assertions.assertEquals("\u200bOne\u200bText\u200b\u200bname!\u200bend", newBuffer.getText());
        newBuffer = table.addColumnAndGetTableText(0, Direction.FORWARD);
        Assertions.assertEquals("One\u200b\u200bText\u200bname!\u200b\u200bend", newBuffer.getText());
        newBuffer = table.addColumnAndGetTableText(4, Direction.FORWARD);
        Assertions.assertEquals("One\u200bText\u200b\u200bname!\u200bend\u200b", newBuffer.getText());
    }

    @Test
    @DisplayName("Table: 2x2 table with emoji + column")
    public void addColumnToTableEmoji2x2() {
        PieceTable pt = new PieceTable(FACE_MODEL_WITH_EMOJI);
        Assertions.assertEquals(FACE_MODEL_WITH_EMOJI.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 2, 2);
        UnitBuffer newBuffer = table.addColumnAndGetTableText(0, Direction.BACK);
        Assertions.assertEquals("\u200bOne \ud83d\ude00\u200bText\u200b\u200bname!\u200bend", newBuffer.getText());
        newBuffer = table.addColumnAndGetTableText(0, Direction.FORWARD);
        Assertions.assertEquals("One \ud83d\ude00\u200b\u200bText\u200bname!\u200b\u200bend", newBuffer.getText());
        newBuffer = table.addColumnAndGetTableText(7, Direction.FORWARD);
        Assertions.assertEquals("One \ud83d\ude00\u200bText\u200b\u200bname!\u200bend\u200b", newBuffer.getText());
    }

    @Test
    @DisplayName("Table: 2x2 table - column")
    public void removeColumnFromTable2x2() {
        PieceTable pt = new PieceTable(FACE_MODEL);
        Assertions.assertEquals(FACE_MODEL.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 2, 2);
        UnitBuffer newBuffer = table.removeColumnAndGetText(0);
        Assertions.assertEquals("Text\u200bend", newBuffer.getText());
        newBuffer = table.removeColumnAndGetText(4);
        Assertions.assertEquals("One\u200bname!", newBuffer.getText());
    }

    @Test
    @DisplayName("Table: 2x2 table with emoji - column")
    public void removeColumnFromTableEmoji2x2() {
        PieceTable pt = new PieceTable(FACE_MODEL_WITH_EMOJI);
        Assertions.assertEquals(FACE_MODEL_WITH_EMOJI.getText(), pt.getText());
        Table table = new Table(pt.originalText, 0, 2, 2);
        UnitBuffer newBuffer = table.removeColumnAndGetText(0);
        Assertions.assertEquals("Text\u200bend", newBuffer.getText());
        newBuffer = table.removeColumnAndGetText(7);
        Assertions.assertEquals("One \ud83d\ude00\u200bname!", newBuffer.getText());
    }

}
