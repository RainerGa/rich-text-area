package com.gluonhq.richtextarea.model;

/**
 * Decoration for field content in the document.
 * Contains the field and its visual styling.
 */
public class FieldDecoration extends TextDecoration {

    /** Preserves the serialization identity of the published 3.5-RG model. */
    private static final long serialVersionUID = 3790848135138016513L;
    
    private final Field field;
    
    public FieldDecoration(Field field) {
        super();
        this.field = field;
    }
    
    public Field getField() {
        return field;
    }
    
    public static FieldDecoration styled(Field field, TextDecoration style) {
        FieldDecoration result = new FieldDecoration(field); style.copyPropertiesTo(result); return result;
    }

    /** Copies only visual attributes for versioned data exports, preserving absent values. */
    public TextDecoration textStyle() {
        TextDecoration style = new TextDecoration(); copyPropertiesTo(style); return style;
    }

    public FieldDecoration copy() {
        FieldDecoration copy = new FieldDecoration(field);
        copyPropertiesTo(copy);
        return copy;
    }
    
    @Override
    public boolean equals(Object other) {
        return super.equals(other) && field == ((FieldDecoration) other).field;
    }

    @Override
    public int hashCode() { return 31 * super.hashCode() + System.identityHashCode(field); }

    @Override
    public String toString() {
        return "FieldDecoration[fieldClass=" + (field == null ? "null" : field.getClass().getName()) + "]";
    }
}
