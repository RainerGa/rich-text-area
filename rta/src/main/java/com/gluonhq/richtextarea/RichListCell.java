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

import com.gluonhq.emoji.Emoji;
import com.gluonhq.emoji.EmojiData;
import com.gluonhq.emoji.EmojiSkinTone;
import com.gluonhq.emoji.util.TextUtils;
import com.gluonhq.richtextarea.model.Block;
import com.gluonhq.richtextarea.model.BlockUnit;
import com.gluonhq.richtextarea.model.Decoration;
import com.gluonhq.richtextarea.model.EmojiUnit;
import com.gluonhq.richtextarea.model.ImageDecoration;
import com.gluonhq.richtextarea.model.Paragraph;
import com.gluonhq.richtextarea.model.TextBuffer;
import com.gluonhq.richtextarea.model.TextDecoration;
import com.gluonhq.richtextarea.model.TextUnit;
import com.gluonhq.richtextarea.model.Unit;
import javafx.geometry.VPos;
import javafx.scene.Cursor;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.ListCell;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseDragEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.IntStream;

import static com.gluonhq.richtextarea.RichTextAreaSkin.DEFAULT_FONT_SIZE;
import static com.gluonhq.richtextarea.model.TableDecoration.TABLE_SEPARATOR;

class RichListCell extends ListCell<Paragraph> {

    private static final Font MIN_LF_FONT = Font.font(DEFAULT_FONT_SIZE);

    private static final Map<String, Color> COLOR_MAP = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Color> eldest) {
            return size() > 512;
        }
    };

    private final RichTextAreaSkin richTextAreaSkin;
    private final ParagraphTile paragraphTile;
    private Object renderedBuffer;
    private long renderedRevision = -1;
    private long renderedImageRevision = -1;
    private long renderedOverlayRevision = -1;
    private Paragraph renderedParagraph;
    private int renderedStart, renderedEnd;
    private Object renderedDecoration;
    private Object renderedSkinTone;

    RichListCell(RichTextAreaSkin richTextAreaSkin) {
        this.richTextAreaSkin = richTextAreaSkin;
        // controls spacing between paragraphs
        // (it is also needed to avoid Font 13 for text, even if it is graphic only)
        setFont(MIN_LF_FONT);

        paragraphTile = new ParagraphTile(richTextAreaSkin);
        setText(null);
        // VirtualFlow sizes these graphic-only cells to their preferred height.
        // Measuring an additional empty label for the minimum repeats text layout.
        setContentDisplay(javafx.scene.control.ContentDisplay.GRAPHIC_ONLY);
        setMinHeight(0);

        addEventHandler(MouseEvent.DRAG_DETECTED, event -> {
            event.consume();
            startFullDrag();
            richTextAreaSkin.anchorIndex = getIndex();
        });
        addEventHandler(MouseDragEvent.MOUSE_DRAG_OVER, event -> {
            event.consume();
            if (richTextAreaSkin.anchorIndex != -1) {
                getParagraphTile().ifPresent(p -> p.mouseDraggedListener(event));
            }
        });
        addEventHandler(MouseEvent.MOUSE_PRESSED, event -> {
            getParagraphTile().ifPresentOrElse(
                    p -> p.mousePressedListener(event),
                    () -> {
                        if (!richTextAreaSkin.getSkinnable().isFocused()) {
                            richTextAreaSkin.getSkinnable().requestFocus();
                        }
                        // process click event on lower empty cells
                        int textLength = richTextAreaSkin.getViewModel().getTextLength();
                        if (richTextAreaSkin.getViewModel().getSelection().isDefined()) {
                            if (!event.isShiftDown()) {
                                richTextAreaSkin.getViewModel().clearSelection();
                            }
                        } else {
                            // If the paragraph has a table decoration, move caret to the first cell
                            // instead of the end of the document. This ensures clicking on a table
                            // cell works even when the ParagraphTile graphic hasn't been loaded yet
                            // by the VirtualFlow (lazy loading).
                            Paragraph item = getItem();
                            if (item != null && item.getDecoration().hasTableDecoration()) {
                                richTextAreaSkin.getViewModel().setCaretPosition(item.getStart());
                            } else {
                                // move caret to beginning or end of document
                                richTextAreaSkin.getViewModel().setCaretPosition(textLength);
                            }
                        }
                        // allow dragging
                        if (richTextAreaSkin.anchorIndex == -1) {
                            richTextAreaSkin.mouseDragStart = textLength;
                        }
                        // hide context menu
                        if (richTextAreaSkin.contextMenu.isShowing()) {
                            richTextAreaSkin.contextMenu.hide();
                        }
                    });
        });
        addEventHandler(MouseEvent.MOUSE_RELEASED, event -> {
            if (richTextAreaSkin.anchorIndex != -1) {
                event.consume();
                richTextAreaSkin.mouseDragStart = -1;
                richTextAreaSkin.anchorIndex = -1;
            }
        });
        addEventHandler(DragEvent.DRAG_OVER, de -> {
            if (richTextAreaSkin.dragAndDropStart != -1) {
                getParagraphTile().ifPresent(p -> {
                    if (!richTextAreaSkin.getSkinnable().isFocused()) {
                        richTextAreaSkin.getSkinnable().requestFocus();
                    }
                    // caret follows dnd movement
                    p.mousePressedListener(new MouseEvent(de.getSource(), de.getTarget(), MouseEvent.MOUSE_PRESSED,
                            de.getX(), de.getY(), de.getScreenX(), de.getScreenY(),
                            MouseButton.PRIMARY, 1,
                            false, false, false, false,
                            true, false, false,
                            false, false, false, null));
                });
            }
        });
    }

    @Override
    protected double computePrefHeight(double width) {
        if (getGraphic() != paragraphTile || paragraphTile == null) return super.computePrefHeight(width);
        double available = width < 0 ? -1 : Math.max(0, width - snappedLeftInset() - snappedRightInset());
        return snappedTopInset() + snapSizeY(paragraphTile.prefHeight(available)) + snappedBottomInset();
    }

    void refreshAfterEdit(TextBuffer.Event event) {
        Paragraph item = getItem();
        if (item == null || isEmpty()) return;
        var buffer = richTextAreaSkin.getViewModel().getTextBuffer();
        int start;
        int end;
        int shift = 0;
        if (event instanceof TextBuffer.InsertEvent insert) {
            start = end = insert.getPosition();
            shift = insert.getText().length();
        } else if (event instanceof TextBuffer.DeleteEvent delete) {
            start = delete.getPosition();
            end = start + delete.getLength();
            shift = -delete.getLength();
        } else if (event instanceof TextBuffer.DecorateEvent decorate) {
            start = decorate.getStart();
            end = decorate.getEnd();
        } else {
            updateItem(item, false);
            return;
        }
        if (renderedBuffer == buffer && buffer.getRevision() > 0 && renderedRevision == buffer.getRevision() - 1
                && renderedParagraph == item && renderedOverlayRevision == richTextAreaSkin.getSkinnable().getPresentation().getRevision()
                && Objects.equals(renderedSkinTone, richTextAreaSkin.getSkinnable().getSkinTone())
                && renderedImageRevision == richTextAreaSkin.getImageRevision()
                && Objects.equals(renderedDecoration, item.getDecoration())) {
            if ((renderedEnd < start || renderedStart > end && shift == 0)
                    && renderedStart == item.getStart() && renderedEnd == item.getEnd()) {
                renderedRevision = buffer.getRevision();
                return;
            }
            if (renderedStart > end && renderedStart + shift == item.getStart()
                    && renderedEnd + shift == item.getEnd() && paragraphTile.shiftPlainRange(item)) {
                renderedStart = item.getStart();
                renderedEnd = item.getEnd();
                renderedRevision = buffer.getRevision();
                return;
            }
        }
        updateItem(item, false);
    }

    @Override
    protected void updateItem(Paragraph item, boolean empty) {
        super.updateItem(item, empty);
        if (item != null && !empty) {
            var buffer = richTextAreaSkin.getViewModel().getTextBuffer();
            Object tone = richTextAreaSkin.getSkinnable().getSkinTone();
            if (buffer == renderedBuffer && buffer.getRevision() >= 0 && buffer.getRevision() == renderedRevision
                    && renderedOverlayRevision == richTextAreaSkin.getSkinnable().getPresentation().getRevision()
                    && renderedImageRevision == richTextAreaSkin.getImageRevision()
                    && item == renderedParagraph && item.getStart() == renderedStart && item.getEnd() == renderedEnd
                    && java.util.Objects.equals(item.getDecoration(), renderedDecoration)
                    && java.util.Objects.equals(tone, renderedSkinTone) && getGraphic() == paragraphTile) {
                paragraphTile.updateLayout();
                return;
            }
            renderedOverlayRevision = richTextAreaSkin.getSkinnable().getPresentation().getRevision();
            renderedImageRevision = richTextAreaSkin.getImageRevision();
            renderedBuffer = buffer; renderedRevision = buffer.getRevision(); renderedParagraph = item;
            renderedStart = item.getStart(); renderedEnd = item.getEnd(); renderedDecoration = item.getDecoration(); renderedSkinTone = tone;
            var fragments = new ArrayList<Node>();
            var backgroundIndexRanges = new ArrayList<IndexRangeColor>();
            var length = new AtomicInteger();
            var positions = new ArrayList<Integer>();
            positions.add(item.getStart());
            AtomicInteger tp = new AtomicInteger(item.getStart());
            walkCellFragments(item, (unit, decoration) -> {
                if (decoration instanceof TextDecoration && !unit.isEmpty()) {
                    if (item.getDecoration().hasTableDecoration()) {
                        if (unit instanceof TextUnit) {
                            String text = unit.getText();
                            AtomicInteger s = new AtomicInteger();
                            IntStream.iterate(text.indexOf(TextBuffer.ZERO_WIDTH_TABLE_SEPARATOR),
                                            index -> index >= 0,
                                            index -> text.indexOf(TextBuffer.ZERO_WIDTH_TABLE_SEPARATOR, index + 1))
                                    .boxed()
                                    .forEach(i -> {
                                        String tableText = text.substring(s.getAndSet(i + 1), i + 1);
                                        final Text textNode = buildText(tableText, (TextDecoration) decoration);
                                        textNode.getProperties().put(TABLE_SEPARATOR, tp.get());
                                        fragments.add(textNode);
                                        positions.add(tp.addAndGet(tableText.length()));
                                    });
                            if (s.get() < text.length()) {
                                String tableText = text.substring(s.get()).replace("\n", TextBuffer.ZERO_WIDTH_TEXT);
                                final Text textNode = buildText(tableText, (TextDecoration) decoration);
                                textNode.getProperties().put(TABLE_SEPARATOR, tp.getAndAdd(tableText.length()));
                                fragments.add(textNode);
                            }
                        } else {
                            final Node node = buildNode(unit, (TextDecoration) decoration);
                            node.getProperties().put(TABLE_SEPARATOR, tp.getAndIncrement());
                            fragments.add(node);
                            length.addAndGet(unit.length());
                            if (unit instanceof EmojiUnit) {
                                richTextAreaSkin.nonTextNodes.incrementAndGet();
                            }
                        }
                    } else {
                        final Node node = buildNode(unit, (TextDecoration) decoration);
                        fragments.add(node);
                        String background = ((TextDecoration) decoration).getBackground();
                        Color backgroundColor = COLOR_MAP.computeIfAbsent(background, s -> parseColorOrDefault(background, Color.TRANSPARENT));
                        if (!Color.TRANSPARENT.equals(backgroundColor)) {
                            backgroundIndexRanges.add(new IndexRangeColor(
                                    length.get(), length.get() + unit.length(), backgroundColor));
                        }
                    }
                    length.addAndGet(unit.length());
                    if (unit instanceof EmojiUnit) {
                        richTextAreaSkin.nonTextNodes.incrementAndGet();
                    }
                } else if (decoration instanceof ImageDecoration) {
                    fragments.add(buildImage((ImageDecoration) decoration));
                    length.incrementAndGet();
                    richTextAreaSkin.nonTextNodes.incrementAndGet();
                }
            });
            if (item.getDecoration().hasTableDecoration()) {
                // The last cell ends with its paragraph, even without a trailing
                // linefeed or when the final separator is the last character.
                positions.add(item.getEnd());
            }
            // A final empty paragraph has no model fragment (not even a linefeed).
            // Give it the same view-only glyph as other empty lines so its flow
            // has a line height and a clickable area. Never insert it in the buffer.
            if (fragments.isEmpty()) {
                fragments.add(zeroWidthLinefeed());
            }
            var painted = overlayFragments(fragments, item.getStart());
            fragments.clear(); fragments.addAll(painted);
            paragraphTile.setParagraph(item, fragments, positions, backgroundIndexRanges);
            setGraphic(paragraphTile);
            // required: update caret and selection
            paragraphTile.updateLayout();
        } else {
            // clean up listeners
            renderedParagraph = null; renderedBuffer = null;
            paragraphTile.setParagraph(null, null, null, null);
            setGraphic(null);
        }
    }

    private void walkCellFragments(Paragraph item, java.util.function.BiConsumer<Unit, Decoration> consumer) {
        var model = richTextAreaSkin.getViewModel();
        if (item.getDecoration().hasTableDecoration()) {
            model.walkFragments(consumer, item.getStart(), item.getEnd());
            return;
        }
        // Piece boundaries are editing history. Adjacent runs of identical
        // text style only need one JavaFX Text node.
        class TextRun {
            final StringBuilder content = new StringBuilder();
            Decoration style;

            void flush() {
                if (content.isEmpty()) return;
                consumer.accept(new TextUnit(content.toString()), style);
                content.setLength(0);
            }

            void accept(Unit unit, Decoration decoration) {
                if (unit instanceof TextUnit && decoration instanceof TextDecoration) {
                    if (!decoration.equals(style)) flush();
                    style = decoration;
                    content.append(unit.getText());
                } else {
                    flush();
                    consumer.accept(unit, decoration);
                }
            }
        }
        var run = new TextRun();
        model.walkFragments(run::accept, item.getStart(), item.getEnd());
        run.flush();
    }

    private ArrayList<Node> overlayFragments(java.util.List<Node> source, int start) {
        var result = new ArrayList<Node>(); int position = start;
        var presentation = richTextAreaSkin.getSkinnable().getPresentation();
        for (Node node : source) {
            if (!(node instanceof Text original)) { result.add(node); position++; continue; }
            String content = original.getText();
            int end = position + content.length();
            var ranges = presentation.ranges(position, end);
            if (ranges.isEmpty()) { result.add(node); position = end; continue; }
            var points = new java.util.TreeSet<Integer>(); points.add(position); points.add(end);
            for (var range : ranges) { points.add(Math.max(position, range.start())); points.add(Math.min(end, range.end())); }
            int from = position;
            for (int to : points.tailSet(position, false)) {
                Text text = new Text(content.substring(from - position, to - position));
                text.setFont(original.getFont()); text.setFill(original.getFill());
                text.setUnderline(original.isUnderline()); text.setStrikethrough(original.isStrikethrough());
                text.setCursor(original.getCursor()); text.setOnMouseClicked(original.getOnMouseClicked());
                // Preserve installed link handlers and table-cell ownership while splitting visual runs.
                text.addEventHandler(MouseEvent.MOUSE_CLICKED, original::fireEvent);
                text.getProperties().putAll(original.getProperties());
                for (var range : ranges) if (range.start() <= from && range.end() >= to) {
                    if (range.foreground() != null) text.setFill(range.foreground());
                    if (range.strikethrough()) text.setStrikethrough(true);
                    text.setOpacity(range.opacity());
                    if (!range.tooltip().isEmpty()) javafx.scene.control.Tooltip.install(text, new javafx.scene.control.Tooltip(range.tooltip()));
                }
                result.add(text); from = to;
            }
            position = end;
        }
        return result;
    }

    private Node buildNode(Unit unit, TextDecoration decoration) {
        if (unit instanceof TextUnit) {
            return buildText(unit.getText(), decoration);
        } else if (unit instanceof BlockUnit) {
            Block block = ((BlockUnit) unit).getBlock();
            Text text = buildText(block.getContent(), decoration);
            text.setTextOrigin(VPos.TOP);
            var object = new Group(text); object.getProperties().put("rta.object", block.getContent()); return object;
        } else if (unit instanceof EmojiUnit) {
            Emoji emoji = ((EmojiUnit) unit).getEmoji();
            EmojiSkinTone tone = richTextAreaSkin.getSkinnable().getSkinTone();
            double emojiSize = Math.ceil(decoration.getFontSize() * TextUtils.EMOJI_SIZE_FONT_FACTOR);
            return TextUtils.convertUnifiedToImageNode(tone != null ?
                    EmojiData.emojiWithTone(emoji, tone).getUnified() :
                    emoji.getUnified(), emojiSize);
        } else {
            throw new RuntimeException("Error: Unit " + unit + " not supported yet");
        }
    }

    /**
     * Zero-width placeholder for the linefeed of an empty paragraph.
     * It must be a fresh node per paragraph: as the shared singleton returned by
     * {@link Tools#noWidthText()} it can only be child of one TextFlow, so with
     * adjacent empty lines one line's flow collapses to zero height, which breaks
     * the click hit-testing, the caret placement and the navigation on that line.
     */
    private Text zeroWidthLinefeed() {
        Text text = new Text(TextBuffer.ZERO_WIDTH_TEXT);
        text.setFont(Font.font(DEFAULT_FONT_SIZE));
        return text;
    }

    private Text buildText(String content, TextDecoration decoration) {
        if ("\n".equals(content)) {
            return zeroWidthLinefeed();
        }
        Objects.requireNonNull(decoration);
        Text text = new Text(Objects.requireNonNull(content).replace("\n", ""));
        String foreground = decoration.getForeground();
        text.setFill(COLOR_MAP.computeIfAbsent(foreground, s -> parseColorOrDefault(foreground, Color.BLACK)));
        text.setStrikethrough(decoration.isStrikethrough());
        text.setUnderline(decoration.isUnderline());

        text.setFont(richTextAreaSkin.fontFor(decoration));
        String url = decoration.getURL();
        if (url != null) {
            text.getProperties().put("rta.link", url);
            text.setUnderline(true);
            text.setFill(Color.BLUE);
            text.setCursor(Cursor.HAND);
            text.addEventHandler(MouseEvent.MOUSE_CLICKED, e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    Function<Node, Consumer<String>> linkCallbackFactory = richTextAreaSkin.getSkinnable().getLinkCallbackFactory();
                    if (linkCallbackFactory != null) {
                        Consumer<String> consumer = linkCallbackFactory.apply(text);
                        if (consumer != null) {
                            consumer.accept(url);
                        }
                    }
                }
            });
        }
        return text;
    }

    private ImageView buildImage(ImageDecoration imageDecoration) {
        Image image = richTextAreaSkin.loadImage(imageDecoration.getUrl());
        final ImageView imageView = new ImageView(image);
        imageView.getProperties().put("rta.object", imageDecoration.getUrl());
        if (image.getProgress() < 1 || image.isError()) imageView.setFitHeight(32);
        // TODO Create resizable ImageView
        if (imageDecoration.getWidth() > -1 && imageDecoration.getHeight() > -1) {
            imageView.setFitWidth(imageDecoration.getWidth());
            imageView.setFitHeight(imageDecoration.getHeight());
        } else {
            // for now, limit the image within the content area
            double available = Math.max(1, richTextAreaSkin.textFlowPrefWidthProperty.get() - 10);
            double width = image.getProgress() < 1 ? Math.min(200, available) : Math.min(image.getWidth(), available);
            imageView.setFitWidth(width);
            imageView.setPreserveRatio(true);
        }
        if (imageDecoration.getLink() != null) {
            imageView.setCursor(Cursor.HAND);
            imageView.addEventHandler(MouseEvent.MOUSE_CLICKED, e -> {
                Function<Node, Consumer<String>> linkCallbackFactory = richTextAreaSkin.getSkinnable().getLinkCallbackFactory();
                if (linkCallbackFactory != null) {
                    Consumer<String> consumer = linkCallbackFactory.apply(imageView);
                    if (consumer != null) {
                        consumer.accept(imageDecoration.getLink());
                    }
                }
            });
        }
        return imageView;
    }



    public void forwardDragEvent(MouseEvent e) {
        getParagraphTile().ifPresent(tile -> tile.mouseDraggedListener(e));
    }

    public boolean hasCaret() {
        return getParagraphTile()
                .map(ParagraphTile::hasCaret)
                .orElse(false);
    }

    public void resetCaret() {
        getParagraphTile().ifPresent(ParagraphTile::resetCaret);
    }

    public int getNextRowPosition(double x, boolean down) {
        return getParagraphTile()
                .map(tile -> tile.getNextRowPosition(x, down))
                .orElse(-1);
    }

    public int getNextTableCellPosition(boolean down) {
        return getParagraphTile()
                .map(tile -> tile.getNextTableCellPosition(down))
                .orElse(-1);
    }

    private Optional<ParagraphTile> getParagraphTile() {
        if (getGraphic() instanceof ParagraphTile) {
            return Optional.of((ParagraphTile) getGraphic());
        }
        return Optional.empty();
    }

    private static Color parseColorOrDefault(String color, Color defaultColor) {
        try {
            return Color.web(color);
        } catch (Exception e) {
            return defaultColor;
        }
    }
}
