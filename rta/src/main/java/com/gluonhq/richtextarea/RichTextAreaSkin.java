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

import com.gluonhq.emoji.EmojiSkinTone;
import com.gluonhq.richtextarea.model.Decoration;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.ImageDecoration;
import com.gluonhq.richtextarea.model.BlockUnit;
import com.gluonhq.richtextarea.model.PageFormat;
import com.gluonhq.richtextarea.model.Paragraph;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.PieceTable;
import com.gluonhq.richtextarea.model.Table;
import com.gluonhq.richtextarea.model.TableDecoration;
import com.gluonhq.richtextarea.model.TextBuffer;
import com.gluonhq.richtextarea.model.TextDecoration;
import com.gluonhq.richtextarea.model.TextUnit;
import com.gluonhq.richtextarea.model.UnitBuffer;
import com.gluonhq.richtextarea.viewmodel.ActionCmd;
import com.gluonhq.richtextarea.viewmodel.ActionCmdFactory;
import com.gluonhq.richtextarea.viewmodel.RichTextAreaViewModel;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.binding.ObjectBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.TransformationList;
import javafx.css.CssMetaData;
import javafx.css.Styleable;
import javafx.css.StyleableProperty;
import javafx.css.StyleablePropertyFactory;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.Skin;
import javafx.scene.control.SkinBase;
import javafx.scene.control.skin.ListViewSkin;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.shape.Path;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.scene.text.TextFlow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;

import static java.util.Map.entry;
import java.util.logging.Level;
import java.util.logging.Logger;
import static javafx.scene.input.KeyCode.A;
import static javafx.scene.input.KeyCode.B;
import static javafx.scene.input.KeyCode.BACK_SPACE;
import static javafx.scene.input.KeyCode.C;
import static javafx.scene.input.KeyCode.DELETE;
import static javafx.scene.input.KeyCode.DOWN;
import static javafx.scene.input.KeyCode.END;
import static javafx.scene.input.KeyCode.ENTER;
import static javafx.scene.input.KeyCode.HOME;
import static javafx.scene.input.KeyCode.I;
import static javafx.scene.input.KeyCode.LEFT;
import static javafx.scene.input.KeyCode.RIGHT;
import static javafx.scene.input.KeyCode.TAB;
import static javafx.scene.input.KeyCode.UP;
import static javafx.scene.input.KeyCode.V;
import static javafx.scene.input.KeyCode.X;
import static javafx.scene.input.KeyCode.Z;
import static javafx.scene.input.KeyCombination.ALT_ANY;
import static javafx.scene.input.KeyCombination.ALT_DOWN;
import static javafx.scene.input.KeyCombination.CONTROL_ANY;
import static javafx.scene.input.KeyCombination.SHIFT_ANY;
import static javafx.scene.input.KeyCombination.SHORTCUT_ANY;
import static javafx.scene.input.KeyCombination.SHORTCUT_DOWN;
import static javafx.scene.text.FontPosture.ITALIC;
import static javafx.scene.text.FontPosture.REGULAR;
import static javafx.scene.text.FontWeight.BOLD;
import static javafx.scene.text.FontWeight.NORMAL;

public class RichTextAreaSkin extends SkinBase<RichTextArea> {

    static final Logger LOG = Logger.getLogger(RichTextAreaSkin.class.getName());
    
    interface ActionBuilder extends Function<KeyEvent, ActionCmd>{}

    // TODO need to find a better way to find next row caret position
    private final RichTextAreaViewModel viewModel = new RichTextAreaViewModel(this::getNextRowPosition, this::getNextTableCellPosition);

    public static final double DEFAULT_FONT_SIZE = 14;

    private static final ActionCmdFactory ACTION_CMD_FACTORY = new ActionCmdFactory();

    private final Map<KeyCombination, ActionBuilder> INPUT_MAP = Map.ofEntries(
        entry( new KeyCodeCombination(RIGHT, SHIFT_ANY, ALT_ANY, CONTROL_ANY, SHORTCUT_ANY), e -> ACTION_CMD_FACTORY.caretMove(Direction.FORWARD, e)),
        entry( new KeyCodeCombination(LEFT,  SHIFT_ANY, ALT_ANY, CONTROL_ANY, SHORTCUT_ANY), e -> ACTION_CMD_FACTORY.caretMove(Direction.BACK, e)),
        entry( new KeyCodeCombination(DOWN,  SHIFT_ANY, ALT_ANY, SHORTCUT_ANY),              e -> ACTION_CMD_FACTORY.caretMove(Direction.DOWN, e)),
        entry( new KeyCodeCombination(UP,    SHIFT_ANY, ALT_ANY, SHORTCUT_ANY),              e -> ACTION_CMD_FACTORY.caretMove(Direction.UP, e)),
        entry( new KeyCodeCombination(HOME,  SHIFT_ANY),                                     e -> ACTION_CMD_FACTORY.caretMove(Direction.BACK, e.isShiftDown(), false, true)),
        entry( new KeyCodeCombination(END,   SHIFT_ANY),                                     e -> ACTION_CMD_FACTORY.caretMove(Direction.FORWARD, e.isShiftDown(), false, true)),
        entry( new KeyCodeCombination(A, SHORTCUT_DOWN),                                     e -> ACTION_CMD_FACTORY.selectAll()),
        entry( new KeyCodeCombination(C, SHORTCUT_DOWN),                                     e -> ACTION_CMD_FACTORY.copy()),
        entry( new KeyCodeCombination(X, SHORTCUT_DOWN),                                     e -> ACTION_CMD_FACTORY.cut()),
        entry( new KeyCodeCombination(V, SHORTCUT_DOWN),                                     e -> ACTION_CMD_FACTORY.paste()),
        entry( new KeyCodeCombination(Z, SHORTCUT_DOWN, SHIFT_ANY),                          e -> e.isShiftDown() ? ACTION_CMD_FACTORY.redo() : ACTION_CMD_FACTORY.undo()),
        entry( new KeyCodeCombination(ENTER, SHIFT_ANY),                                     e -> {
            ParagraphDecoration decoration = viewModel.getDecorationAtParagraph();
            Paragraph paragraph = viewModel.getParagraphWithCaret().orElse(null);
            if (decoration != null && decoration.getGraphicType() != ParagraphDecoration.GraphicType.NONE) {
                int level = decoration.getIndentationLevel();
                if (level > 0 && paragraph != null && viewModel.isEmptyParagraph(paragraph)) {
                    // on empty paragraphs, Enter is the same as shift+tab
                    return ACTION_CMD_FACTORY.decorate(ParagraphDecoration.builder().fromDecoration(decoration).indentationLevel(level - 1).build());
                }
            } else if (paragraph != null && paragraph.getStart() < paragraph.getEnd() &&
                    decoration != null && decoration.hasTableDecoration()) {
                int caretPosition = viewModel.getCaretPosition();
                UnitBuffer buffer = new UnitBuffer();
                viewModel.walkFragments((u, d) -> buffer.append(u), paragraph.getStart(), paragraph.getEnd());
                Table table = new Table(buffer,
                        paragraph.getStart(), decoration.getTableDecoration().getRows(), decoration.getTableDecoration().getColumns());
                // move up/down rows
                int nextCaretAt = table.getCaretAtNextRow(caretPosition, e.isShiftDown() ? Direction.UP : Direction.DOWN);
                viewModel.setCaretPosition(nextCaretAt);
                if (nextCaretAt == 0 || nextCaretAt == viewModel.getTextLength()) {
                    // insert new line before/after the table and reset decoration
                    return ACTION_CMD_FACTORY.insertAndDecorate("\n", ParagraphDecoration.builder().presets().build());
                }
                return null;
            }
            if (getSkinnable().getOnAction() != null && !e.isShiftDown()) {
                getSkinnable().getOnAction().handle(new ActionEvent());
                return null;
            }
            return ACTION_CMD_FACTORY.insertText("\n");
        }),
        entry( new KeyCodeCombination(BACK_SPACE, SHIFT_ANY),                                e -> {
            int caret = viewModel.getCaretPosition();
            Paragraph paragraph = viewModel.getParagraphWithCaret().orElse(null);
            ParagraphDecoration decoration = viewModel.getDecorationAtParagraph();
            if (decoration != null && paragraph != null) {
                if (decoration.hasTableDecoration()) {
                    UnitBuffer buffer = new UnitBuffer();
                    viewModel.walkFragments((u, d) -> buffer.append(u), paragraph.getStart(), paragraph.getEnd());
                    Table table = new Table(buffer,
                            paragraph.getStart(), decoration.getTableDecoration().getRows(), decoration.getTableDecoration().getColumns());
                    if (table.isCaretAtStartOfCell(caret)) {
                        // check backspace at beginning of each cell to prevent moving text from one cell to the other.
                        // and just move caret if cell was empty:
                        if (table.isCaretAtEmptyCell(caret)) {
                            return ACTION_CMD_FACTORY.caretMove(Direction.BACK, false, false, false);
                        }
                        return null;
                    }
                } else if (paragraph.getStart() == caret) {
                    // check backspace at beginning of paragraph:
                    if (decoration.getGraphicType() != ParagraphDecoration.GraphicType.NONE) {
                        // remove graphic type decoration
                        return ACTION_CMD_FACTORY.decorate(ParagraphDecoration.builder().fromDecoration(decoration).graphicType(ParagraphDecoration.GraphicType.NONE).build());
                    } else if (decoration.getIndentationLevel() > 0) {
                        // decrease indentation level
                        return ACTION_CMD_FACTORY.decorate(ParagraphDecoration.builder().fromDecoration(decoration).indentationLevel(decoration.getIndentationLevel() - 1).build());
                    } else {
                        // if previous paragraph is a table:
                        int index = viewModel.getParagraphList().indexOf(paragraph);
                        if (index > 0) {
                            if (viewModel.getParagraphList().get(index - 1).getDecoration().hasTableDecoration()) {
                                // just move to last cell
                                return ACTION_CMD_FACTORY.caretMove(Direction.BACK, false, false, false);
                            }
                        }
                    }
                }
            }
            return ACTION_CMD_FACTORY.removeText(-1);
        }),
        entry( new KeyCodeCombination(BACK_SPACE, SHORTCUT_DOWN, SHIFT_ANY),                 e -> {
            int caret = viewModel.getCaretPosition();
            Paragraph paragraph = viewModel.getParagraphWithCaret().orElse(null);
            ParagraphDecoration decoration = viewModel.getDecorationAtParagraph();
            if (paragraph != null && decoration != null && decoration.hasTableDecoration()) {
                // TODO: remove cell content, else if empty move to prev cell
                return null;
            } else if (paragraph != null && paragraph.getStart() == caret) {
                // if previous paragraph is a table:
                int index = viewModel.getParagraphList().indexOf(paragraph);
                if (index > 0) {
                    if (viewModel.getParagraphList().get(index - 1).getDecoration().hasTableDecoration()) {
                        // just move to last cell
                        return ACTION_CMD_FACTORY.caretMove(Direction.BACK, false, false, false);
                    }
                }
            }
            if (Tools.MAC) {
                // CMD + BACKSPACE or CMD + SHIFT + BACKSPACE removes line in Mac
                return ACTION_CMD_FACTORY.removeText(0, RichTextAreaViewModel.Remove.LINE);
            }
            // CTRL + BACKSPACE removes word in Windows and Linux
            // SHIFT + CTRL + BACKSPACE removes line in Windows and Linux
            return ACTION_CMD_FACTORY.removeText(0, e.isShiftDown() ? RichTextAreaViewModel.Remove.LINE : RichTextAreaViewModel.Remove.WORD);
        }),
        entry( new KeyCodeCombination(BACK_SPACE, ALT_DOWN),                                 e -> {
            if (Tools.MAC) {
                int caret = viewModel.getCaretPosition();
                Paragraph paragraph = viewModel.getParagraphWithCaret().orElse(null);
                ParagraphDecoration decoration = viewModel.getDecorationAtParagraph();
                if (paragraph != null && decoration != null && decoration.hasTableDecoration()) {
                    // TODO: remove prev word from cell if any, else if empty move to prev cell, else nothing
                    return null;
                } else if (paragraph != null && paragraph.getStart() == caret) {
                    // if previous paragraph is a table:
                    int index = viewModel.getParagraphList().indexOf(paragraph);
                    if (index > 0) {
                        if (viewModel.getParagraphList().get(index - 1).getDecoration().hasTableDecoration()) {
                            // just move to last cell
                            return ACTION_CMD_FACTORY.caretMove(Direction.BACK, false, false, false);
                        }
                    }
                }
                return ACTION_CMD_FACTORY.removeText(0, RichTextAreaViewModel.Remove.WORD);
            }
            return null;
        }),
        entry( new KeyCodeCombination(DELETE),                                               e -> ACTION_CMD_FACTORY.removeText(0)),
        entry( new KeyCodeCombination(B, SHORTCUT_DOWN),                                     e -> {
            TextDecoration decoration = (TextDecoration) viewModel.getDecorationAtCaret();
            FontWeight fontWeight = decoration.getFontWeight() == BOLD ? NORMAL : BOLD;
            return ACTION_CMD_FACTORY.decorate(TextDecoration.builder().fromDecoration(decoration).fontWeight(fontWeight).build());
        }),
        entry(new KeyCodeCombination(I, SHORTCUT_DOWN),                                      e -> {
            TextDecoration decoration = (TextDecoration) viewModel.getDecorationAtCaret();
            FontPosture fontPosture = decoration.getFontPosture() == ITALIC ? REGULAR : ITALIC;
            return ACTION_CMD_FACTORY.decorate(TextDecoration.builder().fromDecoration(decoration).fontPosture(fontPosture).build());
        }),
        entry(new KeyCodeCombination(TAB, SHIFT_ANY),                                        e -> {
            ParagraphDecoration decoration = viewModel.getDecorationAtParagraph();
            Paragraph paragraph = viewModel.getParagraphWithCaret().orElse(null);
            if (decoration != null && decoration.getGraphicType() != ParagraphDecoration.GraphicType.NONE) {
                int level = Math.max(decoration.getIndentationLevel() + (e.isShiftDown() ? -1 : 1), 0);
                return ACTION_CMD_FACTORY.decorate(ParagraphDecoration.builder().fromDecoration(decoration).indentationLevel(level).build());
            } else if (decoration != null && decoration.hasTableDecoration() &&
                    paragraph != null && paragraph.getStart() < paragraph.getEnd()) {
                int caretPosition = viewModel.getCaretPosition();
                UnitBuffer buffer = new UnitBuffer();
                viewModel.walkFragments((u, d) -> buffer.append(u), paragraph.getStart(), paragraph.getEnd());
                Table table = new Table(buffer,
                        paragraph.getStart(), decoration.getTableDecoration().getRows(), decoration.getTableDecoration().getColumns());
                // select content of prev/next cell if non-empty, or move to prev/next cell
                List<Integer> selectionAtNextCell = table.selectNextCell(caretPosition, e.isShiftDown() ? Direction.BACK : Direction.FORWARD);
                int start = selectionAtNextCell.get(0);
                viewModel.clearSelection();
                viewModel.setCaretPosition(start);
                if (selectionAtNextCell.size() == 2) {
                    int end = selectionAtNextCell.get(1);
                    if (start < end) {
                        // select content
                        return ACTION_CMD_FACTORY.selectCell(new Selection(start, end));
                    }
                }
            }
            return null;
        })
    );

    private static final Point2D DEFAULT_POINT_2D = new Point2D(-1, -1);

    private final ParagraphListView paragraphListView;
    private final ObservableList<Paragraph> paragraphs = viewModel.getParagraphList();
    // Local edits already refresh the affected cells. Forwarding a second update
    // through ListView would rebuild the entire visible VirtualFlow.
    private boolean updatingCellsDirectly;
    private final ObservableList<Paragraph> listItems = new TransformationList<>(paragraphs) {
        @Override public int getSourceIndex(int index) { return index; }
        @Override public int getViewIndex(int index) { return index; }
        @Override public Paragraph get(int index) { return paragraphs.get(index); }
        @Override public int size() { return paragraphs.size(); }
        @Override protected void sourceChanged(ListChangeListener.Change<? extends Paragraph> change) {
            if (!updatingCellsDirectly) fireChange(change);
        }
    };
    private javafx.collections.transformation.FilteredList<Paragraph> visibleParagraphs;

    final ContextMenu contextMenu = new ContextMenu();
    private ObservableList<MenuItem> tableCellContextMenuItems;
    private ObservableList<MenuItem> tableContextMenuItems;
    private ObservableList<MenuItem> editableContextMenuItems;
    private ObservableList<MenuItem> nonEditableContextMenuItems;
    private final EventHandler<ContextMenuEvent> contextMenuEventEventHandler = e -> {
        contextMenu.show((Node) e.getSource(), e.getScreenX(), e.getScreenY());
        e.consume();
    };

    private record FontKey(String family, javafx.scene.text.FontWeight weight,
                           javafx.scene.text.FontPosture posture, double size) { }

    private final Map<FontKey, Font> fontCache = new java.util.LinkedHashMap<>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<FontKey, Font> eldest) {
            return size() > 256;
        }
    };
    private static final long IMAGE_CACHE_BYTES = 64L * 1024 * 1024;
    private static final int MAX_CACHED_IMAGES = 256;
    private final Map<Image, Runnable> pendingImages = new java.util.IdentityHashMap<>();
    private final Map<String, Image> imageCache = new java.util.LinkedHashMap<>(32, 0.75f, true);
    private final Map<String, java.lang.ref.WeakReference<Image>> oversizedImages =
            new java.util.LinkedHashMap<>(8, 0.75f, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, java.lang.ref.WeakReference<Image>> eldest) {
                    return size() > MAX_CACHED_IMAGES;
                }
            };

    private void trimImageCache() {
        long decodedBytes = 0;
        for (Image image : imageCache.values()) decodedBytes += decodedBytes(image);
        var iterator = imageCache.entrySet().iterator();
        while (iterator.hasNext() && (imageCache.size() > MAX_CACHED_IMAGES || decodedBytes > IMAGE_CACHE_BYTES)) {
            var entry = iterator.next();
            Image image = entry.getValue();
            Runnable detach = pendingImages.remove(image);
            if (detach != null) {
                detach.run();
                image.cancel();
            }
            long bytes = decodedBytes(image);
            if (bytes > IMAGE_CACHE_BYTES) {
                oversizedImages.put(entry.getKey(), new java.lang.ref.WeakReference<>(image));
            }
            decodedBytes -= bytes;
            iterator.remove();
        }
    }

    private static long decodedBytes(Image image) {
        return 4L * (long) image.getWidth() * (long) image.getHeight();
    }

    private long imageRevision;
    long getImageRevision() { return imageRevision; }

    Image loadImage(String url) {
        Image cached = imageCache.get(url);
        if (cached != null) return cached;
        var oversized = oversizedImages.get(url);
        if (oversized != null && (cached = oversized.get()) != null) return cached;
        Image image = new Image(url, true);
        if (image.getProgress() < 1 && !image.isError()) {
            javafx.beans.InvalidationListener loaded = observable -> {
                if (image.getProgress() < 1 && !image.isError()) return;
                Runnable detach = pendingImages.remove(image);
                if (detach != null) detach.run();
                trimImageCache();
                imageRevision++;
                clearParagraphHeights();
                if (attachedProperty.get()) refreshTextFlow();
            };
            pendingImages.put(image, () -> {
                image.progressProperty().removeListener(loaded);
                image.errorProperty().removeListener(loaded);
            });
            image.progressProperty().addListener(loaded);
            image.errorProperty().addListener(loaded);
        }
        imageCache.put(url, image);
        trimImageCache();
        return image;
    }
    private boolean pageViewMode;
    private boolean typewriterMode;
    private boolean focusCurrentParagraph;

    private record HeightEntry(int length, ParagraphDecoration decoration, double height) { }
    private final Map<Paragraph, HeightEntry> paragraphHeights = new java.util.IdentityHashMap<>();
    private final Set<Paragraph> pendingHeightMeasurements =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private TextBuffer heightBuffer;
    private double heightWidth;
    private double measuredHeight;
    private boolean fullHeightMeasured;
    private TextBuffer pendingBuffer;
    private TextBuffer.Event pendingViewportEdit;
    private long pendingRevision;
    private final Consumer<TextBuffer.Event> textChangeListener = event -> {
        var attributes = viewModel.documentAttributesProperty().get();
        if (!attributes.annotations().isEmpty()) {
            if (event instanceof TextBuffer.InsertEvent insert) viewModel.documentAttributesProperty().set(attributes.edited(insert.getExportedPosition(), 0, insert.getExportedLength()));
            else if (event instanceof TextBuffer.DeleteEvent delete) viewModel.documentAttributesProperty().set(attributes.edited(delete.getExportedPosition(), delete.getExportedLength(), 0));
        }
        getSkinnable().getPresentation().edited(event);
        boolean localViewportEdit = getSkinnable().isViewportLayout() && !pageViewMode && this.visibilitySources.isEmpty()
                && getSkinnable().getPresentation().isEmpty()
                && paragraphs.size() == viewModel.getTextBuffer().getLineFeeds().size() + 1;
        invalidateParagraphHeights(event);
        updatingCellsDirectly = localViewportEdit;
        try {
            viewModel.updateParagraphs(event);
        } finally {
            updatingCellsDirectly = false;
        }
        if (this.attachedProperty.get()) {
            if (localViewportEdit) {
                refreshEditedViewport(event);
            } else {
                refreshTextFlow(false);
            }
        } else {
            // Commands can emit several buffer events while detached. Keep their
            // paragraph coordinates current, but measure only the committed state.
            pendingViewportEdit = pendingBuffer == null && localViewportEdit ? event : null;
            pendingBuffer = viewModel.getTextBuffer();
            pendingRevision = pendingBuffer.getRevision();
        }
    };

    private void refreshEditedViewport(TextBuffer.Event event) {
        paragraphListView.updateEditedCells(event);
        computeFullHeight();
        getSkinnable().requestFocus();
    }

    private void clearParagraphHeights() {
        paragraphHeights.clear();
        pendingHeightMeasurements.clear();
        fullHeightMeasured = false;
    }

    private void invalidateParagraphHeights(TextBuffer.Event event) {
        if (paragraphHeights.isEmpty() && !fullHeightMeasured) return;
        int start;
        int end;
        if (event instanceof TextBuffer.DecorateEvent changed) {
            start = changed.getStart();
            end = changed.getEnd();
        } else if (event instanceof TextBuffer.InsertEvent changed) {
            start = end = changed.getPosition();
        } else if (event instanceof TextBuffer.DeleteEvent changed) {
            start = changed.getPosition();
            end = start + changed.getLength();
        } else {
            clearParagraphHeights();
            return;
        }

        int first = Math.max(0, viewModel.getParagraphIndexAt(Math.max(0, start - 1)));
        boolean structural = paragraphs.size() != viewModel.getTextBuffer().getLineFeeds().size() + 1;
        if (structural) {
            fullHeightMeasured = false;
            pendingHeightMeasurements.clear();
        }
        int limit = structural ? paragraphs.size() : Math.min(paragraphs.size(), viewModel.getParagraphIndexAt(end) + 2);
        for (int index = first; index < limit; index++) {
            Paragraph paragraph = paragraphs.get(index);
            HeightEntry entry = paragraphHeights.remove(paragraph);
            if (fullHeightMeasured && pendingHeightMeasurements.add(paragraph) && entry != null) {
                measuredHeight -= entry.height();
            }
        }
    }

    int lastValidCaretPosition = -1;
    int mouseDragStart = -1;
    int dragAndDropStart = -1;
    int anchorIndex = -1;

    private final Text promptNode;

    final DoubleProperty textFlowPrefWidthProperty = new SimpleDoubleProperty() {
        @Override
        protected void invalidated() {
            if (paragraphListView != null) {
                get(); // rearm binding invalidation while the update is queued
                requestWidthLayout();
            }
        }
    };
    private final ChangeListener<Number> controlPrefWidthListener;
    private int nonTextNodesCount;
    AtomicInteger nonTextNodes = new AtomicInteger();

    // attachedProperty
    private final BooleanProperty attachedProperty = new SimpleBooleanProperty() {
        @Override
        protected void invalidated() {
            if (promptVisibleBinding == null) {
                promptVisibleBinding = Bindings.createBooleanBinding(
                        () -> {
                            Point2D point2D = caretOriginProperty.get();
                            boolean visible = viewModel.getTextLength() == 0 && viewModel.getCaretPosition() == 0 &&
                                    point2D.getX() > DEFAULT_POINT_2D.getX() && point2D.getY() > DEFAULT_POINT_2D.getY();
                            if (visible) {
                                updatePromptNodeLocation();
                            }
                            return visible;
                        },
                        viewModel.caretPositionProperty(), viewModel.textLengthProperty(), caretOriginProperty);
            }

            if (get()) {
                if (pendingBuffer != null) {
                    // The last detached event already updated paragraph coordinates.
                    boolean current = getSkinnable().isViewportLayout() && pendingBuffer == viewModel.getTextBuffer()
                            && pendingRevision >= 0 && pendingBuffer.getRevision() == pendingRevision;
                    var viewportEdit = pendingViewportEdit;
                    pendingBuffer = null;
                    pendingViewportEdit = null;
                    if (current && viewportEdit != null && !pageViewMode) {
                        refreshEditedViewport(viewportEdit);
                    } else {
                        refreshTextFlow(!current);
                    }
                }
                // bind control properties to viewModel properties, to forward the changes of the later
                getSkinnable().textLengthProperty.bind(viewModel.textLengthProperty());
                getSkinnable().modifiedProperty.bind(viewModel.savedProperty().not());
                getSkinnable().selectionProperty.bind(viewModel.selectionProperty());
                getSkinnable().decorationAtCaret.bind(viewModel.decorationAtCaretProperty());
                getSkinnable().decorationAtParagraph.bind(viewModel.decorationAtParagraphProperty());
                caretPositionProperty.bind(viewModel.caretPositionProperty());
                getSkinnable().caretOriginProperty.bind(caretOriginProperty);
                getSkinnable().caretRowColumnProperty.bind(caretRowColumnProperty);
                promptNode.visibleProperty().bind(promptVisibleBinding);
                promptNode.fontProperty().bind(promptFontBinding);
                requestCaretVisibilityAfterLayout();
            } else {
                // unbind control properties from viewModel properties, to avoid forwarding
                // the internal changes of the latter, while it performs an action
                getSkinnable().textLengthProperty.unbind();
                getSkinnable().modifiedProperty.unbind();
                getSkinnable().selectionProperty.unbind();
                getSkinnable().decorationAtCaret.unbind();
                getSkinnable().decorationAtParagraph.unbind();
                caretPositionProperty.unbind();
                getSkinnable().caretOriginProperty.unbind();
                getSkinnable().caretRowColumnProperty.unbind();
                promptNode.visibleProperty().unbind();
                promptNode.fontProperty().unbind();
            }
        }
    };

    private final ChangeListener<Document> documentChangeListener = (obs, ov, nv) -> {
        if (!attachedProperty.get()) {
            return;
        }
        if (ov == null && nv != null) {
            // new/open
            dispose();
            setup(nv);
            getSkinnable().documentProperty.set(nv);
        } else if (nv != null) {
            // save
            getSkinnable().documentProperty.set(nv);
        }
    };

    final ObjectProperty<Point2D> caretOriginProperty = new SimpleObjectProperty<>(this, "caretOrigin", DEFAULT_POINT_2D) {
        @Override
        protected void invalidated() {
            viewModel.getParagraphWithCaret().ifPresentOrElse(p -> {
                int row = viewModel.getCaretParagraphIndex();
                int col = caretPositionProperty.get() - p.getStart();
                caretRowColumnProperty.set(new Point2D(col, row));
            }, () -> caretRowColumnProperty.set(DEFAULT_POINT_2D));
        }
    };
    private final ObjectProperty<Point2D> caretRowColumnProperty = new SimpleObjectProperty<>(this, "caretRowColumn", DEFAULT_POINT_2D);

    private final ObjectBinding<Font> promptFontBinding = Bindings.createObjectBinding(this::getPromptNodeFont,
            viewModel.decorationAtCaretProperty(), viewModel.decorationAtParagraphProperty());
    private BooleanBinding promptVisibleBinding;

    private final IntegerProperty caretPositionProperty = new SimpleIntegerProperty() {
        @Override
        protected void invalidated() {
            int caret = get();
            getSkinnable().caretPosition.set(caret < 0 ? caret : viewModel.getTextBuffer().getExportedPosition(caret));
            updateParagraphFocus();
            if (caret >= 0) requestCaretVisibilityAfterLayout();
        }
    };

    private final InvalidationListener focusListener;
    private boolean pointerCaretPlacement;
    private final EventHandler<MouseEvent> pointerCaretHandler = event -> {
        if (event.getEventType() == MouseEvent.MOUSE_PRESSED) {
            pointerCaretPlacement = true;
            // A pointer already addresses visible content. An older keyboard/focus
            // request must not scroll that content away during hit testing.
            caretVisibilityRequested = false;
        } else if (event.getEventType() == MouseEvent.MOUSE_RELEASED) {
            pointerCaretPlacement = false;
        }
    };
    private final EventHandler<DragEvent> dndHandler = this::dndListener;

    private final ChangeListener<Boolean> tableAllowedListener;
    private final ChangeListener<EmojiSkinTone> skinToneChangeListener;
    private final ChangeListener<PageFormat> pageFormatListener;

    private final ResourceBundle resources;

    private class RichVirtualFlow extends VirtualFlow<ListCell<Paragraph>> {

        private final ReadOnlyObjectProperty<Bounds> clippedBounds;

        RichVirtualFlow(RichTextArea control) {
            clippedBounds = lookup(".clipped-container").layoutBoundsProperty();
            bindTextFlowPrefWidth(control);
        }

        void bindTextFlowPrefWidth(RichTextArea control) {
            textFlowPrefWidthProperty.bind(Bindings.createDoubleBinding(() -> control.getContentAreaWidth() > 0 ?
                    control.getContentAreaWidth() :
                    clippedBounds.get().getWidth() > 0 ? clippedBounds.get().getWidth() - 10 : -1,
                    control.contentAreaWidthProperty(), clippedBounds));
        }

        @Override
        protected void rebuildCells() {
            super.rebuildCells();
        }
    }

    void restoreTextFlowPrefWidthBinding() {
        paragraphListView.virtualFlow.bindTextFlowPrefWidth(getSkinnable());
    }

    void setPageViewMode(boolean pageViewMode) {
        if (this.pageViewMode == pageViewMode) {
            return;
        }
        this.pageViewMode = pageViewMode;
        if (pageViewMode) {
            return;
        }
        paragraphListView.updateLayout();
        computeFullHeight();
    }

    private class ParagraphListView extends ListView<Paragraph> {

        private final RichVirtualFlow virtualFlow;
        private Group sheet;
        private Region container;

        public ParagraphListView(RichTextArea control) {
            virtualFlow = new RichVirtualFlow(control);
            getStyleClass().setAll("paragraph-list-view");

            addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
                // if a dragging event was started from a listCell, but the event gets out of the
                // listView bounds, forward event to cell -> paragraphTile -> TextFlow, so selection
                // can continue
                if (anchorIndex != -1 && !getLayoutBounds().contains(e.getX(), e.getY())) {
                    // Translate listView event to a point (in listView coordinates) that could be over a listCell
                    Point2D listPoint = localToScreen(getPointInListView(e));

                    getSheet().getChildren().stream()
                            .filter(RichListCell.class::isInstance)
                            .filter(cell -> cell.getLayoutBounds().contains(cell.screenToLocal(listPoint)))
                            .map(RichListCell.class::cast)
                            .findFirst()
                            .ifPresent(cell -> {
                                Point2D cellPoint = cell.screenToLocal(listPoint);
                                Point2D cellScreenPoint = cell.localToScreen(cellPoint);
                                MouseEvent mouseEvent = new MouseEvent(e.getSource(), e.getTarget(), e.getEventType(),
                                        cellPoint.getX(), cellPoint.getY(), cellScreenPoint.getX(), cellScreenPoint.getY(),
                                        MouseButton.PRIMARY, 1,
                                        false, false, false, false,
                                        true, false, false,
                                        false, false, false, null);
                                cell.forwardDragEvent(mouseEvent);
                            });
                    double y = e.getY();
                    if (y < 0 || y > getHeight()) {
                        // scroll some pixels to prevent mouse getting stuck in a cell
                        virtualFlow.scrollPixels(y < 0 ? (y / 10) - 1 : (y - getHeight()) / 10 + 1);
                    }
                }
            });

            addEventHandler(DragEvent.DRAG_OVER, event -> {
                if (dragAndDropStart != -1) {
                    Point2D localEvent = getContainer().screenToLocal(event.getScreenX(), event.getScreenY());
                    if (localEvent.getY() < getContainer().getLayoutBounds().getMinY() || localEvent.getY() > getContainer().getLayoutBounds().getMaxY()) {
                        virtualFlow.scrollPixels(localEvent.getY() <= getContainer().getLayoutBounds().getMinY() ? -5 : 5);
                    }
                }
            });
        }

        private Point2D getPointInListView(MouseEvent e) {
            double iniX = getInsets().getLeft();
            double endX = iniX + getContainer().getLayoutBounds().getWidth() - getInsets().getRight();
            double iniY = getInsets().getTop();
            double endY = iniY + getContainer().getLayoutBounds().getHeight() - getInsets().getBottom();
            double deltaX = e.getX() < iniX ? e.getX() - iniX : e.getX() > endX ? e.getX() - endX : 0;
            double deltaY = e.getY() < iniY ? e.getY() - iniY : e.getY() > endY ? e.getY() - endY : 0;
            return new Point2D(e.getX() - deltaX, e.getY() - deltaY);
        }

        private Group getSheet() {
            if (sheet == null) {
                sheet = (Group) virtualFlow.lookup(".sheet");
            }
            return sheet;
        }

        private Region getContainer() {
            if (container == null) {
                container = (Region) virtualFlow.lookup(".clipped-container");
            }
            return container;
        }

        @Override
        protected Skin<?> createDefaultSkin() {
            return new ListViewSkin<>(this) {
                @Override
                protected VirtualFlow<ListCell<Paragraph>> createVirtualFlow() {
                    return virtualFlow;
                }
            };
        }

        void updateEditedCells(TextBuffer.Event event) {
            Group activeCells = getSheet();
            if (activeCells == null) return;
            for (Node node : activeCells.getChildren()) {
                if (node instanceof RichListCell cell) cell.refreshAfterEdit(event);
            }
        }

        int getNextRowPosition(double x, boolean down) {
            return getSheet().getChildren().stream()
                    .filter(RichListCell.class::isInstance)
                    .map(RichListCell.class::cast)
                    .filter(RichListCell::hasCaret)
                    .mapToInt(cell -> cell.getNextRowPosition(x, down))
                    .findFirst()
                    .orElse(-1);
        }

        int getNextTableCellPosition(boolean down) {
            return getSheet().getChildren().stream()
                    .filter(RichListCell.class::isInstance)
                    .map(RichListCell.class::cast)
                    .filter(RichListCell::hasCaret)
                    .mapToInt(cell -> cell.getNextTableCellPosition(down))
                    .findFirst()
                    .orElse(-1);
        }

        void resetCaret() {
            getSheet().getChildren().stream()
                    .filter(RichListCell.class::isInstance)
                    .map(RichListCell.class::cast)
                    .filter(RichListCell::hasCaret)
                    .findFirst()
                    .ifPresent(RichListCell::resetCaret);
        }

        void updateLayout() {
            // force updateItem call to recalculate backgroundPath positions
            virtualFlow.rebuildCells();
        }

        void scrollIfNeeded() {
            final Bounds vfBounds = virtualFlow.localToScene(virtualFlow.getBoundsInLocal());
            double viewportMinX = vfBounds.getMinX();
            double viewportMaxX = vfBounds.getMaxX();
            double viewportMinY = vfBounds.getMinY();
            double viewportMaxY = vfBounds.getMaxY();

            // Find horizontal scrollbar (may not exist if content fits)
            final ScrollBar hbar = findHorizontalScrollBar();

            caret().ifPresentOrElse(caret -> {
                final Bounds bounds = caret.localToScene(caret.getBoundsInLocal());
                double minX = bounds.getMinX();
                double maxX = bounds.getMaxX();
                double minY = bounds.getMinY();
                double maxY = bounds.getMaxY();

                // Vertical scrolling (existing logic)
                if (typewriterMode) {
                    virtualFlow.scrollPixels((minY + maxY - viewportMinY - viewportMaxY) / 2);
                } else if (!(maxY <= viewportMaxY && minY >= viewportMinY)) {
                    // If caret is not fully visible, scroll line by line as needed
                    virtualFlow.scrollPixels(maxY > viewportMaxY ?
                            maxY - viewportMaxY + 1 : minY - viewportMinY - 1);
                }

                // Horizontal scrolling (new logic)
                if (hbar != null && hbar.isVisible() && !(maxX <= viewportMaxX && minX >= viewportMinX)) {
                    // Caret is horizontally outside viewport - scroll to make it visible
                    double hValue = hbar.getValue();
                    double hMin = hbar.getMin();
                    double hMax = hbar.getMax();

                    if (maxX > viewportMaxX) {
                        // Caret is to the right of viewport - scroll right
                        double overshoot = maxX - viewportMaxX;
                        double newValue = Math.min(hMax, hValue + overshoot + 5); // +5 for padding
                        hbar.setValue(newValue);
                    } else if (minX < viewportMinX) {
                        // Caret is to the left of viewport - scroll left
                        double overshoot = viewportMinX - minX;
                        double newValue = Math.max(hMin, hValue - overshoot - 5); // -5 for padding
                        hbar.setValue(newValue);
                    }
                }
            }, () -> {
                // In case no caret was found (paragraph is not in a listCell yet),
                // scroll directly to the paragraph
                viewModel.getParagraphWithCaret().ifPresent(this::scrollTo);
            });
        }

        private ScrollBar findHorizontalScrollBar() {
            for (Node node : virtualFlow.lookupAll(".scroll-bar")) {
                if (node instanceof ScrollBar bar
                        && bar.getOrientation() == Orientation.HORIZONTAL) {
                    return bar;
                }
            }
            return null;
        }
    }


    // --- prompt text fill
    private final StyleableProperty<Paint> promptTextFill = FACTORY.createStyleablePaintProperty(getSkinnable(), "promptTextFill", "-fx-prompt-text-fill", c -> {
        final RichTextAreaSkin skin = (RichTextAreaSkin) c.getSkin();
        return skin.promptTextFill;
    }, Color.GRAY);
    protected final void setPromptTextFill(Paint value) {
        promptTextFill.setValue(value);
    }
    protected final Paint getPromptTextFill() {
        return promptTextFill.getValue();
    }
    protected final StyleableProperty<Paint> promptTextFillProperty() {
        return promptTextFill;
    }

    private final DoubleProperty fullHeightProperty = new SimpleDoubleProperty(this, "fullHeight") {
        @Override
        protected void invalidated() {
            getSkinnable().fullHeightProperty.setValue(get() + getSkinnable().getPadding().getTop() + getSkinnable().getPadding().getBottom());
        }
    };

    protected RichTextAreaSkin(final RichTextArea control) {
        super(control);
        resources = ResourceBundle.getBundle("com.gluonhq.richtextarea.rich-text-area");

        paragraphListView = new ParagraphListView(control);
        paragraphListView.setItems(listItems);
        paragraphListView.setFocusTraversable(false);
        getChildren().add(paragraphListView);
        paragraphListView.setCellFactory(p -> {
            RichListCell cell = new RichListCell(this);
            cell.itemProperty().addListener((obs, old, paragraph) -> applyParagraphFocus(cell));
            return cell;
        });
        controlPrefWidthListener = (obs, ov, nv) -> requestWidthLayout();

        tableAllowedListener = (obs, ov, nv) -> viewModel.setTableAllowed(nv);
        skinToneChangeListener = (obs, ov, nv) -> { clearParagraphHeights(); refreshTextFlow(); };

        focusListener = o -> {
            paragraphListView.updateLayout();
            if (control.isFocused()) requestCaretVisibilityAfterLayout();
        };

        // page format listener
        pageFormatListener = (obs, ov, nv) -> {
            refreshTextFlow();
            paragraphListView.updateLayout();
        };
        getSkinnable().pageFormatProperty().addListener(pageFormatListener);

        control.documentProperty().addListener((obs, ov, nv) -> {
            if (viewModel.isSaved()) {
                getSkinnable().requestFocus();
                return;
            }
            if (ov != null) {
                dispose();
            }
            setup(nv);
        });

        // set prompt text
        promptNode = new Text();
        setupPromptNode();

        viewModel.attachedProperty().subscribe((b0, b) -> attachedProperty.set(b));
        setup(control.getDocument());
    }

    /// PROPERTIES ///////////////////////////////////////////////////////////////


    /// PUBLIC METHODS  /////////////////////////////////////////////////////////

    @Override
    public void dispose() {
        imageValidations.forEach(task -> task.cancel(true));
        imageValidations.clear();
        IMAGE_VALIDATION.purge();
        pendingImages.values().forEach(Runnable::run);
        pendingImages.keySet().forEach(Image::cancel);
        pendingImages.clear();
        imageCache.clear();
        oversizedImages.clear();
        clearParagraphHeights();
        heightBuffer = null;
        viewModel.clearSelection();
        viewModel.removeChangeListener(textChangeListener);
        viewModel.documentProperty().removeListener(documentChangeListener);
        viewModel.autoSaveProperty().unbind();
        lastValidCaretPosition = -1;
        promptNode.textProperty().unbind();
        promptNode.fillProperty().unbind();
        getSkinnable().editableProperty().removeListener(this::editableChangeListener);
        getSkinnable().tableAllowedProperty().removeListener(tableAllowedListener);
        getSkinnable().pageFormatProperty().removeListener(pageFormatListener);
        viewModel.pageFormatProperty().unbindBidirectional(getSkinnable().pageFormatProperty());
        viewModel.headersFootersProperty().unbindBidirectional(getSkinnable().headersFootersProperty());
        viewModel.documentAttributesProperty().unbindBidirectional(getSkinnable().documentAttributesProperty());
        getSkinnable().setOnKeyPressed(null);
        getSkinnable().setOnKeyTyped(null);
        getSkinnable().widthProperty().removeListener(controlPrefWidthListener);
        getSkinnable().focusedProperty().removeListener(focusListener);
        getSkinnable().removeEventFilter(MouseEvent.ANY, pointerCaretHandler);
        getSkinnable().removeEventHandler(DragEvent.ANY, dndHandler);
        getSkinnable().skinToneProperty().removeListener(skinToneChangeListener);
        contextMenu.getItems().clear();
        tableCellContextMenuItems = null;
        tableContextMenuItems = null;
        editableContextMenuItems = null;
        nonEditableContextMenuItems = null;
        attachedProperty.set(false);
        LOG.fine("Disposed skin and paused timer");
    }

    public RichTextAreaViewModel getViewModel() {
        return viewModel;
    }

    /** Filters rendered paragraphs only. The text buffer, document export and undo history stay intact. */
    public void setParagraphVisibility(java.util.function.IntPredicate predicate) {
        setParagraphVisibility("builtin", predicate);
    }

    private final java.util.Map<String,java.util.function.IntPredicate> visibilitySources = new java.util.TreeMap<>();
    /** Independent view-only sources compose by intersection. Passing null removes this source. */
    public void setParagraphVisibility(String source, java.util.function.IntPredicate predicate) {
        java.util.Objects.requireNonNull(source);
        if (predicate == null) visibilitySources.remove(source); else visibilitySources.put(source, predicate);
        if (visibilitySources.isEmpty()) {
            paragraphListView.setItems(listItems);
            visibleParagraphs = null;
        } else {
            if (visibleParagraphs == null) visibleParagraphs = new javafx.collections.transformation.FilteredList<>(paragraphs);
            visibleParagraphs.setPredicate(paragraph -> visibilitySources.values().stream().allMatch(test -> test.test(paragraph.getStart())));
            paragraphListView.setItems(visibleParagraphs);
        }
        paragraphListView.updateLayout();
    }
    /** Invalidates cell caches without changing document or caret state. */
    public void refreshPresentation() { requestLayout(); }

    /** Snapshot of currently rendered paragraph starts, in internal editor coordinates. */
    public java.util.List<Integer> getVisibleParagraphStarts() {
        return paragraphListView.getItems().stream().map(Paragraph::getStart).toList();
    }

    /** Reveals a search/navigation target without changing caret, selection, or document. */
    public void revealParagraph(int internalPosition) {
        revealIndex(internalPosition);
    }

    private int revealIndex(int position) {
        int index = viewModel.getParagraphIndexAt(position);
        if (index < 0 || visibleParagraphs == null) return index;
        int visibleIndex = visibleParagraphs.getViewIndex(index);
        if (visibleIndex >= 0) return visibleIndex;
        int start = paragraphs.get(index).getStart();
        visibilitySources.values().removeIf(test -> !test.test(start));
        setParagraphVisibility("reveal", null);
        return visibleParagraphs == null ? index : visibleParagraphs.getViewIndex(index);
    }

    /**
     * Reveals a half-open range in internal editor coordinates without changing
     * focus, selection or caret. A fully visible match keeps its screen position.
     * For a multi-paragraph match the final paragraph remains the navigation target.
     * Call on the JavaFX application thread.
     */
    public void revealRangeIfNeeded(int start, int end) {
        if (start < 0 || start >= end || end > viewModel.getTextBuffer().getTextLength()) return;
        int index = revealIndex(end - 1);
        if (index < 0) return;
        Paragraph target = paragraphListView.getItems().get(index);
        if (start >= target.getStart() && !pageViewMode && isRangeVisible(index, target, start, end)) return;
        paragraphListView.scrollTo(index);
    }

    private boolean isRangeVisible(int index, Paragraph target, int start, int end) {
        ListCell<Paragraph> cell = paragraphListView.virtualFlow.getVisibleCell(index);
        if (cell == null || cell.getItem() != target || !cell.isVisible()
                || !(cell.getGraphic() instanceof ParagraphTile tile)) return false;
        Region viewport = paragraphListView.getContainer();
        if (viewport == null || viewport.getScene() == null || tile.getScene() != viewport.getScene()) return false;
        Bounds bounds = tile.rangeBoundsInScene(start, end);
        return bounds != null && !bounds.isEmpty() && viewport.localToScene(viewport.getLayoutBounds()).contains(bounds);
    }

    /** Display-only writing modes; never alters text or decorations. */
    public void setTypewriterMode(boolean enabled) { typewriterMode = enabled; }
    public boolean isTypewriterMode() { return typewriterMode; }
    public void setFocusCurrentParagraph(boolean enabled) {
        focusCurrentParagraph = enabled;
        updateParagraphFocus();
    }
    public boolean isFocusCurrentParagraph() { return focusCurrentParagraph; }
    private void applyParagraphFocus(RichListCell cell) {
        Paragraph paragraph = cell.getItem();
        int caret = viewModel.getCaretPosition();
        cell.setOpacity(!focusCurrentParagraph || paragraph == null
                || caret >= paragraph.getStart() && caret <= paragraph.getEnd() ? 1 : 0.35);
    }
    private void updateParagraphFocus() {
        if (paragraphListView == null) return;
        paragraphListView.lookupAll(".list-cell").stream().filter(RichListCell.class::isInstance)
                .map(RichListCell.class::cast).forEach(this::applyParagraphFocus);
    }

    Font fontFor(TextDecoration decoration) {
        FontKey key = new FontKey(decoration.getFontFamily(), decoration.getFontWeight(),
                decoration.getFontPosture(), decoration.getFontSize());
        return fontCache.computeIfAbsent(key, k -> Font.font(k.family(), k.weight(), k.posture(), k.size()));
    }

    /// PRIVATE METHODS /////////////////////////////////////////////////////////

    private void setup(Document document) {

        if (document == null) {
            return;
        }
        attachedProperty.set(false);
        viewModel.setTextBuffer(new PieceTable(document));
        viewModel.pageFormatProperty().set(document.getPageFormat());
        viewModel.headersFootersProperty().set(java.util.List.copyOf(document.getHeadersFooters()));
        viewModel.documentAttributesProperty().set(document.getAttributes());
        viewModel.pageFormatProperty().bindBidirectional(getSkinnable().pageFormatProperty());
        viewModel.headersFootersProperty().bindBidirectional(getSkinnable().headersFootersProperty());
        viewModel.documentAttributesProperty().bindBidirectional(getSkinnable().documentAttributesProperty());
        getSkinnable().setPageFormat(document.getPageFormat());
        getSkinnable().setHeadersFooters(java.util.List.copyOf(document.getHeadersFooters()));
        getSkinnable().setDocumentAttributes(document.getAttributes());

        lastValidCaretPosition = viewModel.getTextBuffer().getInternalPosition(document.getCaretPosition());
        viewModel.setCaretPosition(lastValidCaretPosition);
        viewModel.setDecorationAtParagraph(viewModel.getTextBuffer().getParagraphDecorationAtCaret(lastValidCaretPosition));
        viewModel.addChangeListener(textChangeListener);
        viewModel.setDocument(document);
        viewModel.documentProperty().addListener(documentChangeListener);
        viewModel.autoSaveProperty().bind(getSkinnable().autoSaveProperty());
        promptNode.textProperty().bind(getSkinnable().promptTextProperty());
        promptNode.fillProperty().bind(Bindings.createObjectBinding(() -> getPromptTextFill(), (Observable) promptTextFill));
        getSkinnable().setOnContextMenuRequested(contextMenuEventEventHandler);
        getSkinnable().editableProperty().addListener(this::editableChangeListener);
        getSkinnable().tableAllowedProperty().addListener(tableAllowedListener);
        viewModel.setTableAllowed(getSkinnable().isTableAllowed());
        viewModel.setPasteTransform(() -> getSkinnable().getPasteTransform());
        getSkinnable().setOnKeyPressed(this::keyPressedListener);
        getSkinnable().setOnKeyTyped(this::keyTypedListener);
        getSkinnable().widthProperty().addListener(controlPrefWidthListener);
        getSkinnable().focusedProperty().addListener(focusListener);
        getSkinnable().addEventFilter(MouseEvent.ANY, pointerCaretHandler);
        getSkinnable().addEventHandler(DragEvent.ANY, dndHandler);
        getSkinnable().skinToneProperty().addListener(skinToneChangeListener);
        refreshTextFlow();
        requestLayout();
        editableChangeListener(null); // sets up all related listeners
        attachedProperty.set(true);
    }

    private void setupPromptNode() {
        promptNode.setMouseTransparent(true);
        promptNode.setManaged(false);
        promptNode.setVisible(false);
        promptNode.getStyleClass().add("prompt");
        double promptNodeWidth = promptNode.prefWidth(-1);
        double promptNodeHeight = promptNode.prefHeight(promptNodeWidth);
        promptNode.resize(promptNodeWidth, promptNodeHeight);
        getChildren().add(promptNode);
    }

    private Font getPromptNodeFont() {
        Decoration decorationAtCaret = viewModel.getDecorationAtCaret();
        if (decorationAtCaret instanceof TextDecoration decoration) return fontFor(decoration);
        return Font.font(DEFAULT_FONT_SIZE);
    }

    private void updatePromptNodeLocation() {
        double promptNodeWidth = promptNode.prefWidth(-1);
        TextAlignment alignment = viewModel.getDecorationAtParagraph().getAlignment();
        Point2D origin = caretOriginProperty.get();
        double x = origin.getX();
        if (alignment == TextAlignment.CENTER) {
            x -= promptNodeWidth / 2;
        } else if (alignment == TextAlignment.RIGHT) {
            x -= promptNodeWidth;
        }
        promptNode.relocate(x, origin.getY());
    }

    private boolean widthLayoutPending;
    private void requestWidthLayout() {
        if (widthLayoutPending) return;
        widthLayoutPending = true;
        Platform.runLater(() -> {
            widthLayoutPending = false;
            if (!attachedProperty.get()) return;
            paragraphListView.updateLayout();
            if (!pageViewMode) computeFullHeight();
        });
    }

    // Reuse paragraph measurements and unchanged cell fragments across layout refreshes.
    private void refreshTextFlow() {
        refreshTextFlow(true);
    }

    private void refreshTextFlow(boolean resetIterator) {
        nonTextNodes.set(0);
        if (resetIterator) viewModel.resetCharacterIterator();
        if (!pageViewMode) {
            paragraphListView.updateLayout();
            computeFullHeight();
        }
        if (nonTextNodesCount != nonTextNodes.get()) {
            nonTextNodesCount = nonTextNodes.get();
            requestLayout();
        }
        getSkinnable().requestFocus();
    }

    Paragraph getLastParagraph() {
        return paragraphs.get(paragraphs.size() - 1);
    }

    private void editableChangeListener(Observable o) {
        boolean editable = getSkinnable().isEditable();
        viewModel.setEditable(editable);
        // Read-only hides the caret in ParagraphTile, but its logical position
        // remains necessary for selection, table export and chapter navigation.
        if (editable && viewModel.getCaretPosition() < 0) viewModel.setCaretPosition(lastValidCaretPosition);
        paragraphListView.updateLayout();
        paragraphListView.setCursor(editable ? Cursor.TEXT : Cursor.DEFAULT);
        populateContextMenu(editable);
        requestCaretVisibilityAfterLayout();
    }

    private boolean caretVisibilityPending;
    private boolean caretVisibilityRequested;

    /** Rebuilding cells on focus/command completion can invalidate an earlier scroll request. */
    private void requestCaretVisibilityAfterLayout() {
        if (pointerCaretPlacement) return;
        var scene = getSkinnable().getScene();
        if (scene == null) return;
        caretVisibilityRequested = true;
        if (caretVisibilityPending) return;
        caretVisibilityPending = true;
        scene.addPostLayoutPulseListener(new Runnable() {
            @Override public void run() {
                scene.removePostLayoutPulseListener(this);
                caretVisibilityPending = false;
                boolean requested = caretVisibilityRequested;
                caretVisibilityRequested = false;
                if (requested && !pointerCaretPlacement && getSkinnable().getScene() == scene && getSkinnable().getSkin() == RichTextAreaSkin.this
                        && viewModel.getCaretPosition() >= 0) paragraphListView.scrollIfNeeded();
            }
        });
        Platform.requestNextPulse();
    }

    private void requestLayout() {
        paragraphListView.refresh();
        getSkinnable().requestLayout();
    }

    private Optional<Path> caret() {
        return paragraphListView.lookupAll(".caret").stream()
                .filter(Path.class::isInstance)
                .map(Path.class::cast)
                .filter(path -> !path.getElements().isEmpty())
                .findFirst();
    }

    // So far the only way to find prev/next row location is to use the size of the caret,
    // which always has the height of the row. Adding line spacing to it allows us to find a point which
    // belongs to the desired row. Then using the `hitTest` we can find the related caret position.
    private int getNextRowPosition(double x, Boolean down) {
        ObservableList<Paragraph> items = paragraphListView.getItems();
        int caretPosition = viewModel.getCaretPosition();
        int nextRowPosition = Math.min(viewModel.getTextLength(),
                paragraphListView.getNextRowPosition(x, down != null && down));
        // if the caret is at the top or bottom of the paragraph:
        if (down != null && ((down && nextRowPosition <= caretPosition) ||
                (!down && nextRowPosition >= caretPosition))) {
            int paragraphWithCaretIndex = items.stream()
                    .filter(p -> p.getStart() <= caretPosition &&
                            caretPosition < (p.equals(getLastParagraph()) ? p.getEnd() + 1 : p.getEnd()))
                    .mapToInt(items::indexOf)
                    .findFirst()
                    .orElse(-1);
            if (down) {
                // move to beginning of next paragraph or end
                int nextIndex = Math.min(items.size() - 1, paragraphWithCaretIndex + 1);
                Paragraph nextParagraph = items.get(nextIndex);
                return items.indexOf(nextParagraph) != paragraphWithCaretIndex ?
                        nextParagraph.getStart() : viewModel.getTextLength();
            } else {
                // move to end of previous paragraph or home
                int prevIndex = Math.max(0, paragraphWithCaretIndex - 1);
                Paragraph prevParagraph = items.get(prevIndex);
                return items.indexOf(prevParagraph) != paragraphWithCaretIndex ?
                        Math.max(0, prevParagraph.getEnd() - 1) : 0;
            }
        }
        return nextRowPosition;
    }

    private int getNextTableCellPosition(Boolean down) {
        return Math.min(viewModel.getTextLength(),
                paragraphListView.getNextTableCellPosition(down != null && down));
    }

    private static boolean isPrintableChar(char c) {
        Character.UnicodeBlock changeBlock = Character.UnicodeBlock.of(c);
        return (c == '\n' || c == '\t' || !Character.isISOControl(c)) &&
                !KeyEvent.CHAR_UNDEFINED.equals(String.valueOf(c)) &&
                changeBlock != null && changeBlock != Character.UnicodeBlock.SPECIALS;
    }

    private static boolean isCharOnly(KeyEvent e) {
        char c = e.getCharacter().isEmpty()? 0: e.getCharacter().charAt(0);
        return isPrintableChar(c) &&
               !e.isControlDown() &&
               !e.isMetaDown();
    }

    private void execute(ActionCmd action) {
        Objects.requireNonNull(action).apply(viewModel);
    }

    private void keyPressedListener(KeyEvent e) {
        long a0 = System.nanoTime();
        if (pageViewMode && (e.getCode() == UP || e.getCode() == DOWN)) {
            paragraphListView.updateLayout();
        }
        // Find an applicable action and execute it if found
        for (KeyCombination kc : INPUT_MAP.keySet()) {
            if (kc.match(e)) {
                ActionBuilder actionBuilder = INPUT_MAP.get(kc);
                ActionCmd actionCmd = actionBuilder.apply(e);
                if (actionCmd != null) {
                    execute(actionCmd);
                }
                e.consume();
                return;
            }
        }
        if (LOG.isLoggable(Level.FINEST)) {
            long a1 = System.nanoTime();
            LOG.finest("KeyPressed processed in "+ (a1-a0) + "ns");
        }

    }

    // not private for testing
    void keyTypedListener(KeyEvent e) {
        long a0 = System.nanoTime();

        if (isCharOnly(e)) {
            if ("\t".equals(e.getCharacter())) {
                ParagraphDecoration decoration = viewModel.getDecorationAtParagraph();
                if (decoration != null &&
                    (decoration.getGraphicType() != ParagraphDecoration.GraphicType.NONE || decoration.hasTableDecoration())) {
                    // processed via keyPressedListener
                    e.consume();
                    return;
                }
            }
            paragraphListView.resetCaret();
            if (viewModel.getSelection().isDefined()) {
                execute(ACTION_CMD_FACTORY.replaceText(e.getCharacter()));
            } else {
                execute(ACTION_CMD_FACTORY.insertText(e.getCharacter()));
            }
            e.consume();
        }
        if (LOG.isLoggable(Level.FINEST)) {
            long a1 = System.nanoTime();
            LOG.finest("KeyTyped processed in "+ (a1-a0) + "ns");
        }
    }

    void measureFullHeightIfVisible() {
        if (!pageViewMode) computeFullHeight();
    }

    private void computeFullHeight() {
        if (!getSkinnable().needsFullHeight()) return;
        double width = defaultContentWidth();
        prepareHeightCache(width);
        if (!fullHeightMeasured) {
            measuredHeight = 0;
            for (Paragraph paragraph : paragraphs) measuredHeight += measureParagraphHeight(paragraph, width);
            fullHeightMeasured = true;
        } else {
            for (Paragraph paragraph : pendingHeightMeasurements) {
                measuredHeight += measureParagraphHeight(paragraph, width);
            }
        }
        pendingHeightMeasurements.clear();
        fullHeightProperty.set(measuredHeight);
    }

    private void prepareHeightCache(double width) {
        if (heightBuffer != viewModel.getTextBuffer() || heightWidth != width) {
            clearParagraphHeights();
            heightBuffer = viewModel.getTextBuffer();
            heightWidth = width;
        }
    }

    /**
     * Measures the rendered height of a single paragraph at the given content width,
     * without depending on a VirtualFlow cell being materialized for it.
     * Replicates the same TextFlow layout that {@link RichListCell} uses to render the paragraph.
     *
     * @param paragraph the paragraph to measure
     * @param contentWidth the available content width in pixels
     * @return the rendered height of the paragraph
     */
    public double measureParagraphHeight(Paragraph paragraph, double contentWidth) {
        if (paragraph == null) {
            return 0;
        }
        double defaultWidth = defaultContentWidth();
        double width = contentWidth > 0 ? contentWidth : defaultWidth;
        boolean useCache = width == defaultWidth;
        ParagraphDecoration decoration = paragraph.getDecoration();
        int length = paragraph.getEnd() - paragraph.getStart();
        if (useCache) {
            prepareHeightCache(width);
            HeightEntry cached = paragraphHeights.get(paragraph);
            if (cached != null && cached.length() == length && Objects.equals(cached.decoration(), decoration)) {
                return cached.height();
            }
        }

        TextFlow textFlow = new TextFlow();
        textFlow.setPrefWidth(width);
        textFlow.setTextAlignment(decoration.getAlignment());
        textFlow.setLineSpacing(decoration.getSpacing());
        double topInset = decoration.getTopInset();
        if (decoration.isPageBreakBefore()) {
            topInset += ParagraphTile.PAGE_SEPARATOR_GAP;
        }
        textFlow.setPadding(new Insets(topInset, decoration.getRightInset(), decoration.getBottomInset(), decoration.getLeftInset()));

        viewModel.walkFragments((unit, dec) -> {
            if (dec instanceof TextDecoration && !unit.isEmpty()) {
                String text;
                if (unit instanceof TextUnit) {
                    text = unit.getText();
                } else if (unit instanceof BlockUnit) {
                    text = ((BlockUnit) unit).getBlock().getContent();
                } else {
                    text = null;
                }
                if (text != null && !text.isEmpty()) {
                    textFlow.getChildren().add(createTextNode(text, (TextDecoration) dec));
                }
            } else if (dec instanceof ImageDecoration) {
                textFlow.getChildren().add(createImageView((ImageDecoration) dec));
            }
        }, paragraph.getStart(), paragraph.getEnd());

        double height = textFlow.prefHeight(textFlow.getPrefWidth()) + 1;
        if (useCache && isCurrentParagraph(paragraph)) {
            paragraphHeights.put(paragraph, new HeightEntry(length, decoration, height));
        }
        return height;
    }

    private double defaultContentWidth() {
        double width = textFlowPrefWidthProperty.get();
        if (width <= 0) {
            width = getSkinnable().getWidth() > 0 ? getSkinnable().getWidth() : 400;
        }
        if (width <= 0) {
            width = 400;
        }
        return width;
    }

    private boolean isCurrentParagraph(Paragraph paragraph) {
        int index = viewModel.getParagraphIndexAt(paragraph.getStart());
        return index >= 0 && paragraphs.get(index) == paragraph;
    }

    private Text createTextNode(String content, TextDecoration decoration) {
        Text text = new Text(content.replace("\n", ""));
        Color textColor;
        try {
            textColor = Color.web(decoration.getForeground());
        } catch (Exception e) {
            textColor = Color.BLACK;
        }
        text.setFill(textColor);
        text.setStrikethrough(decoration.isStrikethrough());
        text.setUnderline(decoration.isUnderline());
        Font font = fontFor(decoration);
        text.setFont(font);
        return text;
    }

    private ImageView createImageView(ImageDecoration imageDecoration) {
        Image image = loadImage(imageDecoration.getUrl());
        ImageView imageView = new ImageView(image);
        if (image.getProgress() < 1 || image.isError()) imageView.setFitHeight(32);
        double contentWidth = textFlowPrefWidthProperty.get();
        if (contentWidth <= 0) {
            contentWidth = 400;
        }
        if (imageDecoration.getWidth() > -1 && imageDecoration.getHeight() > -1) {
            imageView.setFitWidth(imageDecoration.getWidth());
            imageView.setFitHeight(imageDecoration.getHeight());
        } else {
            double width = image.getProgress() < 1 ? Math.min(200, Math.max(1, contentWidth - 10))
                    : Math.min(image.getWidth(), Math.max(1, contentWidth - 10));
            imageView.setFitWidth(width);
            imageView.setPreserveRatio(true);
        }
        return imageView;
    }

    /**
     * Returns the sorted list of all paragraphs in the document.
     * Useful for external code that needs to iterate over paragraphs,
     * for example to calculate automatic page breaks.
     *
     * @return list of paragraphs sorted by start position
     */
    public List<Paragraph> getParagraphs() {
        return new ArrayList<>(paragraphs);
    }

    /**
     * Returns the height of each paragraph in the document, in the same order as {@link #getParagraphs()}.
     * Measures every paragraph directly so heights are available even for paragraphs
     * that don't have a visible VirtualFlow cell yet.
     *
     * @return list of paragraph heights
     */
    public List<Double> getParagraphHeights() {
        List<Double> heights = new ArrayList<>(paragraphs.size());
        double width = defaultContentWidth();
        for (Paragraph paragraph : paragraphs) {
            heights.add(measureParagraphHeight(paragraph, width));
        }
        return heights;
    }

    private void populateContextMenu(boolean isEditable) {
        if (isEditable && editableContextMenuItems == null) {
            editableContextMenuItems = FXCollections.observableArrayList(
                    createMenuItem(resources.getString("rta.context.menu.undo"), ACTION_CMD_FACTORY.undo()),
                    createMenuItem(resources.getString("rta.context.menu.redo"), ACTION_CMD_FACTORY.redo()),
                    new SeparatorMenuItem(),
                    createMenuItem(resources.getString("rta.context.menu.copy"), ACTION_CMD_FACTORY.copy()),
                    createMenuItem(resources.getString("rta.context.menu.cut"), ACTION_CMD_FACTORY.cut()),
                    createMenuItem(resources.getString("rta.context.menu.paste"), ACTION_CMD_FACTORY.paste()),
                    new SeparatorMenuItem(),
                    createMenuItem(resources.getString("rta.context.menu.selectall"), ACTION_CMD_FACTORY.selectAll()));

            if (getSkinnable().isTableAllowed()) {
                tableCellContextMenuItems = FXCollections.observableArrayList(
                        createMenuItem(resources.getString("rta.context.menu.table.cell.delete"), ACTION_CMD_FACTORY.deleteTableCell()),
                        new SeparatorMenuItem(),
                        createMenuItem(resources.getString("rta.context.menu.table.cell.alignleft"), ACTION_CMD_FACTORY.alignTableCell(TextAlignment.LEFT)),
                        createMenuItem(resources.getString("rta.context.menu.table.cell.centre"), ACTION_CMD_FACTORY.alignTableCell(TextAlignment.CENTER)),
                        createMenuItem(resources.getString("rta.context.menu.table.cell.justify"), ACTION_CMD_FACTORY.alignTableCell(TextAlignment.JUSTIFY)),
                        createMenuItem(resources.getString("rta.context.menu.table.cell.alignright"), ACTION_CMD_FACTORY.alignTableCell(TextAlignment.RIGHT))
                );
                Menu tableCellMenu = new Menu(resources.getString("rta.context.menu.table.cell"));
                tableCellMenu.getItems().addAll(tableCellContextMenuItems);
                MenuItem insertTableMenuItem = createMenuItem(resources.getString("rta.context.menu.table.insert"), ACTION_CMD_FACTORY.insertTable(new TableDecoration(1, 2)));
                tableCellMenu.disableProperty().bind(insertTableMenuItem.disableProperty().not());
                tableContextMenuItems = FXCollections.observableArrayList(
                        insertTableMenuItem,
                        createMenuItem(resources.getString("rta.context.menu.table.delete"), ACTION_CMD_FACTORY.deleteTable()),
                        new SeparatorMenuItem(),
                        createMenuItem(resources.getString("rta.context.menu.table.column.before"), ACTION_CMD_FACTORY.insertTableColumnBefore()),
                        createMenuItem(resources.getString("rta.context.menu.table.column.after"), ACTION_CMD_FACTORY.insertTableColumnAfter()),
                        createMenuItem(resources.getString("rta.context.menu.table.column.delete"), ACTION_CMD_FACTORY.deleteTableColumn()),
                        new SeparatorMenuItem(),
                        createMenuItem(resources.getString("rta.context.menu.table.row.above"), ACTION_CMD_FACTORY.insertTableRowAbove()),
                        createMenuItem(resources.getString("rta.context.menu.table.row.below"), ACTION_CMD_FACTORY.insertTableRowBelow()),
                        createMenuItem(resources.getString("rta.context.menu.table.row.delete"), ACTION_CMD_FACTORY.deleteTableRow()),
                        new SeparatorMenuItem(),
                        tableCellMenu
                );
                Menu tableMenu = new Menu(resources.getString("rta.context.menu.table"));
                tableMenu.getItems().addAll(tableContextMenuItems);
                editableContextMenuItems.addAll(new SeparatorMenuItem(), tableMenu);
            }
        } else if (!isEditable && nonEditableContextMenuItems == null) {
            nonEditableContextMenuItems = FXCollections.observableArrayList(
                    createMenuItem(resources.getString("rta.context.menu.copy"), ACTION_CMD_FACTORY.copy()),
                    new SeparatorMenuItem(),
                    createMenuItem(resources.getString("rta.context.menu.selectall"), ACTION_CMD_FACTORY.selectAll()));
        }
        contextMenu.getItems().setAll(isEditable ? editableContextMenuItems : nonEditableContextMenuItems);
    }

    private MenuItem createMenuItem(String text, ActionCmd actionCmd) {
        MenuItem menuItem = new MenuItem(text);
        menuItem.disableProperty().bind(actionCmd.getDisabledBinding(viewModel));
        menuItem.setOnAction(e -> actionCmd.apply(viewModel));
        return menuItem;
    }

    private void dndListener(DragEvent dragEvent) {
        if (dragEvent.getEventType() == DragEvent.DRAG_ENTERED) {
            dragAndDropStart = 1;
        } else if (dragEvent.getEventType() == DragEvent.DRAG_DONE || dragEvent.getEventType() == DragEvent.DRAG_EXITED) {
            dragAndDropStart = -1;
        } else if (dragEvent.getEventType() == DragEvent.DRAG_OVER) {
            Dragboard dragboard = dragEvent.getDragboard();
            if (dragboard.hasImage() || dragboard.hasString() || dragboard.hasUrl() | dragboard.hasFiles()) {
                dragEvent.acceptTransferModes(TransferMode.ANY);
            }
        } else if (dragEvent.getEventType() == DragEvent.DRAG_DROPPED) {
            Dragboard dragboard = dragEvent.getDragboard();
            if (!dragboard.getFiles().isEmpty()) {
                var urls = dragboard.getFiles().stream().map(file -> file.toURI().toString()).toList();
                viewModel.mediatePaste(String.join("\n", urls), () -> validateDroppedImages(urls, false));
            } else if (dragboard.hasUrl()) {
                String url = dragboard.getUrl();
                if (url != null) viewModel.mediatePaste(url, () -> validateDroppedImages(List.of(url), true));
            } else if (dragboard.hasString()) {
                viewModel.pasteText(dragboard.getString());
            }
            requestLayout();
            dragAndDropStart = -1;
        }
    }

    private static final java.util.concurrent.ThreadPoolExecutor IMAGE_VALIDATION = new java.util.concurrent.ThreadPoolExecutor(
            1, 2, 30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(16), task -> {
                Thread thread = new Thread(task, "rich-text-image-validation"); thread.setDaemon(true); return thread;
            });
    private final java.util.Set<java.util.concurrent.Future<?>> imageValidations = new java.util.HashSet<>();

    private void validateDroppedImages(List<String> urls, boolean hyperlinkFallback) {
        imageValidations.removeIf(java.util.concurrent.Future::isDone);
        TextBuffer buffer = viewModel.getTextBuffer();
        long revision = buffer.getRevision();
        int caret = viewModel.getCaretPosition();
        Selection selection = viewModel.getSelection();
        try {
            IMAGE_VALIDATION.purge();
            imageValidations.add(IMAGE_VALIDATION.submit(() -> {
                List<Image> images = new ArrayList<>();
                for (String url : urls) {
                    if (Thread.currentThread().isInterrupted()) return;
                    try { images.add(new Image(url)); }
                    catch (IllegalArgumentException invalid) { images.add(null); }
                }
                Platform.runLater(() -> {
                    if (!attachedProperty.get() || viewModel.getTextBuffer() != buffer || buffer.getRevision() != revision
                            || viewModel.getCaretPosition() != caret || !Objects.equals(viewModel.getSelection(), selection)) return;
                    for (int i = 0; i < urls.size(); i++) {
                        String url = urls.get(i); Image image = images.get(i);
                        if (image != null && !image.isError()) {
                            imageCache.put(url, image);
                            trimImageCache();
                            ACTION_CMD_FACTORY.decorate(new ImageDecoration(url)).apply(viewModel);
                        } else if (hyperlinkFallback) {
                            int start = viewModel.getCaretPosition();
                            ACTION_CMD_FACTORY.insertText(url).apply(viewModel);
                            viewModel.setSelection(new Selection(start, start + url.length()));
                            ACTION_CMD_FACTORY.decorate(TextDecoration.builder().url(url).build()).apply(viewModel);
                        }
                    }
                    requestLayout();
                });
            }));
        } catch (java.util.concurrent.RejectedExecutionException busy) {
            LOG.log(Level.WARNING, "Image validation busy; drop was not inserted", busy);
        }
    }

    private static final StyleablePropertyFactory<RichTextArea> FACTORY = new StyleablePropertyFactory<>(SkinBase.getClassCssMetaData());

    public static List<CssMetaData<? extends Styleable, ?>> getClassCssMetaData() {
        return FACTORY.getCssMetaData();
    }

    @Override public List<CssMetaData<? extends Styleable, ?>> getCssMetaData() {
        return getClassCssMetaData();
    }
}
