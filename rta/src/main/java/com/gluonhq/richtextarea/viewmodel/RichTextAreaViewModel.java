/*
 * Copyright (c) 2022, 2024, Gluon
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

import com.gluonhq.richtextarea.Direction;
import com.gluonhq.richtextarea.Selection;
import com.gluonhq.richtextarea.Tools;
import com.gluonhq.richtextarea.model.Decoration;
import com.gluonhq.richtextarea.model.Document;
import com.gluonhq.richtextarea.model.ImageDecoration;
import com.gluonhq.richtextarea.model.Paragraph;
import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TextBuffer;
import com.gluonhq.richtextarea.model.TextDecoration;
import com.gluonhq.richtextarea.model.Unit;
import com.gluonhq.richtextarea.model.UnitBuffer;
import com.gluonhq.richtextarea.undo.CommandManager;
import com.gluonhq.richtextarea.viewmodel.ReplaceAndDecorateTableCmd.Edit;
import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.property.ReadOnlyIntegerProperty;
import javafx.beans.property.ReadOnlyIntegerWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.ModifiableObservableListBase;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.image.Image;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static com.gluonhq.richtextarea.RichTextArea.RTA_DATA_FORMAT;

public class RichTextAreaViewModel {

    public static final Logger LOGGER = Logger.getLogger(RichTextAreaViewModel.class.getName());

    public enum Remove { LETTER, WORD, LINE }

    private final CommandManager<RichTextAreaViewModel> commandManager = new CommandManager<>(this, this::updateProperties);
    private BreakIterator wordIterator;
    private int undoStackSizeWhenSaved = 0;

    /** Publishes one coherent paragraph change rather than one event per shifted paragraph. */
    private static final class ParagraphList extends ModifiableObservableListBase<Paragraph> {
        private final java.util.ArrayList<Paragraph> values = new java.util.ArrayList<>();
        @Override public Paragraph get(int index) { return values.get(index); }
        @Override public int size() { return values.size(); }
        @Override protected void doAdd(int index, Paragraph paragraph) { values.add(index, paragraph); }
        @Override protected Paragraph doSet(int index, Paragraph paragraph) { return values.set(index, paragraph); }
        @Override protected Paragraph doRemove(int index) { return values.remove(index); }
        private void beginUpdate() { beginChange(); }
        private void updated(int index) { nextUpdate(index); }
        private void endUpdate() { endChange(); }

        private void updatedRange(int from, int to) {
            fireChange(new ListChangeListener.Change<>(this) {
                private boolean read;
                @Override public boolean next() {
                    if (read) return false;
                    read = true;
                    return true;
                }
                @Override public void reset() { read = false; }
                @Override public int getFrom() { return from; }
                @Override public int getTo() { return to; }
                @Override public boolean wasUpdated() { return true; }
                @Override public List<Paragraph> getRemoved() { return List.of(); }
                @Override protected int[] getPermutation() { return EMPTY_PERMUTATION; }
            });
        }

        private static final int[] EMPTY_PERMUTATION = new int[0];
    }
    private final ParagraphList paragraphList = new ParagraphList();
    Paragraph lastParagraph;
    private final BiFunction<Double, Boolean, Integer> getNextRowPosition;
    private final Function<Boolean, Integer> getNextTableCellPosition;

    /// PROPERTIES ///////////////////////////////////////////////////////////////

    private final ObjectProperty<com.gluonhq.richtextarea.model.PageFormat> pageFormat =
            new SimpleObjectProperty<>(com.gluonhq.richtextarea.model.PageFormat.builder().build());
    private final ObjectProperty<java.util.List<com.gluonhq.richtextarea.model.HeaderFooter>> headersFooters = new SimpleObjectProperty<>(java.util.List.of());
    private final ObjectProperty<com.gluonhq.richtextarea.model.DocumentAttributes> documentAttributes =
            new SimpleObjectProperty<>(com.gluonhq.richtextarea.model.DocumentAttributes.EMPTY);
    public ObjectProperty<com.gluonhq.richtextarea.model.PageFormat> pageFormatProperty() { return pageFormat; }
    public ObjectProperty<java.util.List<com.gluonhq.richtextarea.model.HeaderFooter>> headersFootersProperty() { return headersFooters; }
    public ObjectProperty<com.gluonhq.richtextarea.model.DocumentAttributes> documentAttributesProperty() { return documentAttributes; }

    // Keep length observers attached across document changes, including cached actions.
    private final ReadOnlyIntegerWrapper textLengthProperty = new ReadOnlyIntegerWrapper(this, "textLength");

    // textBufferProperty
    private final ObjectProperty<TextBuffer> textBufferProperty = new SimpleObjectProperty<>(this, "textBuffer") {
        @Override
        protected void invalidated() {
            textLengthProperty.unbind();
            TextBuffer buffer = get();
            if (buffer == null) {
                textLengthProperty.set(0);
            } else {
                textLengthProperty.bind(buffer.textLengthProperty());
            }
            // invalidate undo/redo stack
            commandManager.clearStacks();
            undoStackSizeWhenSaved = 0;
            undoStackSizeProperty.set(0);
            redoStackSizeProperty.set(0);
        }
    };
    public final ObjectProperty<TextBuffer> textBufferProperty() {
        return textBufferProperty;
    }
    public final TextBuffer getTextBuffer() {
        TextBuffer textBuffer = textBufferProperty.get();
        if (textBuffer == null) {
            throw new RuntimeException("Fatal error: TextBuffer was null");
        }
        return textBuffer;
    }
    public final void setTextBuffer(TextBuffer value) {
        textBufferProperty.set(value);
    }

    // caretPositionProperty
    private final IntegerProperty caretPositionProperty = new SimpleIntegerProperty(this, "caretPosition", -1) {
        @Override
        protected void invalidated() {
            if (!hasSelection()) {
                Decoration decorationAtCaret = getTextBuffer().getDecorationAtCaret(get());
                if (decorationAtCaret instanceof TextDecoration) {
                    setDecorationAtCaret(decorationAtCaret);
                }
                getParagraphWithCaret().ifPresent(p -> setDecorationAtParagraph(p.getDecoration()));
            }
        }
    };
    public final IntegerProperty caretPositionProperty() {
        return caretPositionProperty;
    }
    public final int getCaretPosition() {
        return caretPositionProperty.get();
    }
    public final void setCaretPosition(int value) {
        caretPositionProperty.set(value);
    }

    // selectionProperty
    private final ObjectProperty<Selection> selectionProperty = new SimpleObjectProperty<>(this, "selection", Selection.UNDEFINED) {
        @Override
        public void set(Selection value) {
            Selection selection = Selection.UNDEFINED;
            if (value != null) {
                selection = value.getEnd() >= getTextLength()?
                    new Selection(value.getStart(), getTextLength()): value;
            }
            super.set(selection);
        }

        @Override
        protected void invalidated() {
            if (!get().isDefined()) {
                setDecorationAtCaret(getTextBuffer().getDecorationAtCaret(getCaretPosition()));
            }
        }
    };
    public final ObjectProperty<Selection> selectionProperty() {
        return selectionProperty;
    }
    public final Selection getSelection() {
        return selectionProperty.get();
    }
    public final void setSelection(Selection value) {
        selectionProperty.set(value);
    }

    // textLengthProperty
    public final ReadOnlyIntegerProperty textLengthProperty() {
        return textLengthProperty.getReadOnlyProperty();
    }
    public final int getTextLength() {
       return getTextBuffer().getTextLength();
    }

    // undoStackSizeProperty
    private final ReadOnlyIntegerWrapper undoStackSizeProperty = new ReadOnlyIntegerWrapper(this, "undoStackSize") {
        @Override
        protected void invalidated() {
            if (isAutoSave()) {
                save();
            } else {
                savedProperty.set(get() == undoStackSizeWhenSaved);
            }
        }
    };
    public final ReadOnlyIntegerProperty undoStackSizeProperty() {
       return undoStackSizeProperty.getReadOnlyProperty();
    }
    public final int getUndoStackSize() {
       return undoStackSizeProperty.get();
    }

    // redoStackSizeProperty
    private final ReadOnlyIntegerWrapper redoStackSizeProperty = new ReadOnlyIntegerWrapper(this, "redoStackSize");
    public final ReadOnlyIntegerProperty redoStackSizeProperty() {
       return redoStackSizeProperty.getReadOnlyProperty();
    }
    public final int getRedoStackSize() {
       return redoStackSizeProperty.get();
    }

    // editableProperty
    private final BooleanProperty editableProperty = new SimpleBooleanProperty(this, "editable");
    final BooleanProperty editableProperty() {
       return editableProperty;
    }
    final boolean isEditable() {
       return editableProperty.get();
    }
    public final void setEditable(boolean value) {
        editableProperty.set(value);
    }

    // tableAllowedProperty
    private final BooleanProperty tableAllowedProperty = new SimpleBooleanProperty(this, "tableAllowed", true);
    public final BooleanProperty tableAllowedProperty() {
       return tableAllowedProperty;
    }
    public final boolean isTableAllowed() {
       return tableAllowedProperty.get();
    }
    public final void setTableAllowed(boolean value) {
        tableAllowedProperty.set(value);
    }

    // decorationAtCaretProperty
    private final ObjectProperty<Decoration> decorationAtCaretProperty = new SimpleObjectProperty<>(this, "decorationAtCaret") {
        @Override
        protected void invalidated() {
            if (get() instanceof TextDecoration && !getSelection().isDefined()) {
                getTextBuffer().setDecorationAtCaret((TextDecoration) get());
            }
        }
    };
    public final ObjectProperty<Decoration> decorationAtCaretProperty() {
       return decorationAtCaretProperty;
    }
    public final Decoration getDecorationAtCaret() {
       return decorationAtCaretProperty.get();
    }
    public final void setDecorationAtCaret(Decoration value) {
        decorationAtCaretProperty.set(value);
    }

    // decorationAtParagraphProperty
    private final ObjectProperty<ParagraphDecoration> decorationAtParagraphProperty = new SimpleObjectProperty<>(this, "decorationAtParagraph") {
        @Override
        protected void invalidated() {
        }
    };
    public final ObjectProperty<ParagraphDecoration> decorationAtParagraphProperty() {
        return decorationAtParagraphProperty;
    }
    public final ParagraphDecoration getDecorationAtParagraph() {
        return decorationAtParagraphProperty.get();
    }
    public final void setDecorationAtParagraph(ParagraphDecoration value) {
        decorationAtParagraphProperty.set(value);
    }

    // documentProperty
    private final ObjectProperty<Document> documentProperty = new SimpleObjectProperty<>(this, "document") {
        @Override
        protected void invalidated() {
            Document document = get();
            if (document != null) {
                updateParagraphList();
                // update decorationAtParagraph once the paragraph list is ready
                getParagraphWithCaret().ifPresent(p -> setDecorationAtParagraph(p.getDecoration()));
            } else {
                paragraphList.clear();
            }
        }
    };
    public final ObjectProperty<Document> documentProperty() {
       return documentProperty;
    }
    public final Document getDocument() {
       return documentProperty.get();
    }
    public final void setDocument(Document value) {
        documentProperty.set(value);
    }

    // autoSaveProperty
    private final BooleanProperty autoSaveProperty = new SimpleBooleanProperty(this, "autoSave");
    public final BooleanProperty autoSaveProperty() {
       return autoSaveProperty;
    }
    public final boolean isAutoSave() {
       return autoSaveProperty.get();
    }
    public final void setAutoSave(boolean value) {
        autoSaveProperty.set(value);
    }

    // savedProperty
    final ReadOnlyBooleanWrapper savedProperty = new ReadOnlyBooleanWrapper(this, "saved", true);
    public final ReadOnlyBooleanProperty savedProperty() {
       return savedProperty.getReadOnlyProperty();
    }
    public final boolean isSaved() {
       return savedProperty.get();
    }

    // attachedProperty
    private final ReadOnlyBooleanWrapper attachedProperty = new ReadOnlyBooleanWrapper(this, "attached", true);
    public final ReadOnlyBooleanProperty attachedProperty() {
       return attachedProperty.getReadOnlyProperty();
    }

    final void attach() {
        attachedProperty.set(true);
    }

    final void detach() {
        attachedProperty.set(false);
    }

    public RichTextAreaViewModel(BiFunction<Double, Boolean, Integer> getNextRowPosition, Function<Boolean, Integer> getNextTableCellPosition) {
        this.getNextRowPosition = Objects.requireNonNull(getNextRowPosition);
        this.getNextTableCellPosition = Objects.requireNonNull(getNextTableCellPosition);
    }

    public ObservableList<Paragraph> getParagraphList() {
        return paragraphList;
    }

    public boolean isEmptyParagraph(Paragraph paragraph) {
        if (paragraph == null || paragraph.getEnd() - paragraph.getStart() < 1) {
            return true;
        }
        return (paragraph.getEnd() - paragraph.getStart() == 1 &&
                "\n".equals(getTextBuffer().getText(paragraph.getStart(), paragraph.getEnd())));
    }

    public final void addChangeListener(Consumer<TextBuffer.Event> listener) {
        this.getTextBuffer().addChangeListener(listener);
    }

    public final void removeChangeListener(Consumer<TextBuffer.Event> listener) {
        this.getTextBuffer().removeChangeListener(listener);
    }

    CommandManager<RichTextAreaViewModel> getCommandManager() {
        return commandManager;
    }

    void moveCaretPosition(final int charCount) {
        int pos = getCaretPosition() + charCount;
        if (pos >= 0 && pos <= getTextLength()) {
            setCaretPosition(pos);
        }
    }

    boolean hasSelection() {
        return getSelection().isDefined();
    }

    public void clearSelection() {
        setSelection(Selection.UNDEFINED);
    }

    /**
     * Inserts new text into the document at current caret position
     * Smart enough to distinguish between append and insert operations
     * @param text text to insert
     */
    void insert(String text) {
        removeSelection();
        int caretPosition = getCaretPosition();
        if (caretPosition >= getTextLength()) {
            getTextBuffer().append(text);
            // text (with 0+ LF) appended to last paragraph or as new paragraphs
        } else {
            getTextBuffer().insert(text, caretPosition);
            // text (with 0+ LF) inserted to some paragraph or as new paragraphs
        }
        moveCaretPosition(UnitBuffer.convertTextToUnits(text).getInternalText().length());
    }

    void remove(int caretOffset, int length) {
        if (!removeSelection()) {
            int position = getCaretPosition() + caretOffset;
            if (position >= 0 && position <= getTextLength()) {
                getTextBuffer().delete(position, length);
                setCaretPosition(position);
            }
        }
    }

    void decorate(Decoration decoration) {
        if (decoration instanceof TextDecoration) {
            if (getSelection().isDefined()) {
                Selection selection = getSelection();
                clearSelection();
                int caretPosition = getCaretPosition();
                setCaretPosition(-1);
                getTextBuffer().decorate(selection.getStart(), selection.getEnd(), decoration);
                setCaretPosition(caretPosition);
                setSelection(selection);
            }
        } else if (decoration instanceof ImageDecoration) {
            int caretPosition = getCaretPosition();
            setCaretPosition(-1);
            getTextBuffer().decorate(caretPosition, 1, decoration);
            setCaretPosition(caretPosition + 1);
        } else if (decoration instanceof ParagraphDecoration) {
            if (getSelection().isDefined()) {
                // check all possible paragraphs within selection
                List<Paragraph> paragraphsWithSelection = getParagraphsWithSelection();
                if (!paragraphsWithSelection.isEmpty()) {
                    Selection selection = getSelection();
                    int caretPosition = getCaretPosition();
                    int start = paragraphsWithSelection.get(0).getStart();
                    int end = paragraphsWithSelection.get(paragraphsWithSelection.size() - 1).getEnd();
                    setCaretPosition(-1);
                    clearSelection();
                    getTextBuffer().decorate(start, end, decoration);
                    setCaretPosition(caretPosition);
                    setSelection(selection);
                }
            } else {
                // only paragraph where caret is
                int caretPosition = getCaretPosition();
                Paragraph paragraph = getParagraphWithCaret().orElseThrow(() -> new IllegalArgumentException("No paragraph available"));
                setCaretPosition(-1);
                getTextBuffer().decorate(paragraph.getStart(), paragraph.getEnd(), decoration);
                setCaretPosition(caretPosition);
            }
        }
    }

    /**
     * Deletes selection if exists and sets caret to the start position of the deleted selection
     */
    private boolean removeSelection() {
        if (hasSelection()) {
            Selection selection = getSelection();
            // The character preceding a selected cell is a structural separator
            // and may have the style of a different cell.
            Decoration style = inTable(selection.getStart())
                    ? getTextBuffer().getDecorationAtCaret(selection.getStart() + 1) : null;
            getTextBuffer().delete(selection.getStart(), selection.getLength());
            clearSelection();
            setCaretPosition(selection.getStart());
            if (style instanceof TextDecoration) setDecorationAtCaret(style);
            return true;
        }
        return false;
    }

    void clipboardCopy(final boolean cutText) {
        Selection selection = getSelection();
        if (selection.isDefined()) {
            Document currentDocument = getCurrentDocument(selection);
            final ClipboardContent content = new ClipboardContent();
            String text = currentDocument.getText();
            if (Tools.isURL(text)) {
                content.putUrl(text);
            } else {
                content.put(RTA_DATA_FORMAT, currentDocument);
            }
            content.putString(text.replaceAll(TextBuffer.ZERO_WIDTH_NO_BREAK_SPACE_TEXT, ""));
            if (cutText) {
                removeText(0, Remove.LETTER);
            }
            Clipboard.getSystemClipboard().setContent(content);
        }
    }

    boolean clipboardHasImage() {
        return Clipboard.getSystemClipboard().hasImage();
    }

    boolean clipboardHasString() {
        return Clipboard.getSystemClipboard().hasString();
    }

    boolean clipboardHasDocument() {
        return Clipboard.getSystemClipboard().hasContent(RTA_DATA_FORMAT);
    }

    boolean clipboardHasUrl() {
        return Clipboard.getSystemClipboard().hasUrl();
    }

    private java.util.function.Supplier<java.util.function.Function<String,java.util.concurrent.CompletionStage<String>>> pasteTransform;
    public void setPasteTransform(java.util.function.Supplier<java.util.function.Function<String,java.util.concurrent.CompletionStage<String>>> transform) { pasteTransform = transform; }
    /** Applies a mediated textual paste/drop only while the original editor context remains current. */
    public void pasteText(String text) { mediatePaste(text, () -> editText(null, text)); }
    /** Mediates native rich paste and image drops as well as plain text, preserving rich data when unchanged. */
    public void mediatePaste(String text, Runnable unchanged) {
        var transform = pasteTransform == null ? null : pasteTransform.get();
        if (transform == null) { unchanged.run(); return; }
        var buffer = getTextBuffer(); long version = buffer.getRevision(); int caret = getCaretPosition(); Selection selected = getSelection();
        try { transform.apply(text).whenComplete((value, failure) -> Platform.runLater(() -> {
            if (failure != null || value == null || !isEditable() || getTextBuffer() != buffer || buffer.getRevision() != version
                    || getCaretPosition() != caret || !Objects.equals(selected, getSelection())) return;
            if (value.equals(text)) unchanged.run(); else editText(null, value);
        })); } catch (RuntimeException rejected) { /* A host veto leaves clipboard and document unchanged. */ }
    }
    private boolean inTable(int position) {
        int index = getParagraphIndexAt(position);
        return index >= 0 && paragraphList.get(index).getDecoration().hasTableDecoration();
    }

    private static String cellText(String text) {
        return text.replace("\r\n", " ").replace('\r', ' ').replace('\n', ' ')
                .replace(TextBuffer.ZERO_WIDTH_TABLE_SEPARATOR, ' ');
    }

    void editText(Selection range, String text) {
        if (!isEditable()) return;
        Selection target = range == null ? getSelection() : range;
        int position = target.isDefined() ? target.getStart() : getCaretPosition();
        String content = inTable(position) ? cellText(text) : text;
        if (target.isDefined() && editAcrossCells(target, content)) return;
        if (target.isDefined()) {
            if (range != null) commandManager.execute(new SelectAndReplaceCmd(target, content));
            else if (content.isEmpty()) commandManager.execute(new RemoveTextCmd(0));
            else commandManager.execute(new ReplaceCmd(content));
        } else if (!content.isEmpty()) {
            commandManager.execute(new InsertCmd(content));
        }
    }

    void pasteDocument(Document document) {
        String text = document.getText();
        if (text.isEmpty()) return;
        int position = hasSelection() ? getSelection().getStart() : getCaretPosition();
        if (inTable(position) && !cellText(text).equals(text)) {
            editText(null, text);
        } else if (!editAcrossCells(getSelection(), text)) {
            commandManager.execute(new PasteDocumentCmd(document));
        }
    }

    // A linear text selection can include structural characters that are not
    // editable cell contents. Split only such selections, using internal offsets
    // even when an emoji occupies multiple characters in the exported text.
    private boolean editAcrossCells(Selection range, String replacement) {
        if (!range.isDefined()) return false;
        int start = range.getStart();
        int end = range.getEnd();
        int first = getParagraphIndexAt(start);
        int last = getParagraphIndexAt(end - 1);
        if (first < 0 || last < first) return false;
        if (first == last && !inTable(start) && !inTable(end)) {
            return false;
        }
        // Keep ordinary whole-document replacement, including complete tables.
        if (first != last && start == 0 && end == getTextLength()) return false;
        List<Edit> edits = new ArrayList<>();
        int run = start;
        for (int i = first; i <= last; i++) {
            Paragraph p = paragraphList.get(i);
            int from = Math.max(start, p.getStart());
            int to = Math.min(end, p.getEnd());
            if (p.getDecoration().hasTableDecoration()) {
                StringBuilder units = new StringBuilder(to - from);
                walkFragments((unit, style) -> units.append(unit.getInternalText()), from, to);
                for (int j = 0; j < units.length(); j++) {
                    char c = units.charAt(j);
                    if (c == TextBuffer.ZERO_WIDTH_TABLE_SEPARATOR || c == '\n') {
                        if (run < from + j) edits.add(Edit.delete(run, from + j));
                        run = from + j + 1;
                    }
                }
            } else if (to == p.getEnd() && inTable(to)) {
                if (run < to - 1) edits.add(Edit.delete(run, to - 1));
                run = to;
            }
        }
        if (run == start) return false;
        if (run < end) edits.add(Edit.delete(run, end));
        if (!replacement.isEmpty()) edits.addFirst(Edit.insert(start, replacement));
        if (!edits.isEmpty()) {
            int caret = start + UnitBuffer.convertTextToUnits(replacement).length();
            commandManager.execute(new ReplaceAndDecorateTableCmd(edits, caret, null));
        }
        return true;
    }

    void clipboardPaste() {
        if (clipboardHasDocument()) {
            var document = (Document) Clipboard.getSystemClipboard().getContent(RTA_DATA_FORMAT);
            mediatePaste(document.getText(), () -> pasteDocument(document));
        } else if (clipboardHasImage()) {
            final Image image = Clipboard.getSystemClipboard().getImage();
            if (image != null) {
                String url = image.getUrl() != null ? image.getUrl() : Clipboard.getSystemClipboard().getUrl();
                if (url != null) {
                    mediatePaste(url, () -> commandManager.execute(new DecorateCmd(new ImageDecoration(url))));
                }
            }
        } else if (clipboardHasUrl()) {
            final String url = Clipboard.getSystemClipboard().getUrl();
            if (url != null) mediatePaste(url, () -> {
                if (!getSelection().isDefined()) {
                    int caret = getCaretPosition();
                    commandManager.execute(new InsertCmd(url));
                    setSelection(new Selection(caret, caret + url.length()));
                }
                commandManager.execute(new DecorateCmd(TextDecoration.builder().url(url).build()));
            });
        } else {
            String text = null;
            if (clipboardHasString()) {
                text = Clipboard.getSystemClipboard().getString();
            }
            if (text != null) {
                pasteText(text);
            }
        }
    }

    void moveCaret(Direction direction, boolean changeSelection, boolean wordSelection, boolean lineSelection, boolean paragraphSelection) {
        Selection prevSelection = getSelection();
        int prevCaretPosition = getCaretPosition();
        if (prevSelection.isDefined() && inTable(prevCaretPosition) && !changeSelection &&
                !wordSelection && !lineSelection && !paragraphSelection &&
                (direction == Direction.BACK || direction == Direction.FORWARD)) {
            clearSelection();
            setCaretPosition(direction == Direction.BACK ? prevSelection.getStart() : prevSelection.getEnd());
            return;
        }
        switch (direction) {
            case FORWARD:
                if (wordSelection) {
                    nextWord(c -> c != ' ' && c != '\t' && c != TextBuffer.ZERO_WIDTH_TABLE_SEPARATOR);
                } else if (lineSelection) {
                    lineEnd();
                } else if (paragraphSelection) {
                    paragraphEnd();
                } else {
                    moveCaretPosition(1);
                }
                break;
            case BACK:
                if (wordSelection) {
                    previousWord();
                } else if (lineSelection) {
                    lineStart();
                } else if (paragraphSelection) {
                    paragraphStart();
                } else {
                    moveCaretPosition(-1);
                }
                break;
            case DOWN:
            case UP:
                if (wordSelection) { //  Mac
                    if (direction == Direction.UP) {
                        paragraphStart();
                    } else {
                        paragraphEnd();
                    }
                } else if (lineSelection) { // home, end on Mac
                    setCaretPosition (direction == Direction.UP ? 0 : getTextLength());
                } else {
                    if (getParagraphWithCaret()
                            .map(p -> p.getDecoration().hasTableDecoration())
                            .orElse(false)) {
                        int charIndex = getNextTableCellPosition.apply(Direction.DOWN == direction);
                        if (charIndex >= 0) {
                            setCaretPosition(charIndex);
                        }
                    } else {
                        int rowCharIndex = getNextRowPosition.apply(-1d, Direction.DOWN == direction);
                        if (rowCharIndex >= 0) {
                            setCaretPosition(rowCharIndex);
                        }
                    }
                }
                break;
        }

        if (changeSelection) {
            int pos = prevSelection.isDefined()?
                    prevCaretPosition == prevSelection.getStart()? prevSelection.getEnd(): prevSelection.getStart():
                    prevCaretPosition;
            setSelection(new Selection(pos, getCaretPosition()));
        } else {
            clearSelection();
        }

    }

    public void resetCharacterIterator() {
        getTextBuffer().resetCharacterIterator();
        updateParagraphList();
        if (LOGGER.isLoggable(Level.FINE)) {
            LOGGER.log(Level.FINE, getTextBuffer().toString());
        }
    }

    public void walkFragments(BiConsumer<Unit, Decoration> onFragment, int start, int end) {
        getTextBuffer().walkFragments(onFragment, start, end);
    }

    void updateParagraphList() {
        updateParagraphList(0, Integer.MAX_VALUE);
    }

    /** Updates paragraph coordinates from the first range the buffer event can affect. */
    public void updateParagraphs(TextBuffer.Event event) {
        getTextBuffer().resetCharacterIterator();
        if (event instanceof TextBuffer.InsertEvent insert) {
            if (updateSingleParagraph(insert.getPosition(), insert.getText().length())) return;
            updateParagraphList(insert.getPosition(), Integer.MAX_VALUE);
        } else if (event instanceof TextBuffer.DeleteEvent delete) {
            if (updateSingleParagraph(delete.getPosition(), -delete.getLength())) return;
            updateParagraphList(delete.getPosition(), Integer.MAX_VALUE);
        } else if (event instanceof TextBuffer.DecorateEvent decorate) {
            updateParagraphList(decorate.getStart(), decorate.getEnd());
        } else {
            updateParagraphList();
        }
    }

    private boolean updateSingleParagraph(int position, int shift) {
        TextBuffer buffer = getTextBuffer();
        int count = paragraphList.size();
        if (count != buffer.getLineFeeds().size() + 1) return false;

        int changed = getParagraphIndexAt(position);
        if (changed < 0) return false;
        Paragraph paragraph = paragraphList.get(changed);
        updateParagraph(paragraph, paragraph.getStart(), paragraph.getEnd() + shift,
                buffer.getParagraphDecorationAtCaret(paragraph.getStart()));
        for (int index = changed + 1; index < count; index++) {
            Paragraph shifted = paragraphList.get(index);
            shifted.setStart(shifted.getStart() + shift);
            shifted.setEnd(shifted.getEnd() + shift);
        }
        if (lastParagraph != paragraph) {
            lastParagraph.setDecoration(buffer.getParagraphDecorationAtCaret(lastParagraph.getStart()));
        }
        paragraphList.updatedRange(changed, shift == 0 ? changed + 1 : count);
        return true;
    }

    private void updateParagraphList(int dirtyStart, int dirtyEnd) {
        List<Integer> lineFeeds = getTextBuffer().getLineFeeds();
        int total = lineFeeds.size() + 1;
        // The preceding paragraph can change at an insertion/deletion boundary.
        int first = Math.max(0, getParagraphIndexAt(Math.max(0, dirtyStart - 1)));
        int start = first == 0 ? 0 : lineFeeds.get(first - 1) + 1;
        paragraphList.beginUpdate();
        try {
            for (int index = first; index < total && start <= dirtyEnd; index++) {
                int end = index < lineFeeds.size() ? lineFeeds.get(index) + 1 : getTextLength();
                if (index < paragraphList.size()) {
                    Paragraph paragraph = paragraphList.get(index);
                    if (updateParagraph(paragraph, start, end, getTextBuffer().getParagraphDecorationAtCaret(start))) {
                        paragraphList.updated(index);
                    }
                } else {
                    paragraphList.add(getParagraphAt(start, end));
                }
                start = end;
            }
            if (paragraphList.size() > total) paragraphList.remove(total, paragraphList.size());
            lastParagraph = paragraphList.getLast();
        } finally {
            paragraphList.endUpdate();
        }
    }

    /** Returns the index of the last paragraph starting at or before the internal position. */
    public int getParagraphIndexAt(int position) {
        int low = 0;
        int high = paragraphList.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (paragraphList.get(middle).getStart() <= position) low = middle + 1;
            else high = middle;
        }
        return low - 1;
    }

    private boolean updateParagraph(Paragraph paragraph, int start, int end, ParagraphDecoration pd) {
        boolean dirty = false;
        if (paragraph.getStart() != start) {
            paragraph.setStart(start);
            dirty = true;
        }
        if (paragraph.getEnd() != end) {
            paragraph.setEnd(end);
            dirty = true;
        }
        if (!Objects.equals(pd, paragraph.getDecoration())) {
            paragraph.setDecoration(pd);
            dirty = true;
        }
        return dirty;
    }

    private Paragraph getParagraphAt(int start, int end) {
        ParagraphDecoration pd = getTextBuffer().getParagraphDecorationAtCaret(start);
        return new Paragraph(start, end, pd != null ? pd : ParagraphDecoration.builder().presets().build());
    }

    public int getCaretParagraphIndex() {
        int position = getCaretPosition();
        int index = getParagraphIndexAt(position);
        return index < 0 || position > lastParagraph.getEnd() ? -1 : index;
    }

    public Optional<Paragraph> getParagraphWithCaret() {
        int index = getCaretParagraphIndex();
        return index < 0 ? Optional.empty() : Optional.of(paragraphList.get(index));
    }

    private List<Paragraph> getParagraphsWithSelection() {
        Selection selection = getSelection();
        if (!selection.isDefined()) {
            return List.of();
        }
        return paragraphList.stream()
                .filter(p -> p.getStart() < selection.getEnd() && p.getEnd() > selection.getStart())
                .collect(Collectors.toList());
    }

    void undo() {
        this.getTextBuffer().undo();
    }

    void undoDecoration() {
        Selection selection = getSelection();
        clearSelection();
        int caretPosition = getCaretPosition();
        setCaretPosition(-1);
        undo();
        setCaretPosition(caretPosition);
        setSelection(selection);
    }

    public void selectCurrentWord() {
        if (getTextLength() <= 0) {
            return;
        }
        moveCaret(Direction.BACK, false, true, false, false);
        int prevCaretPosition = getCaretPosition();
        nextWord(c -> !Character.isLetterOrDigit(c));
        setSelection(new Selection(prevCaretPosition, getCaretPosition()));
    }

    public void selectCurrentParagraph() {
        if (getTextLength() <= 0) {
            return;
        }
        moveCaret(Direction.BACK, false, false, false, true);
        moveCaret(Direction.FORWARD, true, false, false, true);
    }

    void removeText(int offset, Remove mode) {
        if (hasSelection()) {
            if (!editAcrossCells(getSelection(), "")) commandManager.execute(new RemoveTextCmd(0));
            return;
        }
        int caret = getCaretPosition();
        int start = switch (mode) {
            case LETTER -> caret + offset;
            case WORD -> previousWordPosition();
            case LINE -> getNextRowPosition.apply(0d, null);
        };
        int end = mode == Remove.LETTER ? start + 1 : caret;
        if (start < 0 || start >= end || end > getTextLength()) return;
        if (mode == Remove.LETTER) {
            if (inTable(start) || inTable(end)) {
                String unit = getTextBuffer().getText(start, end);
                if (TextBuffer.ZERO_WIDTH_TEXT.equals(unit) || "\n".equals(unit)) return;
            }
        } else {
            // A word boundary may be in the preceding cell or paragraph.
            Paragraph p = getParagraphWithCaret().orElseThrow();
            if (p.getDecoration().hasTableDecoration()) {
                start = Math.max(start, p.getStart());
                StringBuilder units = new StringBuilder();
                walkFragments((unit, style) -> units.append(unit.getInternalText()), start, end);
                start += units.lastIndexOf(TextBuffer.ZERO_WIDTH_TEXT) + 1;
                if (start >= end) return;
            } else if (start < p.getStart()) {
                // A word search may skip multiple empty paragraphs and tables.
                for (int i = getCaretParagraphIndex() - 1; i >= 0; i--) {
                    Paragraph previous = paragraphList.get(i);
                    if (previous.getEnd() <= start) break;
                    if (previous.getDecoration().hasTableDecoration()) {
                        start = previous.getEnd();
                        break;
                    }
                }
                if (start >= end) return;
            }
        }
        commandManager.execute(new RemoveTextCmd(start - caret, end - start));
    }

    private int previousWordPosition() {
        int textLength = getTextLength();
        if (textLength <= 0) {
            return 0;
        }
        if (wordIterator == null) {
            wordIterator = BreakIterator.getWordInstance();
        }
        wordIterator.setText(getTextBuffer().getCharacterIterator());

        int prevCaretPosition = getCaretPosition();
        int position = wordIterator.preceding(Tools.clamp(0, prevCaretPosition, textLength));
        while (position != BreakIterator.DONE &&
                !Character.isLetterOrDigit(getTextBuffer().charAt(Tools.clamp(0, position, textLength - 1)))) {
            position = wordIterator.preceding(Tools.clamp(0, position, textLength));
        }
        return Tools.clamp(0, position, textLength);
    }

    private void previousWord() {
        setCaretPosition(previousWordPosition());
    }

    private void nextWord(Predicate<Character> filter) {
        int textLength = getTextLength();
        if (wordIterator == null) {
            wordIterator = BreakIterator.getWordInstance();
        }
        wordIterator.setText(getTextBuffer().getCharacterIterator());

        int prevCaretPosition = getCaretPosition();
        int last = wordIterator.following(Tools.clamp(0, prevCaretPosition, textLength - 1));
        int current = wordIterator.next();
        while (current != BreakIterator.DONE) {
            for (int i = last; i <= current; i++) {
                char c = getTextBuffer().charAt(Tools.clamp(0, i, textLength - 1));
                if (filter.test(c)) {
                    setCaretPosition(Tools.clamp(0, i, textLength));
                    return;
                }
            }
            last = current;
            current = wordIterator.next();
        }
        setCaretPosition(textLength);
    }

    private void lineStart() {
        int pos = getNextRowPosition.apply(0d, null);
        setCaretPosition(pos);
    }

    private void lineEnd() {
        int pos = getNextRowPosition.apply(Double.MAX_VALUE, null);
        int textLength = getTextLength();
        // getNextRowPosition returns the position after the line's newline when the
        // newline is a separate zero-width fragment of the text flow, and the
        // position of the newline itself when it is part of the line's text.
        // Skip the newline only in the former case, so the caret ends up right
        // before it instead of one character too far to the left.
        // The paragraph start guards empty lines, whose zero-width fragment may be
        // missing, and the text length guards the last line, which has no newline.
        int paragraphStart = getParagraphWithCaret().map(Paragraph::getStart).orElse(0);
        if (pos > paragraphStart && pos < textLength && getTextBuffer().charAt(pos - 1) == 0x0a) {
            pos = pos - 1;
        }
        setCaretPosition(Math.max(pos, 0));
    }

    private void paragraphStart() {
        int pos = getCaretPosition();
        if (pos > 0) {
            while (pos > 0 && getTextBuffer().charAt(pos - 1) != 0x0a) {
                pos--;
            }
            setCaretPosition(pos);
        }
    }

    private void paragraphEnd() {
        int pos = getCaretPosition();
        int len = getTextLength();
        if (pos < len) {
            while (pos < len && getTextBuffer().charAt(pos) != 0x0a) {
                pos++;
            }
            setCaretPosition(pos);
        }
    }

    private void updateProperties() {
        undoStackSizeProperty.set(commandManager.getUndoStackSize());
        redoStackSizeProperty.set(commandManager.getRedoStackSize());
    }

    private Document getCurrentDocument(Selection selection) {
        // text and indices should be based on the exportable text
        int caretPosition = getCaretPosition() < 0 ? getTextLength() : getCaretPosition();
        int caret = getTextBuffer().getExportedPosition(caretPosition);
        int start = selection.isDefined() ? selection.getStart() : 0;
        int end = selection.isDefined() ? selection.getEnd() : getTextLength();
        return new Document(getTextBuffer().getText(start, end), getTextBuffer().getDecorationModelList(start, end), caret, pageFormat.get(), headersFooters.get(), documentAttributes.get());
    }

    /** Undoes one editor transaction synchronously. Must run on FX; returns false for empty history. */
    public boolean undoImmediately() {
        if (!Platform.isFxApplicationThread()) throw new IllegalStateException("History requires the FX thread");
        if (!isEditable()) throw new IllegalStateException("Document is read-only");
        if (getUndoStackSize() == 0) return false;
        commandManager.undo();
        return true;
    }

    /** Redoes one editor transaction synchronously. Must run on FX; returns false for empty history. */
    public boolean redoImmediately() {
        if (!Platform.isFxApplicationThread()) throw new IllegalStateException("History requires the FX thread");
        if (!isEditable()) throw new IllegalStateException("Document is read-only");
        if (getRedoStackSize() == 0) return false;
        commandManager.redo();
        return true;
    }

    /** Replaces all contents, including paragraph styles and images, as one undoable edit. */
    public void replaceDocument(Document document) {
        replaceDocument(document, Selection.UNDEFINED);
    }

    /** Result caret and selection use exported document coordinates, including on redo. */
    public void replaceDocument(Document document, Selection selection) {
        Objects.requireNonNull(document);
        Objects.requireNonNull(selection);
        if (selection.isDefined() && selection.getEnd() > document.getText().length())
            throw new IllegalArgumentException("Selection outside replacement document");
        if (!isEditable()) throw new IllegalStateException("Document is read-only");
        commandManager.execute(new ReplaceDocumentCmd(document, selection));
    }

    /** Replaces an exported range as one undoable edit; result caret and selection are absolute. */
    public void replaceRange(int start, int end, Document replacement, Selection selection) {
        Objects.requireNonNull(replacement);
        Objects.requireNonNull(selection);
        int length = getTextBuffer().getExportedPosition(getTextLength());
        if (start < 0 || end < start || end > length) throw new IllegalArgumentException("Invalid replacement range");
        int resultLength = length - (end - start) + replacement.getText().length();
        if (replacement.getCaretPosition() < 0 || replacement.getCaretPosition() > resultLength
                || selection.isDefined() && selection.getEnd() > resultLength)
            throw new IllegalArgumentException("Caret or selection outside replacement result");
        if (!isEditable()) throw new IllegalStateException("Document is read-only");
        commandManager.execute(new ReplaceDocumentCmd(replacement, selection, start, end));
    }

    void newDocument() {
        Platform.runLater(() -> {
            // invalidate documentProperty
            setDocument(null);
            setDocument(new Document());
        });
    }

    void open(Document document) {
        Platform.runLater(() -> openImmediately(document));
    }

    /** Installs an already parsed document on FX, with an observable completion boundary for async hosts. */
    public void openImmediately(Document document) {
        if (!Platform.isFxApplicationThread()) throw new IllegalStateException("Document installation requires FX");
        setDocument(null);
        setDocument(document);
    }

    void save() {
        Document currentDocument = getCurrentDocument(Selection.UNDEFINED);
        undoStackSizeWhenSaved = getUndoStackSize();
        savedProperty.set(true);
        setDocument(currentDocument);
    }
}
