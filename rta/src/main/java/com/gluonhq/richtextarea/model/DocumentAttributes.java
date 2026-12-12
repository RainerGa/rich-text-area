/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea.model;

import java.io.Serializable;
import java.util.*;

/** Immutable document metadata and exported UTF-16 anchors, retained by native transactions. */
public record DocumentAttributes(Map<String,String> properties, List<Annotation> annotations) implements Serializable {
    public static final DocumentAttributes EMPTY = new DocumentAttributes(Map.of(), List.of());
    public record Annotation(String id, int start, int end, String kind, String text, Map<String,String> tags) implements Serializable {
        public Annotation {
            Objects.requireNonNull(id); Objects.requireNonNull(kind); Objects.requireNonNull(text); tags = Map.copyOf(tags);
            if (start < 0 || end < start || text.length() > 16384 || tags.size() > 32) throw new IllegalArgumentException("Invalid annotation");
        }
    }
    public DocumentAttributes {
        properties = Map.copyOf(properties); annotations = List.copyOf(annotations);
        if (properties.size() > 128 || annotations.size() > 1024) throw new IllegalArgumentException("Document attributes budget");
        properties.forEach((key, value) -> { if (key.length() > 128 || value.length() > 16384) throw new IllegalArgumentException("Metadata budget"); });
    }
    public DocumentAttributes edited(int position, int removed, int inserted) {
        if (annotations.isEmpty()) return this;
        return new DocumentAttributes(properties, annotations.stream().map(annotation -> new Annotation(annotation.id(),
                move(annotation.start(), position, removed, inserted), move(annotation.end(), position, removed, inserted),
                annotation.kind(), annotation.text(), annotation.tags())).toList());
    }
    private static int move(int point, int position, int removed, int inserted) { return point < position ? point : Math.max(position, point - removed) + inserted; }
}
