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

import org.apache.commons.io.IOUtils;

/**
 * A functional, lightweight {@link Reader} that emulates
 * a reader of a specified size.
 * <p>
 * This implementation provides a lightweight
 * object for testing with an {@link Reader}
 * where the contents don't matter.
 * </p>
 * <p>
 * One use case would be for testing the handling of
 * large {@link Reader} as it can emulate that
 * scenario without the overhead of actually processing
 * large numbers of characters - significantly speeding up
 * test execution times.
 * </p>
 * <p>
 * By default, {@link #read()} returns zero for each character and bulk reads leave the array unchanged.
 * Subclasses can override {@link #processChar()} and {@link #processChars(char[], int, int)} to generate data.
 * </p>
 *
 * <pre>
 *  public class TestReader extends NullReader {
 *      public TestReader(int size) {
 *          super(size);
 *      }
 *      protected int processChar() {
 *          return 'x';
 *      }
 *      protected void processChars(char[] chars, int offset, int length) {
 *          java.util.Arrays.fill(chars, offset, offset + length, 'x');
 *      }
 *  }
 * </pre>
 * <p>
 * This class is not thread-safe.
 * </p>
 *
 * @since 1.3
 */
public class NullReader extends Reader {

    /**
     * The singleton instance.
     *
     * @since 2.12.0
     */
    public static final NullReader INSTANCE = new NullReader();

    private final long size;
    private final boolean throwEofException;
    private final boolean markSupported;

    private long position;
    private long mark = -1;
    private long readLimit;
    private boolean eof;

    /**
     * Constructs an empty reader that supports marking and returns {@code -1} at EOF.
     *
     * @since 2.7
     */
    public NullReader() {
        this(0, true, false);
    }

    /**
     * Constructs a reader of the specified size that supports marking and returns {@code -1} at EOF.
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
     * @param throwEofException Whether to throw an {@link EOFException} instead of returning {@code -1} when first reporting EOF.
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
     * Closes this Reader. Resets the internal state to
     * the initial values.
     *
     * @throws IOException If an error occurs.
     */
    @Override
    public void close() throws IOException {
        eof = false;
        position = 0;
        mark = -1;
    }

    /**
     * Handles End of File.
     *
     * @return {@code -1} if {@code throwEofException} is
     * set to {@code false}
     * @throws EOFException Thrown if {@code throwEofException} is set
     * to {@code true}.
     */
    private int doEndOfFile() throws EOFException {
        eof = true;
        if (throwEofException) {
            throw new EOFException();
        }
        return EOF;
    }

    /**
     * Gets the current position.
     *
     * @return The current position.
     */
    public long getPosition() {
        return position;
    }

    /**
     * Gets the size this {@link Reader} emulates.
     *
     * @return The size of the reader to emulate.
     */
    public long getSize() {
        return size;
    }

    /**
     * Marks the current position.
     *
     * @param readLimit The maximum number of characters that can be read or skipped while the mark remains valid.
     * @throws UnsupportedOperationException if mark is not supported.
     */
    @Override
    public synchronized void mark(final int readLimit) {
        if (!markSupported) {
            throw UnsupportedOperationExceptions.mark();
        }
        mark = position;
        this.readLimit = readLimit;
    }

    /**
     * Tests whether <em>mark</em> is supported.
     *
     * @return Whether <em>mark</em> is supported or not.
     */
    @Override
    public boolean markSupported() {
        return markSupported;
    }

    /**
     * Returns a character value for the  {@code read()} method.
     * <p>
     * This implementation returns zero.
     * </p>
     *
     * @return This implementation always returns zero.
     */
    protected int processChar() {
        // do nothing - overridable by subclass
        return 0;
    }

    /**
     * Process the characters for the {@code read(char[], offset, length)}
     * method.
     * <p>
     * This implementation leaves the character array unchanged.
     * </p>
     *
     * @param chars The character array.
     * @param offset The offset to start at.
     * @param length The number of characters.
     */
    protected void processChars(final char[] chars, final int offset, final int length) {
        // do nothing - overridable by subclass
    }

    /**
     * Reads a character.
     *
     * @return The value returned by {@link #processChar()}, or {@code -1} when first reporting EOF if {@code throwEofException} is false.
     * @throws EOFException If this read first reports EOF and {@code throwEofException} is true.
     * @throws IOException If EOF has already been reported.
     */
    @Override
    public int read() throws IOException {
        if (eof) {
            throw new IOException("Read after end of file");
        }
        if (position == size) {
            return doEndOfFile();
        }
        position++;
        return processChar();
    }

    /**
     * Reads up to {@code chars.length} characters into the specified array.
     *
     * @param chars The character array to read into.
     * @return The number of characters read, zero for an empty array, or {@code -1} when first reporting EOF if {@code throwEofException} is false.
     * @throws NullPointerException If the array is {@code null}.
     * @throws EOFException If a positive-length read first reports EOF and {@code throwEofException} is true.
     * @throws IOException If a positive-length read is attempted after EOF has already been reported.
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
     * @return The number of characters read, zero if {@code length} is zero, or {@code -1} when first reporting EOF if {@code throwEofException} is false.
     * @throws NullPointerException if the array is {@code null}.
     * @throws IndexOutOfBoundsException if {@code offset} or {@code length} are negative, or if {@code offset + length} is greater than {@code chars.length}.
     * @throws EOFException If a positive-length read first reports EOF and {@code throwEofException} is true.
     * @throws IOException If a positive-length read is attempted after EOF has already been reported.
     */
    @Override
    public int read(final char[] chars, final int offset, final int length) throws IOException {
        IOUtils.checkFromIndexSize(chars, offset, length);
        if (length == 0) {
            return 0;
        }
        if (eof) {
            throw new IOException("Read after end of file");
        }
        if (position == size) {
            return doEndOfFile();
        }
        final int returnLength = (int) Math.min(length, size - position);
        position += returnLength;
        processChars(chars, offset, returnLength);
        return returnLength;
    }

    /**
     * Restores the marked position and clears the EOF state.
     *
     * @throws UnsupportedOperationException If marking is not supported.
     * @throws IOException If no position has been marked or the read limit has been exceeded.
     */
    @Override
    public synchronized void reset() throws IOException {
        if (!markSupported) {
            throw UnsupportedOperationExceptions.reset();
        }
        if (mark < 0) {
            throw new IOException("No position has been marked");
        }
        if (position - mark > readLimit) {
            throw new IOException("Marked position [" + mark +
                    "] is no longer valid - passed the read limit [" +
                    readLimit + "]");
        }
        position = mark;
        eof = false;
    }

    /**
     * Skips up to the specified number of characters.
     *
     * <p>
     * A zero skip leaves the reader unchanged, even after EOF has been reported. Skipping the last character returns the actual count.
     * The next positive skip or nonempty read reports EOF.
     * </p>
     *
     * @param numberOfChars The non-negative number of characters to skip.
     * @return The number of characters skipped, zero for a zero request, or {@code -1} when first reporting EOF if {@code throwEofException} is false.
     * @throws IllegalArgumentException If {@code numberOfChars} is negative.
     * @throws EOFException If a positive skip first reports EOF and {@code throwEofException} is true.
     * @throws IOException If a positive skip is attempted after EOF has already been reported.
     */
    @Override
    public long skip(final long numberOfChars) throws IOException {
        if (numberOfChars < 0) {
            throw new IllegalArgumentException("Number of characters to skip is less than zero: " + numberOfChars);
        }
        if (numberOfChars == 0) {
            return 0;
        }
        if (eof) {
            throw new IOException("Skip after end of file");
        }
        if (position == size) {
            return doEndOfFile();
        }
        final long returnLength = Math.min(numberOfChars, size - position);
        position += returnLength;
        return returnLength;
    }

}
