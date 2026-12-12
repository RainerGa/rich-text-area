package com.gluonhq.richtextarea.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Factory class for creating different types of fields.
 */
public class Fields {

    /** Literal plugin data. Updating its cached text is an explicit host document transaction. */
    public static final class PluginField extends Field {
        private final String pluginId, fieldType, configJson, cachedText;
        public PluginField(String name, String pluginId, String fieldType, String configJson, String cachedText) {
            super(name, FieldType.PLUGIN_FIELD);
            this.pluginId = java.util.Objects.requireNonNull(pluginId); this.fieldType = java.util.Objects.requireNonNull(fieldType);
            this.configJson = java.util.Objects.requireNonNull(configJson); this.cachedText = java.util.Objects.requireNonNull(cachedText);
        }
        public String getPluginId() { return pluginId; }
        public String getFieldType() { return fieldType; }
        public String getConfigJson() { return configJson; }
        @Override public String getValue() { return cachedText; }
    }

    /** Literal stored configuration. No context, clock, system property or field value is evaluated. */
    public record StoredField(String type, String name, String pattern, String locale, String value) { }

    /**
     * Copies the stored configuration of built-in field classes only.
     * Unknown implementations are rejected before invoking any overridable method.
     * The value is present only for stored document metadata and variable fields.
     */
    public static StoredField snapshotStored(Field field) {
        if (field == null) throw new IllegalArgumentException("Missing stored field");
        Class<?> type = field.getClass();
        String pattern = null, locale = null, value = null;
        if (type == DateField.class) { pattern = ((DateField) field).pattern; locale = ((DateField) field).formatter.getLocale().toLanguageTag(); }
        else if (type == TimeField.class) { pattern = ((TimeField) field).pattern; locale = ((TimeField) field).formatter.getLocale().toLanguageTag(); }
        else if (type == DateTimeField.class) { pattern = ((DateTimeField) field).pattern; locale = ((DateTimeField) field).formatter.getLocale().toLanguageTag(); }
        else if (type == DocumentTitleField.class) value = ((DocumentTitleField) field).title;
        else if (type == DocumentAuthorField.class) value = ((DocumentAuthorField) field).author;
        else if (type == DocumentSubjectField.class) value = ((DocumentSubjectField) field).subject;
        else if (type == VariableField.class) value = ((VariableField) field).value;
        else if (type != PageNumberField.class && type != PageCountField.class
                && type != FileNameField.class && type != UserNameField.class) {
            throw new IllegalArgumentException("Unsupported stored field implementation");
        }
        return new StoredField(field.getType().name(), field.getName(), pattern, locale, value);
    }

    
    /**
     * A field that displays the current page number.
     */
    public static class PageNumberField extends Field {
        
        public PageNumberField(String name) {
            super(name, FieldType.PAGE_NUMBER);
        }
        
        @Override
        public String getValue() {
            // In a real implementation, this would get the actual page number
            // For now, return a placeholder
            return "1";
        }
        
        public void setPageCount(int pageCount) {
            // Retained for API compatibility; this placeholder does not evaluate page counts.
        }
    }
    
    /**
     * A field that displays the total number of pages.
     */
    public static class PageCountField extends Field {
        public PageCountField(String name) {
            super(name, FieldType.PAGE_COUNT);
        }
        
        @Override
        public String getValue() {
            // In a real implementation, this would get the actual page count
            return "99";
        }
    }
    
    /**
     * A field that displays the current date.
     */
    public static class DateField extends Field {
        private final DateTimeFormatter formatter;
        private final String pattern;
        
        public DateField(String name, String pattern) {
            this(name, pattern, java.util.Locale.getDefault(java.util.Locale.Category.FORMAT));
        }

        public DateField(String name, String pattern, java.util.Locale locale) {
            super(name, FieldType.DATE);
            this.formatter = DateTimeFormatter.ofPattern(pattern, locale);
            this.pattern = pattern;
        }
        
        public DateField(String name) {
            this(name, "dd/MM/yyyy");
        }
        
        @Override
        public String getValue() {
            return LocalDate.now().format(formatter);
        }
        
        @Override
        public void update() {
            // Date changes every day, so we need to update
        }
    }
    
    /**
     * A field that displays the current time.
     */
    public static class TimeField extends Field {
        private final DateTimeFormatter formatter;
        private final String pattern;
        
        public TimeField(String name, String pattern) {
            this(name, pattern, java.util.Locale.getDefault(java.util.Locale.Category.FORMAT));
        }

        public TimeField(String name, String pattern, java.util.Locale locale) {
            super(name, FieldType.TIME);
            this.formatter = DateTimeFormatter.ofPattern(pattern, locale);
            this.pattern = pattern;
        }
        
        public TimeField(String name) {
            this(name, "HH:mm:ss");
        }
        
        @Override
        public String getValue() {
            return LocalTime.now().format(formatter);
        }
        
        @Override
        public void update() {
            // Time changes frequently
        }
    }
    
    /**
     * A field that displays the current date and time.
     */
    public static class DateTimeField extends Field {
        private final DateTimeFormatter formatter;
        private final String pattern;
        
        public DateTimeField(String name, String pattern) {
            this(name, pattern, java.util.Locale.getDefault(java.util.Locale.Category.FORMAT));
        }

        public DateTimeField(String name, String pattern, java.util.Locale locale) {
            super(name, FieldType.DATE_TIME);
            this.formatter = DateTimeFormatter.ofPattern(pattern, locale);
            this.pattern = pattern;
        }
        
        public DateTimeField(String name) {
            this(name, "dd/MM/yyyy HH:mm:ss");
        }
        
        @Override
        public String getValue() {
            return LocalDateTime.now().format(formatter);
        }
        
        @Override
        public void update() {
            // Date and time change frequently
        }
    }
    
    /**
     * A field that displays the document title.
     */
    public static class DocumentTitleField extends Field {
        private String title;
        
        public DocumentTitleField(String name) {
            super(name, FieldType.DOCUMENT_TITLE);
            this.title = "Untitled";
        }
        
        @Override
        public String getValue() {
            return title;
        }
        
        public void setTitle(String title) {
            this.title = title;
        }
    }
    
    /**
     * A field that displays the document author.
     */
    public static class DocumentAuthorField extends Field {
        private String author;
        
        public DocumentAuthorField(String name) {
            super(name, FieldType.DOCUMENT_AUTHOR);
            this.author = "Unknown";
        }
        
        @Override
        public String getValue() {
            return author;
        }
        
        public void setAuthor(String author) {
            this.author = author;
        }
    }
    
    /**
     * A field that displays the document subject.
     */
    public static class DocumentSubjectField extends Field {
        private String subject;
        
        public DocumentSubjectField(String name) {
            super(name, FieldType.DOCUMENT_SUBJECT);
            this.subject = "";
        }
        
        @Override
        public String getValue() {
            return subject;
        }
        
        public void setSubject(String subject) {
            this.subject = subject;
        }
    }
    
    /**
     * A variable field with a custom value.
     */
    public static class VariableField extends Field {
        private String value;
        
        public VariableField(String name) {
            super(name, FieldType.VARIABLE);
            this.value = "";
        }
        
        public VariableField(String name, String initialValue) {
            super(name, FieldType.VARIABLE);
            this.value = initialValue;
        }
        
        @Override
        public String getValue() {
            return value;
        }
        
        public void setValue(String value) {
            this.value = value;
        }
    }
    
    /**
     * A field that displays the filename.
     */
    public static class FileNameField extends Field {
        public FileNameField() {
            super("Filename", FieldType.FILENAME);
        }
        
        @Override
        public String getValue() {
            return "Document";
        }
    }
    
    /**
     * A field that displays the user name.
     */
    public static class UserNameField extends Field {
        public UserNameField() {
            super("User", FieldType.USER_NAME);
        }
        
        @Override
        public String getValue() {
            return System.getProperty("user.name", "Unknown");
        }
    }
}
