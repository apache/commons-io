/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package org.apache.commons.io.input;

import static org.apache.commons.io.IOUtils.CR;
import static org.apache.commons.io.IOUtils.EOF;
import static org.apache.commons.io.IOUtils.LF;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.Reader;
import java.util.Arrays;

import org.apache.commons.io.IOUtils;

/**
 * Wraps an existing {@link Reader} and buffers the input <em>without any synchronization</em>. Expensive interaction with the underlying reader is minimized,
 * since most (smaller) requests can be satisfied by accessing the buffer alone. The drawback is that some extra space is required to hold the buffer and that
 * copying takes place when filling that buffer, but this is usually outweighed by the performance benefits.
 * <p>
 * A typical application pattern for the class looks like this:
 * </p>
 *
 * <pre>{@code
 * UnsynchronizedBufferedReader buf = new UnsynchronizedBufferedReader(new FileReader("file"));
 * }</pre>
 * <p>
 * Provenance: Apache Harmony's java.io.BufferedReader, renamed, and modified.
 * </p>
 *
 * @see BufferedReader
 * @see BufferedWriter
 * @since 2.17.0
 */
public class UnsynchronizedBufferedReader extends UnsynchronizedReader {

    private static final char NUL = '\0';

    private final Reader in;

    /**
     * The characters that can be read and refilled in bulk. We maintain three indices into this buffer:
     *
     * <pre>
     *     { X X X X X X X X X X X X - - }
     *           ^     ^             ^
     *           |     |             |
     *         mark   pos           end
     * </pre>
     * <p>
     * Pos points to the next readable character. End is one greater than the last readable character. When {@code pos == end}, the buffer is empty and must be
     * {@link #fillBuf() filled} before characters can be read.
     * </p>
     * <p>
     * Mark is the value pos will be set to on calls to {@link #reset()}. Its value is in the range {@code [0...pos]}. If the mark is {@code -1}, the buffer
     * cannot be reset.
     * </p>
     * <p>
     * MarkLimit limits the distance between the mark and the pos. When this limit is exceeded, {@link #reset()} is permitted (but not required) to throw an
     * exception. For shorter distances, {@link #reset()} shall not throw (unless the reader is closed).
     * </p>
     */
    private char[] buf;

    private int bufPos;

    private int end;

    private int mark = -1;

    private int markLimit = -1;

    private long pos;
    private long posMark;

    /** Whether the optional LF following a CR still needs to be discarded. */
    private boolean skipLF;

    /** Whether an LF was pending at the last mark. */
    private boolean markedSkipLF;

    /**
     * Constructs a new BufferedReader on the Reader {@code in}. The buffer gets the default size (8 KB).
     *
     * @param in The Reader that is buffered.
     */
    public UnsynchronizedBufferedReader(final Reader in) {
        this(in, IOUtils.DEFAULT_BUFFER_SIZE);
    }

    /**
     * Constructs a new BufferedReader on the Reader {@code in}. The buffer size is specified by the parameter {@code size}.
     *
     * @param in   The Reader that is buffered.
     * @param size The size of the buffer to allocate.
     * @throws IllegalArgumentException if {@code size <= 0}.
     */
    public UnsynchronizedBufferedReader(final Reader in, final int size) {
        if (size <= 0) {
            throw new IllegalArgumentException("size <= 0");
        }
        this.in = in;
        buf = new char[size];
    }

    /**
     * Peeks at the next input character, refilling the buffer if necessary. If this character is a newline character ("\n"), it is discarded.
     */
    final void chompNewline() throws IOException {
        if ((bufPos != end || fillBuf() != EOF) && buf[bufPos] == LF) {
            bufPos++;
        }
    }

    /**
     * Closes this reader. This implementation closes the buffered source reader and releases the buffer. Nothing is done if this reader has already been
     * closed.
     *
     * @throws IOException Thrown if an error occurs while closing this reader.
     */
    @Override
    public void close() throws IOException {
        if (!isClosed()) {
            in.close();
            buf = null;
            super.close();
        }
    }

    /**
     * Fills the buffer with characters. It is an error to call this method when the buffer still contains data, that is, if {@code pos < end}.
     *
     * @return The number of bytes read into the buffer, or -1 if the end of the source stream has been reached.
     */
    private int fillBuf() throws IOException {
        // assert(pos == end);
        if (mark == EOF || bufPos - mark >= markLimit) {
            /* mark isn't set or has exceeded its limit. use the whole buffer */
            final int result = in.read(buf, 0, buf.length);
            if (result > 0) {
                mark = -1;
                bufPos = 0;
                end = result;
            }
            return result;
        }
        if (mark == 0 && bufPos == buf.length && markLimit > buf.length) {
            buf = Arrays.copyOf(buf, Input.nextBufferLength(buf.length, markLimit));
        } else if (mark > 0) {
            /* make room by shifting the buffered data to left mark positions */
            System.arraycopy(buf, mark, buf, 0, buf.length - mark);
            bufPos -= mark;
            end -= mark;
            mark = 0;
        }
        /* Set the new position and mark position */
        final int count = in.read(buf, bufPos, buf.length - bufPos);
        if (count != EOF) {
            end += count;
        }
        return count;
    }

    /**
     * Discards the optional LF following a CR.
     *
     * @param blocking Whether refilling may block.
     * @return {@code false} if a refill reached the end of input, otherwise {@code true}.
     * @throws IOException If an I/O error occurs.
     */
    private boolean skipLineFeed(final boolean blocking) throws IOException {
        if (skipLF) {
            if (bufPos == end) {
                if (!blocking && !in.ready()) {
                    return true;
                }
                if (fillBuf() == EOF) {
                    skipLF = false;
                    return false;
                }
            }
            skipLF = false;
            if (buf[bufPos] == LF) {
                bufPos++;
                incPos(1);
            }
        }
        return true;
    }

    /**
     * Gets the character position in the reader.
     * <p>
     * Returns {@link Long#MAX_VALUE} instead of overflowing.
     * </p>
     * <p>
     * Since this is a Reader, this is the character position, not the byte position (use an InputStream to count bytes).
     * </p>
     *
     * @return The character position in the reader.
     * @since 2.23.0
     */
    public long getPosition() {
        return pos;
    }

    /**
     * Increments the position by a given value, overflow sets the value to {@link Long#MAX_VALUE};
     *
     * @param v A value.
     * @return The new position.
     * @since 2.23.0
     */
    protected long incPos(final long v) {
        // Like Math.addExact(long, long) but clamp to Long.MAX_VALUE.
        final long r = pos + v;
        // Overflow iff both arguments have the opposite sign of the result.
        return pos = ((pos ^ r) & (v ^ r)) < 0 ? Long.MAX_VALUE : r;
    }

    /**
     * Sets a mark position in this reader. The parameter {@code markLimit} indicates how many characters can be read before the mark is invalidated. Calling
     * {@link #reset()} will reposition the reader back to the marked position if {@code markLimit} has not been surpassed.
     *
     * @param markLimit The number of characters that can be read before the mark is invalidated.
     * @throws IllegalArgumentException if {@code markLimit < 0}.
     * @throws IOException              if an error occurs while setting a mark in this reader.
     * @see #markSupported()
     * @see #reset()
     */
    @Override
    public void mark(final int markLimit) throws IOException {
        if (markLimit < 0) {
            throw new IllegalArgumentException();
        }
        checkOpen();
        this.markLimit = markLimit;
        mark = bufPos;
        posMark = pos;
        markedSkipLF = skipLF;
    }

    /**
     * Tests whether this reader supports the {@link #mark(int)} and {@link #reset()} methods. This implementation returns {@code true}.
     *
     * @return {@code true} for {@code BufferedReader}.
     * @see #mark(int)
     * @see #reset()
     */
    @Override
    public boolean markSupported() {
        return true;
    }

    /**
     * Returns the next character in the current reader without consuming it. So the next call to {@link #read()} will still return this value.
     *
     * <p>
     * Preserves any existing mark and does not create a mark if none was set.
     * </p>
     *
     * @return The next character.
     * @throws IOException If an I/O error occurs.
     */
    public int peek() throws IOException {
        return peek(null, 1);
    }

    /**
     * Populates the buffer with up to {@code buf.length} characters from this reader without consuming them. The next call to {@link #read()} will
     * still return the next value.
     *
     * <p>
     * Preserves any existing mark and does not create a mark if none was set.
     * </p>
     *
     * @param buf The buffer to fill for the look ahead.
     * @return The number of characters peeked, or {@code -1} if no characters are available because the end of the reader has been reached.
     *         Returns {@code 0} if {@code buf.length == 0}.
     * @throws IOException If an I/O error occurs.
     */
    public int peek(final char[] buf) throws IOException {
        return peek(buf, buf.length);
    }

    /**
     * Reads ahead while preserving the current position and the caller's mark.
     *
     * @param buffer The buffer to fill, or {@code null} to peek at a single character.
     * @param length The maximum number of characters to peek.
     * @return The character peeked if {@code buffer} is {@code null}, otherwise the number of characters peeked, or {@code -1} at end of input.
     * @throws IOException If an I/O error occurs.
     */
    private int peek(final char[] buffer, final int length) throws IOException {
        checkOpen();
        if (length == 0) {
            return 0;
        }
        final boolean marked = mark != -1;
        final int offset = marked ? bufPos - mark : 0;
        final int savedMarkLimit = markLimit;
        final long savedPos = pos;
        final boolean savedSkipLF = skipLF;
        if (!marked) {
            mark = bufPos;
        }
        // Retain both the caller's marked data and the peeked data, including a pending LF.
        markLimit = (int) Math.min(Integer.MAX_VALUE, Math.max(markLimit, offset + (long) length + (skipLF ? 1 : 0)));
        try {
            return buffer == null ? read() : read(buffer, 0, length);
        } finally {
            // Compaction may have moved the mark while reading ahead.
            bufPos = mark + offset;
            if (!marked) {
                mark = -1;
            }
            markLimit = savedMarkLimit;
            pos = savedPos;
            skipLF = savedSkipLF;
        }
    }

    /**
     * Reads a single character from this reader and returns it with the two higher-order bytes set to 0. If possible, BufferedReader returns a character from
     * the buffer. If there are no characters available in the buffer, it fills the buffer and then returns a character. It returns -1 if there are no more
     * characters in the source reader.
     *
     * @return The character read or -1 if the end of the source reader has been reached.
     * @throws IOException Thrown if this reader is closed or some other I/O error occurs.
     */
    @Override
    public int read() throws IOException {
        checkOpen();
        if (!skipLineFeed(true)) {
            return EOF;
        }
        /* Are there buffered characters available? */
        if (bufPos < end || fillBuf() != EOF) {
            incPos(1);
            return buf[bufPos++];
        }
        return EOF;
    }

    /**
     * Reads at most {@code length} characters from this reader and stores them at {@code offset} in the character array {@code buffer}. Returns the number of
     * characters actually read or -1 if the end of the source reader has been reached. If all the buffered characters have been used, a mark has not been set
     * and the requested number of characters is larger than this readers buffer size, BufferedReader bypasses the buffer and simply places the results directly
     * into {@code buffer}.
     *
     * @param buffer The character array to store the characters read.
     * @param offset The initial position in {@code buffer} to store the bytes read from this reader.
     * @param length The maximum number of characters to read, must be non-negative.
     * @return number of characters read or -1 if the end of the source reader has been reached.
     * @throws IndexOutOfBoundsException if {@code offset < 0} or {@code length < 0}, or if {@code offset + length} is greater than the size of {@code buffer}.
     * @throws IOException               if this reader is closed or some other I/O error occurs.
     */
    @Override
    public int read(final char[] buffer, int offset, final int length) throws IOException {
        /*
         * First throw on a closed reader, then check the parameters.
         *
         * This behavior is not specified in the Javadoc, but is followed by most readers in java.io.
         */
        checkOpen();
        IOUtils.checkFromIndexSize(buffer, offset, length);
        if (length == 0) {
            return 0;
        }
        if (!skipLineFeed(true)) {
            return EOF;
        }
        int outstanding = length;
        while (outstanding > 0) {
            /*
             * If there are bytes in the buffer, grab those first.
             */
            final int available = end - bufPos;
            if (available > 0) {
                final int count = available >= outstanding ? outstanding : available;
                System.arraycopy(buf, bufPos, buffer, offset, count);
                bufPos += count;
                offset += count;
                outstanding -= count;
            }
            /*
             * Before attempting to read from the underlying stream, make sure we really, really want to. We won't bother if we're done, or if we've already got
             * some bytes and reading from the underlying stream would block.
             */
            if (outstanding == 0 || outstanding < length && !in.ready()) {
                break;
            }
            // assert(pos == end);
            /*
             * If we're unmarked and the requested size is greater than our buffer, read the bytes directly into the caller's buffer. We don't read into smaller
             * buffers because that could result in a many reads.
             */
            if ((mark == -1 || bufPos - mark >= markLimit) && outstanding >= buf.length) {
                final int count = in.read(buffer, offset, outstanding);
                if (count > 0) {
                    outstanding -= count;
                    mark = -1;
                }
                break; // assume the source stream gave us all that it could
            }
            if (fillBuf() == EOF) {
                break; // source is exhausted
            }
        }
        final int count = length - outstanding;
        incPos(count);
        return count > 0 || count == length ? count : EOF;
    }

    /**
     * Returns the next line of text available from this reader. A line is represented by zero or more characters followed by {@code LF}, {@code CR},
     * {@code "\r\n"}, or the end of the reader. The string does not include the newline sequence.
     *
     * <p>
     * The character position includes consumed line terminators. If the optional LF following a CR is not ready, it may be discarded and counted by a
     * subsequent operation.
     * </p>
     *
     * @return The contents of the line or {@code null} if no characters were read before the end of the reader has been reached.
     * @throws IOException Thrown if this reader is closed or some other I/O error occurs.
     */
    public String readLine() throws IOException {
        checkOpen();
        if (!skipLineFeed(true)) {
            return null;
        }
        /* has the underlying stream been exhausted? */
        if (bufPos == end && fillBuf() == EOF) {
            return null;
        }
        for (int charPos = bufPos; charPos < end; charPos++) {
            final char ch = buf[charPos];
            if (ch > CR) {
                continue;
            }
            if (ch == LF) {
                final String res = new String(buf, bufPos, charPos - bufPos);
                bufPos = charPos + 1;
                incPos(res.length() + 1L);
                return res;
            }
            if (ch == CR) {
                final String res = new String(buf, bufPos, charPos - bufPos);
                bufPos = charPos + 1;
                incPos(res.length() + 1L);
                skipLF = true;
                skipLineFeed(false);
                return res;
            }
        }
        char eol = NUL;
        // Typical Line Length
        final StringBuilder result = new StringBuilder(80);
        result.append(buf, bufPos, end - bufPos);
        while (true) {
            bufPos = end;
            /* Are there buffered characters available? */
            if (eol == LF) {
                incPos(result.length() + 1L);
                return result.toString();
            }
            if (eol == CR) {
                incPos(result.length() + 1L);
                skipLF = true;
                skipLineFeed(false);
                return result.toString();
            }
            // attempt to fill buffer
            if (fillBuf() == EOF) {
                // characters or null.
                incPos(result.length());
                return result.length() > 0 || eol != NUL ? result.toString() : null;
            }
            for (int charPos = bufPos; charPos < end; charPos++) {
                final char c = buf[charPos];
                if (eol != NUL) {
                    long eolLength = 1;
                    if (eol == CR && c == LF) {
                        if (charPos > bufPos) {
                            result.append(buf, bufPos, charPos - bufPos - 1);
                        }
                        bufPos = charPos + 1;
                        eolLength++;
                    } else {
                        if (charPos > bufPos) {
                            result.append(buf, bufPos, charPos - bufPos - 1);
                        }
                        bufPos = charPos;
                    }
                    incPos(result.length() + eolLength);
                    return result.toString();
                }
                if (c == LF || c == CR) {
                    eol = c;
                }
            }
            if (eol == NUL) {
                result.append(buf, bufPos, end - bufPos);
            } else {
                result.append(buf, bufPos, end - bufPos - 1);
            }
        }
    }

    /**
     * Tests whether this reader is ready to be read without blocking.
     *
     * <p>
     * A pending LF after a CR may be discarded without blocking, advancing the character position.
     * </p>
     *
     * @return {@code true} if this reader will not block when {@code read} is called, {@code false} if unknown or blocking will occur.
     * @throws IOException Thrown if this reader is closed or some other I/O error occurs.
     * @see #read()
     * @see #read(char[], int, int)
     * @see #readLine()
     */
    @Override
    public boolean ready() throws IOException {
        checkOpen();
        skipLineFeed(false);
        return !skipLF && (end - bufPos > 0 || in.ready());
    }

    /**
     * Resets this reader's position to the last {@code mark()} location. Invocations of {@code read()} and {@code skip()} will occur from this new location.
     *
     * @throws IOException Thrown if this reader is closed or no mark has been set.
     * @see #mark(int)
     * @see #markSupported()
     */
    @Override
    public void reset() throws IOException {
        checkOpen();
        if (mark == -1) {
            throw new IOException("mark == -1");
        }
        bufPos = mark;
        pos = posMark;
        skipLF = markedSkipLF;
    }

    /**
     * Skips {@code amount} characters in this reader. Subsequent {@code read()}s will not return these characters unless {@code reset()} is used. Skipping
     * characters may invalidate a mark if {@code markLimit} is surpassed.
     *
     * @param amount The maximum number of characters to skip.
     * @return The number of characters actually skipped.
     * @throws IllegalArgumentException if {@code amount < 0}.
     * @throws IOException              if this reader is closed or some other I/O error occurs.
     * @see #mark(int)
     * @see #markSupported()
     * @see #reset()
     */
    @Override
    public long skip(final long amount) throws IOException {
        if (amount < 0) {
            throw new IllegalArgumentException();
        }
        checkOpen();
        if (amount < 1) {
            return 0;
        }
        if (!skipLineFeed(true)) {
            return 0;
        }
        if (end - bufPos >= amount) {
            bufPos += Math.toIntExact(amount);
            incPos(amount);
            return amount;
        }
        long read = end - bufPos;
        bufPos = end;
        while (read < amount) {
            if (fillBuf() == EOF) {
                incPos(read);
                return read;
            }
            if (end - bufPos >= amount - read) {
                bufPos += Math.toIntExact(amount - read);
                incPos(amount);
                return amount;
            }
            // Couldn't get all the characters, skip what we read
            read += end - bufPos;
            bufPos = end;
        }
        incPos(amount);
        return amount;
    }


    /**
     * Unwraps this instance by returning the underlying {@link Reader}.
     * <p>
     * Use with caution.
     * </p>
     *
     * @return The underlying {@link Reader}.
     * @since 2.23.0
     */
    public Reader unwrap() {
        return in;
    }

}
