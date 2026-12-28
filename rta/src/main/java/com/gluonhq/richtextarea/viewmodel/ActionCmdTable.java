/*
 * Copyright (c) 2022, Gluon
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL GLUON BE LIABLE FOR ANY
 * DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.gluonhq.richtextarea.viewmodel;

import com.gluonhq.richtextarea.Selection;
import com.gluonhq.richtextarea.model.Paragraph;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.Table;
import com.gluonhq.richtextarea.model.TableDecoration;
import com.gluonhq.richtextarea.model.TextBuffer;
import com.gluonhq.richtextarea.model.UnitBuffer;
import com.gluonhq.richtextarea.undo.CommandManager;
import com.gluonhq.richtextarea.viewmodel.ReplaceAndDecorateTableCmd.Edit;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.scene.text.TextAlignment;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

class ActionCmdTable implements ActionCmd {

    public enum TableOperation {
        CREATE_TABLE,
        DELETE_TABLE,

        ADD_COLUMN_BEFORE,
        ADD_COLUMN_AFTER,
        DELETE_COLUMN,
        ADD_ROW_ABOVE,
        ADD_ROW_BELOW,
        DELETE_ROW,

        DELETE_CELL_CONTENT,
        ALIGN_CELL_CONTENT
    }
    private final TableDecoration tableDecoration;
    private final TableOperation tableOperation;
    private final TextAlignment textAlignment;

    public ActionCmdTable(TableDecoration tableDecoration) {
        this(tableDecoration, TableOperation.CREATE_TABLE, null);
    }

    public ActionCmdTable(TableOperation tableOperation) {
        this(null, tableOperation, null);
    }

    public ActionCmdTable(TextAlignment textAlignment) {
        this(null, TableOperation.ALIGN_CELL_CONTENT, textAlignment);
    }

    ActionCmdTable(TableDecoration tableDecoration, TableOperation tableOperation, TextAlignment textAlignment) {
        this.tableDecoration = tableDecoration;
        this.tableOperation = tableOperation;
        this.textAlignment = textAlignment;
    }

    @Override
    public void apply(RichTextAreaViewModel viewModel) {
        if (!viewModel.isEditable() || !viewModel.isTableAllowed()) {
            return;
        }
        Paragraph paragraph = viewModel.getParagraphWithCaret().orElse(null);
        if (paragraph == null) {
            return;
        }
        CommandManager<RichTextAreaViewModel> commands = viewModel.getCommandManager();
        int caret = viewModel.getCaretPosition();
        int start = paragraph.getStart();
        int end = paragraph.getEnd();
        if (tableOperation == TableOperation.CREATE_TABLE) {
            if (paragraph.getDecoration().hasTableDecoration() || tableDecoration == null ||
                    tableDecoration.getRows() < 1 || tableDecoration.getColumns() < 1) {
                return;
            }
            String prefix = caret > start ? "\n" : "";
            boolean beforeLineFeed = caret == end - 1 && "\n".equals(viewModel.getTextBuffer().getText(caret, end));
            int separators = tableDecoration.getRows() * tableDecoration.getColumns() - 1;
            String content = prefix + TextBuffer.ZERO_WIDTH_TEXT.repeat(separators) + (beforeLineFeed ? "" : "\n");
            commands.execute(new ReplaceAndDecorateTableCmd(List.of(Edit.insert(caret, content)),
                    caret + prefix.length(), style(tableDecoration)));
            return;
        }
        if (!paragraph.getDecoration().hasTableDecoration()) {
            return;
        }
        if (tableOperation == TableOperation.DELETE_TABLE) {
            int index = viewModel.getCaretParagraphIndex();
            ParagraphDecoration following = index + 1 < viewModel.getParagraphList().size()
                    ? viewModel.getParagraphList().get(index + 1).getDecoration()
                    : ParagraphDecoration.builder().presets().build();
            commands.execute(new RemoveAndDecorateTableCmd(start, end, following));
            return;
        }

        TableDecoration original = paragraph.getDecoration().getTableDecoration();
        int rows = original.getRows();
        int columns = original.getColumns();
        Table table = readTable(viewModel, paragraph, original);
        if (table == null) {
            return;
        }
        int row = table.getCurrentRow(caret);
        int column = table.getCurrentColumn(caret);

        switch (tableOperation) {
            case ADD_ROW_BELOW, ADD_ROW_ABOVE -> {
                boolean below = tableOperation == TableOperation.ADD_ROW_BELOW;
                int target = below ? row + 1 : row;
                int position = below ? table.getCaretAtColumn(target * columns - 1)
                        : cellStart(table, start, target * columns);
                TableDecoration updated = TableDecoration.fromTableDecorationInsertingRow(original, target);
                System.arraycopy(original.getCellAlignment()[row], 0, updated.getCellAlignment()[target], 0, columns);
                commands.execute(new ReplaceAndDecorateTableCmd(
                        List.of(Edit.insert(position, TextBuffer.ZERO_WIDTH_TEXT.repeat(columns))),
                        below ? position + 1 : position, style(updated)));
            }
            case DELETE_ROW -> {
                if (rows <= 1) {
                    return;
                }
                boolean last = row == rows - 1;
                int first = cellStart(table, start, row * columns);
                int limit = table.getCaretAtColumn((row + 1) * columns - 1);
                Edit deletion = last ? Edit.delete(first - 1, limit) : Edit.delete(first, limit + 1);
                int resultCaret = last ? cellStart(table, start, (row - 1) * columns) : first;
                commands.execute(new ReplaceAndDecorateTableCmd(List.of(deletion), resultCaret,
                        style(TableDecoration.fromTableDecorationDeletingRow(original, row))));
            }
            case ADD_COLUMN_BEFORE, ADD_COLUMN_AFTER -> {
                boolean after = tableOperation == TableOperation.ADD_COLUMN_AFTER;
                int target = after ? column + 1 : column;
                TableDecoration updated = TableDecoration.fromTableDecorationInsertingColumn(original, target);
                List<Edit> edits = new ArrayList<>(rows);
                for (int i = 0; i < rows; i++) {
                    int index = i * columns + column;
                    int position = after ? table.getCaretAtColumn(index) : cellStart(table, start, index);
                    edits.add(Edit.insert(position, TextBuffer.ZERO_WIDTH_TEXT));
                    updated.getCellAlignment()[i][target] = original.getCellAlignment()[i][column];
                }
                int resultCaret = edits.get(row).start() + row + (after ? 1 : 0);
                commands.execute(new ReplaceAndDecorateTableCmd(edits, resultCaret, style(updated)));
            }
            case DELETE_COLUMN -> {
                if (columns <= 1) {
                    return;
                }
                boolean last = column == columns - 1;
                int resultCaret = cellStart(table, start, row * columns + (last ? column - 1 : column));
                List<Edit> edits = new ArrayList<>(rows);
                for (int i = 0; i < rows; i++) {
                    int index = i * columns + column;
                    int first = cellStart(table, start, index);
                    int limit = table.getCaretAtColumn(index);
                    Edit deletion = last ? Edit.delete(first - 1, limit) : Edit.delete(first, limit + 1);
                    edits.add(deletion);
                    if (i < row) {
                        resultCaret -= deletion.removed();
                    }
                }
                commands.execute(new ReplaceAndDecorateTableCmd(edits, resultCaret,
                        style(TableDecoration.fromTableDecorationDeletingColumn(original, column))));
            }
            case DELETE_CELL_CONTENT -> {
                Selection cell = table.getCellSelection(caret);
                if (cell.isDefined()) {
                    commands.execute(new ReplaceAndDecorateTableCmd(
                            List.of(Edit.delete(cell.getStart(), cell.getEnd())), cell.getStart(), style(original)));
                }
            }
            case ALIGN_CELL_CONTENT -> {
                if (original.getCellAlignment()[row][column] != textAlignment) {
                    TextAlignment[][] alignments = Arrays.stream(original.getCellAlignment())
                            .map(TextAlignment[]::clone).toArray(TextAlignment[][]::new);
                    alignments[row][column] = textAlignment;
                    TableDecoration updated = new TableDecoration(rows, columns, alignments, original.getColumnWidths());
                    commands.execute(new ReplaceAndDecorateTableCmd(List.of(), caret, style(updated)));
                }
            }
            default -> { }
        }
    }

    private static int cellStart(Table table, int start, int index) {
        return index == 0 ? start : table.getCaretAtColumn(index - 1) + 1;
    }

    private static ParagraphDecoration style(TableDecoration table) {
        return ParagraphDecoration.builder().tableDecoration(table).build();
    }

    private static Table readTable(RichTextAreaViewModel model, Paragraph paragraph, TableDecoration style) {
        UnitBuffer buffer = new UnitBuffer();
        model.walkFragments((unit, decoration) -> buffer.append(unit), paragraph.getStart(), paragraph.getEnd());
        Table table = new Table(buffer, paragraph.getStart(), style.getRows(), style.getColumns());
        // A partial edit or malformed document can temporarily disagree with its dimensions.
        int last = paragraph.getStart() + table.getTableTextLength();
        return table.getCurrentRow(last) == style.getRows() - 1 && table.getCurrentColumn(last) == style.getColumns() - 1
                ? table : null;
    }

    @Override
    public BooleanBinding getDisabledBinding(RichTextAreaViewModel model) {
        return Bindings.createBooleanBinding(() -> {
            if (!model.isEditable() || !model.isTableAllowed()) {
                return true;
            }
            Paragraph paragraph = model.getParagraphWithCaret().orElse(null);
            if (paragraph == null) {
                return true;
            }
            if (tableOperation == TableOperation.CREATE_TABLE) {
                return paragraph.getDecoration().hasTableDecoration() || tableDecoration == null ||
                        tableDecoration.getRows() < 1 || tableDecoration.getColumns() < 1;
            }
            if (!paragraph.getDecoration().hasTableDecoration()) {
                return true;
            }
            TableDecoration style = paragraph.getDecoration().getTableDecoration();
            return switch (tableOperation) {
                case DELETE_ROW -> style.getRows() <= 1;
                case DELETE_COLUMN -> style.getColumns() <= 1;
                case DELETE_CELL_CONTENT, ALIGN_CELL_CONTENT -> {
                    Table table = readTable(model, paragraph, style);
                    int caret = model.getCaretPosition();
                    yield table == null || (tableOperation == TableOperation.DELETE_CELL_CONTENT
                            ? table.isCaretAtEmptyCell(caret)
                            : style.getCellAlignment()[table.getCurrentRow(caret)][table.getCurrentColumn(caret)] == textAlignment);
                }
                default -> false;
            };
        }, model.editableProperty(), model.tableAllowedProperty(),
                model.decorationAtParagraphProperty(), model.caretPositionProperty());
    }
}
