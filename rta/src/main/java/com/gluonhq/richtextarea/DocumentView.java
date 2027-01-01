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
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE
 * FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT,
 * TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR
 * THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.gluonhq.richtextarea;

import com.gluonhq.richtextarea.action.Action;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.HeaderFooter;
import com.gluonhq.richtextarea.model.ImageDecoration;
import com.gluonhq.richtextarea.model.PageFormat;
import com.gluonhq.richtextarea.model.Paragraph;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TextBuffer;
import com.gluonhq.richtextarea.model.TextDecoration;
import com.gluonhq.richtextarea.viewmodel.RichTextAreaViewModel;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.value.ChangeListener;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.KeyEvent;
import javafx.scene.Scene;
import javafx.scene.layout.Background;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.image.ImageView;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * A real, editable multi-page document view like Microsoft Word or LibreOffice Writer.
 * <p>
 * Architecture:
 * <ul>
 *   <li>A single {@link RichTextArea} (the {@code editor}) is the one and only document
 *       buffer. It stays in the scene (hidden) and keeps the focus so that all keyboard
 *       input (text, Enter, Backspace, Delete, arrow keys, Ctrl+A/C/V/X, undo/redo) is
 *       handled by the existing RichTextArea editing logic.</li>
 *   <li>The document is laid out into real paper pages ({@link PageView}) stacked
 *       vertically inside a scrollable canvas. Paragraphs are measured with the real
 *       TextFlow layout engine (no height estimates) and split at line boundaries so a
 *       single paragraph can flow across page boundaries.</li>
 *   <li>Each page renders its paragraphs with live {@link ParagraphTile}s bound to the
 *       shared view model, so the caret, selection, hit testing and editing all work
 *       directly on the displayed pages.</li>
 * </ul>
 */
public class DocumentView extends Pane {

    private record MeasuredLine(int startOffset, int endOffset, double height) {
    }

    private record CachedParagraphLayout(ParagraphDecoration decoration, int startOffset, int length,
                                         long contentWidth, long zoom, List<MeasuredLine> lines) {
    }

    private static final class ParagraphIdentityKey {
        private final Paragraph paragraph;

        private ParagraphIdentityKey(Paragraph paragraph) {
            this.paragraph = paragraph;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof ParagraphIdentityKey key && paragraph == key.paragraph;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(paragraph);
        }
    }

    // ------------------------------------------------------------------ properties

    private final ObjectProperty<Document> documentProperty = new SimpleObjectProperty<>(this, "document");
    private final ObjectProperty<PageFormat> pageFormatProperty = new SimpleObjectProperty<>(this, "pageFormat");
    private final ObjectProperty<java.util.List<HeaderFooter>> headersFootersProperty =
            new SimpleObjectProperty<>(this, "headersFooters", java.util.List.of());
    private final DoubleProperty zoomProperty = new SimpleDoubleProperty(this, "zoom", 1.0);
    private final DoubleProperty pageGapProperty = new SimpleDoubleProperty(this, "pageGap", 20.0);
    private final IntegerProperty totalPagesProperty = new SimpleIntegerProperty(this, "totalPages", 1);

    // ------------------------------------------------------------------ nodes

    private final Rectangle backgroundRect = new Rectangle();
    private final ScrollPane scrollPane = new ScrollPane();
    private final Pane documentCanvas = new Pane();

    // The single, shared document buffer / editor. It stays in the scene (hidden) and
    // owns the focus; everything the user sees (caret, selection, text) is rendered by
    // the live ParagraphTiles on the pages.
    private RichTextArea editor;
    private RichTextAreaSkin skin;
    private RichTextAreaViewModel viewModel;
    private TextBuffer observedTextBuffer;
    private static final int MAX_CACHED_PARAGRAPH_LAYOUTS = 1024;
    private final Map<ParagraphIdentityKey, CachedParagraphLayout> paragraphLayoutCache =
            new LinkedHashMap<>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(
                        Map.Entry<ParagraphIdentityKey, CachedParagraphLayout> eldest) {
                    return size() > MAX_CACHED_PARAGRAPH_LAYOUTS;
                }
            };
    private final ChangeListener<Scene> editorSceneListener = (obs, oldScene, newScene) -> {
        if (newScene != null && skin == null && editor != null) {
            editor.applyCss();
            editor.layout();
            attachSkin();
        }
    };

    private final Consumer<TextBuffer.Event> textBufferChangeListener = event -> {
        int start = getEventStart(event);
        int end = event instanceof TextBuffer.DecorateEvent decorate ? decorate.getEnd() : start;
        if (this.relayoutContentChanged.get()) end = Integer.MAX_VALUE;
        scheduleRelayout(start, end, true);
    };
    private final ChangeListener<TextBuffer> textBufferListener = (obs, oldBuffer, newBuffer) -> {
        if (oldBuffer != null) {
            oldBuffer.removeChangeListener(textBufferChangeListener);
        }
        observedTextBuffer = newBuffer;
        if (newBuffer != null) {
            newBuffer.addChangeListener(textBufferChangeListener);
        }
        paragraphLayoutCache.clear();
        scheduleRelayout();
    };
    private final ChangeListener<Document> viewModelDocumentListener = (obs, ov, nv) -> {
        if (nv != null) {
            paragraphLayoutCache.clear();
            scheduleRelayout();
        }
    };
    private final ChangeListener<Number> caretPositionListener =
            (obs, oldPosition, newPosition) -> scheduleCaretScroll();
    private final EventHandler<KeyEvent> keyPressedFilter = event -> forwardKeyEvent(event, true);
    private final EventHandler<KeyEvent> keyTypedFilter = event -> forwardKeyEvent(event, false);

    private static final int PAGE_OVERSCAN = 2;
    private List<List<PageFragment>> pageLayout = List.of();
    private final NavigableMap<Integer, PageView> renderedPages = new TreeMap<>();
    private Pagination pagination;
    private boolean updatingViewport;
    private boolean caretScrollPending;
    private final AtomicBoolean layoutInProgress = new AtomicBoolean(false);
    private final AtomicBoolean relayoutScheduled = new AtomicBoolean(false);
    private final AtomicBoolean relayoutContentChanged = new AtomicBoolean(false);
    private final AtomicInteger relayoutDirtyStart = new AtomicInteger(Integer.MAX_VALUE);
    private final AtomicInteger relayoutDirtyEnd = new AtomicInteger(-1);

    public DocumentView() {
        initialize();
        // Default to an internal editor so the control is usable stand-alone.
        setEditor(new RichTextArea());
    }

    // ---------------------------------------------------------------- public API

    public void setEditor(RichTextArea editor) {
        if (this.editor == editor) {
            return;
        }
        if (this.editor != null) {
            this.editor.sceneProperty().removeListener(editorSceneListener);
            getChildren().remove(this.editor);
        }
        if (skin != null) {
            skin.restoreTextFlowPrefWidthBinding();
            skin.setPageViewMode(false);
        }
        if (viewModel != null) {
            viewModel.textBufferProperty().removeListener(textBufferListener);
            viewModel.documentProperty().removeListener(viewModelDocumentListener);
            viewModel.caretPositionProperty().removeListener(caretPositionListener);
            if (observedTextBuffer != null) {
                observedTextBuffer.removeChangeListener(textBufferChangeListener);
            }
        }
        skin = null;
        viewModel = null;
        observedTextBuffer = null;
        paragraphLayoutCache.clear();
        this.editor = editor;
        if (this.editor != null) {
            this.editor.sceneProperty().addListener(editorSceneListener);
            this.editor.setManaged(false);
            this.editor.setOpacity(0);
            this.editor.setMouseTransparent(true);
            this.editor.setFocusTraversable(true);
            getChildren().add(this.editor);
            // Force the RichTextArea to instantiate its skin. A hidden editor never
            // receives a CSS/layout pass, so the skin is created lazily and must be
            // triggered explicitly before we can access the view model.
            editor.applyCss();
            editor.layout();
            attachSkin();
            // The editor is the focus owner so that all keyboard input reaches the
            // RichTextArea editing logic. The visible caret is rendered by the tiles.
            editor.requestFocus();
        }
        relayoutFrom(0, -1, false, true);
    }

    public RichTextArea getEditor() {
        return editor;
    }

    public void setDocument(Document document) {
        documentProperty.set(document);
        if (editor != null) {
            Action open = editor.getActionFactory().open(document);
            open.execute(new ActionEvent());
            // open() applies the document asynchronously on the FX thread. Layout once it has
            // been applied so the skin and paragraph list are already populated.
            Platform.runLater(this::scheduleRelayout);
        }
    }

    public Document getDocument() {
        return documentProperty.get();
    }

    public ObjectProperty<Document> documentProperty() {
        return documentProperty;
    }

    public void setPageFormat(PageFormat format) {
        pageFormatProperty.set(format);
        if (editor != null) {
            editor.setPageFormat(format);
        }
    }

    public PageFormat getPageFormat() {
        return pageFormatProperty.get();
    }

    public ObjectProperty<PageFormat> pageFormatProperty() {
        return pageFormatProperty;
    }

    public void setHeadersFooters(java.util.List<HeaderFooter> headersFooters) {
        headersFootersProperty.set(headersFooters != null ? headersFooters : java.util.List.of());
    }

    public java.util.List<HeaderFooter> getHeadersFooters() {
        return headersFootersProperty.get();
    }

    public ObjectProperty<java.util.List<HeaderFooter>> headersFootersProperty() {
        return headersFootersProperty;
    }

    public void setZoom(double zoom) {
        zoomProperty.set(Math.max(0.1, Math.min(5.0, zoom)));
    }

    public double getZoom() {
        return zoomProperty.get();
    }

    public DoubleProperty zoomProperty() {
        return zoomProperty;
    }

    public void setPageGap(double pageGap) {
        pageGapProperty.set(Math.max(0, pageGap));
    }

    public double getPageGap() {
        return pageGapProperty.get();
    }

    public DoubleProperty pageGapProperty() {
        return pageGapProperty;
    }

    /** Number of laid out pages. During automatic pagination this grows as pages become available. */
    public int getPageCount() {
        return totalPagesProperty.get();
    }

    /** True while an automatic layout is queued or still computing the page count. */
    public boolean isPaginating() {
        return relayoutScheduled.get() || pagination != null;
    }

    public IntegerProperty totalPagesProperty() {
        return totalPagesProperty;
    }

    RichTextAreaViewModel getViewModel() {
        return viewModel;
    }

    List<PageView> getPages() {
        return List.copyOf(renderedPages.values());
    }

    ScrollPane getScrollPane() {
        return scrollPane;
    }

    List<Node> getTileNodes(PageView page) {
        return page.getContentArea().getChildren();
    }

    /**
     * Forces a full re-layout of the pages from the current document state.
     */
    public void relayout() {
        if (relayoutContentChanged.get() || pagination != null && pagination.contentChanged) {
            paragraphLayoutCache.clear();
        }
        relayoutScheduled.set(false);
        relayoutDirtyStart.set(Integer.MAX_VALUE);
        relayoutDirtyEnd.set(-1);
        relayoutContentChanged.set(false);
        relayoutFrom(0, -1, false, false);
    }

    private void relayoutFrom(int dirtyStart, int dirtyEnd, boolean contentChanged, boolean incremental) {
        if (layoutInProgress.getAndSet(true)) {
            return;
        }
        try {
            ensureEditor();
            pagination = null;
            doRelayout(dirtyStart, dirtyEnd, contentChanged, incremental);
        } finally {
            layoutInProgress.set(false);
        }
    }

    // ---------------------------------------------------------------- initialization

    private void initialize() {
        getStyleClass().add("document-view");

        backgroundRect.setFill(Color.rgb(191, 191, 191));
        backgroundRect.setManaged(false);
        getChildren().add(backgroundRect);

        scrollPane.setFitToWidth(false);
        scrollPane.setFitToHeight(false);
        scrollPane.setPannable(true);
        scrollPane.setStyle("-fx-background-color: transparent;");
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setContent(documentCanvas);
        getChildren().add(scrollPane);

        documentCanvas.setManaged(false);
        documentCanvas.setBackground(Background.EMPTY);

        // Clicks on the canvas background (margins, gaps, empty page area) place the
        // caret at the end of the document and keep the editor focused.
        documentCanvas.setOnMousePressed(e -> {
            Node target = (Node) e.getTarget();
            boolean overEditorContent = false;
            Node n = target;
            while (n != null && n != documentCanvas) {
                if (n instanceof ParagraphTile) {
                    overEditorContent = true;
                    break;
                }
                n = n.getParent();
            }
            if (!overEditorContent && viewModel != null) {
                viewModel.setCaretPosition(viewModel.getTextLength());
                editor.requestFocus();
                e.consume();
            }
        });

        scrollPane.viewportBoundsProperty().addListener((obs, ov, nv) -> repositionPages());
        scrollPane.vvalueProperty().addListener((obs, ov, nv) -> repositionPages());

        zoomProperty.addListener((obs, ov, nv) -> scheduleRelayout());
        pageFormatProperty.addListener((obs, ov, nv) -> {
            paragraphLayoutCache.clear();
            scheduleRelayout();
        });
        headersFootersProperty.addListener((obs, ov, nv) -> scheduleRelayout());
        pageGapProperty.addListener((obs, ov, nv) -> scheduleRelayout());
        sceneProperty().addListener((obs, oldScene, newScene) -> attachKeyEventFilters(oldScene, newScene));
    }

    private void scheduleRelayout() {
        scheduleRelayout(0, -1, false);
    }

    private void scheduleRelayout(int dirtyStart, int dirtyEnd, boolean contentChanged) {
        if (pagination != null) {
            // An unfinished pass can still have invalid measurements in its remaining suffix.
            dirtyStart = Math.min(dirtyStart, pagination.dirtyStart);
            dirtyEnd = Math.max(dirtyEnd, pagination.dirtyEnd);
            contentChanged |= pagination.contentChanged;
            pagination = null;
        }
        relayoutDirtyStart.accumulateAndGet(Math.max(0, dirtyStart), Math::min);
        relayoutDirtyEnd.accumulateAndGet(dirtyEnd, Math::max);
        if (contentChanged) relayoutContentChanged.set(true);
        if (relayoutScheduled.compareAndSet(false, true)) {
            Platform.runLater(() -> {
                if (!relayoutScheduled.getAndSet(false)) return;
                int earliestDirtyStart = relayoutDirtyStart.getAndSet(Integer.MAX_VALUE);
                int latestDirtyEnd = relayoutDirtyEnd.getAndSet(-1);
                boolean layoutContentChanged = relayoutContentChanged.getAndSet(false);
                relayoutFrom(earliestDirtyStart == Integer.MAX_VALUE ? 0 : earliestDirtyStart,
                        latestDirtyEnd, layoutContentChanged, true);
            });
        }
    }

    private int getEventStart(TextBuffer.Event event) {
        if (event instanceof TextBuffer.InsertEvent insertEvent) {
            return insertEvent.getPosition();
        }
        if (event instanceof TextBuffer.DeleteEvent deleteEvent) {
            return deleteEvent.getPosition();
        }
        if (event instanceof TextBuffer.DecorateEvent decorateEvent) {
            return decorateEvent.getStart();
        }
        return 0;
    }

    private void attachKeyEventFilters(Scene oldScene, Scene newScene) {
        if (oldScene != null) {
            oldScene.removeEventFilter(KeyEvent.KEY_PRESSED, keyPressedFilter);
            oldScene.removeEventFilter(KeyEvent.KEY_TYPED, keyTypedFilter);
        }
        if (newScene != null) {
            newScene.addEventFilter(KeyEvent.KEY_PRESSED, keyPressedFilter);
            newScene.addEventFilter(KeyEvent.KEY_TYPED, keyTypedFilter);
        }
    }

    private void forwardKeyEvent(KeyEvent event, boolean pressed) {
        if (editor == null || !editor.isFocused()) {
            return;
        }
        // The skin handles Tab as navigation and replaces a selected cell on typing.
        // Inserting KEY_TYPED directly would insert an extra tab in the new cell.
        if (!pressed && isPrintableCharacter(event) && (viewModel == null ||
                viewModel.getParagraphWithCaret().filter(p -> p.getDecoration().hasTableDecoration()).isEmpty())) {
            editor.getActionFactory().insertText(event.getCharacter()).execute(new ActionEvent());
            event.consume();
            return;
        }
        EventHandler<? super KeyEvent> handler = pressed ? editor.getOnKeyPressed() : editor.getOnKeyTyped();
        if (handler != null) {
            handler.handle(event);
            event.consume();
        }
    }

    private boolean isPrintableCharacter(KeyEvent event) {
        String character = event.getCharacter();
        if (character.isEmpty() || KeyEvent.CHAR_UNDEFINED.equals(character)
                || event.isControlDown() || event.isMetaDown()) {
            return false;
        }
        char first = character.charAt(0);
        Character.UnicodeBlock block = Character.UnicodeBlock.of(first);
        return (first == '\n' || first == '\t' || !Character.isISOControl(first))
                && block != null && block != Character.UnicodeBlock.SPECIALS;
    }

    private void ensureEditor() {
        if (editor == null) {
            setEditor(new RichTextArea());
        }
        if (skin == null && editor != null) {
            attachSkin();
        }
    }

    private void attachSkin() {
        if (editor == null) {
            return;
        }
        RichTextAreaSkin newSkin = (RichTextAreaSkin) editor.getSkin();
        if (newSkin == null) {
            // Skin is created lazily; retry once the control has been laid out.
            return;
        }
        RichTextAreaViewModel newViewModel = newSkin.getViewModel();
        if (viewModel != newViewModel) {
            if (viewModel != null) {
                viewModel.textBufferProperty().removeListener(textBufferListener);
                viewModel.documentProperty().removeListener(viewModelDocumentListener);
                viewModel.caretPositionProperty().removeListener(caretPositionListener);
                if (observedTextBuffer != null) {
                    observedTextBuffer.removeChangeListener(textBufferChangeListener);
                }
            }
            viewModel = newViewModel;
            observedTextBuffer = viewModel.getTextBuffer();
            observedTextBuffer.addChangeListener(textBufferChangeListener);
            viewModel.textBufferProperty().addListener(textBufferListener);
            viewModel.documentProperty().addListener(viewModelDocumentListener);
            viewModel.caretPositionProperty().addListener(caretPositionListener);
        }
        skin = newSkin;
        skin.setPageViewMode(true);
    }

    // ---------------------------------------------------------------- layout

    private void doRelayout(int dirtyStart, int dirtyEnd, boolean contentChanged, boolean incremental) {
        PageFormat format = getPageFormat();
        if (format == null || viewModel == null || skin == null) {
            clearPages();
            setTotalPages(0);
            repositionPages();
            return;
        }

        double zoom = getZoom();
        double contentWidth = format.getContentWidth() * zoom;
        double contentHeight = format.getContentHeight() * zoom;

        // Paragraphs sorted by document position (real measurement, no estimates)
        List<Paragraph> paragraphs = skin.getParagraphs();
        skin.textFlowPrefWidthProperty.unbind();
        skin.textFlowPrefWidthProperty.set(contentWidth);

        int firstPage = 0;
        int firstParagraph = 0;
        if (contentChanged && dirtyStart > 0 && !pageLayout.isEmpty() && !paragraphs.isEmpty()) {
            int dirtyParagraph = findParagraphIndex(paragraphs, dirtyStart);
            int dirtyParagraphStart = paragraphs.get(dirtyParagraph).getStart();
            // The first changed line may newly fit at the bottom of the previous page.
            firstPage = Math.max(0, pageIndexAtCaret(dirtyParagraphStart) - 1);
            while (firstPage > 0) {
                PageFragment first = pageLayout.get(firstPage).getFirst();
                if (first.start == first.paragraph.getStart()) {
                    firstParagraph = findParagraphIndex(paragraphs, first.start);
                    if (paragraphs.get(firstParagraph) == first.paragraph) break;
                }
                firstPage--;
                firstParagraph = 0;
            }
        }
        pagination = new Pagination(paragraphs, firstParagraph, firstPage, contentWidth, contentHeight,
                dirtyStart, dirtyEnd, contentChanged);
        pagination.advance(incremental && paragraphs.size() > 256);
    }

    /** Retains the partially filled page between FX turns. Only the current job may publish pages. */
    private final class Pagination {
        private final List<Paragraph> paragraphs;
        private final List<List<PageFragment>> pages;
        private final double width, height;
        private final int dirtyStart, dirtyEnd;
        private final boolean contentChanged;
        private int next;
        private List<PageFragment> page = new ArrayList<>();
        private double y;

        Pagination(List<Paragraph> paragraphs, int firstParagraph, int firstPage, double width, double height,
                   int dirtyStart, int dirtyEnd, boolean contentChanged) {
            this.paragraphs = paragraphs;
            this.next = firstParagraph;
            this.pages = new ArrayList<>(pageLayout.subList(0, firstPage));
            this.width = width;
            this.height = height;
            this.dirtyStart = dirtyStart;
            this.dirtyEnd = dirtyEnd;
            this.contentChanged = contentChanged;
        }

        void advance(boolean incremental) {
            if (pagination != this) return;
            long started = System.nanoTime();
            int first = next;
            while (next < paragraphs.size()) {
                addParagraph(paragraphs.get(next++));
                if (incremental && (next - first >= 128 || System.nanoTime() - started >= 5_000_000L)) break;
            }
            if (pagination != this) return;
            boolean done = next == paragraphs.size();
            if (done) {
                if (!page.isEmpty() || pages.isEmpty()) pages.add(page);
                pagination = null;
            }
            // Only completed pages are published. A later turn can still add
            // lines to the partial page without mutating a displayed fragment.
            if (!done && first == 0 && pages.isEmpty()) {
                clearPages();
                setTotalPages(0);
                repositionPages();
            } else if (done || first == 0 || pages.size() != pageLayout.size()) {
                var previous = pageLayout;
                double offset = scrollOffset();
                pageLayout = done ? pages : new ArrayList<>(pages);
                setTotalPages(pageLayout.size());
                repositionPages(previous);
                if (incremental && first > 0 && offset > 0) scrollTo(offset);
            }
            if (done) scheduleCaretScroll();
            else Platform.runLater(() -> advance(true));
        }

        private void nextPage() {
            pages.add(page);
            page = new ArrayList<>();
            y = 0;
        }

        private void addParagraph(Paragraph paragraph) {
            ParagraphDecoration decoration = paragraph.getDecoration();
            if (decoration != null && decoration.isPageBreakBefore() && !page.isEmpty()) nextPage();
            int start = -1;
            int end = -1;
            double top = y;
            for (Line line : measureLines(paragraph, width, dirtyStart, dirtyEnd, contentChanged)) {
                if ((!page.isEmpty() || start >= 0) && y + line.height > height) {
                    if (start >= 0) page.add(new PageFragment(paragraph, start, end, top, y - top));
                    nextPage();
                    start = -1;
                    top = 0;
                }
                if (start < 0) start = line.start;
                end = line.end;
                y += line.height;
            }
            if (start >= 0) page.add(new PageFragment(paragraph, start, end, top, y - top));
        }
    }

    private static int findParagraphIndex(List<Paragraph> paragraphs, int position) {
        int low = 0;
        int high = paragraphs.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (paragraphs.get(middle).getStart() <= position) low = middle + 1;
            else high = middle;
        }
        return Math.max(0, low - 1);
    }

    /**
     * Measures the rendered lines of a paragraph at the given content width, using the
     * real TextFlow layout engine. Returns one entry per visual line with the document
     * offset range it covers and its height.
     */
    private List<Line> measureLines(Paragraph paragraph, double contentWidth, int dirtyStart,
                                    int dirtyEnd, boolean contentChanged) {
        if (paragraph == null || paragraph.getDecoration() == null) {
            return List.of();
        }
        int paragraphStart = paragraph.getStart();
        int paragraphEnd = paragraph.getEnd();
        ParagraphDecoration decoration = paragraph.getDecoration();
        long contentWidthBits = Double.doubleToLongBits(contentWidth);
        long zoomBits = Double.doubleToLongBits(getZoom());
        ParagraphIdentityKey cacheKey = new ParagraphIdentityKey(paragraph);
        CachedParagraphLayout cached = paragraphLayoutCache.get(cacheKey);
        boolean compatibleCache = cached != null
                && Objects.equals(cached.decoration, decoration)
                && cached.contentWidth == contentWidthBits
                && cached.zoom == zoomBits;
        boolean sameParagraphLength = compatibleCache
                && cached.length == paragraphEnd - paragraphStart;

        List<MeasuredLine> unchangedPrefix = List.of();
        int measurementStart = paragraphStart;
        boolean paragraphChanged = contentChanged && dirtyStart <= paragraphEnd && dirtyEnd >= paragraphStart;
        if (compatibleCache && sameParagraphLength && !paragraphChanged) {
            return toAbsoluteLines(cached.lines, paragraphStart);
        }
        if (compatibleCache && paragraphChanged && cached.startOffset == paragraphStart) {
            int dirtyParagraphOffset = dirtyStart - paragraphStart;
            int prefixEnd = 0;
            while (prefixEnd < cached.lines.size()
                    && cached.lines.get(prefixEnd).endOffset < dirtyParagraphOffset) {
                prefixEnd++;
            }
            if (prefixEnd > 0 && prefixEnd < cached.lines.size()) {
                unchangedPrefix = cached.lines.subList(0, prefixEnd);
                measurementStart = paragraphStart + cached.lines.get(prefixEnd).startOffset;
            }
        }

        List<Line> lines = new ArrayList<>(toAbsoluteLines(unchangedPrefix, paragraphStart));
        lines.addAll(measureLineRange(paragraph, contentWidth, measurementStart));
        cacheMeasuredLines(cacheKey, paragraph, contentWidthBits, zoomBits, lines);
        return lines;
    }

    private List<Line> measureLineRange(Paragraph paragraph, double contentWidth, int measurementStart) {
        List<Line> lines = new ArrayList<>();
        ParagraphDecoration decoration = paragraph.getDecoration();
        if (decoration.hasTableDecoration()) {
            // A table is one grid. Measuring it as running text would split the
            // paragraph at arbitrary offsets and draw the grid on every fragment.
            ParagraphTile grid = createTile(paragraph, paragraph.getStart(), paragraph.getEnd());
            double height = Math.max(1, grid.prefHeight(contentWidth));
            grid.setParagraph(null, null, null, null);
            return List.of(new Line(paragraph.getStart(), paragraph.getEnd(), height));
        }
        double lineSpacing = decoration.getSpacing();
        double topInset = measurementStart == paragraph.getStart() ? decoration.getTopInset() : 0;
        double bottomInset = decoration.getBottomInset();

        TextFlow textFlow = new TextFlow();
        textFlow.setPrefWidth(contentWidth);
        textFlow.setTextAlignment(decoration.getAlignment());
        textFlow.setLineSpacing(lineSpacing);
        textFlow.setPadding(new Insets(topInset, 0, bottomInset, 0));

        List<FragmentInfo> infos = new ArrayList<>();
        AtomicInteger pos = new AtomicInteger(measurementStart);
        viewModel.walkFragments((unit, dec) -> {
            if (dec instanceof TextDecoration && !unit.isEmpty()) {
                String text = unitText(unit);
                if (text != null && !text.isEmpty()) {
                    Text t = buildText(text, (TextDecoration) dec);
                    int fStart = pos.get();
                    pos.addAndGet(unit.length());
                    infos.add(new FragmentInfo(t, fStart, pos.get()));
                    textFlow.getChildren().add(t);
                }
            } else if (dec instanceof ImageDecoration) {
                ImageView imageView = buildImage((ImageDecoration) dec);
                int fStart = pos.get();
                pos.addAndGet(1);
                infos.add(new FragmentInfo(imageView, fStart, pos.get()));
                textFlow.getChildren().add(imageView);
            }
        }, measurementStart, paragraph.getEnd());

        // Empty paragraph: render a zero-width line so it still occupies one line.
        if (infos.isEmpty()) {
            Text zero = new Text(TextBuffer.ZERO_WIDTH_TEXT);
            zero.setFont(Font.font(Font.getDefault().getFamily(), Font.getDefault().getSize()));
            infos.add(new FragmentInfo(zero, measurementStart, measurementStart));
            textFlow.getChildren().add(zero);
        }

        double height = Math.max(1, textFlow.prefHeight(contentWidth));
        if (infos.size() == 1 && infos.getFirst().node instanceof Text text
                && text.getText().indexOf('\r') < 0 && text.getText().indexOf('\n') < 0
                && textFlow.prefWidth(-1) <= contentWidth) {
            lines.add(new Line(measurementStart, paragraph.getEnd(), height));
            return lines;
        }

        textFlow.setMinWidth(contentWidth);
        textFlow.setMaxWidth(contentWidth);
        textFlow.resize(contentWidth, height);
        textFlow.applyCss();
        textFlow.layout();

        int offsetCount = 0;
        for (FragmentInfo info : infos) {
            if (info.end > info.start) offsetCount += info.node instanceof Text text ? text.getText().length() : 1;
        }
        if (offsetCount == 0) {
            lines.add(new Line(measurementStart, paragraph.getEnd(), Math.max(1, textFlow.getHeight())));
            return lines;
        }
        int[] documentOffsets = new int[offsetCount];
        int offsetIndex = 0;
        for (FragmentInfo info : infos) {
            if (info.end <= info.start) continue;
            if (info.node instanceof Text text) {
                for (int i = 0; i < text.getText().length(); i++) {
                    documentOffsets[offsetIndex++] = Math.min(info.start + i, info.end - 1);
                }
            } else {
                documentOffsets[offsetIndex++] = info.start;
            }
        }

        double[] caretTops = new double[offsetCount];
        javafx.scene.shape.Path caret = new javafx.scene.shape.Path();
        for (int i = 0; i < offsetCount; i++) {
            caret.getElements().setAll(textFlow.getCaretShape(i, true));
            caretTops[i] = caret.getLayoutBounds().getMinY();
        }

        int lineStart = 0;
        while (lineStart < offsetCount) {
            double lineTop = caretTops[lineStart];
            int lineEnd = lineStart + 1;
            while (lineEnd < offsetCount && caretTops[lineEnd] <= lineTop + 0.5) {
                lineEnd++;
            }
            double nextTop = lineEnd < offsetCount
                    ? caretTops[lineEnd]
                    : textFlow.getHeight();
            double segmentStart = lineStart == 0 ? 0 : lineTop;
            double lineHeight = Math.max(1, nextTop - segmentStart);
            int documentStart = documentOffsets[lineStart];
            int documentEnd = lineEnd == offsetCount
                    ? paragraph.getEnd()
                    : documentOffsets[lineEnd - 1] + 1;
            lines.add(new Line(documentStart, documentEnd, lineHeight));
            lineStart = lineEnd;
        }
        return lines;
    }

    private List<Line> toAbsoluteLines(List<MeasuredLine> measuredLines, int paragraphStart) {
        return measuredLines.stream()
                .map(line -> new Line(paragraphStart + line.startOffset,
                        paragraphStart + line.endOffset, line.height))
                .toList();
    }

    private void cacheMeasuredLines(ParagraphIdentityKey key, Paragraph paragraph,
                                    long contentWidth, long zoom, List<Line> lines) {
        int paragraphStart = paragraph.getStart();
        List<MeasuredLine> relativeLines = lines.stream()
                .map(line -> new MeasuredLine(line.start - paragraphStart,
                        line.end - paragraphStart, line.height))
                .toList();
        paragraphLayoutCache.put(key, new CachedParagraphLayout(paragraph.getDecoration(), paragraphStart,
                paragraph.getEnd() - paragraphStart, contentWidth, zoom, relativeLines));
    }

    private PageView createPage(int index) {
        PageView page = new PageView();
        page.setManaged(false);
        updatePage(page, index, true);
        return page;
    }

    private void updatePage(PageView page, int index, boolean rebuildContent) {
        page.setPageNumber(index + 1);
        page.setTotalPages(pageLayout.size());
        page.setPageFormat(getPageFormat());
        page.setZoom(getZoom());
        page.renderHeadersFooters(getHeadersFooters(), getZoom());
        if (!rebuildContent) return;

        double contentWidth = getPageFormat().getContentWidth() * getZoom();
        Pane contentArea = page.getContentArea();
        contentArea.getChildren().clear();
        for (PageFragment fragment : pageLayout.get(index)) {
            ParagraphTile tile = createTile(fragment.paragraph, fragment.start, fragment.end);
            if (fragment.paragraph.getDecoration().hasTableDecoration()) {
                // The visible tile is a sibling of the editor and cannot inherit its table styles.
                tile.getStylesheets().add(RichTextArea.class.getResource("rich-text-area.css").toExternalForm());
            }
            tile.setLayoutX(0);
            tile.setLayoutY(fragment.y);
            tile.setPrefWidth(contentWidth);
            tile.setMinWidth(contentWidth);
            tile.setMaxWidth(contentWidth);
            tile.setPrefHeight(fragment.height);
            tile.setMinHeight(fragment.height);
            tile.setMaxHeight(fragment.height);
            tile.setOnMousePressed(tile::mousePressedListener);
            tile.setOnMouseDragged(tile::mouseDraggedListener);
            contentArea.getChildren().add(tile);
        }
    }

    private ParagraphTile createTile(Paragraph paragraph, int start, int end) {
        List<Node> fragments = new ArrayList<>();
        List<Integer> positions = new ArrayList<>();
        if (paragraph.getDecoration().hasTableDecoration()) {
            RichListCell.collectTableFragments(skin, paragraph, fragments, positions, this::buildImage);
            fragments = RichListCell.overlayFragments(skin, fragments, paragraph.getStart());
        } else {
            collectFragments(paragraph, start, end, fragments, positions);
        }
        ParagraphTile tile = new ParagraphTile(skin);
        tile.observeModelWhileInScene();
        tile.setParagraphFragment(paragraph, fragments, positions, List.of(),
                start, end, start <= paragraph.getStart(), end >= paragraph.getEnd());
        return tile;
    }

    ParagraphTile tableTile(Paragraph paragraph) {
        if (paragraph == null || !paragraph.getDecoration().hasTableDecoration()) return null;
        return tileAt(paragraph.getStart());
    }

    ParagraphTile tileAt(int position) {
        if (pageLayout.isEmpty()) return null;
        PageView page = renderedPages.get(pageIndexAtCaret(position));
        if (page == null) return null;
        for (Node node : page.getContentArea().getChildren()) {
            if (node instanceof ParagraphTile tile && tile.containsPosition(position)) return tile;
        }
        return null;
    }

    /**
     * Collects the rendered nodes for {@code paragraph} limited to the document range
     * {@code [startOffset, endOffset)}.
     */
    private void collectFragments(Paragraph paragraph, int startOffset, int endOffset,
                                  List<Node> fragments, List<Integer> positions) {
        AtomicInteger pos = new AtomicInteger(paragraph.getStart());
        viewModel.walkFragments((unit, dec) -> {
            int fStart = pos.get();
            int fEnd = fStart + unit.length();
            if (fEnd <= startOffset || fStart >= endOffset) {
                pos.addAndGet(unit.length());
                return;
            }
            if (dec instanceof TextDecoration && !unit.isEmpty()) {
                String text = unitText(unit);
                if (text != null && !text.isEmpty()) {
                    int clippedStart = Math.max(startOffset, fStart);
                    int clippedEnd = Math.min(endOffset, fEnd);
                    int textStart = Math.min(clippedStart - fStart, text.length());
                    int textEnd = Math.min(clippedEnd - fStart, text.length());
                    if (textEnd > textStart) {
                        fragments.add(buildText(text.substring(textStart, textEnd), (TextDecoration) dec));
                        positions.add(clippedStart);
                        positions.add(clippedEnd);
                    }
                }
            } else if (dec instanceof ImageDecoration) {
                fragments.add(buildImage((ImageDecoration) dec));
                positions.add(fStart);
                positions.add(fEnd);
            }
            pos.addAndGet(unit.length());
        }, paragraph.getStart(), paragraph.getEnd());
    }

    private String unitText(com.gluonhq.richtextarea.model.Unit unit) {
        if (unit instanceof com.gluonhq.richtextarea.model.TextUnit) {
            return ((com.gluonhq.richtextarea.model.TextUnit) unit).getText().replace("\n", "");
        } else if (unit instanceof com.gluonhq.richtextarea.model.BlockUnit) {
            return ((com.gluonhq.richtextarea.model.BlockUnit) unit).getBlock().getContent();
        }
        return null;
    }

    private Text buildText(String content, TextDecoration decoration) {
        Text text = new Text(content);
        try {
            text.setFill(Color.web(decoration.getForeground()));
        } catch (Exception e) {
            text.setFill(Color.BLACK);
        }
        text.setStrikethrough(decoration.isStrikethrough());
        text.setUnderline(decoration.isUnderline());
        Font font = skin.fontFor(decoration);
        text.setFont(font);
        return text;
    }

    private javafx.scene.image.ImageView buildImage(com.gluonhq.richtextarea.model.ImageDecoration imageDecoration) {
        javafx.scene.image.Image image = skin.loadImage(imageDecoration.getUrl());
        javafx.scene.image.ImageView imageView = new javafx.scene.image.ImageView(image);
        double contentWidth = skin.textFlowPrefWidthProperty.get();
        if (imageDecoration.getWidth() > -1 && imageDecoration.getHeight() > -1) {
            imageView.setFitWidth(imageDecoration.getWidth() * getZoom());
            imageView.setFitHeight(imageDecoration.getHeight() * getZoom());
        } else {
            double width = Math.min(image.getWidth(), contentWidth - 10);
            imageView.setFitWidth(width);
            imageView.setPreserveRatio(true);
        }
        return imageView;
    }

    private void clearPages() {
        documentCanvas.getChildren().clear();
        renderedPages.clear();
        pageLayout = List.of();
    }

    private void setTotalPages(int totalPages) {
        totalPagesProperty.set(totalPages);
    }

    private double pageStride() {
        return (getPageFormat().getHeight() + getPageGap()) * getZoom();
    }

    private double maxScroll() {
        return Math.max(0, documentCanvas.getHeight() - scrollPane.getViewportBounds().getHeight());
    }

    private double scrollOffset() {
        double range = scrollPane.getVmax() - scrollPane.getVmin();
        return range <= 0 ? 0 : (scrollPane.getVvalue() - scrollPane.getVmin()) / range * maxScroll();
    }

    private void positionPage(PageView page, int index) {
        double width = getPageFormat().getWidth() * getZoom();
        double height = getPageFormat().getHeight() * getZoom();
        page.resizeRelocate((documentCanvas.getWidth() - width) / 2, index * pageStride(), width, height);
    }

    private void repositionPages() {
        repositionPages(null);
    }

    /** Updates only the viewport and its overscan. The canvas retains the exact full height. */
    private void repositionPages(List<List<PageFragment>> previousLayout) {
        if (updatingViewport) return;
        updatingViewport = true;
        try {
            Bounds viewport = scrollPane.getViewportBounds();
            double width = viewport.getWidth();
            double height = viewport.getHeight();
            if (!pageLayout.isEmpty()) {
                width = Math.max(width, getPageFormat().getWidth() * getZoom());
                height = Math.max(height, pageLayout.size() * pageStride());
            }
            if (documentCanvas.getWidth() != width || documentCanvas.getHeight() != height) {
                documentCanvas.setMinSize(width, height);
                documentCanvas.setPrefSize(width, height);
                documentCanvas.resize(width, height);
                scrollPane.requestLayout();
            }
            if (pageLayout.isEmpty()) return;
            double offset = scrollOffset();
            double stride = pageStride();
            int first = Math.max(0, (int) (offset / stride) - PAGE_OVERSCAN);
            int last = Math.min(pageLayout.size() - 1,
                    (int) ((offset + viewport.getHeight()) / stride) + PAGE_OVERSCAN);
            var iterator = renderedPages.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (entry.getKey() < first || entry.getKey() > last) {
                    documentCanvas.getChildren().remove(entry.getValue());
                    iterator.remove();
                }
            }
            for (int index = first; index <= last; index++) {
                PageView page = renderedPages.get(index);
                if (page == null) {
                    page = createPage(index);
                    renderedPages.put(index, page);
                    documentCanvas.getChildren().add(page);
                } else if (previousLayout != null) {
                    boolean changed = index >= previousLayout.size() || previousLayout.get(index) != pageLayout.get(index);
                    updatePage(page, index, changed);
                }
                positionPage(page, index);
            }
        } finally {
            updatingViewport = false;
        }
    }

    private void scheduleCaretScroll() {
        if (caretScrollPending) return;
        caretScrollPending = true;
        Platform.runLater(() -> {
            caretScrollPending = false;
            scrollCaretIntoView();
        });
    }

    private int pageIndexAtCaret(int position) {
        int low = 0;
        int high = pageLayout.size() - 1;
        while (low < high) {
            int middle = (low + high) >>> 1;
            List<PageFragment> fragments = pageLayout.get(middle);
            if (!fragments.isEmpty() && fragments.getLast().end <= position) low = middle + 1;
            else high = middle;
        }
        return low;
    }

    private void scrollCaretIntoView() {
        if (viewModel == null || pageLayout.isEmpty() || getScene() == null || isPaginating()) return;
        int caret = viewModel.getCaretPosition();
        double viewportHeight = scrollPane.getViewportBounds().getHeight();
        if (caret < 0 || viewportHeight <= 0 || maxScroll() <= 0) return;

        int index = pageIndexAtCaret(caret);
        PageView page = renderedPages.get(index);
        if (page == null) {
            scrollTo(index * pageStride());
            page = renderedPages.get(index);
            if (page == null) return;
            page.applyCss();
            page.layout();
        }
        for (Node node : page.getContentArea().getChildren()) {
            if (!(node instanceof ParagraphTile tile)) continue;
            Bounds bounds = tile.getCaretBounds(documentCanvas, caret);
            if (bounds == null) continue;
            double margin = 24 * getZoom();
            double offset = scrollOffset();
            if (bounds.getMinY() < offset + margin) scrollTo(bounds.getMinY() - margin);
            else if (bounds.getMaxY() > offset + viewportHeight - margin) {
                scrollTo(bounds.getMaxY() - viewportHeight + margin);
            }
            return;
        }
    }

    private void scrollTo(double offset) {
        double max = maxScroll();
        if (max <= 0) return;
        double normalized = Math.max(0, Math.min(1, offset / max));
        scrollPane.setVvalue(scrollPane.getVmin()
                + normalized * (scrollPane.getVmax() - scrollPane.getVmin()));
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        double w = getWidth();
        double h = getHeight();
        backgroundRect.setWidth(w);
        backgroundRect.setHeight(h);
        scrollPane.resize(w, h);
        scrollPane.setLayoutX(0);
        scrollPane.setLayoutY(0);
        repositionPages();
    }

    // ------------------------------------------------------------------ hit testing

    /**
     * Returns the page that contains the given point (in document canvas coordinates),
     * or {@code null} if the point falls in a gap or outside all pages.
     */
    public PageView getPageAtPoint(Point2D point) {
        int index = pageIndexAtPoint(point);
        if (index < 0) return null;
        PageView page = renderedPages.get(index);
        if (page != null) return page;
        page = createPage(index);
        positionPage(page, index);
        page.applyCss();
        page.layout();
        return page;
    }

    private int pageIndexAtPoint(Point2D point) {
        if (pageLayout.isEmpty() || point.getY() < 0) return -1;
        double stride = pageStride();
        int index = (int) (point.getY() / stride);
        double width = getPageFormat().getWidth() * getZoom();
        double left = (documentCanvas.getWidth() - width) / 2;
        return index < pageLayout.size() && point.getX() >= left && point.getX() <= left + width
                && point.getY() - stride * index <= getPageFormat().getHeight() * getZoom() ? index : -1;
    }

    /**
     * Converts a point in document canvas coordinates to the document position (caret
     * index) at that location, by hit testing the corresponding paragraph tile.
     *
     * @return the document position, or -1 if the point is not over any text
     */
    public int hitTest(Point2D point) {
        if (getScene() == null) return -1;
        PageView page = getPageAtPoint(point);
        if (page == null) return -1;
        boolean temporary = page.getParent() == null;
        if (temporary) documentCanvas.getChildren().add(page);
        try {
            if (temporary) {
                page.applyCss();
                page.layout();
            }
            Point2D screenPt = documentCanvas.localToScreen(point);
            if (screenPt == null) return -1;
            Pane contentArea = page.getContentArea();
            Point2D contentLocal = contentArea.screenToLocal(screenPt);
            if (contentLocal == null) return -1;
            for (Node child : contentArea.getChildren()) {
                if (child instanceof ParagraphTile tile && child.getBoundsInParent().contains(contentLocal)) {
                    return hitTestTile(tile, point);
                }
            }
            return -1;
        } finally {
            if (temporary) documentCanvas.getChildren().remove(page);
        }
    }

    private int hitTestTile(ParagraphTile tile, Point2D canvasPoint) {
        // The tile's layers perform hit testing on their text flows. Ask the tile to
        // resolve the caret position for the given screen point.
        Point2D screenPt = documentCanvas.localToScreen(canvasPoint);
        MouseEvent synthetic = new MouseEvent(tile, tile, MouseEvent.MOUSE_PRESSED,
                screenPt.getX(), screenPt.getY(),
                screenPt.getX(), screenPt.getY(),
                javafx.scene.input.MouseButton.PRIMARY, 1,
                false, false, false, false,
                true, false, false,
                false, false, false, null);
        // The tile listener sets the caret in the shared view model; we read it back.
        int before = viewModel.getCaretPosition();
        tile.mousePressedListener(synthetic);
        int after = viewModel.getCaretPosition();
        if (after != before) {
            return after;
        }
        // Fallback: map to the start of the tile's range if caret did not move.
        return tileRangeStart(tile);
    }

    private int tileRangeStart(ParagraphTile tile) {
        return -1;
    }

    // ------------------------------------------------------------------ inner classes

    /**
     * A fragment of a paragraph rendered on a single page.
     */
    private static final class PageFragment {
        final Paragraph paragraph;
        final int start;
        final int end;
        final double y;      // un-scaled top offset within the page content area
        final double height; // un-scaled height

        PageFragment(Paragraph paragraph, int start, int end, double y, double height) {
            this.paragraph = paragraph;
            this.start = start;
            this.end = end;
            this.y = y;
            this.height = height;
        }
    }

    /**
     * A single rendered line of a paragraph, with the document offset range it covers.
     */
    private static final class Line {
        final int start;
        final int end;
        final double height;

        Line(int start, int end, double height) {
            this.start = start;
            this.end = end;
            this.height = height;
        }
    }

    /**
     * A rendered fragment node together with its document start offset.
     */
    private static final class FragmentInfo {
        final Node node;
        final int start;
        final int end;

        FragmentInfo(Node node, int start, int end) {
            this.node = node;
            this.start = start;
            this.end = end;
        }
    }
}
