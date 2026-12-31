package com.gluonhq.richtextarea.model;

import javafx.geometry.Insets;
import javafx.scene.paint.Color;
import org.junit.jupiter.api.Test;

import java.io.*;

import static org.junit.jupiter.api.Assertions.*;

/** Regression contracts for the public API actually shipped by this fork. */
class ForkFeaturesTest {
    @Test void sparseTextStylesInheritDefaultsAndExplicitFlagsOverrideThem() {
        var empty = TextDecoration.builder().build();
        assertFalse(empty.isUnderline());
        assertFalse(empty.isStrikethrough());
        assertEquals("", empty.getCodeLanguage());
        assertTrue(empty.toString().contains(", -, -]"));
        assertEquals(TextDecoration.builder().presets().codeLanguage(null).build(), empty.normalize(empty));
        var base = TextDecoration.builder().presets().underline(true).strikethrough(true)
                .codeLanguage("java").url("https://example.org").build();
        assertEquals(base, empty.normalize(base));
        assertEquals(base.hashCode(), empty.normalize(base).hashCode());
        var override = TextDecoration.builder().underline(false).strikethrough(false).build().normalize(base);
        assertFalse(override.isUnderline());
        assertFalse(override.isStrikethrough());
        assertEquals("java", override.getCodeLanguage());
        assertNotEquals(base, override);
        assertNotEquals(base, TextDecoration.builder().fromDecoration(base).underline(false).build());
        assertNotEquals(base, TextDecoration.builder().fromDecoration(base).strikethrough(false).build());
        assertNotEquals(base, TextDecoration.builder().fromDecoration(base).foreground("red").build());
        assertNotEquals(base, TextDecoration.builder().fromDecoration(base).fontFamily("Serif").build());
        assertNotEquals(base, TextDecoration.builder().fromDecoration(base).url(null).build());
        assertNotEquals(base, TextDecoration.builder().fromDecoration(base).codeLanguage("xml").build());
        for (String invalid : java.util.List.of("java\r", "java\n")) {
            assertThrows(IllegalArgumentException.class, () -> TextDecoration.builder().codeLanguage(invalid));
        }
    }

    @Test void paragraphValueTracksIndividualInsetsNumberingAndTableShape() {
        var base = ParagraphDecoration.builder().presets().startNumber(7)
                .pageBreakBefore(true).pageBreakAfter(true).build();
        var partial = ParagraphDecoration.builder().build();
        assertEquals(1, partial.getStartNumber());
        assertFalse(partial.hasTableDecoration());
        assertEquals(base, partial.normalize(base));
        assertEquals(base.hashCode(), partial.normalize(base).hashCode());
        assertNotEquals(base, ParagraphDecoration.builder().fromDecoration(base).topInset(1).build());
        assertNotEquals(base, ParagraphDecoration.builder().fromDecoration(base).rightInset(1).build());
        assertNotEquals(base, ParagraphDecoration.builder().fromDecoration(base).bottomInset(1).build());
        assertNotEquals(base, ParagraphDecoration.builder().fromDecoration(base).leftInset(1).build());
        assertNotEquals(base, ParagraphDecoration.builder().fromDecoration(base).startNumber(8).build());
        assertNotEquals(base, ParagraphDecoration.builder().fromDecoration(base).pageBreakBefore(false).build());
        assertNotEquals(base, ParagraphDecoration.builder().fromDecoration(base).pageBreakAfter(false).build());
        assertNotEquals(base, null);
        assertNotEquals(base, "paragraph");
        assertEquals(7, base.normalize(ParagraphDecoration.builder().presets().build()).getStartNumber());
        var table = ParagraphDecoration.builder().fromDecoration(base).tableDecoration(new TableDecoration(2, 1)).build();
        assertTrue(table.hasTableDecoration());
        assertNotEquals(base, table);
        assertFalse(ParagraphDecoration.builder().tableDecoration(new TableDecoration(2, 0)).build().hasTableDecoration());
        var paragraph = new Paragraph(1, 4, base);
        assertEquals(new Paragraph(1, 4, base), paragraph);
        assertNotEquals(new Paragraph(2, 4, base), paragraph);
        assertNotEquals(new Paragraph(1, 4, table), paragraph);
        assertNotEquals("paragraph", paragraph);
    }

    @Test void insertionRejectsInvalidCoordinatesAndRangeLookupsDoNotJoinSeparateUnits() {
        var buffer = new UnitBuffer(java.util.List.of(new TextUnit(""), new TextUnit("ab"), new TextUnit("cd")));
        buffer.insert(new TextUnit("x"), -1);
        buffer.insert(new TextUnit("y"), 5);
        assertEquals("abcd", buffer.getInternalText());
        assertTrue(buffer.getUnitWithRange(1, 3).isEmpty());
        assertTrue(buffer.getUnitWithRange(4, 5).isEmpty());
        buffer.insert(new TextUnit("z"), 1);
        assertEquals("azbcd", buffer.getInternalText());
        assertEquals("z", buffer.getUnitWithRange(1, 2).getText());
        assertFalse(buffer.isEmpty());
        buffer.getUnitList().clear();
        assertTrue(buffer.isEmpty());
        assertEquals(0, buffer.length());
    }

    @Test void indexedRangesMatchLinearSearchAfterPublicListMutations() {
        var buffer = new UnitBuffer(java.util.List.of(new TextUnit(""), new TextUnit("abc"),
                new TextUnit(""), new ImageUnit("image"), new TextUnit("日本語")));
        assertRanges(buffer);
        buffer.append(new TextUnit("last")); assertRanges(buffer);
        buffer.getUnitList().set(1, new TextUnit("x")); assertRanges(buffer);
        buffer.getUnitList().subList(1, 3).clear(); assertRanges(buffer);
        var iterator = buffer.getUnitList().listIterator();
        iterator.next(); iterator.add(new TextUnit("added")); assertRanges(buffer);
        iterator.previous(); iterator.set(new TextUnit("changed")); assertRanges(buffer);
        iterator.remove(); assertRanges(buffer);
        buffer.getUnitList().replaceAll(unit -> new TextUnit(unit.getText() + "!")); assertRanges(buffer);
        buffer.insert(new TextUnit("insert"), 2); assertRanges(buffer);
        buffer.remove(1, 4); assertRanges(buffer);
        buffer.getInternalText();
        buffer.getUnitList().clear();
        assertEquals("", buffer.getInternalText()); assertRanges(buffer);
        buffer.append(new TextUnit("rebuilt")); assertRanges(buffer);
    }

    @Test void userUnitsMayChangeLengthWithoutChangingTheList() {
        var value = new StringBuilder("a");
        Unit dynamic = new Unit() {
            @Override public String getText() { return value.toString(); }
            @Override public String getInternalText() { return getText(); }
            @Override public int length() { return value.length(); }
            @Override public boolean isEmpty() { return value.isEmpty(); }
        };
        var buffer = new UnitBuffer(java.util.List.of(dynamic, new TextUnit("tail")));
        assertRanges(buffer);
        value.append("longer"); assertRanges(buffer);
        buffer.getUnitList().set(0, new TextUnit("fixed"));
        assertFalse(buffer.hasDynamicUnits());
        assertRanges(buffer);
        buffer.getUnitList().set(0, dynamic);
        assertTrue(buffer.hasDynamicUnits());
        value.setLength(0);
        assertRanges(buffer);
        buffer.getUnitList().remove(dynamic); assertRanges(buffer);
        var emoji = new com.gluonhq.emoji.Emoji(); emoji.setUnified("1F600");
        buffer.getUnitList().addFirst(new EmojiUnit(emoji)); assertRanges(buffer);
        emoji.setUnified("--"); assertRanges(buffer);
    }

    @Test void clearingALargeSublistReindexesTheSurvivingUnits() {
        var buffer = new UnitBuffer(java.util.Collections.nCopies(2050, new TextUnit("ab")));
        assertEquals(4100, buffer.length());
        assertEquals("ab", buffer.getUnitWithRange(4098, 4100).getText());
        buffer.getUnitList().subList(1, 2049).clear();
        assertEquals("abab", buffer.getInternalText());
        assertRanges(buffer);
        buffer.append(new TextUnit("end"));
        assertRanges(buffer);
    }

    @Test void emojiTextAndRangesTrackMutableSharedMetadata() {
        var first = new com.gluonhq.emoji.Emoji();
        first.setUnified("1F600");
        var second = new com.gluonhq.emoji.Emoji();
        second.setUnified("1F601");
        var head = new TextUnit("head");
        var firstUnit = new EmojiUnit(first);
        var secondUnit = new EmojiUnit(second);
        var buffer = new UnitBuffer(java.util.List.of(head, firstUnit, new TextUnit("middle"),
                secondUnit, firstUnit, new TextUnit("tail")));
        assertRanges(buffer);
        first.setUnified("--");
        assertRanges(buffer);
        second.setUnified("1F602-200D-1F600");
        assertRanges(buffer);
        assertEquals("", firstUnit.getText());
        assertEquals(second.character(), secondUnit.getText());
        first.setUnified("1F603");
        assertEquals(first.character(), firstUnit.getText());
        assertRanges(buffer);
        buffer.getUnitList().remove(firstUnit);
        assertRanges(buffer);
        second.setUnified("invalid");
        assertSame(head, buffer.getUnitWithRange(0, 3));
        assertThrows(NumberFormatException.class, () -> buffer.getUnitWithRange(10, 11));
        second.setUnified("1F601");
        assertRanges(buffer);
        var calls = new java.util.concurrent.atomic.AtomicInteger();
        var custom = new com.gluonhq.emoji.Emoji() {
            @Override public String character() {
                calls.incrementAndGet();
                return "x";
            }
        };
        // A custom implementation must retain its sequential evaluation order.
        buffer.getUnitList().addLast(new EmojiUnit(custom));
        assertSame(head, buffer.getUnitWithRange(0, 3));
        assertEquals(0, calls.get());
        var customUnit = new EmojiUnit(custom);
        assertEquals("x", customUnit.getText());
        assertEquals("x", customUnit.getText());
        assertEquals(2, calls.get());
        buffer.getUnitList().removeLast();
        assertRanges(buffer);
        buffer.getUnitList().removeIf(unit -> unit instanceof EmojiUnit);
        assertRanges(buffer);
    }

    private static void assertRanges(UnitBuffer buffer) {
        int length = buffer.length();
        for (int start = -1; start <= length + 1; start++) {
            for (int end = -1; end <= length + 1; end++) {
                Unit expected = null; int position = 0;
                for (Unit unit : buffer.getUnitList()) {
                    if (unit.isEmpty()) continue;
                    if (position <= start && end <= position + unit.length()) { expected = unit; break; }
                    position += unit.length();
                }
                Unit actual = buffer.getUnitWithRange(start, end);
                if (expected == null) assertTrue(actual.isEmpty(), "No unit contains the range");
                else assertSame(expected, actual, "Indexed lookup must retain boundary semantics");
            }
        }
    }

    @Test void unlinkedImagesHaveNullSafeValueEquality() {
        var first = new ImageDecoration("data:image/png;base64,AAAA", 1, 1, null);
        var second = new ImageDecoration("data:image/png;base64,AAAA", 1, 1, null);
        assertEquals(first, second); assertEquals(second, first); assertEquals(first.hashCode(), second.hashCode());
        assertNotEquals(first, new ImageDecoration(first.getUrl(), 1, 1, "https://example.org"));
        assertEquals(new ImageDecoration(null), new ImageDecoration(null));
    }
    @Test void emptyTypingStylesDoNotHideLaterTextAfterUndoAndRedo() {
        for (String prefix : java.util.List.of("", "one😀\n")) {
            PieceTable table = new PieceTable(new Document(prefix));
            int end = table.getTextLength();
            var heading = TextDecoration.builder().presets().fontSize(24).build();
            for (int iteration = 0; iteration < 8; iteration++) {
                table.decorate(end, end, heading);
                table.undo();
                table.redo();
                table.setDecorationAtCaret((TextDecoration) table.getDecorationAtCaret(end));
                table.append("Z");
                assertEquals(prefix + "Z", table.getText());
                assertEquals(24.0, ((TextDecoration) table.getDecorationAtCaret(end + 1)).getFontSize());
                table.undo();
                assertEquals(prefix, table.getText());
                table.redo();
                assertEquals(prefix + "Z", table.getText());
                table.undo();
            }
        }
    }

    @Test void exportedCoordinatesUsePieceSlicesAfterMiddleEditsAndAtomicEmoji() {
        var table = new PieceTable(new Document("abcdef"));
        table.insert("X", 3);
        for (int i = 0; i <= 7; i++) assertEquals(i, table.getExportedPosition(i));
        table.delete(2, 3);
        for (int i = 0; i <= 4; i++) assertEquals(i, table.getExportedPosition(i));
        table.undo();
        for (int i = 0; i <= 7; i++) assertEquals(i, table.getExportedPosition(i));
        table = new PieceTable(new Document("abcdef")); table.insert("😀", 3);
        assertEquals(7, table.getTextLength());
        for (int i = 0; i <= 7; i++) assertEquals(i <= 3 ? i : i + 1, table.getExportedPosition(i));
        table.undo(); assertEquals(6, table.getExportedPosition(6));
        table.redo(); assertEquals(8, table.getExportedPosition(7));
    }

    @Test void landscapeMarginsSurviveSerialization() throws Exception {
        PageFormat format = PageFormat.builder().pageSize(PageFormat.PageSize.LETTER)
                .orientation(PageFormat.Orientation.LANDSCAPE).margins(new Insets(12, 24, 36, 48)).build();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream output = new ObjectOutputStream(bytes)) { output.writeObject(format); }
        PageFormat restored;
        try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            restored = (PageFormat) input.readObject();
        }
        assertEquals(792, restored.getWidth());
        assertEquals(612, restored.getHeight());
        assertEquals(720, restored.getContentWidth());
        assertEquals(564, restored.getContentHeight());
        assertEquals(format.getMargins(), restored.getMargins());
    }

    @Test void documentFieldsRetainUserValuesAndTypes() {
        Fields.DocumentTitleField title = new Fields.DocumentTitleField("Title");
        title.setTitle("Release 😀");
        assertEquals("Release 😀", title.getValue());
        assertEquals(Field.FieldType.DOCUMENT_TITLE, title.getType());
        Fields.VariableField variable = new Fields.VariableField("Customer");
        variable.setValue("Müller – 10 €");
        assertEquals("Müller – 10 €", variable.getValue());
        assertEquals("Customer", variable.getName());
        assertEquals(Field.FieldType.VARIABLE, variable.getType());
    }

    @Test void registryCanReplaceAndRemoveNamedStyles() {
        StyleRegistry registry = StyleRegistry.createDefault();
        Style first = Style.textStyle("Custom").fontSize(14).textFill(Color.RED).build();
        registry.addStyle(first);
        assertSame(first, registry.getStyle("Custom"));
        Style replacement = Style.textStyle("Custom").fontSize(18).textFill(Color.BLUE).build();
        registry.addStyle(replacement);
        assertSame(replacement, registry.getStyle("Custom"));
        assertEquals(1, registry.getStyleNames().stream().filter("Custom"::equals).count());
        assertEquals(Color.BLUE, registry.getStyle("Custom").getTextFill());
        registry.removeStyle("Custom");
        assertNull(registry.getStyle("Custom"));
        assertNotNull(registry.getDefaultParagraphStyle());
        assertNotNull(registry.getDefaultTextStyle());
    }
}
