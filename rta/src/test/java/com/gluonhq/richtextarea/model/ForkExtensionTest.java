/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea.model;

import javafx.geometry.Insets;
import javafx.scene.paint.Color;
import javafx.scene.text.FontPosture;
import javafx.scene.text.TextAlignment;
import java.io.*;
import java.util.*;
import javafx.scene.text.FontWeight;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ForkExtensionTest {
    @Test void published35DocumentRemainsReadableWithNewModelDefaults() throws Exception {
        try (var stream = getClass().getResourceAsStream("/compatibility/3.5-RG-document.ser");
                var input = new ObjectInputStream(Objects.requireNonNull(stream))) {
            var document = (Document) input.readObject();
            assertEquals("legacy 😀", document.getText());
            assertEquals(DocumentAttributes.EMPTY, document.getAttributes());
            var run = document.getDecorations().getFirst();
            assertEquals(FontWeight.BOLD, ((TextDecoration) run.getDecoration()).getFontWeight());
            assertEquals(1, run.getParagraphDecoration().getTableDecoration().getColumns());
            assertArrayEquals(new double[0], run.getParagraphDecoration().getTableDecoration().getColumnWidths());
        }
    }

    @Test void metadataAndAnnotationsEnforceInclusiveSizeAndRangeLimits() {
        var tags = new HashMap<String, String>();
        for (int i = 0; i < 32; i++) tags.put("tag" + i, "value");
        var note = new DocumentAttributes.Annotation("a", 3, 3, "note", "x".repeat(16384), tags);
        tags.put("extra", "value");
        assertEquals(32, note.tags().size());
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentAttributes.Annotation("a", 0, 0, "note", "", tags));
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentAttributes.Annotation("a", -1, 0, "note", "", Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentAttributes.Annotation("a", 2, 1, "note", "", Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentAttributes.Annotation("a", 0, 0, "note", "x".repeat(16385), Map.of()));
        var properties = new HashMap<String, String>();
        for (int i = 0; i < 128; i++) properties.put("key" + i, "");
        var attributes = new DocumentAttributes(properties, java.util.Collections.nCopies(1024, note));
        assertEquals(note, attributes.edited(4, 0, 1).annotations().getFirst());
        assertEquals(5, attributes.edited(3, 0, 2).annotations().getFirst().start());
        assertThrows(IllegalArgumentException.class,
                () -> new DocumentAttributes(properties, java.util.Collections.nCopies(1025, note)));
        properties.put("extra", "");
        assertThrows(IllegalArgumentException.class, () -> new DocumentAttributes(properties, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new DocumentAttributes(Map.of("k".repeat(129), ""), List.of()));
        assertThrows(IllegalArgumentException.class, () -> new DocumentAttributes(Map.of("k", "x".repeat(16385)), List.of()));
        assertSame(DocumentAttributes.EMPTY, DocumentAttributes.EMPTY.edited(0, 0, 2));
    }

    @Test void documentAttributesAreImmutableSerializableAndShiftExportedAnchors() throws Exception {
        var properties = new HashMap<>(Map.of("title", "Example"));
        var annotations = new ArrayList<>(List.of(new DocumentAttributes.Annotation("a", 2, 6, "note", "😀", Map.of())));
        var attributes = new DocumentAttributes(properties, annotations);
        properties.clear(); annotations.clear();
        assertEquals("Example", attributes.properties().get("title"));
        assertThrows(UnsupportedOperationException.class, () -> attributes.annotations().clear());
        var shifted = attributes.edited(1, 0, 2).annotations().getFirst();
        assertEquals(4, shifted.start()); assertEquals(8, shifted.end());
        var removed = attributes.edited(1, 4, 0).annotations().getFirst();
        assertEquals(1, removed.start()); assertEquals(2, removed.end());
        var document = new Document("ab😀cd", List.of(DecorationModel.createDefaultDecorationModel(6)), 0,
                PageFormat.builder().build(), List.of(), attributes);
        var bytes = new ByteArrayOutputStream();
        try (var output = new ObjectOutputStream(bytes)) { output.writeObject(document); }
        try (var input = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            assertEquals(attributes, ((Document) input.readObject()).getAttributes());
        }
        assertEquals(DocumentAttributes.EMPTY, new Document("old constructor").getAttributes());
    }

    @Test void fieldStylesRetainIdentityAndSnapshotNeverEvaluatesCustomFields() {
        var field = new Fields.PluginField("label", "example", "literal", "{}", "cached 😀");
        var style = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).codeLanguage("text").build();
        var decorated = FieldDecoration.styled(field, style);
        assertSame(field, decorated.copy().getField());
        assertEquals(style, decorated.textStyle());
        assertSame(field, ((FieldDecoration) TextDecoration.builder().fromDecoration(decorated).build()).getField());
        assertSame(field, ((FieldDecoration) TextDecoration.builder().underline(true).build().normalize(decorated)).getField());
        var variable = new Fields.VariableField("variable"); variable.setValue("literal");
        assertEquals("literal", Fields.snapshotStored(variable).value());
        var date = new Fields.DateField("date", "MMM", Locale.GERMAN);
        assertEquals("de", Fields.snapshotStored(date).locale());
        Field untrusted = new Field("custom", Field.FieldType.VARIABLE) {
            @Override public String getValue() { fail("Snapshot must not evaluate user code"); return ""; }
        };
        assertThrows(IllegalArgumentException.class, () -> Fields.snapshotStored(untrusted));
    }

    @Test void tableWidthsAreDefensiveAndSurviveStructuralOperations() {
        double[] widths = {1, 3};
        var table = new TableDecoration(2, 2, null, widths);
        widths[0] = 9; table.getColumnWidths()[1] = 9;
        assertArrayEquals(new double[]{1, 3}, table.getColumnWidths());
        assertArrayEquals(new double[]{1, 3}, TableDecoration.fromTableDecorationInsertingRow(table, 1).getColumnWidths());
        assertArrayEquals(new double[]{1, 3}, TableDecoration.fromTableDecorationDeletingRow(table, 1).getColumnWidths());
        var inserted = TableDecoration.fromTableDecorationInsertingColumn(table, 1);
        assertArrayEquals(new double[]{1, 3, 3}, inserted.getColumnWidths());
        assertEquals(table, TableDecoration.fromTableDecorationDeletingColumn(inserted, 1));
        assertThrows(IllegalArgumentException.class, () -> new TableDecoration(1, 2, null, new double[]{1}));
        assertThrows(IllegalArgumentException.class, () -> new TableDecoration(1, 1, null, new double[]{Double.NaN}));
    }

    @Test void editEventsReportExportedUnicodeCoordinatesAndUndoContent() {
        var table = new PieceTable(new Document("a😀bc"));
        var events = new ArrayList<TextBuffer.Event>(); table.addChangeListener(events::add);
        table.insert("😀", 2);
        var inserted = (TextBuffer.InsertEvent) events.getLast();
        assertEquals(3, inserted.getExportedPosition()); assertEquals(2, inserted.getExportedLength());
        table.delete(1, 2);
        var deleted = (TextBuffer.DeleteEvent) events.getLast();
        assertEquals(1, deleted.getExportedPosition()); assertEquals(4, deleted.getExportedLength());
        table.undo(); assertEquals("a😀😀bc", table.getText());
        table.undo(); assertEquals("a😀bc", table.getText());
    }

    @Test void stylesKeepExplicitPropertiesAndParentNames() {
        var style = Style.paragraphStyle("Quote").parent("Body")
                .fontFamily("Serif").fontSize(13).fontWeight(FontWeight.BOLD).fontPosture(FontPosture.ITALIC)
                .textFill(Color.BLUE).backgroundFill(Color.WHITE)
                .bold(true).italic(true).underline(false).strikethrough(false)
                .spacingBefore(2).spacingAfter(3).leftIndent(4).rightIndent(5).firstLineIndent(6)
                .alignment("CENTER").build();
        assertEquals("Quote", style.getName());
        assertEquals("Body", style.getParentName());
        assertEquals(Style.StyleType.PARAGRAPH, style.getType());
        assertEquals("Serif", style.getFontFamily());
        assertEquals(13, style.getFontSize());
        assertEquals(FontWeight.BOLD, style.getFontWeight());
        assertEquals(FontPosture.ITALIC, style.getFontPosture());
        assertEquals(Color.BLUE, style.getTextFill());
        assertEquals(Color.WHITE, style.getBackgroundFill());
        assertTrue(style.isBold());
        assertTrue(style.isItalic());
        assertFalse(style.isUnderline());
        assertFalse(style.isStrikethrough());
        assertEquals(2, style.getSpacingBefore());
        assertEquals(3, style.getSpacingAfter());
        assertEquals(4, style.getLeftIndent());
        assertEquals(5, style.getRightIndent());
        assertEquals(6, style.getFirstLineIndent());
        assertEquals("CENTER", style.getAlignment());
        assertTrue(style.toString().contains("Body"));
    }

    @Test void registrySeparatesTypesAndKeepsDefaultStylesIndependentOfLookupLists() {
        var registry = StyleRegistry.createDefault();
        assertEquals("Default Text Style", registry.getDefaultTextStyle().getName());
        assertEquals("Default Paragraph Style", registry.getDefaultParagraphStyle().getName());
        var text = Style.textStyle("Accent").fontSize(18).build();
        var paragraph = Style.paragraphStyle("Body").spacingAfter(8).build();
        registry.addStyle(text);
        registry.addStyle(paragraph);
        registry.setDefaultTextStyle(text);
        registry.setDefaultParagraphStyle(paragraph);
        assertSame(text, registry.getDefaultTextStyle());
        assertSame(paragraph, registry.getDefaultParagraphStyle());
        assertSame(text, registry.getResolvedStyle("Accent"));
        assertNull(registry.getResolvedStyle("missing"));
        assertTrue(registry.getTextStyles().contains(text));
        assertFalse(registry.getTextStyles().contains(paragraph));
        assertTrue(registry.getParagraphStyles().contains(paragraph));
        assertFalse(registry.getParagraphStyles().contains(text));
        var names = Set.copyOf(registry.getStyleNames());
        assertEquals(names, Set.copyOf(registry.getStyles().stream().map(Style::getName).toList()));
        registry.getStyleNames().clear();
        registry.getStyles().clear();
        assertEquals(names, Set.copyOf(registry.getStyleNames()));
        assertTrue(registry.toString().contains("styles=" + names.size()));
        registry.clear();
        assertTrue(registry.getStyles().isEmpty());
        assertNull(registry.getStyle("Body"));
    }

    @Test void paragraphAndTextOverridesPreserveUnspecifiedProperties() {
        var paragraph = ParagraphDecoration.builder().presets().insets(new Insets(1, 2, 3, 4))
                .alignment(TextAlignment.RIGHT).spacing(6).build();
        var overrides = ParagraphDecoration.builder().topInset(7).rightInset(8).bottomInset(9)
                .leftInset(10).build().normalize(paragraph);
        assertEquals(7, overrides.getTopInset());
        assertEquals(8, overrides.getRightInset());
        assertEquals(9, overrides.getBottomInset());
        assertEquals(10, overrides.getLeftInset());
        assertEquals(6, overrides.getSpacing());
        assertEquals(TextAlignment.RIGHT, overrides.getAlignment());
        assertEquals(paragraph, paragraph.normalize(null));
        assertEquals(paragraph, ParagraphDecoration.builder().fromDecoration(paragraph).build());
        var text = TextDecoration.builder().presets().build();
        text.setFontFamily("Serif");
        text.setFontSize(16);
        text.setFontPosture(FontPosture.ITALIC);
        text.setFontWeight(FontWeight.BOLD);
        text.setForeground("blue");
        text.setBackground("white");
        text.setStrikethrough(true);
        text.setUnderline(false);
        text.setURL("https://example.org");
        var expected = TextDecoration.builder().presets().fontFamily("Serif").fontSize(16)
                .fontPosture(FontPosture.ITALIC).fontWeight(FontWeight.BOLD)
                .foreground("blue").background("white").strikethrough(true).underline(false)
                .url("https://example.org").build();
        assertEquals(expected, text);
        assertEquals(expected.hashCode(), text.hashCode());
        assertEquals(expected, text.normalize(null));
        assertEquals(expected, TextDecoration.builder().fromDecoration(text).build());
        assertTrue(text.toString().contains("Serif"));
        assertThrows(IllegalArgumentException.class, () -> TextDecoration.builder().codeLanguage("a\rb"));
        assertThrows(IllegalArgumentException.class, () -> TextDecoration.builder().codeLanguage("a\nb"));
    }

    @Test void pageDimensionsRespectOrientationAndAsymmetricInsets() {
        var defaults = PageFormat.builder().build();
        assertEquals(PageFormat.PageSize.A4, defaults.getPageSize());
        assertEquals(PageFormat.Orientation.PORTRAIT, defaults.getOrientation());
        assertEquals(new Insets(72), defaults.getMargins());
        assertEquals(210 * 72 / 25.4, defaults.getWidth());
        assertEquals(297 * 72 / 25.4, defaults.getHeight());
        assertTrue(defaults.toString().contains("A4"));
        var landscape = PageFormat.builder().pageSize(PageFormat.PageSize.LETTER)
                .orientation(PageFormat.Orientation.LANDSCAPE).margins(new Insets(1, 2, 3, 4)).build();
        assertEquals(792, landscape.getWidth());
        assertEquals(612, landscape.getHeight());
        assertEquals(612, landscape.getEffectiveHeight());
        assertEquals(786, landscape.getContentWidth());
        assertEquals(608, landscape.getContentHeight());
        for (var size : PageFormat.PageSize.values()) {
            if (size == PageFormat.PageSize.CUSTOM) continue;
            var portrait = PageFormat.builder().pageSize(size).build();
            assertTrue(portrait.getWidth() > 0);
            assertTrue(portrait.getHeight() > portrait.getWidth());
        }
    }

    @Test void footerLayoutCanChangeWithoutLosingItsPageScope() {
        var footer = HeaderFooter.builder().type(HeaderFooter.Type.FOOTER)
                .scope(HeaderFooter.Scope.RIGHT_PAGES).content("Page").height(20).distanceFromEdge(12).build();
        assertEquals("Page", footer.getContent());
        assertEquals(20, footer.getHeight());
        assertEquals(12, footer.getDistanceFromEdge());
        footer.setContent("Chapter");
        footer.setHeight(24);
        footer.setDistanceFromEdge(10);
        assertEquals(HeaderFooter.Type.FOOTER, footer.getType());
        assertEquals(HeaderFooter.Scope.RIGHT_PAGES, footer.getScope());
        assertEquals("Chapter", footer.getContent());
        assertEquals(24, footer.getHeight());
        assertEquals(10, footer.getDistanceFromEdge());
        assertTrue(footer.toString().contains("Chapter"));
    }


    @Test void documentHeadersAndFootersAreSelectedByTypeAndScope() {
        var header = HeaderFooter.builder().scope(HeaderFooter.Scope.FIRST_PAGE).content("Title").build();
        var footer = HeaderFooter.builder().type(HeaderFooter.Type.FOOTER).content("Page").build();
        var document = new Document("Body", List.of(DecorationModel.createDefaultDecorationModel(4)), 0,
                PageFormat.builder().build(), List.of(header, footer));
        assertSame(header, document.getHeader(HeaderFooter.Scope.FIRST_PAGE));
        assertSame(footer, document.getFooter(HeaderFooter.Scope.ALL_PAGES));
        assertNull(document.getHeader(HeaderFooter.Scope.ALL_PAGES));
        assertNull(document.getFooter(HeaderFooter.Scope.FIRST_PAGE));
        assertNull(document.getHeader(HeaderFooter.Scope.RIGHT_PAGES));
        assertEquals(document.hashCode(), document.hashCode());
    }

    @Test void numberedListDefaultsAndIndentChangesArePreservedInParagraphs() {
        var type = ParagraphDecoration.GraphicType.NUMBERED_LIST;
        var list = ParagraphDecoration.builder().presets().graphicType(type).startNumber(4).build();
        assertEquals(1, list.getIndentationLevel());
        assertEquals(4, list.getStartNumber());
        assertEquals(type, list.getGraphicType());
        var nested = ParagraphDecoration.builder().fromDecoration(list).indentationLevel(2).build();
        assertEquals(2, nested.getIndentationLevel());
        assertEquals(type, nested.getGraphicType());
        var reset = ParagraphDecoration.builder().fromDecoration(list).indentationLevel(0).startNumber(0).build();
        assertEquals(ParagraphDecoration.GraphicType.NONE, reset.getGraphicType());
        assertEquals(1, reset.getStartNumber());
        assertEquals(0, ParagraphDecoration.builder().fromDecoration(list)
                .graphicType(ParagraphDecoration.GraphicType.NONE).build().getIndentationLevel());
        var paragraph = new Paragraph(0, 3, list);
        assertEquals(new Paragraph(0, 3, list).hashCode(), paragraph.hashCode());
        assertTrue(paragraph.toString().contains("0, 3"));
        var run = new DecorationModel(0, 3, TextDecoration.builder().presets().build(), list);
        assertEquals(new DecorationModel(0, 3, run.getDecoration(), list).hashCode(), run.hashCode());
        assertTrue(run.toString().contains("3"));
    }

    @Test void fieldDecorationEqualityUsesFieldIdentityAndStyle() {
        var field = new Fields.VariableField("amount", "10");
        var styled = FieldDecoration.styled(field, TextDecoration.builder().presets().underline(true).build());
        var copy = styled.copy();
        assertEquals(styled, copy);
        assertEquals(styled.hashCode(), copy.hashCode());
        assertTrue(styled.toString().contains("VariableField"));
        assertTrue(new FieldDecoration(null).toString().contains("fieldClass=null"));
        assertNotEquals(styled, FieldDecoration.styled(new Fields.VariableField("amount", "10"), styled.textStyle()));
        assertNotEquals(styled, new FieldDecoration(field));
        assertNotEquals(styled, styled.textStyle());
        assertEquals("", styled.getCodeLanguage());
    }

    @Test void documentIdentityIgnoresCaretButIncludesFormattingAndHeaders() {
        var first = new Document("abc", 0);
        var format = first.getPageFormat();
        var runs = first.getDecorations();
        var moved = new Document("abc", runs, 2, format);
        assertEquals(first, moved);
        assertEquals(first.hashCode(), moved.hashCode());
        assertTrue(java.util.Set.of(first).contains(moved));
        assertNotEquals("abc", first);
        assertEquals(first, first);
        assertNotEquals(first, null);
        assertNotEquals(first, new Document("def"));
        var noHeaders = new Document("abc", runs, 0, format, null);
        assertEquals(first, noHeaders);
        var title = HeaderFooter.builder().content("Title").build();
        assertNotEquals(first, new Document("abc", runs, 0, format, java.util.List.of(title)));
        assertNotEquals(first, new Document("abc", java.util.List.of(), 0, format));
        var metadata = new DocumentAttributes(java.util.Map.of("title", "Report"), java.util.List.of());
        assertNotEquals(first, new Document("abc", runs, 0, format, java.util.List.of(), metadata));
    }

    @Test void decorationRunsCompareOffsetsAndBothStyleLayers() {
        var text = TextDecoration.builder().presets().build();
        var paragraph = ParagraphDecoration.builder().presets().build();
        var run = new DecorationModel(1, 2, text, paragraph);
        assertEquals(run, run);
        assertNotEquals("run", run);
        assertEquals(new DecorationModel(1, 2, text, paragraph), run);
        assertNotEquals(new DecorationModel(0, 2, text, paragraph), run);
        assertNotEquals(new DecorationModel(1, 3, text, paragraph), run);
        assertNotEquals(new DecorationModel(1, 2, new ImageDecoration("file:///image.png"), paragraph), run);
        assertNotEquals(new DecorationModel(1, 2, text, ParagraphDecoration.builder().presets().spacing(2).build()), run);
    }

    @Test void imageDecorationTracksLinkAndDimensionsIndependently() {
        var url = "file:///image.png";
        var image = new ImageDecoration(url, 20, 10, "https://example.test");
        var same = new ImageDecoration(url, 20, 10, "https://example.test");
        assertEquals(image, same);
        assertEquals(image.hashCode(), same.hashCode());
        assertNotEquals(image, new ImageDecoration(url, 20, 10));
        assertNotEquals(image, new ImageDecoration(url, 20, 11, "https://example.test"));
        assertNotEquals(image, new ImageDecoration("file:///other.png", 20, 10, "https://example.test"));
        assertNotEquals(url, image);
        assertNotEquals(image, new ImageDecoration(url, "https://example.test"));
        assertEquals(20, image.getWidth());
        assertEquals(10, image.getHeight());
        assertEquals(url, image.getUrl());
        assertEquals("https://example.test", image.getLink());
        assertTrue(image.toString().contains(url));
        assertTrue(new ImageUnit(url).toString().contains(url));
        var block = new Block("@user");
        assertSame(block, new BlockUnit(block).getBlock());
        assertTrue(block.toString().contains("@user"));
    }
}
