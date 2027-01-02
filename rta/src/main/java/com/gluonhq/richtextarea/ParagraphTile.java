/*
 * Copyright (c) 2022, 2025, Gluon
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
package com.gluonhq.richtextarea;

import com.gluonhq.richtextarea.model.Paragraph;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TextBuffer;
import com.gluonhq.richtextarea.model.TextDecoration;
import com.gluonhq.richtextarea.viewmodel.RichTextAreaViewModel;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;
import javafx.collections.SetChangeListener;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseDragEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.RowConstraints;
import javafx.scene.paint.Paint;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.PathElement;
import javafx.scene.shape.Shape;
import javafx.scene.text.Font;
import javafx.scene.text.HitInfo;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.scene.text.TextFlow;
import javafx.util.Duration;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.gluonhq.richtextarea.RichTextAreaSkin.DEFAULT_FONT_SIZE;
import static com.gluonhq.richtextarea.model.TableDecoration.TABLE_SEPARATOR;

class ParagraphTile extends HBox {

    private static final double INDENT_PADDING = 20.0;

    // Extra vertical gap rendered before a paragraph that starts a new page
    // (pageBreakBefore), so page boundaries are visually separated like in
    // Word/LibreOffice page view.
    static final double PAGE_SEPARATOR_GAP = 20.0;

    // ParagraphTile is HBox
    // | graphicBox | contentPane |
    // If no table, contentPane has single layer of (background + selection + caret shapes, textFlow)
    // If table, contentPane has gridBox, an HBox that can be aligned per paragraph text alignment,
    //     and has a grid of cxr layers

    private Paragraph paragraph;
    private ParagraphDecoration reusableDecoration;
    /** Start offset (inclusive) of the document range rendered by this tile. */
    private int rangeStart;
    /** End offset (exclusive) of the document range rendered by this tile. */
    private int rangeEnd;
    private final HBox graphicBox;
    private final Pane contentPane;

    private final List<Layer> layers;

    private final RichTextArea control;
    private final RichTextAreaSkin richTextAreaSkin;
    private final RichTextAreaViewModel viewModel;
    private boolean caretPending;
    private boolean selectionPending;
    private final ChangeListener<Number> caretPositionListener = (o, old, position) -> requestCaretUpdate();
    private final ChangeListener<Selection> selectionListener = (o, old, selection) -> requestSelectionUpdate(selection);

    private void requestCaretUpdate() {
        if (caretPending) return;
        caretPending = true;
        Platform.runLater(() -> {
            caretPending = false;
            if (paragraph != null) updateCaretPosition(viewModel.getCaretPosition());
        });
    }

    private void requestSelectionUpdate(Selection selection) {
        if (!control.isViewportLayout()) {
            updateSelection(selection);
            return;
        }
        if (selectionPending) return;
        if (selection == null || !selection.isDefined() || selection.getStart() >= rangeEnd
                || selection.getEnd() < rangeStart) {
            boolean painted = false;
            for (Layer layer : layers) {
                if (!layer.selectionShape.getElements().isEmpty()) {
                    painted = true;
                    break;
                }
            }
            if (!painted) return;
        }
        // A formatting transaction can clear and restore the same selection.
        // Paint its final state once, unless the cell layout has already done so.
        selectionPending = true;
        Platform.runLater(() -> {
            if (!selectionPending) return;
            selectionPending = false;
            if (paragraph != null) updateSelection(viewModel.getSelection());
        });
    }

    public ParagraphTile(RichTextAreaSkin richTextAreaSkin) {
        this.richTextAreaSkin = richTextAreaSkin;
        this.control = richTextAreaSkin.getSkinnable();
        this.viewModel = richTextAreaSkin.getViewModel();
        getStyleClass().setAll("paragraph-tile");

        contentPane = new Pane();
        contentPane.setPadding(new Insets(1));
        contentPane.getStyleClass().setAll("content-area");
        layers = new ArrayList<>();

        graphicBox = new HBox();
        graphicBox.getStyleClass().add("graphic-box");
        graphicBox.setAlignment(Pos.TOP_RIGHT);
        getChildren().addAll(graphicBox, contentPane);
        setSpacing(0);
    }

    void setParagraph(Paragraph paragraph, List<Node> fragments, List<Integer> positions, List<IndexRangeColor> background) {
        if (paragraph == null) {
            // VirtualFlow temporarily clears cells while rebuilding. Keep at most
            // one plain layer per detached cell and release all model listeners.
            if (reusableDecoration != null) {
                this.paragraph = null;
                rangeStart = rangeEnd = 0;
                viewModel.caretPositionProperty().removeListener(caretPositionListener);
                viewModel.selectionProperty().removeListener(selectionListener);
                layers.getFirst().reset();
                graphicBox.getChildren().clear();
                return;
            }
            setParagraphFragment(null, null, null, null, 0, 0);
            return;
        }
        // Preserve the attached JavaFX graph for ordinary text. Rich content
        // has additional handlers or geometry that must be rebuilt from scratch.
        var decoration = paragraph.getDecoration();
        boolean plain = control.isViewportLayout() && !decoration.hasTableDecoration()
                && decoration.getGraphicType() == ParagraphDecoration.GraphicType.NONE
                && control.getPresentation().isEmpty() && background.isEmpty()
                && fragments.stream().allMatch(node -> node instanceof Text
                        && (!node.hasProperties() || !node.getProperties().containsKey("rta.link")));
        if (plain && decoration.equals(reusableDecoration)) {
            if (this.paragraph == null) {
                viewModel.caretPositionProperty().addListener(caretPositionListener);
                viewModel.selectionProperty().addListener(selectionListener);
            }
            this.paragraph = paragraph;
            Layer layer = layers.getFirst();
            layer.start = rangeStart = paragraph.getStart();
            layer.end = rangeEnd = paragraph.getEnd();
            layer.refreshText(fragments);
            graphicBox.getChildren().clear();
            updateGraphicBox(layer, control.getParagraphGraphicFactory(), true, true);
            return;
        }
        setParagraphFragment(paragraph, fragments, positions, background, paragraph.getStart(), paragraph.getEnd());
        if (plain) reusableDecoration = decoration;
    }

    private boolean observeOnlyInScene;

    void observeModelWhileInScene() {
        observeOnlyInScene = true;
        sceneProperty().addListener((observable, oldScene, newScene) -> {
            if (paragraph == null) return;
            if (newScene == null) {
                viewModel.caretPositionProperty().removeListener(caretPositionListener);
                viewModel.selectionProperty().removeListener(selectionListener);
            } else if (oldScene == null) {
                viewModel.caretPositionProperty().addListener(caretPositionListener);
                viewModel.selectionProperty().addListener(selectionListener);
                requestCaretUpdate();
                requestSelectionUpdate(viewModel.getSelection());
            }
        });
    }

    /**
     * Renders a fragment of the given paragraph covering the document range
     * {@code [startOffset, endOffset]}. This allows a single paragraph to be split
     * across multiple pages while keeping one logical document buffer.
     *
     * @param paragraph the source paragraph
     * @param fragments the rendered nodes for the whole paragraph (as produced by the view model)
     * @param positions the document start offset of each fragment
     * @param background background index ranges for the whole paragraph
     * @param startOffset inclusive start of the range rendered by this tile
     * @param endOffset exclusive end of the range rendered by this tile
     */
    void setParagraphFragment(Paragraph paragraph, List<Node> fragments, List<Integer> positions,
                              List<IndexRangeColor> background, int startOffset, int endOffset) {
        setParagraphFragment(paragraph, fragments, positions, background, startOffset, endOffset, true, true);
    }

    void setParagraphFragment(Paragraph paragraph, List<Node> fragments, List<Integer> positions,
                              List<IndexRangeColor> background, int startOffset, int endOffset,
                              boolean firstFragment, boolean lastFragment) {
        reusableDecoration = null;
        layers.forEach(Layer::reset);
        layers.clear();
        graphicBox.getChildren().clear();
        contentPane.getChildren().clear();
        viewModel.caretPositionProperty().removeListener(caretPositionListener);
        viewModel.selectionProperty().removeListener(selectionListener);
        this.paragraph = paragraph;
        this.rangeStart = startOffset;
        this.rangeEnd = endOffset;
        if (paragraph == null) {
            contentPane.setPrefWidth(0);
            return;
        }
        ParagraphDecoration decoration = paragraph.getDecoration();
        if (!observeOnlyInScene || getScene() != null) {
            viewModel.caretPositionProperty().addListener(caretPositionListener);
            viewModel.selectionProperty().addListener(selectionListener);
        }
        if (decoration.hasTableDecoration()) {
            if (!fragments.isEmpty()) {
                HBox gridBox = createGridBox(fragments, positions, background, decoration);
                contentPane.getChildren().add(gridBox);
                contentPane.setPrefWidth(gridBox.getPrefWidth());
                contentPane.requestLayout();
                Platform.runLater(() -> updateCaretPosition(viewModel.getCaretPosition()));
            }
        } else {
            Layer layer = new Layer(rangeStart, rangeEnd, false);
            // Keep only the fragments that fall within the rendered range.
            List<Node> rangeFragments = new ArrayList<>();
            List<Integer> rangePositions = new ArrayList<>();
            if (decoration.hasTableDecoration()) {
                for (int i = 0; i < fragments.size(); i++) {
                    int fStart = positions.get(i);
                    int fEnd = i + 1 < positions.size() ? positions.get(i + 1) : endOffset;
                    if (fEnd <= rangeStart || fStart >= rangeEnd) {
                        continue;
                    }
                    rangeFragments.add(fragments.get(i));
                    rangePositions.add(Math.max(fStart, rangeStart));
                }
            } else {
                rangeFragments.addAll(fragments);
            }
            // Keep only background ranges that fall within the rendered range,
            // shifted to be relative to the start of this fragment.
            List<IndexRangeColor> rangeBackground = new ArrayList<>();
            if (background != null) {
                for (IndexRangeColor range : background) {
                    int bStart = Math.max(range.getStart(), rangeStart);
                    int bEnd = Math.min(range.getEnd(), rangeEnd);
                    if (bEnd > bStart) {
                        rangeBackground.add(new IndexRangeColor(bStart - rangeStart, bEnd - rangeStart, range.getColor()));
                    }
                }
            }
            layer.setContent(rangeFragments, rangeBackground, decoration, firstFragment, lastFragment);
            layers.add(layer);
            contentPane.getChildren().add(layer);
            Platform.runLater(() -> updateCaretPosition(viewModel.getCaretPosition()));
            contentPane.setPrefWidth(layer.getPrefWidth());
            updateGraphicBox(layer, control.getParagraphGraphicFactory(), firstFragment, lastFragment);
            contentPane.requestLayout();
        }
    }

    boolean containsPosition(int position) {
        return layers.stream().anyMatch(layer -> layer.ownsCaret(position));
    }

    int getRangeStart() {
        return rangeStart;
    }

    int fragmentNeighbor(boolean down) {
        if (down) return rangeEnd < paragraph.getEnd() ? rangeEnd : -1;
        return rangeStart > paragraph.getStart() ? rangeStart - 1 : -1;
    }

    private HBox createGridBox(List<Node> fragments, List<Integer> positions, List<IndexRangeColor> background, ParagraphDecoration decoration) {
        GridPane grid = new GridPane();
        grid.getStyleClass().add("table");
        int r = decoration.getTableDecoration().getRows();
        int c = decoration.getTableDecoration().getColumns();
        TextAlignment[][] ta = decoration.getTableDecoration().getCellAlignment();
        double[] widths = decoration.getTableDecoration().getColumnWidths();
        double total = Arrays.stream(widths).sum();
        Node graphic = control.tableGraphic(paragraph.getStart());
        double reserved = graphic == null ? 0 : Math.ceil(graphic.prefWidth(-1)) + 2;
        double available = richTextAreaSkin.textFlowPrefWidthProperty.get();
        double tableWidth = Math.max(1, available - reserved);
        grid.setPrefWidth(tableWidth);
        for (int j = 0; j < c; j++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(widths.length == c ? 100 * (widths[j] / total) : 100.0 / c);
            grid.getColumnConstraints().add(cc);
        }
        int index = 0;
        for (int i = 0; i < r; i++) {
            double prefHeight = 0d;
            for (int j = 0; j < c; j++) {
                if (index + 1 >= positions.size()) {
                    break;
                }
                Layer layer = new Layer(positions.get(index), positions.get(index + 1), true);
                ParagraphDecoration pd = ParagraphDecoration.builder().fromDecoration(decoration).alignment(ta[i][j]).build();
                List<Node> cellFragments = fragments.stream()
                        .filter(n -> {
                            int p = (int) n.getProperties().getOrDefault(TABLE_SEPARATOR, -1);
                            return layer.start <= p && p < layer.end;
                        })
                        .collect(Collectors.toCollection(ArrayList::new));
                if (layer.start == layer.end) {
                    // Give a final empty cell a hit target without changing the document.
                    cellFragments.add(new Text(TextBuffer.ZERO_WIDTH_TEXT));
                }
                layer.setContent(cellFragments, background, pd, true, true);
                // Wrap and measure at the same width as the grid, allowing for the cell edges.
                double share = grid.getColumnConstraints().get(j).getPercentWidth() / 100;
                double cellWidth = Math.max(1, Math.floor(tableWidth * share) - 2);
                layer.updatePrefWidth(cellWidth);
                if (graphic != null) {
                    layer.textFlow.prefWidthProperty().bind(
                            javafx.beans.binding.Bindings.max(1, layer.widthProperty().subtract(2)));
                    layer.prefHeightProperty().bind(javafx.beans.binding.Bindings.createDoubleBinding(() -> {
                        double width = grid.getWidth() > 0 ? grid.getWidth() : tableWidth;
                        double innerWidth = Math.max(1, Math.floor(width * share) - 2);
                        return Math.ceil(layer.textFlow.prefHeight(innerWidth) + 1);
                    }, grid.widthProperty(), layer.textFlow.layoutBoundsProperty()));
                }
                // The first caret calculation runs before the grid's layout pulse.
                layer.textFlow.resize(cellWidth, layer.textFlow.prefHeight(cellWidth));
                layers.add(layer);
                grid.add(layer, j, i);
                prefHeight = Math.max(prefHeight, layer.prefHeight(cellWidth));
                index++;
            }
            RowConstraints rc = new RowConstraints();
            rc.setPrefHeight(graphic == null ? prefHeight : USE_COMPUTED_SIZE);
            rc.setMinHeight(graphic == null ? USE_COMPUTED_SIZE : USE_PREF_SIZE);
            rc.setMaxHeight(Double.MAX_VALUE);
            rc.setVgrow(Priority.ALWAYS);
            grid.getRowConstraints().add(rc);
        }
        HBox gridBox = new HBox(grid);
        gridBox.setPrefWidth(available);
        if (graphic != null) {
            gridBox.setSpacing(2);
            gridBox.getChildren().add(graphic);
            grid.setMinWidth(0);
            grid.maxWidthProperty().bind(gridBox.widthProperty().subtract(reserved));
        }
        gridBox.setAlignment(decoration.getAlignment().equals(TextAlignment.LEFT) ? Pos.TOP_LEFT :
                decoration.getAlignment().equals(TextAlignment.RIGHT) ? Pos.TOP_RIGHT : Pos.TOP_CENTER);
        return gridBox;
    }

    private void updateGraphicBox(Layer layer, BiFunction<Integer, ParagraphDecoration.GraphicType, Node> graphicFactory,
                                  boolean firstFragment, boolean lastFragment) {
        ParagraphDecoration decoration = paragraph.getDecoration();
        int indentationLevel = decoration.getIndentationLevel();
        Node graphicNode = null;
        if (firstFragment && graphicFactory != null) {
            graphicNode = graphicFactory.apply(indentationLevel, decoration.getGraphicType());
        }
        if (firstFragment) {
            Node extra = control.getPresentation().graphic(paragraph.getStart());
            if (extra != null) graphicNode = graphicNode == null ? extra : new HBox(3, graphicNode, extra);
        }
        double spanPrefWidth = Math.max((indentationLevel - (graphicNode == null ? 0 : 1)) * INDENT_PADDING, 0d);

        double rightPadding = (graphicNode == null) ? 0d : 2d;
        graphicBox.setPadding(new Insets(firstFragment ? decoration.getTopInset() : 0,
                rightPadding, lastFragment ? decoration.getBottomInset() : 0, 0));

        if (graphicNode == null) {
            graphicBox.setMinWidth(spanPrefWidth);
            graphicBox.setMaxWidth(spanPrefWidth);
            layer.updatePrefWidth(richTextAreaSkin.textFlowPrefWidthProperty.get() - spanPrefWidth);
            return;
        }
        graphicBox.getChildren().add(graphicNode);

        double nodePrefWidth = 0d, nodePrefHeight = 0d;
        Font font = layer.getFont();
        if (graphicNode instanceof Label label) {
            String text = label.getText();
            if (text != null) {
                text = formatNumber(text, indentationLevel);
                label.setText(text);
                label.setFont(font);
                label.setMinWidth(Region.USE_PREF_SIZE);
                double labelWidth = Math.ceil(Math.max(Tools.computeStringWidth(font, text), label.prefWidth(-1)));
                nodePrefWidth = Math.max(labelWidth + rightPadding + 2, INDENT_PADDING);
                nodePrefHeight = Tools.computeStringHeight(font, text);
            }
        } else if (graphicNode instanceof Text textNode) {
            String text = textNode.getText();
            if (text != null) {
                text = formatNumber(text, indentationLevel);
                textNode.setText(text);
                textNode.setFont(font);
                double w = Tools.computeStringWidth(font, text);
                nodePrefWidth = Math.max(w + rightPadding + 2, INDENT_PADDING);
                nodePrefHeight = Tools.computeStringHeight(font, text);
            }
        } else {
            nodePrefWidth = Math.max(graphicNode.prefWidth(-1) + rightPadding, INDENT_PADDING);
            nodePrefHeight = graphicNode.prefHeight(nodePrefWidth);
        }

        graphicNode.setTranslateY(Math.max(0d, (layer.getCaretY() - nodePrefHeight)/ 2d));
        double boxPrefWidth = spanPrefWidth + nodePrefWidth;
        graphicBox.setMinWidth(boxPrefWidth);
        graphicBox.setMaxWidth(boxPrefWidth);
        layer.updatePrefWidth(richTextAreaSkin.textFlowPrefWidthProperty.get() - boxPrefWidth);
    }

    private String formatNumber(String text, int indentationLevel) {
        if (text.contains("#")) {
            // numbered list
            AtomicInteger ordinal = new AtomicInteger();
            AtomicInteger startNumber = new AtomicInteger(1);
            return viewModel.getParagraphList().stream()
                    .peek(p -> {
                        ParagraphDecoration pd = p.getDecoration();
                        if (pd.getGraphicType() != ParagraphDecoration.GraphicType.NUMBERED_LIST ||
                                pd.getIndentationLevel() != indentationLevel) {
                            // restart ordinal if previous paragraph has different indentation,
                            // or if it is not a numbered list
                            ordinal.set(0);
                            startNumber.set(1);
                        } else {
                            if (ordinal.get() == 0 || pd.getStartNumber() != startNumber.get()) {
                                startNumber.set(pd.getStartNumber());
                                ordinal.set(0);
                            }
                            ordinal.incrementAndGet();
                        }
                    })
                    .filter(p -> paragraph.equals(p))
                    .findFirst()
                    .map(p -> text.replace("#", "" + (startNumber.get() + ordinal.get() - 1)))
                    .orElse(text);
        }
        return text;
    }

    void mousePressedListener(MouseEvent e) {
        if (control.isDisabled()) {
            return;
        }
        final boolean[] handled = {false};
        layers.forEach(l -> {
            Point2D localEvent = l.screenToLocal(e.getScreenX(), e.getScreenY());
            if (l.getLayoutBounds().contains(localEvent)) {
                l.mousePressedListener(e);
                handled[0] = true;
            }
        });
        if (!handled[0] && paragraph != null && (paragraph.getDecoration().hasTableDecoration()
                || viewModel.isEmptyParagraph(paragraph))) {
            // If no layer was hit (e.g. layers are empty because VirtualFlow hasn't loaded
            // the graphic yet), but the paragraph has a table, set caret to the first cell.
            // A click on an empty line that missed its layer also places the caret on the
            // first position of that line, like in Word/LibreOffice.
            viewModel.setCaretPosition(paragraph.getStart());
            control.requestFocus();
            e.consume();
        }
    }

    void mouseDraggedListener(MouseEvent e) {
        layers.forEach(l -> {
            Point2D localEvent = l.screenToLocal(e.getScreenX(), e.getScreenY());
            if (e.getEventType() == MouseDragEvent.MOUSE_DRAG_OVER || l.isTableCell) {
                // mouse drag from own cell
                if (l.getLayoutBounds().contains(localEvent)) {
                    l.mouseDraggedListener(e);
                }
            } else if (e.getEventType() == MouseEvent.MOUSE_DRAGGED) {
                // synthetic event when mouse is outside the control:
                // check only vertical bounds (layer can be indented)
                if (l.getLayoutBounds().getMinY() <= localEvent.getY() && localEvent.getY() <= l.getLayoutBounds().getMaxY()) {
                    l.mouseDraggedListener(e);
                }
            }
        });
    }

    boolean shiftPlainRange(Paragraph item) {
        if (reusableDecoration == null || paragraph != item) return false;
        Layer layer = layers.getFirst();
        layer.start = rangeStart = item.getStart();
        layer.end = rangeEnd = item.getEnd();
        return true;
    }

    void updateLayout() {
        if (control == null || viewModel == null) {
            return;
        }
        selectionPending = false;
        layers.forEach(l -> {
            l.updateSelection(viewModel.getSelection());
            l.updateCaretPosition(viewModel.getCaretPosition());
        });
    }

    boolean hasCaret() {
        return layers.stream().anyMatch(Layer::hasCaret);
    }

    /** Use only existing text geometry. A recycled or unlaid-out cell cannot prove visibility. */
    Bounds rangeBoundsInScene(int start, int end) {
        if (paragraph == null || start < rangeStart || end > rangeEnd) return null;
        for (Layer layer : layers) {
            if (start < layer.start || end > layer.end || layer.textFlow.isNeedsLayout()) continue;
            Selection selection = viewModel.getSelection();
            if (selection != null && selection.getStart() == start && selection.getEnd() == end) {
                // Commit only this tile's pending highlight. The rest of the formatting
                // transaction can still coalesce its updates as before.
                if (selectionPending) {
                    selectionPending = false;
                    updateSelection(selection);
                }
                return layer.selectionBoundsInScene();
            }
            PathElement[] elements = layer.textFlow.getRangeShape(start - layer.start, end - layer.start, false);
            if (elements.length == 0) return null;
            // The default Path stroke extends one pixel beyond the text, even when transparent.
            Path geometry = new Path(elements);
            geometry.setStroke(null);
            geometry.setFill(javafx.scene.paint.Color.BLACK);
            return layer.textFlow.localToScene(geometry.getLayoutBounds());
        }
        return null;
    }

    Bounds getCaretBounds(Node target, int caretPosition) {
        return layers.stream()
                .map(layer -> layer.getCaretBounds(target, caretPosition))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }

    void resetCaret() {
        layers.stream().filter(Layer::hasCaret).findFirst().ifPresent(Layer::reset);
    }

    int adjacentLine(int position, double column, boolean down) {
        Layer layer = layers.getFirst();
        int line = layer.lineAt(position) + (down ? 1 : -1);
        if (line < 0 || line >= layer.textFlow.getLayoutInfo().getTextLineCount()) return -1;
        return layer.positionAtColumn(line, column);
    }

    int edgeLine(double column, boolean down) {
        Layer layer = down ? layers.getFirst() : layers.getLast();
        int line = down ? 0 : layer.textFlow.getLayoutInfo().getTextLineCount() - 1;
        return layer.positionAtColumn(line, column);
    }

    int getNextRowPosition(double x, boolean down) {
        for (Layer layer : layers) {
            if (!layer.isTableCell || layer.ownsCaret(viewModel.getCaretPosition())) {
                return layer.getNextRowPosition(x, down);
            }
        }
        return 0;
    }

    int getNextTableCellPosition(boolean down) {
        if (!paragraph.getDecoration().hasTableDecoration()) return -1;
        int position = viewModel.getCaretPosition();
        int step = down ? 1 : -1;
        for (int index = 0; index < layers.size(); index++) {
            Layer cell = layers.get(index);
            if (!cell.ownsCaret(position)) continue;
            var layout = cell.textFlow.getLayoutInfo();
            var caret = layout.caretInfoAt(position - cell.start, true);
            double x = caret.getSegmentCount() == 0 ? 0 : caret.getSegmentAt(0).getMinX();
            int nextLine = cell.lineAt(position) + step;
            if (nextLine >= 0 && nextLine < layout.getTextLineCount()) {
                return cell.positionOnLine(nextLine, x);
            }
            int nextCell = index + step * paragraph.getDecoration().getTableDecoration().getColumns();
            if (nextCell >= 0 && nextCell < layers.size()) {
                Layer target = layers.get(nextCell);
                return target.positionOnLine(down ? 0 : target.textFlow.getLayoutInfo().getTextLineCount() - 1, x);
            }
            int edge = down ? cell.getCaretLimit() - 1 : cell.start;
            if (position != edge) return edge;
            return down ? paragraph.getEnd() : Math.max(0, paragraph.getStart() - 1);
        }
        return -1;
    }

    private void updateCaretPosition(int caretPosition) {
        layers.forEach(l -> l.updateCaretPosition(caretPosition));
    }

    private void updateSelection(Selection selection) {
        layers.forEach(l -> l.updateSelection(selection));
    }

    private class Layer extends Pane {

        private final Timeline caretTimeline = new Timeline(
                new KeyFrame(Duration.ZERO        , e -> setCaretVisibility(true)),
                new KeyFrame(Duration.seconds(0.5), e -> setCaretVisibility(false)),
                new KeyFrame(Duration.seconds(1.0))
        );

        private final ObservableSet<Path> textBackgroundColorPaths = FXCollections.observableSet();
        private final Path caretShape = new Path();
        private final Path selectionShape = new Path();
        private final TextFlow textFlow = new TextFlow();
        private final javafx.scene.Group overlayBackground = new javafx.scene.Group();
        private final javafx.scene.Group overlayLines = new javafx.scene.Group();
        private double textFlowLayoutX, textFlowLayoutY;

        private int start, end;
        private final boolean isTableCell;

        public Layer(int start, int end, boolean isTableCell) {
            this.start = start;
            this.end = end;
            this.isTableCell = isTableCell;
            if (isTableCell) textFlow.relocate(1, 1);
            caretTimeline.setCycleCount(Timeline.INDEFINITE);
            textFlow.setFocusTraversable(false);
            textFlow.getStyleClass().setAll("text-flow");
            textFlow.setOnMousePressed(this::mousePressedListener);

            caretShape.setFocusTraversable(false);
            caretShape.setMouseTransparent(true);
            caretShape.setManaged(false);
            caretShape.getStyleClass().add("caret");
            selectionShape.getStyleClass().setAll("selection");
            textBackgroundColorPaths.addListener(this::updateLayer);

            // Die Auswahl-Hervorhebung wird aus dem Text-Layout berechnet. Beim
            // Anlegen einer Tabellenzelle hat der TextFlow noch keine Breite: der
            // Umbruch legt dann jedes Zeichen in eine eigene Zeile. Die so
            // berechnete Form passt nicht mehr zur Zelle und ragt ueber die
            // folgenden Zeilen hinaus. Deshalb wird die Form nach jeder
            // Layoutaenderung des TextFlows neu berechnet.
            textFlow.layoutBoundsProperty().addListener((obs, old, nv) -> {
                updateSelection(viewModel.getSelection()); updateOverlays();
                // GridPane can resize a rebuilt cell in the same pulse that
                // creates its caret. Finish the path before this frame is drawn.
                if (isTableCell && hasCaret() && old.getWidth() != nv.getWidth()) {
                    updateCaretPosition(viewModel.getCaretPosition());
                }
            });

            getChildren().addAll(textBackgroundColorPaths);
            overlayBackground.setManaged(false); overlayBackground.setMouseTransparent(true);
            overlayLines.setManaged(false); overlayLines.setMouseTransparent(true);
            if (!control.isViewportLayout() || isTableCell) getChildren().add(selectionShape);
            getChildren().add(textFlow);
            getStyleClass().add("layer");
            sceneProperty().addListener((obs, oldScene, newScene) -> {
                if (newScene == null) {
                    caretTimeline.stop();
                } else {
                    if (hasCaret()) caretTimeline.play();
                }
            });
        }

        @Override
        protected double computePrefHeight(double width) {
            return textFlow.prefHeight(textFlow.getPrefWidth()) + 1;
        }

        @Override
        protected double computePrefWidth(double height) {
            // take into account selection width: whether it is visible or not,
            // the layer's width doesn't change
            return textFlow.prefWidth(textFlow.getPrefHeight()) + 2;
        }

    void setContent(List<Node> fragments, List<IndexRangeColor> background, ParagraphDecoration decoration,
                    boolean firstFragment, boolean lastFragment) {
        textFlow.getChildren().setAll(fragments);
        textFlow.setTextAlignment(decoration.getAlignment());
        textFlow.setLineSpacing(decoration.getSpacing());
        double topInset = firstFragment ? decoration.getTopInset() : 0;
        if (firstFragment && decoration.isPageBreakBefore()) {
            topInset += PAGE_SEPARATOR_GAP;
        }
        double bottomInset = lastFragment ? decoration.getBottomInset() : 0;
        textFlow.setPadding(new Insets(topInset, decoration.getRightInset(), bottomInset, decoration.getLeftInset()));

        textFlowLayoutX = 1d + decoration.getLeftInset();
        textFlowLayoutY = 1d + topInset;

        Platform.runLater(() -> { addBackgroundPathsToLayers(background); updateOverlays(); });
    }

        @SuppressWarnings("deprecation")
        private void updateOverlays() {
            overlayBackground.getChildren().clear(); overlayLines.getChildren().clear();
            for (var range : control.getPresentation().ranges(start, end)) {
                int from = Math.max(start, range.start()) - start;
                int to = Math.min(end, range.end()) - start;
                if (range.background() != null) {
                    Path background = new Path(textFlow.rangeShape(from, to));
                    background.setFill(range.background()); background.setStroke(null); background.setOpacity(range.opacity());
                    background.setLayoutX(textFlowLayoutX); background.setLayoutY(textFlowLayoutY);
                    if (overlayBackground.getParent() == null) getChildren().add(textBackgroundColorPaths.size(), overlayBackground);
                    overlayBackground.getChildren().add(background);
                }
                if (range.underlineStyle() != EditorPresentation.UnderlineStyle.NONE) {
                    Path line = new Path(textFlow.underlineShape(from, to));
                    if (range.underlineStyle() == EditorPresentation.UnderlineStyle.WAVE) {
                        var waves = new java.util.ArrayList<javafx.scene.shape.PathElement>();
                        double x = 0, y = 0;
                        for (var element : line.getElements()) {
                            if (element instanceof javafx.scene.shape.MoveTo move) {
                                x = move.getX(); y = move.getY(); waves.add(new javafx.scene.shape.MoveTo(x, y));
                            } else if (element instanceof javafx.scene.shape.LineTo endLine) {
                                double target = endLine.getX();
                                while (x < target) {
                                    double next = Math.min(target, x + 4);
                                    waves.add(new javafx.scene.shape.QuadCurveTo((x + next) / 2, y + 2, next, y));
                                    x = next;
                                }
                            }
                        }
                        line.getElements().setAll(waves);
                    } else if (range.underlineStyle() == EditorPresentation.UnderlineStyle.DASHED) line.getStrokeDashArray().setAll(3d, 2d);
                    line.setFill(null); line.setStroke(range.foreground() == null ? javafx.scene.paint.Color.BLACK : range.foreground());
                    line.setOpacity(range.opacity()); line.setLayoutX(textFlowLayoutX); line.setLayoutY(textFlowLayoutY);
                    if (overlayLines.getParent() == null) getChildren().add(overlayLines);
                    overlayLines.getChildren().add(line);
                }
            }
        }

        private void refreshText(List<Node> fragments) {
            var children = textFlow.getChildren();
            if (children.size() != fragments.size()) {
                children.setAll(fragments);
                return;
            }
            for (int i = 0; i < children.size(); i++) {
                Text old = (Text) children.get(i);
                Text next = (Text) fragments.get(i);
                if (!Objects.equals(old.getText(), next.getText())) old.setText(next.getText());
                if (!Objects.equals(old.getFont(), next.getFont())) old.setFont(next.getFont());
                if (!Objects.equals(old.getFill(), next.getFill())) old.setFill(next.getFill());
                if (old.getTextOrigin() != next.getTextOrigin()) old.setTextOrigin(next.getTextOrigin());
                if (old.isUnderline() != next.isUnderline()) old.setUnderline(next.isUnderline());
                if (old.isStrikethrough() != next.isStrikethrough()) old.setStrikethrough(next.isStrikethrough());
            }
        }

        void reset() {
            caretTimeline.stop();
        }

        @SuppressWarnings("deprecation")
        private void addBackgroundPathsToLayers(List<IndexRangeColor> backgroundIndexRanges) {
            Map<Paint, Path> fillPathMap = backgroundIndexRanges.stream()
                    .map(indexRangeBackground -> {
                        final Path path = new BackgroundColorPath(textFlow.rangeShape(indexRangeBackground.getStart(), indexRangeBackground.getEnd()));
                        path.setStrokeWidth(0);
                        path.setFill(indexRangeBackground.getColor());
                        path.setLayoutX(textFlowLayoutX);
                        path.setLayoutY(textFlowLayoutY);
                        return path;
                    })
                    .collect(Collectors.toMap(Path::getFill, Function.identity(), (p1, p2) -> {
                        Path union = (Path) Shape.union(p1, p2);
                        union.setFill(p1.getFill());
                        return union;
                    }));
            textBackgroundColorPaths.removeIf(path -> !fillPathMap.containsValue(path));
            textBackgroundColorPaths.addAll(fillPathMap.values());
        }

        @SuppressWarnings("deprecation")
        private HitInfo hit(MouseEvent e) {
            if (isTableCell) return textFlow.getHitInfo(textFlow.screenToLocal(e.getScreenX(), e.getScreenY()));
            Point2D local = screenToLocal(e.getScreenX(), e.getScreenY());
            return textFlow.hitTest(local.subtract(textFlowLayoutX, textFlowLayoutY));
        }

        private void selectCellText(HitInfo hit, boolean word) {
            int from = start;
            int to = getCaretLimit() - 1;
            if (word && to > start) {
                // Use the character under the pointer, not the insertion point
                // just before it, which can resolve to the previous cell's word.
                int clicked = Math.clamp(start + hit.getCharIndex(), start, to - 1);
                BreakIterator words = BreakIterator.getWordInstance();
                words.setText(viewModel.getTextBuffer().getCharacterIterator());
                from = Math.max(start, words.preceding(clicked + 1));
                to = Math.min(to, words.following(clicked));
            }
            richTextAreaSkin.mouseDragStart = from;
            viewModel.setCaretPosition(to);
            viewModel.setSelection(new Selection(from, to));
        }

        void mousePressedListener(MouseEvent e) {
            if (isTableCell && e.getButton() == MouseButton.SECONDARY) {
                HitInfo hitInfo = hit(e);
                Selection selection = viewModel.getSelection();
                int clicked = start + hitInfo.getCharIndex();
                if (!selection.isDefined() || clicked < selection.getStart() || clicked >= selection.getEnd()) {
                    viewModel.clearSelection();
                    viewModel.setCaretPosition(insertionPosition(hitInfo.getInsertionIndex()));
                }
                control.requestFocus();
            }
            if (e.getButton() == MouseButton.PRIMARY && !(e.isMiddleButtonDown() || e.isSecondaryButtonDown())) {
                HitInfo hitInfo = hit(e);
                Selection prevSelection = viewModel.getSelection();
                int prevCaretPosition = viewModel.getCaretPosition();
                int insertionIndex = hitInfo.getInsertionIndex();
                if (insertionIndex >= 0 || viewModel.isEmptyParagraph(paragraph)) {
                    // An empty final flow can report no character hit. Its paragraph
                    // still has a valid caret position at the start.
                    int globalInsertionIndex = insertionPosition(insertionIndex);
                    if (!(e.isControlDown() || e.isAltDown() || e.isShiftDown() || e.isMetaDown() || e.isShortcutDown())) {
                        if (isTableCell && (e.getClickCount() == 2 || e.getClickCount() == 3)) {
                            selectCellText(hitInfo, e.getClickCount() == 2);
                        } else if (e.getClickCount() != 3 && viewModel.isEmptyParagraph(paragraph)) {
                            // Word/LibreOffice: a click on an empty line always places the
                            // caret on the first position of that line. A double click
                            // behaves like a plain click, as selectCurrentWord() would
                            // otherwise move the caret to a neighbouring line's word.
                            viewModel.setCaretPosition(start);
                            richTextAreaSkin.mouseDragStart = start;
                            viewModel.clearSelection();
                        } else {
                            viewModel.setCaretPosition(globalInsertionIndex);
                            if (e.getClickCount() == 2) {
                                viewModel.selectCurrentWord();
                            } else if (e.getClickCount() == 3) {
                                viewModel.selectCurrentParagraph();
                            } else {
                                richTextAreaSkin.mouseDragStart = globalInsertionIndex;
                                viewModel.clearSelection();
                            }
                        }
                    } else if (e.isShiftDown() && e.getClickCount() == 1 && !(e.isControlDown() || e.isAltDown() || e.isMetaDown() || e.isShortcutDown())) {
                        int pos = prevSelection.isDefined() ?
                                globalInsertionIndex < prevSelection.getStart() ? prevSelection.getEnd() : prevSelection.getStart() :
                                prevCaretPosition;
                        viewModel.setSelection(new Selection(pos, globalInsertionIndex));
                        viewModel.setCaretPosition(globalInsertionIndex);
                    }
                }
                control.requestFocus();
                e.consume();
            }
            if (richTextAreaSkin.contextMenu.isShowing()) {
                richTextAreaSkin.contextMenu.hide();
            }
        }

        void mouseDraggedListener(MouseEvent e) {
            HitInfo hitInfo = hit(e);
            if (hitInfo.getInsertionIndex() >= 0) {
                int dragEnd = isTableCell ? insertionPosition(hitInfo.getInsertionIndex()) : start + hitInfo.getInsertionIndex();
                viewModel.setSelection(new Selection(richTextAreaSkin.mouseDragStart, dragEnd));
                viewModel.setCaretPosition(dragEnd);
            }
            e.consume();
        }



        double getCaretY() {
            var pathElements = textFlow.getCaretShape(0, false);
            return Stream.of(pathElements)
                    .filter(LineTo.class::isInstance)
                    .map(LineTo.class::cast)
                    .findFirst().map(LineTo::getY)
                    .orElse(0d);
        }

        Font getFont() {
            Text textNode = textFlow.getChildren().stream()
                    .filter(Text.class::isInstance)
                    .map(Text.class::cast)
                    .findFirst()
                    .orElse(null);
            return textNode != null ? textNode.getFont() : Font.font(DEFAULT_FONT_SIZE);
        }

        private int lineAt(int position) {
            var layout = textFlow.getLayoutInfo();
            int line = 0;
            while (line + 1 < layout.getTextLineCount()
                    && layout.getTextLine(line + 1, false).start() <= position - start) line++;
            return line;
        }

        private int positionOnLine(int lineIndex, double x) {
            var layout = textFlow.getLayoutInfo();
            if (layout.getTextLineCount() == 0) return start;
            var line = layout.getTextLine(lineIndex, false);
            double y = line.bounds().getMinY() + line.bounds().getHeight() / 2;
            int hit = textFlow.getHitInfo(new Point2D(x, y)).getInsertionIndex();
            // The first position of a wrapped line belongs to that line, even
            // if a click at the previous line's right edge returns the same offset.
            int last = lineIndex + 1 < layout.getTextLineCount() ? line.end() - 1 : line.end();
            return insertionPosition(Math.max(line.start(), Math.min(hit, last)));
        }

        private int positionAtColumn(int line, double column) {
            Point2D scene = control.localToScene(column, 0);
            return positionOnLine(line, textFlow.sceneToLocal(scene).getX());
        }

        int getNextRowPosition(double x, boolean down) {
            int line = lineAt(viewModel.getCaretPosition());
            if (x >= 0 || isTableCell) return positionOnLine(line, x);
            int next = line + (down ? 1 : -1);
            if (next < 0 || next >= textFlow.getLayoutInfo().getTextLineCount()) return -1;
            return positionOnLine(next, caretShape.getLayoutBounds().getCenterX());
        }

        void updatePrefWidth(double prefWidth) {
            textFlow.setPrefWidth(prefWidth);
        }

        boolean hasCaret() {
            return !caretShape.getElements().isEmpty();
        }

        Bounds getCaretBounds(Node target, int caretPosition) {
            if (!ownsCaret(caretPosition)) {
                return null;
            }
            PathElement[] caretElements = textFlow.getCaretShape(caretPosition - start, true);
            if (caretElements.length == 0) {
                return null;
            }
            Path caret = new Path(caretElements);
            Bounds sceneBounds = textFlow.localToScene(caret.getLayoutBounds());
            return target.sceneToLocal(sceneBounds);
        }

        private void updateCaretPosition(int caretPosition) {
            if (paragraph == null || !ownsCaret(caretPosition) || !control.isEditable()
                    || (!control.isFocused() && richTextAreaSkin.dragAndDropStart == -1)) {
                // Inactive cells normally have nothing to clear. Only the cell
                // losing the caret needs to change its path and blink timer.
                if (hasCaret()) {
                    caretTimeline.stop();
                    caretShape.getElements().clear();
                }
                return;
            }

            if (caretShape.getParent() == null) getChildren().add(caretShape);
            // Resolve the shape against the current content, including after a wrap.
            textFlow.applyCss();
            textFlow.layout();
            var pathElements = textFlow.getCaretShape(caretPosition - start, true);
            int fallback = richTextAreaSkin.lastValidCaretPosition;
            if (pathElements.length == 0 && fallback != caretPosition && ownsCaret(fallback)) {
                pathElements = textFlow.getCaretShape(fallback - start, true);
            }
            caretShape.getElements().setAll(pathElements);
            if (caretShape.getLayoutBounds().getHeight() < 5) {
                double originX = caretShape.getElements().stream()
                        .filter(MoveTo.class::isInstance)
                        .map(MoveTo.class::cast)
                        .findFirst()
                        .map(MoveTo::getX)
                        .orElse(0d);
                double fontSize = viewModel.getDecorationAtCaret() instanceof TextDecoration td
                        ? td.getFontSize() : DEFAULT_FONT_SIZE;
                caretShape.getElements().add(new LineTo(originX, fontSize * 1.2));
            }
            richTextAreaSkin.lastValidCaretPosition = caretPosition;
            if (getScene() != null) {
                setCaretVisibility(true);
                caretTimeline.playFromStart();
            }
            // getCaretShape already includes the text flow's insets.
            caretShape.setLayoutX(isTableCell ? textFlow.getLayoutX() : textFlowLayoutX);
            caretShape.setLayoutY(isTableCell ? textFlow.getLayoutY() : textFlowLayoutY);
            updateCaretOrigin();
        }

        // Each cell owns [start, end). Its last insertion position is before the
        // invisible separator, even when TextFlow reports a hit just past it.
        // Only the layer at the document end has no trailing delimiter.
        private int getCaretLimit() {
            boolean documentEnd = end == paragraph.getEnd() && (!isTableCell || this == layers.getLast())
                    && paragraph.equals(richTextAreaSkin.getLastParagraph());
            return documentEnd ? end + 1 : end;
        }

        private boolean ownsCaret(int position) {
            return position >= start && position < getCaretLimit();
        }

        private int insertionPosition(int localIndex) {
            return Math.max(start, Math.min(start + localIndex, getCaretLimit() - 1));
        }

        private void setCaretVisibility(boolean on) {
            if (!caretShape.getElements().isEmpty()) {
                // Opacity is used since we don't want the changing caret bounds to affect the layout
                // Otherwise text appears to be jumping
                caretShape.setOpacity(on ? 1 : 0.4);
            }
        }

        /** The text range consists of rectangular contours. Exclude the CSS stroke. */
        private Bounds selectionBoundsInScene() {
            if (selectionShape.getParent() == null) return null;
            double left = Double.POSITIVE_INFINITY;
            double top = Double.POSITIVE_INFINITY;
            double right = Double.NEGATIVE_INFINITY;
            double bottom = Double.NEGATIVE_INFINITY;
            var elements = selectionShape.getElements();
            for (int i = 0; i < elements.size(); i++) {
                PathElement element = elements.get(i);
                double x;
                double y;
                if (element instanceof MoveTo move) {
                    x = move.getX();
                    y = move.getY();
                } else if (element instanceof LineTo line) {
                    x = line.getX();
                    y = line.getY();
                } else if (element instanceof javafx.scene.shape.ClosePath) {
                    continue;
                } else {
                    return null;
                }
                if (!element.isAbsolute()) return null;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x);
                bottom = Math.max(bottom, y);
            }
            if (!(left < right && top < bottom)) return null;
            return selectionShape.localToScene(new javafx.geometry.BoundingBox(
                    left, top, right - left, bottom - top));
        }

        @SuppressWarnings("deprecation")
        private void updateSelection(Selection selection) {
            if (selection != null && selection.isDefined() && !(start > selection.getEnd() || end <= selection.getStart())) {
                if (selectionShape.getParent() == null) {
                    Node above = caretShape.getParent() == null ? textFlow : caretShape;
                    getChildren().add(getChildren().indexOf(above), selectionShape);
                }
                PathElement[] pathElements = textFlow.rangeShape(
                        Math.max(start, selection.getStart()) - start,
                        Math.min(end, selection.getEnd()) - start);
                selectionShape.getElements().setAll(pathElements);
            } else if (!selectionShape.getElements().isEmpty()) {
                selectionShape.getElements().clear();
            }
            selectionShape.setLayoutX(textFlowLayoutX);
            selectionShape.setLayoutY(textFlowLayoutY);
        }

        private void updateLayer(SetChangeListener.Change<? extends Path> change) {
            if (change.wasAdded()) {
                getChildren().add(0, change.getElementAdded());
            } else if (change.wasRemoved()) {
                getChildren().remove(change.getElementRemoved());
            }
        }

        private void updateCaretOrigin() {
            Platform.runLater(() -> {
                // Only update caret origin if this layer actually has the caret
                if (!caretShape.getElements().isEmpty()) {
                    Bounds sceneBounds = caretShape.localToScene(caretShape.getLayoutBounds());
                    final Bounds boundsInRTA = richTextAreaSkin.getSkinnable().sceneToLocal(sceneBounds);
                    richTextAreaSkin.caretOriginProperty.set(new Point2D(boundsInRTA.getMinX(), boundsInRTA.getMinY()));
                }
            });
        }
    }
}
