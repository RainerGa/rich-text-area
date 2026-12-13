/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package com.gluonhq.richtextarea;

import java.util.*;
import java.util.function.IntFunction;
import javafx.scene.Node;
import javafx.scene.paint.Color;
import com.gluonhq.richtextarea.model.TextBuffer;
import com.gluonhq.richtextarea.model.UnitBuffer;

/** Transient rendering state owned by the control, never by its document or undo manager. FX-thread confined. */
public final class EditorPresentation {
    public enum UnderlineStyle { NONE, SOLID, WAVE, DASHED }
    public record OverlayRange(int start, int end, int priority, Color foreground, Color background,
            UnderlineStyle underlineStyle, boolean strikethrough, double opacity, String tooltip) {
        public OverlayRange {
            if (start < 0 || end <= start || !Double.isFinite(opacity) || opacity < 0 || opacity > 1)
                throw new IllegalArgumentException("Invalid overlay");
            Objects.requireNonNull(underlineStyle); Objects.requireNonNull(tooltip);
        }
        OverlayRange shift(int start, int end) {
            return new OverlayRange(start, end, priority, foreground, background, underlineStyle, strikethrough, opacity, tooltip);
        }
    }
    private record Layer(boolean shift, List<OverlayRange> ranges) { }
    private final Map<String,Layer> layers = new TreeMap<>();
    private final Map<String,IntFunction<Node>> graphics = new TreeMap<>();
    private final Runnable changed;
    private long revision;
    EditorPresentation(Runnable changed) { this.changed = changed; }
    public long getRevision() { return revision; }
    public void replaceLayer(String id, boolean shift, List<OverlayRange> ranges) {
        Objects.requireNonNull(id);
        if (ranges.size() > 1024 || (!layers.containsKey(id) && layers.size() >= 64)) throw new IllegalArgumentException("Overlay budget");
        if (ranges.isEmpty()) layers.remove(id); else layers.put(id, new Layer(shift, List.copyOf(ranges)));
        update();
    }
    public void clearLayer(String id) { if (layers.remove(id) != null) update(); }
    public void setParagraphGraphic(String owner, IntFunction<Node> factory) {
        if (factory == null) graphics.remove(owner);
        else {
            if (!graphics.containsKey(owner) && graphics.size() >= 64) throw new IllegalArgumentException("Graphic budget");
            graphics.put(owner, factory);
        }
        update();
    }
    Node graphic(int start) {
        if (graphics.isEmpty()) return null;
        List<Node> nodes = new ArrayList<>();
        for (var factory : graphics.values()) { Node node = factory.apply(start); if (node != null) nodes.add(node); }
        return nodes.isEmpty() ? null : new javafx.scene.layout.HBox(3, nodes.toArray(Node[]::new));
    }
    public List<OverlayRange> ranges(int start, int end) {
        if (layers.isEmpty()) return List.of();
        return layers.values().stream().flatMap(layer -> layer.ranges().stream())
                .filter(range -> range.start() < end && range.end() > start)
                .sorted(Comparator.comparingInt(OverlayRange::priority)).toList();
    }
    boolean isEmpty() { return layers.isEmpty() && graphics.isEmpty(); }
    void edited(TextBuffer.Event event) {
        if (isEmpty()) return;
        int position, removed, inserted;
        if (event instanceof TextBuffer.InsertEvent insert) {
            position = insert.getPosition(); removed = 0;
            inserted = UnitBuffer.convertTextToUnits(insert.getText()).getInternalText().length();
        } else if (event instanceof TextBuffer.DeleteEvent delete) {
            position = delete.getPosition(); removed = delete.getLength(); inserted = 0;
        } else return;
        layers.replaceAll((id, layer) -> !layer.shift() ? new Layer(false, List.of()) : new Layer(true,
                layer.ranges().stream().flatMap(range -> {
                    int start = moved(range.start(), position, removed, inserted, true);
                    int end = moved(range.end(), position, removed, inserted, false);
                    return end > start ? java.util.stream.Stream.of(range.shift(start, end)) : java.util.stream.Stream.empty();
                }).toList()));
        layers.values().removeIf(layer -> layer.ranges().isEmpty());
        // A widget's click closure belongs to one exact revision. Never reuse it after an edit.
        graphics.clear(); revision++;
    }
    private static int moved(int point, int at, int removed, int inserted, boolean rightGravity) {
        if (point < at || point == at && !rightGravity) return point;
        return Math.max(at, point - removed) + inserted;
    }
    private void update() { revision++; changed.run(); }
}
