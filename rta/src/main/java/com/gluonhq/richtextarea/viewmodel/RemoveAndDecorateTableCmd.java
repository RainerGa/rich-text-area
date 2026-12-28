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

import com.gluonhq.richtextarea.model.ParagraphDecoration;
import com.gluonhq.richtextarea.model.TextBuffer;

/** Removes a complete table paragraph, including its terminating line feed when present. */
final class RemoveAndDecorateTableCmd extends AbstractEditCmd {

    private final int start;
    private final int end;
    private final ParagraphDecoration following;

    RemoveAndDecorateTableCmd(int start, int end, ParagraphDecoration following) {
        this.start = start;
        this.end = end;
        this.following = following;
    }

    @Override
    public void doRedo(RichTextAreaViewModel model) {
        model.clearSelection();
        model.setCaretPosition(-1);
        TextBuffer buffer = model.getTextBuffer();
        // A deletion joining paragraphs carries the first paragraph's style
        // forward. Preserve the following paragraph, even if it is another table.
        buffer.decorate(start, end, following);
        if (end > start) {
            buffer.delete(start, end - start);
        }
        model.setCaretPosition(start);
    }

    @Override
    public void doUndo(RichTextAreaViewModel model) {
        model.clearSelection();
        model.setCaretPosition(-1);
        if (end > start) {
            model.undo();
        }
        model.undo();
    }
}
