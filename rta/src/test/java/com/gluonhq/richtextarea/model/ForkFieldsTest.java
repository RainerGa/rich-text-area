/* SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea.model;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ForkFieldsTest {
    @Test void fieldContextExposesIndependentDocumentAndPageValues() {
        var defaults = new DefaultFieldContext();
        assertEquals(1, defaults.getCurrentPageNumber());
        assertEquals(1, defaults.getPageCount());
        assertNotNull(defaults.getCurrentDate());
        assertNotNull(defaults.getCurrentTime());
        assertEquals(System.getProperty("user.name", ""), defaults.getUserName());
        var date = LocalDate.of(2026, 12, 29);
        var time = LocalTime.of(14, 30, 45);
        var context = new DefaultFieldContext(12).setCurrentPageNumber(3)
                .setCurrentDate(date).setCurrentTime(time)
                .setDocumentTitle("Report").setDocumentSubject("Testing").setDocumentAuthor("Author")
                .setFileName("report.md").setTemplateName("Letter").setUserName("Reader")
                .setVariable("amount", "10 €");
        assertEquals(3, context.getCurrentPageNumber());
        assertEquals(12, context.getPageCount());
        assertEquals(date, context.getCurrentDate());
        assertEquals(time, context.getCurrentTime());
        assertEquals("Report", context.getDocumentTitle());
        assertEquals("Testing", context.getDocumentSubject());
        assertEquals("Author", context.getDocumentAuthor());
        assertEquals("report.md", context.getFileName());
        assertEquals("Letter", context.getTemplateName());
        assertEquals("Reader", context.getUserName());
        assertEquals("10 €", context.getVariable("amount"));
        var copy = new DefaultFieldContext().setPageCount(12).setCurrentPageNumber(3)
                .setCurrentDate(date).setCurrentTime(time)
                .setDocumentTitle("Report").setDocumentSubject("Testing").setDocumentAuthor("Author")
                .setFileName("report.md").setTemplateName("Letter").setUserName("Reader")
                .setVariable("amount", "10 €");
        assertEquals(context, copy);
        assertEquals(context.hashCode(), copy.hashCode());
        assertNotEquals(context, null);
        assertNotEquals(context, "Report");
        assertNotEquals(context, copy.setPageCount(13));
        assertNotEquals(context, copy.setPageCount(12).removeVariable("amount"));
        context.getVariables().clear();
        assertEquals(Map.of("amount", "10 €"), context.getVariables());
        assertNull(context.removeVariable("amount").getVariable("amount"));
    }

    @Test void missingMetadataIsEmptyButDateAndTimeRequireValues() {
        var context = new DefaultFieldContext().setDocumentTitle(null).setDocumentSubject(null)
                .setDocumentAuthor(null).setFileName(null).setTemplateName(null).setUserName(null);
        assertEquals("", context.getDocumentTitle());
        assertEquals("", context.getDocumentSubject());
        assertEquals("", context.getDocumentAuthor());
        assertEquals("", context.getFileName());
        assertEquals("", context.getTemplateName());
        assertEquals("", context.getUserName());
        assertThrows(NullPointerException.class, () -> context.setCurrentDate(null));
        assertThrows(NullPointerException.class, () -> context.setCurrentTime(null));
    }

    @Test void metadataSnapshotsCaptureStoredValuesWithoutEvaluatingLiveFields() {
        var author = new Fields.DocumentAuthorField("author");
        var subject = new Fields.DocumentSubjectField("subject");
        var variable = new Fields.VariableField("amount");
        assertEquals("Unknown", author.getValue());
        assertEquals("", subject.getValue());
        assertEquals("", variable.getValue());
        author.setAuthor("A");
        subject.setSubject("B");
        variable.setValue("€ 12");
        assertEquals("A", Fields.snapshotStored(author).value());
        assertEquals("B", Fields.snapshotStored(subject).value());
        var snapshot = Fields.snapshotStored(variable);
        variable.setValue("€ 15");
        assertEquals("€ 12", snapshot.value());
        assertEquals("€ 15", variable.getValue());
        assertEquals("amount", snapshot.name());
        assertEquals("VARIABLE", snapshot.type());
        assertTrue(variable.toString().contains("€ 15"));
        variable.update();
        assertEquals("€ 15", variable.getValue());
        var filename = new Fields.FileNameField();
        var user = new Fields.UserNameField();
        assertFalse(filename.getValue().isBlank());
        assertEquals(System.getProperty("user.name", "Unknown"), user.getValue());
        var page = new Fields.PageNumberField("page");
        var total = new Fields.PageCountField("count");
        assertEquals(Field.FieldType.PAGE_NUMBER, page.getType());
        assertEquals(Field.FieldType.PAGE_COUNT, total.getType());
        assertFalse(page.getValue().isBlank());
        assertFalse(total.getValue().isBlank());
        for (Field field : new Field[] {filename, user, page, total}) {
            assertNull(Fields.snapshotStored(field).value());
        }
        assertThrows(IllegalArgumentException.class, () -> Fields.snapshotStored(null));
    }

    @Test void clockFieldsPreservePatternsAndExplicitLocales() {
        var date = new Fields.DateField("date", "MMMM", Locale.GERMAN);
        var time = new Fields.TimeField("time", "HH:mm", Locale.ROOT);
        var timestamp = new Fields.DateTimeField("timestamp", "uuuu-MM-dd HH:mm", Locale.US);
        assertEquals("de", Fields.snapshotStored(date).locale());
        assertEquals("MMMM", Fields.snapshotStored(date).pattern());
        assertEquals("HH:mm", Fields.snapshotStored(time).pattern());
        assertEquals("en-US", Fields.snapshotStored(timestamp).locale());
        assertEquals("uuuu-MM-dd HH:mm", Fields.snapshotStored(timestamp).pattern());
        assertFalse(date.getValue().isEmpty());
        assertTrue(time.getValue().matches("[0-9]{2}:[0-9]{2}"));
        assertTrue(timestamp.getValue().matches("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}"));
        date.update();
        time.update();
        timestamp.update();
        assertEquals("dd/MM/yyyy", Fields.snapshotStored(new Fields.DateField("d")).pattern());
        assertEquals("HH:mm:ss", Fields.snapshotStored(new Fields.TimeField("t")).pattern());
        assertEquals("dd/MM/yyyy HH:mm:ss", Fields.snapshotStored(new Fields.DateTimeField("dt")).pattern());
        assertThrows(IllegalArgumentException.class, () -> new Fields.DateField("date", "bad["));
    }

    @Test void pluginFieldKeepsLiteralDataAndCannotMasqueradeAsABuiltInField() {
        var field = new Fields.PluginField("task", "plugin", "label", "{}", "Open");
        assertEquals("plugin", field.getPluginId());
        assertEquals("label", field.getFieldType());
        assertEquals("{}", field.getConfigJson());
        assertEquals("Open", field.getValue());
        assertEquals(Field.FieldType.PLUGIN_FIELD, field.getType());
        assertThrows(IllegalArgumentException.class, () -> Fields.snapshotStored(field));
        assertThrows(NullPointerException.class, () -> new Fields.PluginField("task", "plugin", "label", "{}", null));
    }
}
