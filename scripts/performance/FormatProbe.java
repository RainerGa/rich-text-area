/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package perf;

import com.gluonhq.richtextarea.model.DecorationModel;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.PieceTable;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TextDecoration;
import java.util.ArrayList;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

/** Formatting and undo against a fragmented document with existing styles. */
public final class FormatProbe {
    public static void main(String[] args) {
        int fragments = Integer.parseInt(args[0]);
        String line = "Fragmented text.\n";
        String text = line.repeat(fragments);
        var normal = TextDecoration.builder().presets().build();
        var italic = TextDecoration.builder().presets().fontPosture(javafx.scene.text.FontPosture.ITALIC).build();
        var paragraph = ParagraphDecoration.builder().presets().build();
        var runs = new ArrayList<DecorationModel>();
        for (int i = 0; i < fragments; i++)
            runs.add(new DecorationModel(i * line.length(), line.length(), i % 2 == 0 ? normal : italic, paragraph));
        var buffer = new PieceTable(new Document(text, runs, 0));
        var original = buffer.getDecorationModelList(0, buffer.getTextLength());
        var bold = TextDecoration.builder().fontWeight(FontWeight.BOLD).build();
        var centered = ParagraphDecoration.builder().alignment(TextAlignment.CENTER).build();
        for (int start : new int[]{1, text.length() / 2 + 1, text.length() - 3}) {
            int end = start + 1;
            Probe.measure("char_format_" + start, () -> {
                buffer.decorate(start, end, bold);
                var result = (TextDecoration) buffer.getDecorationAtCaret(end);
                buffer.undo();
                return result.getFontWeight();
            }, result -> Probe.require(result == FontWeight.BOLD && buffer.getExportedPosition(end) == end
                    && ((TextDecoration) buffer.getDecorationAtCaret(end)).getFontWeight() == FontWeight.NORMAL));
            Probe.measure("paragraph_format_" + start, () -> {
                buffer.decorate(start, end, centered);
                var result = buffer.getParagraphDecorationAtCaret(start).getAlignment();
                buffer.undo();
                return result;
            }, result -> Probe.require(result == TextAlignment.CENTER && buffer.getExportedPosition(end) == end
                    && buffer.getParagraphDecorationAtCaret(start).getAlignment() == paragraph.getAlignment()));
            Probe.require(buffer.getText().equals(text) && buffer.getDecorationModelList(0, buffer.getTextLength()).equals(original));
        }
        int end = Math.min(fragments, 1000) * line.length();
        Probe.measure("format_many", () -> {
            buffer.decorate(0, end, bold);
            var result = (TextDecoration) buffer.getDecorationAtCaret(end);
            buffer.undo();
            return result.getFontWeight();
        }, result -> Probe.require(result == FontWeight.BOLD && buffer.getExportedPosition(end) == end
                && ((TextDecoration) buffer.getDecorationAtCaret(end)).getFontWeight() == FontWeight.NORMAL));
        Probe.require(buffer.getText().equals(text) && buffer.getDecorationModelList(0, buffer.getTextLength()).equals(original));
    }
}
