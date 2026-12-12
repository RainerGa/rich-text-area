/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea.model;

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
}
