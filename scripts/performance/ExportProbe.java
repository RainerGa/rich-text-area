/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package perf;

import com.gluonhq.richtextarea.model.DecorationModel;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.PieceTable;
import com.gluonhq.richtextarea.model.TextDecoration;
import java.util.ArrayList;
import java.util.List;
import javafx.scene.text.FontWeight;

/** Measures exported text and style runs for a heavily fragmented document. */
public final class ExportProbe {
    public static void main(String[] args) {
        int count = Integer.parseInt(args[0]);
        String chunk = "fragment text\n";
        var plain = TextDecoration.builder().presets().build();
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        var paragraph = ParagraphDecoration.builder().presets().build();
        for (boolean alternating : new boolean[] {false, true}) {
            var runs = new ArrayList<DecorationModel>();
            for (int i = 0; i < count; i++) {
                runs.add(new DecorationModel(i * chunk.length(), chunk.length(),
                        alternating && i % 2 == 1 ? bold : plain, paragraph));
            }
            String text = chunk.repeat(count);
            var buffer = new PieceTable(new Document(text, runs, 0));
            String label = alternating ? "styled" : "uniform";
            int length = buffer.getTextLength();
            List<DecorationModel> expected = alternating ? runs
                    : List.of(new DecorationModel(0, text.length(), plain, paragraph));
            Probe.require(buffer.getText().equals(text));
            Probe.require(buffer.getDecorationModelList(0, length).equals(expected));
            Probe.measure(label + "_text", buffer::getText, actual -> Probe.require(actual.equals(text)));
            Probe.measure(label + "_styles", () -> buffer.getDecorationModelList(0, length),
                    actual -> Probe.require(actual.equals(expected)));
        }
    }
}
