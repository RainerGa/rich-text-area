/* Copyright (C) 2026 Rainer Garbotz. SPDX-License-Identifier: GPL-3.0-or-later */
package perf;

import com.gluonhq.richtextarea.model.DecorationModel;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.PieceTable;
import java.util.ArrayList;

public final class BufferProbe {
    public static void main(String[] args) {
        int n = Integer.parseInt(args[0]);
        String line = "Fragmented text.\n";
        var runs = new ArrayList<DecorationModel>();
        for (int i = 0; i < n; i++)
            runs.add(new DecorationModel(i * line.length(), line.length(), null, null));
        String text = line.repeat(n);
        var buffer = new PieceTable(new Document(text, runs, 0));
        for (int at : new int[]{1, text.length() / 2, text.length() - 1}) {
            Probe.measure("edit_" + n + "_" + at, () -> {
                buffer.insert("x", at);
                char ch = buffer.charAt(at);
                buffer.undo();
                return ch;
            }, ch -> Probe.require(ch == 'x' && buffer.getTextLength() == text.length()
                    && buffer.charAt(at) == text.charAt(at)));
            Probe.require(buffer.getText().equals(text));
        }
    }
}
