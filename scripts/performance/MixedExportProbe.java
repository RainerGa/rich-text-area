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

/** Exercises the export path with variable Unicode units among style runs. */
public final class MixedExportProbe {
    public static void main(String[] args) {
        int count = Integer.parseInt(args[0]);
        var plain = TextDecoration.builder().presets().build();
        var bold = TextDecoration.builder().presets().fontWeight(FontWeight.BOLD).build();
        var paragraph = ParagraphDecoration.builder().presets().build();
        for (boolean alternating : new boolean[]{false, true}) {
            var runs = new ArrayList<DecorationModel>();
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < count; i++) {
                String chunk = i % 20 == 0 ? "fragment 😀 text\n" : "fragment text\n";
                runs.add(new DecorationModel(text.length(), chunk.length(),
                        alternating && i % 2 == 1 ? bold : plain, paragraph));
                text.append(chunk);
            }
            String source = text.toString();
            var buffer = new PieceTable(new Document(source, runs, 0));
            int length = buffer.getTextLength();
            var expected = alternating ? runs : List.of(new DecorationModel(0, source.length(), plain, paragraph));
            Probe.require(buffer.getText().equals(source));
            Probe.require(buffer.getDecorationModelList(0, length).equals(expected));
            String label = alternating ? "mixed_styled" : "mixed_uniform";
            Probe.measure(label, () -> buffer.getDecorationModelList(0, length), actual -> Probe.require(actual.equals(expected)));
        }
    }
}
