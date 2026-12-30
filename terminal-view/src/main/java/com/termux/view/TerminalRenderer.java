package com.termux.view;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;

import androidx.annotation.Nullable;

import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalRow;
import com.termux.terminal.TextStyle;
import com.termux.terminal.WcWidth;

/**
 * Renderer of a {@link TerminalEmulator} into a {@link Canvas}.
 * <p/>
 * Saves font metrics, so needs to be recreated each time the typeface or font size changes.
 */
public final class TerminalRenderer {

    final int mTextSize;
    final Typeface mTypeface;
    /**
     * The typeface used to render italic text, or {@code null} if italic text should be rendered by
     * skewing {@link #mTypeface} glyphs, since no italic font file was provided. The glyphs of this
     * typeface are scaled horizontally by {@link #mItalicTextScaleX} so that they keep the terminal
     * grid of {@link #mTypeface}, whose metrics are used for layout.
     */
    final Typeface mItalicTypeface;
    /** The horizontal scale to apply to {@link #mItalicTypeface} glyphs to match {@link #mFontWidth}. */
    private final float mItalicTextScaleX;
    private final Paint mTextPaint = new Paint();

    /**
     * The terminal grid is fixed width and cells are shaped independently per style run, so contextual
     * substitutions and ligatures of the font must be disabled to keep every glyph in its cell and
     * independent of the style changes around it.
     */
    private static final String TERMINAL_FONT_FEATURES = "'calt' 0, 'liga' 0, 'clig' 0, 'dlig' 0";

    /** The width of a single mono spaced character obtained by {@link Paint#measureText(String)} on a single 'X'. */
    final float mFontWidth;
    /** The {@link Paint#getFontSpacing()}. See http://www.fampennings.nl/maarten/android/08numgrid/font.png */
    final int mFontLineSpacing;
    /** The {@link Paint#ascent()}. See http://www.fampennings.nl/maarten/android/08numgrid/font.png */
    private final int mFontAscent;
    /** The {@link #mFontLineSpacing} + {@link #mFontAscent}. */
    final int mFontLineSpacingAndAscent;

    private final float[] asciiMeasures = new float[127];

    /** The color of a search match, drawn behind the text, with alpha so that the text stays readable. */
    private static final int SEARCH_MATCH_COLOR = 0x66FFC107;
    /** The color of the search match that is currently selected, which is drawn stronger. */
    private static final int SEARCH_CURRENT_MATCH_COLOR = 0xAAFF9800;

    /** The color of the command mark of a command that finished with a non-zero exit code. */
    private static final int COMMAND_MARK_FAILED_COLOR = 0xCCFF5252;
    /** The alpha of the command mark of a command that finished successfully. */
    private static final int COMMAND_MARK_SUCCEEDED_ALPHA = 0x66;
    /** The alpha of the command mark of a command that has not finished yet. */
    private static final int COMMAND_MARK_RUNNING_ALPHA = 0x33;
    /** The maximum width of a command mark in pixels, so that it does not get too thick with large fonts. */
    private static final float COMMAND_MARK_MAX_WIDTH = 4f;

    /**
     * The search matches that must be highlighted, sorted by row, with parallel arrays for the
     * columns, or empty arrays if no search is active. The arrays are owned by the caller and must
     * not be modified while they are set.
     */
    private int[] mSearchMatchRows = new int[0];
    private int[] mSearchMatchStartColumns = new int[0];
    private int[] mSearchMatchEndColumns = new int[0];
    private int mSearchMatchCount = 0;
    /** The index of the search match that is currently selected, or -1 if none is. */
    private int mSearchCurrentMatchIndex = -1;

    public TerminalRenderer(int textSize, Typeface typeface) {
        this(textSize, typeface, null);
    }

    public TerminalRenderer(int textSize, Typeface typeface, @Nullable Typeface italicTypeface) {
        mTextSize = textSize;
        mTypeface = typeface;

        mTextPaint.setTypeface(typeface);
        mTextPaint.setAntiAlias(true);
        mTextPaint.setTextSize(textSize);
        mTextPaint.setFontFeatureSettings(TERMINAL_FONT_FEATURES);

        mFontLineSpacing = (int) Math.ceil(mTextPaint.getFontSpacing());
        mFontAscent = (int) Math.ceil(mTextPaint.ascent());
        mFontLineSpacingAndAscent = mFontLineSpacing + mFontAscent;
        mFontWidth = mTextPaint.measureText("X");

        // The italic typeface may not be truly monospace with the same metrics as the typeface used
        // for the terminal grid, so its glyphs are scaled horizontally to match the cell width. This
        // is a no-op for italic fonts that are metric compatible with the regular one.
        if (italicTypeface != null) {
            mItalicTypeface = italicTypeface;
            mTextPaint.setTypeface(italicTypeface);
            float italicFontWidth = mTextPaint.measureText("X");
            mItalicTextScaleX = italicFontWidth > 0 ? mFontWidth / italicFontWidth : 1.f;
            mTextPaint.setTypeface(typeface);
        } else {
            mItalicTypeface = null;
            mItalicTextScaleX = 1.f;
        }

        StringBuilder sb = new StringBuilder(" ");
        for (int i = 0; i < asciiMeasures.length; i++) {
            sb.setCharAt(0, (char) i);
            asciiMeasures[i] = mTextPaint.measureText(sb, 0, 1);
        }
    }

    /**
     * Set the search matches that must be highlighted, sorted by row, with parallel arrays for the
     * start and end columns of each match. The arrays are owned by the caller and must not be
     * modified while they are set. Passing empty arrays clears the highlights.
     *
     * @param currentMatchIndex The index of the match that is currently selected, which is drawn
     *                          with a stronger color, or -1 if no match is selected.
     */
    public void setSearchHighlights(int[] rows, int[] startColumns, int[] endColumns, int currentMatchIndex) {
        mSearchMatchRows = rows;
        mSearchMatchStartColumns = startColumns;
        mSearchMatchEndColumns = endColumns;
        mSearchMatchCount = rows == null ? 0 : rows.length;
        mSearchCurrentMatchIndex = currentMatchIndex;
    }

    /** Render the terminal to a canvas with at a specified row scroll, and an optional rectangular selection. */
    public final void render(TerminalEmulator mEmulator, Canvas canvas, int topRow,
                             int selectionY1, int selectionY2, int selectionX1, int selectionX2) {
        final boolean reverseVideo = mEmulator.isReverseVideo();
        final int endRow = topRow + mEmulator.mRows;
        final int columns = mEmulator.mColumns;
        final int cursorCol = mEmulator.getCursorCol();
        final int cursorRow = mEmulator.getCursorRow();
        final boolean cursorVisible = mEmulator.shouldCursorBeVisible();
        final TerminalBuffer screen = mEmulator.getScreen();
        final int[] palette = mEmulator.mColors.mCurrentColors;
        final int cursorShape = mEmulator.getCursorStyle();

        if (reverseVideo)
            canvas.drawColor(palette[TextStyle.COLOR_INDEX_FOREGROUND], PorterDuff.Mode.SRC);

        float heightOffset = mFontLineSpacingAndAscent;
        int searchMatchIndex = 0;
        for (int row = topRow; row < endRow; row++) {
            heightOffset += mFontLineSpacing;

            // The search matches are sorted by row, so skip the ones of the rows that have already
            // been drawn, and draw the highlights of this row before its text so that the text is
            // drawn on top of them.
            while (searchMatchIndex < mSearchMatchCount && mSearchMatchRows[searchMatchIndex] < row)
                searchMatchIndex++;
            drawSearchHighlights(canvas, row, heightOffset, searchMatchIndex);

            final int cursorX = (row == cursorRow && cursorVisible) ? cursorCol : -1;
            int selx1 = -1, selx2 = -1;
            if (row >= selectionY1 && row <= selectionY2) {
                if (row == selectionY1) selx1 = selectionX1;
                selx2 = (row == selectionY2) ? selectionX2 : mEmulator.mColumns;
            }

            TerminalRow lineObject = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(row));
            final char[] line = lineObject.mText;
            final int charsUsedInLine = lineObject.getSpaceUsed();

            long lastRunStyle = 0;
            boolean lastRunInsideCursor = false;
            boolean lastRunInsideSelection = false;
            boolean lastRunHasHyperlink = false;
            int lastRunStartColumn = -1;
            int lastRunStartIndex = 0;
            boolean lastRunFontWidthMismatch = false;
            int currentCharIndex = 0;
            float measuredWidthForRun = 0.f;

            for (int column = 0; column < columns; ) {
                final char charAtIndex = line[currentCharIndex];
                final boolean charIsHighsurrogate = Character.isHighSurrogate(charAtIndex);
                final int charsForCodePoint = charIsHighsurrogate ? 2 : 1;
                final int codePoint = charIsHighsurrogate ? Character.toCodePoint(charAtIndex, line[currentCharIndex + 1]) : charAtIndex;
                final long style = lineObject.getStyle(column);
                // Hyperlinks are underlined, so a cell of a hyperlink must be drawn in a separate run
                // from adjacent cells that do not have one.
                final boolean hasHyperlink = lineObject.getHyperlink(column) != null;
                if (TextStyle.isTerminalBitmap(style)) {
                    Bitmap bitmap = mEmulator.getScreen().getSixelBitmap(style);
                    if (bitmap != null) {
                        float left = column * mFontWidth;
                        float top = heightOffset - mFontLineSpacing;
                        Rect bitmapSrcRect = mEmulator.getScreen().getSixelRect(style);
                        RectF bitmapDestRect = new RectF(left, top, left + mFontWidth, top + mFontLineSpacing);
                        canvas.drawBitmap(bitmap, bitmapSrcRect, bitmapDestRect, null);
                    }
                    column += 1;
                    measuredWidthForRun = 0.f;
                    lastRunStyle = 0;
                    lastRunInsideCursor = false;
                    lastRunHasHyperlink = false;
                    lastRunStartColumn = column + 1;
                    lastRunStartIndex = currentCharIndex;
                    lastRunFontWidthMismatch = false;
                    currentCharIndex += charsForCodePoint;
                    continue;
                }
                final int codePointWcWidth = WcWidth.width(codePoint);
                final boolean insideCursor = (cursorX == column || (codePointWcWidth == 2 && cursorX == column + 1));
                final boolean insideSelection = column >= selx1 && column <= selx2;

                // Check if the measured text width for this code point is not the same as that expected by wcwidth().
                // This could happen for some fonts which are not truly monospace, or for more exotic characters such as
                // smileys which android font renders as wide.
                // If this is detected, we draw this code point scaled to match what wcwidth() expects.
                final float measuredCodePointWidth = (codePoint < asciiMeasures.length) ? asciiMeasures[codePoint] : mTextPaint.measureText(line,
                    currentCharIndex, charsForCodePoint);
                final boolean fontWidthMismatch = Math.abs(measuredCodePointWidth / mFontWidth - codePointWcWidth) > 0.01;

                if (style != lastRunStyle || insideCursor != lastRunInsideCursor || insideSelection != lastRunInsideSelection || hasHyperlink != lastRunHasHyperlink || fontWidthMismatch || lastRunFontWidthMismatch) {
                    if (column == 0 || column == lastRunStartColumn) {
                        // Skip first column as there is nothing to draw, just record the current style.
                    } else {
                        final int columnWidthSinceLastRun = column - lastRunStartColumn;
                        final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
                        int cursorColor = lastRunInsideCursor ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
                        boolean invertCursorTextColor = false;
                        if (lastRunInsideCursor && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK) {
                            invertCursorTextColor = true;
                        }
                        drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn, columnWidthSinceLastRun,
                            lastRunStartIndex, charsSinceLastRun, measuredWidthForRun,
                            cursorColor, cursorShape, lastRunStyle, reverseVideo || invertCursorTextColor || lastRunInsideSelection, lastRunHasHyperlink);
                    }
                    measuredWidthForRun = 0.f;
                    lastRunStyle = style;
                    lastRunInsideCursor = insideCursor;
                    lastRunInsideSelection = insideSelection;
                    lastRunHasHyperlink = hasHyperlink;
                    lastRunStartColumn = column;
                    lastRunStartIndex = currentCharIndex;
                    lastRunFontWidthMismatch = fontWidthMismatch;
                }
                measuredWidthForRun += measuredCodePointWidth;
                column += codePointWcWidth;
                currentCharIndex += charsForCodePoint;
                while (currentCharIndex < charsUsedInLine && WcWidth.width(line, currentCharIndex) <= 0) {
                    // Eat combining chars so that they are treated as part of the last non-combining code point,
                    // instead of e.g. being considered inside the cursor in the next run.
                    currentCharIndex += Character.isHighSurrogate(line[currentCharIndex]) ? 2 : 1;
                }
            }

            final int columnWidthSinceLastRun = columns - lastRunStartColumn;
            final int charsSinceLastRun = currentCharIndex - lastRunStartIndex;
            int cursorColor = lastRunInsideCursor ? mEmulator.mColors.mCurrentColors[TextStyle.COLOR_INDEX_CURSOR] : 0;
            boolean invertCursorTextColor = false;
            if (lastRunInsideCursor && cursorShape == TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK) {
                invertCursorTextColor = true;
            }
            drawTextRun(canvas, line, palette, heightOffset, lastRunStartColumn, columnWidthSinceLastRun, lastRunStartIndex, charsSinceLastRun,
                measuredWidthForRun, cursorColor, cursorShape, lastRunStyle, reverseVideo || invertCursorTextColor || lastRunInsideSelection, lastRunHasHyperlink);

            // Draw the command mark of the row on the right edge, on top of the text, so that the user
            // can see where the commands of the shell integration are and which of them failed.
            drawCommandMark(canvas, heightOffset, screen.getCommandMark(row), palette[TextStyle.COLOR_INDEX_FOREGROUND]);
        }
    }

    /** Draw a small vertical mark on the right edge of the canvas for the command marks of a row. */
    private void drawCommandMark(Canvas canvas, float y, int commandMark, int foregroundColor) {
        if ((commandMark & (TerminalBuffer.COMMAND_MARK_PROMPT_START | TerminalBuffer.COMMAND_MARK_COMMAND_START)) == 0)
            return;

        final int alpha;
        if ((commandMark & TerminalBuffer.COMMAND_MARK_COMMAND_FAILED) != 0) {
            mTextPaint.setColor(COMMAND_MARK_FAILED_COLOR);
        } else if ((commandMark & TerminalBuffer.COMMAND_MARK_COMMAND_SUCCEEDED) != 0) {
            alpha = COMMAND_MARK_SUCCEEDED_ALPHA;
            mTextPaint.setColor((foregroundColor & 0x00FFFFFF) | (alpha << 24));
        } else {
            alpha = COMMAND_MARK_RUNNING_ALPHA;
            mTextPaint.setColor((foregroundColor & 0x00FFFFFF) | (alpha << 24));
        }

        final float markWidth = Math.min(COMMAND_MARK_MAX_WIDTH, Math.max(2f, mFontWidth / 4f));
        final float right = canvas.getWidth() - 1f;
        canvas.drawRect(right - markWidth, y - mFontLineSpacing + 1f, right, y - 1f, mTextPaint);
    }

    /** Draw the background of the search matches of {@code row} that start at {@code startIndex}. */
    private void drawSearchHighlights(Canvas canvas, int row, float y, int startIndex) {
        for (int i = startIndex; i < mSearchMatchCount && mSearchMatchRows[i] == row; i++) {
            mTextPaint.setColor(i == mSearchCurrentMatchIndex ? SEARCH_CURRENT_MATCH_COLOR : SEARCH_MATCH_COLOR);
            canvas.drawRect(mSearchMatchStartColumns[i] * mFontWidth, y - mFontLineSpacing,
                mSearchMatchEndColumns[i] * mFontWidth, y, mTextPaint);
        }
    }

    private void drawTextRun(Canvas canvas, char[] text, int[] palette, float y, int startColumn, int runWidthColumns,
                             int startCharIndex, int runWidthChars, float mes, int cursor, int cursorStyle,
                             long textStyle, boolean reverseVideo, boolean hasHyperlink) {
        int foreColor = TextStyle.decodeForeColor(textStyle);
        final int effect = TextStyle.decodeEffect(textStyle);
        int backColor = TextStyle.decodeBackColor(textStyle);
        final boolean bold = (effect & (TextStyle.CHARACTER_ATTRIBUTE_BOLD | TextStyle.CHARACTER_ATTRIBUTE_BLINK)) != 0;
        // Underline the text of an OSC 8 hyperlink, so that it can be seen, like other terminals do.
        final boolean underline = (effect & TextStyle.CHARACTER_ATTRIBUTE_UNDERLINE) != 0 || hasHyperlink;
        final boolean italic = (effect & TextStyle.CHARACTER_ATTRIBUTE_ITALIC) != 0;
        final boolean strikeThrough = (effect & TextStyle.CHARACTER_ATTRIBUTE_STRIKETHROUGH) != 0;
        final boolean dim = (effect & TextStyle.CHARACTER_ATTRIBUTE_DIM) != 0;

        if ((foreColor & 0xff000000) != 0xff000000) {
            // Let bold have bright colors if applicable (one of the first 8):
            if (bold && foreColor >= 0 && foreColor < 8) foreColor += 8;
            foreColor = palette[foreColor];
        }

        if ((backColor & 0xff000000) != 0xff000000) {
            backColor = palette[backColor];
        }

        // Reverse video here if _one and only one_ of the reverse flags are set:
        final boolean reverseVideoHere = reverseVideo ^ (effect & (TextStyle.CHARACTER_ATTRIBUTE_INVERSE)) != 0;
        if (reverseVideoHere) {
            int tmp = foreColor;
            foreColor = backColor;
            backColor = tmp;
        }

        float left = startColumn * mFontWidth;
        float right = left + runWidthColumns * mFontWidth;

        mes = mes / mFontWidth;
        boolean savedMatrix = false;
        if (Math.abs(mes - runWidthColumns) > 0.01) {
            canvas.save();
            canvas.scale(runWidthColumns / mes, 1.f);
            left *= mes / runWidthColumns;
            right *= mes / runWidthColumns;
            savedMatrix = true;
        }

        if (backColor != palette[TextStyle.COLOR_INDEX_BACKGROUND]) {
            // Only draw non-default background.
            mTextPaint.setColor(backColor);
            canvas.drawRect(left, y - mFontLineSpacingAndAscent + mFontAscent, right, y, mTextPaint);
        }

        if (cursor != 0) {
            mTextPaint.setColor(cursor);
            float cursorHeight = mFontLineSpacingAndAscent - mFontAscent;
            if (cursorStyle == TerminalEmulator.TERMINAL_CURSOR_STYLE_UNDERLINE) cursorHeight /= 4.f;
            else if (cursorStyle == TerminalEmulator.TERMINAL_CURSOR_STYLE_BAR) right -= (((right - left) * 3) / 4.f);
            canvas.drawRect(left, y - cursorHeight, right, y, mTextPaint);
        }

        if ((effect & TextStyle.CHARACTER_ATTRIBUTE_INVISIBLE) == 0) {
            if (dim) {
                int red = (0xFF & (foreColor >> 16));
                int green = (0xFF & (foreColor >> 8));
                int blue = (0xFF & foreColor);
                // Dim color handling used by libvte which in turn took it from xterm
                // (https://bug735245.bugzilla-attachments.gnome.org/attachment.cgi?id=284267):
                red = red * 2 / 3;
                green = green * 2 / 3;
                blue = blue * 2 / 3;
                foreColor = 0xFF000000 + (red << 16) + (green << 8) + blue;
            }

            mTextPaint.setFakeBoldText(bold);
            mTextPaint.setUnderlineText(underline);
            setItalic(italic);
            mTextPaint.setStrikeThruText(strikeThrough);
            mTextPaint.setColor(foreColor);

            // The text alignment is the default Paint.Align.LEFT.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                canvas.drawTextRun(text, startCharIndex, runWidthChars, startCharIndex, runWidthChars, left, y - mFontLineSpacingAndAscent, false, mTextPaint);
            } else {
                canvas.drawText(text, startCharIndex, runWidthChars, left, y - mFontLineSpacingAndAscent, mTextPaint);
            }
        }

        if (savedMatrix) canvas.restore();

        // The paint is reused for measuring glyph widths before the next run is drawn, so the style of
        // this run must not leak into the metric calculation of a later run or row.
        resetTextPaintState();
    }

    /** Restore the text paint to the regular font state used for the width measurement of the grid. */
    private void resetTextPaintState() {
        mTextPaint.setTypeface(mTypeface);
        mTextPaint.setTextScaleX(1.f);
        mTextPaint.setTextSkewX(0.f);
        mTextPaint.setFakeBoldText(false);
        mTextPaint.setUnderlineText(false);
        mTextPaint.setStrikeThruText(false);
    }

    /**
     * Set the italic rendering of {@link #mTextPaint}, using {@link #mItalicTypeface} if one was
     * provided, otherwise falling back to skewing the {@link #mTypeface} glyphs.
     */
    private void setItalic(boolean italic) {
        if (mItalicTypeface == null) {
            mTextPaint.setTypeface(mTypeface);
            mTextPaint.setTextScaleX(1.f);
            mTextPaint.setTextSkewX(italic ? -0.35f : 0.f);
        } else {
            mTextPaint.setTypeface(italic ? mItalicTypeface : mTypeface);
            mTextPaint.setTextScaleX(italic ? mItalicTextScaleX : 1.f);
            mTextPaint.setTextSkewX(0.f);
        }
    }

    public float getFontWidth() {
        return mFontWidth;
    }

    public int getFontLineSpacing() {
        return mFontLineSpacing;
    }
}
