/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.commons.io.input;

import static org.apache.commons.io.IOUtils.EOF;

import java.io.EOFException;
import java.io.IOException;
import java.io.Reader;
import java.nio.CharBuffer;
import java.nio.ReadOnlyBufferException;
import java.util.Arrays;

import org.apache.commons.io.IOUtils;

/**
 * A lightweight {@link Reader} that generates a specified number of NUL characters without storing them.
 *
 * <p>
 * This reader is useful for testing large inputs. Skipping takes constant time, even for a reader of size {@link Long#MAX_VALUE}.
 * Closing the reader is permanent.
 * </p>
 *
 * <p>
 * By default, nonempty reads at EOF return {@code -1} and skips at EOF return zero. To simulate unexpected end of input,
 * pass {@code true} for {@code throwEofException} to {@link #NullReader(long, boolean, boolean)}. Each nonempty read or positive skip
 * that starts at EOF then throws {@link EOFException}. In both modes, an operation that consumes the last character succeeds,
 * and zero-length reads and zero skips return zero while the reader is open.
 * </p>
 *
 * <p>
 * Subclasses can override {@link #processChar()} and {@link #processChars(char[], int, int)} to generate different character data.
 * </p>
 *
 * <pre>
 * public class TestReader extends NullReader {
 *     public TestReader(long size) {
 *         super(size);
 *     }
 *
 *     protected int processChar() {
 *         return 'x';
 *     }
 *
 *     protected void processChars(char[] chars, int offset, int length) {
 *         java.util.Arrays.fill(chars, offset, offset + length, 'x');
 *     }
 * }
 * </pre>
 *
 * <p>
 * This class is not thread-safe.
 * </p>
 *
 * <h2>Compatibility changes since 2.22.0</h2>
 *
 * <p>
 * Optional improvements are choices specific to this class. Only the two behaviors controlled by {@code throwEofException} require opting in.
 * </p>
 *
 * <table class="plain">
 *   <caption>Changes in 2.23.0 by classification</caption>
 *   <thead>
 *     <tr>
 *       <th scope="col">Classification</th>
 *       <th scope="col">Changes</th>
 *     </tr>
 *   </thead>
 *   <tbody>
 *     <tr>
 *       <th scope="row">Required by {@link Reader}</th>
 *       <td>
 *         <ul>
 *           <li>{@link #close()} is permanent. Subsequent reads, skips, {@link #ready()}, {@link #mark(int)}, and {@link #reset()} throw
 *               {@link IOException}.</li>
 *           <li>By default, repeated nonempty reads at EOF return {@code -1}.</li>
 *           <li>By default, bulk reads fill only the reported range with NUL characters.</li>
 *           <li>{@link #read(CharBuffer)} throws {@link ReadOnlyBufferException} for a read-only buffer, even if it has no remaining space.</li>
 *           <li>{@link #skip(long)} throws {@link IllegalArgumentException} for negative counts.</li>
 *           <li>{@code skip(0)} returns zero on an open reader, even at EOF.</li>
 *           <li>By default, positive skips at EOF return zero.</li>
 *           <li>When marking is disabled, {@link #mark(int)} throws {@link IOException} (previously {@link UnsupportedOperationException}).</li>
 *           <li>When marking is disabled, {@link #reset()} throws {@link IOException} (previously {@link UnsupportedOperationException}).</li>
 *           <li>{@link #mark(int)} now declares {@link IOException}. Callers may need to catch or declare it when recompiling.</li>
 *         </ul>
 *       </td>
 *     </tr>
 *     <tr>
 *       <th scope="row">Correctness fixes</th>
 *       <td>
 *         <ul>
 *           <li>Constructors reject negative sizes with {@link IllegalArgumentException}.</li>
 *           <li>Bulk reads stop at the configured size without overflowing the position near {@link Long#MAX_VALUE}.</li>
 *           <li>{@link #skip(long)} limits the skip to the remaining characters without overflowing the position.</li>
 *           <li>{@link #reset()} accepts valid marks even when adding the read limit to the marked position would overflow.</li>
 *         </ul>
 *       </td>
 *     </tr>
 *     <tr>
 *       <th scope="row">Optional improvements</th>
 *       <td>
 *         <ul>
 *           <li>{@link #getPosition()} returns the final position after {@link #close()} (previously zero).</li>
 *           <li>{@link #INSTANCE} is deprecated. Use {@code new NullReader()} because closing the shared instance affects all callers.</li>
 *           <li>{@link #ready()} returns {@code true} while characters remain.</li>
 *           <li>{@link #read(CharBuffer)} rejects read-only buffers before consuming input on all supported JDKs.</li>
 *           <li>With {@code throwEofException} enabled, every nonempty read that starts at EOF throws {@link EOFException}.</li>
 *           <li>With {@code throwEofException} enabled, every positive skip that starts at EOF throws {@link EOFException}.</li>
 *         </ul>
 *       </td>
 *     </tr>
 *   </tbody>
 * </table>
 *
 * @since 1.3
 */
public class NullReader extends Reader {

    /**
     * The shared empty reader.
     *
     * @since 2.12.0
     * @deprecated Use {@link #NullReader()} to get an independent reader. Closing this instance affects all its users.
     */
    @Deprecated
    public static final NullReader INSTANCE = new NullReader();

    private final long size;
    private final boolean markSupported;
    private final boolean throwEofException;

    private long position;
    private long mark = -1;
    private long readLimit;
    private boolean closed;

    /**
     * Constructs an empty reader that supports marking and returns {@code -1} on nonempty reads.
     *
     * @since 2.7
     */
    public NullReader() {
        this(0);
    }

    /**
     * Constructs a reader of the specified size that supports marking and returns {@code -1} on nonempty reads at EOF.
     *
     * @param size The non-negative number of characters to emulate.
     * @throws IllegalArgumentException If {@code size} is negative.
     */
    public NullReader(final long size) {
        this(size, true, false);
    }

    /**
     * Constructs a reader with the specified size, mark support, and EOF behavior.
     *
     * @param size              The non-negative number of characters to emulate.
     * @param markSupported     Whether this reader supports {@link #mark(int)} and {@link #reset()}.
     * @param throwEofException Whether each nonempty read or positive skip that starts at EOF throws {@link EOFException}.
     *                          If {@code false}, these reads return {@code -1} and skips return zero.
     * @throws IllegalArgumentException If {@code size} is negative.
     */
    public NullReader(final long size, final boolean markSupported, final boolean throwEofException) {
        if (size < 0) {
            throw new IllegalArgumentException("size must not be negative: " + size);
        }
        this.size = size;
        this.markSupported = markSupported;
        this.throwEofException = throwEofException;
    }

    /**
     * Checks whether the reader can be marked or reset.
     *
     * @throws IOException If the reader is closed or marking is unsupported.
     */
    private void checkMarkSupported() throws IOException {
        Input.checkOpen(!closed);
        if (!markSupported) {
            throw new IOException("mark/reset not supported");
        }
    }

    /**
     * Closes this reader and discards any mark.
     *
     * <p>
     * Closing an already closed reader has no effect. To start over, create a new reader.
     * </p>
     *
     * @throws IOException If an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        closed = true;
        mark = -1;
    }

    /**
     * Gets the current position, which is preserved on close.
     *
     * @return The current position.
     */
    public long getPosition() {
        return position;
    }

    /**
     * Gets the size this {@link Reader} emulates.
     *
     * @return The number of characters in this reader.
     */
    public long getSize() {
        return size;
    }

    /**
     * Handles a nonempty read or positive skip at EOF.
     *
     * @param defaultValue The result for normal EOF, {@code -1} for reads or zero for skips.
     * @return The default value if {@code throwEofException} is {@code false}.
     * @throws EOFException If {@code throwEofException} is {@code true}.
     */
    private int handleEof(final int defaultValue) throws EOFException {
        if (throwEofException) {
            throw new EOFException("End of input at position " + position);
        }
        return defaultValue;
    }

    /**
     * Marks the current position, replacing any previous mark.
     *
     * @param readLimit The maximum number of characters that can be read or skipped while the mark remains valid.
     *                  A negative limit makes the mark immediately invalid.
     * @throws IOException If the reader is closed or marking is unsupported.
     */
    @Override
    public synchronized void mark(final int readLimit) throws IOException {
        checkMarkSupported();
        mark = position;
        this.readLimit = readLimit;
    }

    /**
     * Tests whether this reader supports marking.
     *
     * @return Whether this reader supports marking.
     */
    @Override
    public boolean markSupported() {
        return markSupported;
    }

    /**
     * Generates the character for {@link #read()} after the position has advanced.
     *
     * @return The character value, by default zero (NUL).
     */
    protected int processChar() {
        return 0;
    }

    /**
     * Fills the portion of the array read by {@link #read(char[], int, int)} after the position has advanced.
     * The default implementation fills it with NUL characters.
     *
     * @param chars  The destination array.
     * @param offset The starting offset in the array.
     * @param length The actual number of characters read.
     */
    protected void processChars(final char[] chars, final int offset, final int length) {
        Arrays.fill(chars, offset, offset + length, '\0');
    }

    /**
     * Reads a character.
     *
     * @return The value returned by {@link #processChar()}, or {@code -1} at EOF if {@code throwEofException} is {@code false}.
     * @throws EOFException If the read starts at EOF and {@code throwEofException} is {@code true}.
     * @throws IOException If the reader is closed.
     */
    @Override
    public int read() throws IOException {
        Input.checkOpen(!closed);
        if (position == size) {
            return handleEof(EOF);
        }
        position++;
        return processChar();
    }

    /**
     * Reads up to {@code chars.length} characters into the specified array.
     *
     * @param chars The character array to read into.
     * @return The number of characters read, zero for an empty array, or {@code -1} for a nonempty array at EOF if {@code throwEofException} is {@code false}.
     * @throws NullPointerException If the array is {@code null}.
     * @throws EOFException If the array is nonempty, the read starts at EOF, and {@code throwEofException} is {@code true}.
     * @throws IOException If the reader is closed.
     */
    @Override
    public int read(final char[] chars) throws IOException {
        return read(chars, 0, chars.length);
    }

    /**
     * Reads up to the specified number of characters into an array.
     *
     * @param chars  The character array to read into.
     * @param offset The starting offset in the array.
     * @param length The maximum number of characters to read.
     * @return The number of characters read, zero if {@code length} is zero, or {@code -1} for a positive length at EOF if {@code throwEofException} is
     *         {@code false}.
     * @throws NullPointerException If the array is {@code null}.
     * @throws IndexOutOfBoundsException If {@code offset} or {@code length} is negative or {@code length} exceeds {@code chars.length - offset}.
     * @throws EOFException If {@code length} is positive, the read starts at EOF, and {@code throwEofException} is {@code true}.
     * @throws IOException If the reader is closed.
     */
    @Override
    public int read(final char[] chars, final int offset, final int length) throws IOException {
        Input.checkOpen(!closed);
        IOUtils.checkFromIndexSize(chars, offset, length);
        if (length == 0) {
            return 0;
        }
        if (position == size) {
            return handleEof(EOF);
        }
        final int returnLength = (int) Math.min(length, size - position);
        position += returnLength;
        processChars(chars, offset, returnLength);
        return returnLength;
    }

    /**
     * Reads characters into the remaining space in the target buffer.
     *
     * @param target The destination buffer.
     * @return The number of characters read, zero if the buffer has no remaining space, or {@code -1} at EOF if the buffer has space and
     *         {@code throwEofException} is {@code false}.
     * @throws NullPointerException If the buffer is {@code null}.
     * @throws ReadOnlyBufferException If the buffer is read-only, even if it has no remaining space.
     * @throws EOFException If the buffer has remaining space, the read starts at EOF, and {@code throwEofException} is {@code true}.
     * @throws IOException If the reader is closed.
     * @since 2.23.0
     */
    @Override
    public int read(final CharBuffer target) throws IOException {
        Input.checkOpen(!closed);
        // Older JDKs may consume input before detecting a read-only buffer.
        if (target.isReadOnly()) {
            throw new ReadOnlyBufferException();
        }
        return super.read(target);
    }

    /**
     * Tests whether this reader has characters available.
     *
     * @return Whether the current position is before EOF.
     * @throws IOException If the reader is closed.
     * @since 2.23.0
     */
    @Override
    public boolean ready() throws IOException {
        Input.checkOpen(!closed);
        return position < size;
    }

    /**
     * Restores the marked position.
     *
     * @throws IOException If the reader is closed, marking is unsupported, no position has been marked, or the read limit has been exceeded.
     */
    @Override
    public synchronized void reset() throws IOException {
        checkMarkSupported();
        if (mark < 0) {
            throw new IOException("No position has been marked");
        }
        if (position - mark > readLimit) {
            throw new IOException("Marked position [" + mark + "] is no longer valid - passed the read limit [" + readLimit + "]");
        }
        position = mark;
    }

    /**
     * Skips up to the specified number of characters.
     *
     * @param numberOfChars The non-negative number of characters to skip.
     * @return The number of characters skipped, zero for a zero request, or zero at EOF if {@code throwEofException} is {@code false}.
     * @throws IllegalArgumentException If {@code numberOfChars} is negative.
     * @throws EOFException If the request is positive, the skip starts at EOF, and {@code throwEofException} is {@code true}.
     * @throws IOException If the reader is closed.
     */
    @Override
    public long skip(final long numberOfChars) throws IOException {
        Input.checkOpen(!closed);
        if (numberOfChars < 0) {
            throw new IllegalArgumentException("Number of characters to skip is less than zero: " + numberOfChars);
        }
        if (numberOfChars > 0 && position == size) {
            return handleEof(0);
        }
        final long returnLength = Math.min(numberOfChars, size - position);
        position += returnLength;
        return returnLength;
    }

}
