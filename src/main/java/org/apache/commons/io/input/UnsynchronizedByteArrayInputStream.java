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

import java.io.ByteArrayInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.Objects;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.build.AbstractOrigin;
import org.apache.commons.io.build.AbstractStreamBuilder;

/**
 * This is an alternative to {@link ByteArrayInputStream} which removes the synchronization overhead for non-concurrent access; as such this class is
 * not thread-safe.
 * <p>
 * To build an instance, use {@link Builder}.
 * </p>
 *
 * @see Builder
 * @see ByteArrayInputStream
 * @since 2.7
 */
//@NotThreadSafe
public class UnsynchronizedByteArrayInputStream extends InputStream {

    // @formatter:off
    /**
     * Builds a new {@link UnsynchronizedByteArrayInputStream}.
     *
     * <p>
     * Using a Byte Array:
     * </p>
     * <pre>{@code
     * UnsynchronizedByteArrayInputStream s = UnsynchronizedByteArrayInputStream.builder()
     *   .setByteArray(byteArray)
     *   .setOffset(0)
     *   .setLength(byteArray.length)
     *   .get();
     * }
     * </pre>
     * <p>
     * Using File IO:
     * </p>
     * <pre>{@code
     * UnsynchronizedByteArrayInputStream s = UnsynchronizedByteArrayInputStream.builder()
     *   .setFile(file)
     *   .setOffset(0)
     *   .setLength(byteArray.length)
     *   .get();
     * }
     * </pre>
     * <p>
     * Using NIO Path:
     * </p>
     * <pre>{@code
     * UnsynchronizedByteArrayInputStream s = UnsynchronizedByteArrayInputStream.builder()
     *   .setPath(path)
     *   .setOffset(0)
     *   .setLength(byteArray.length)
     *   .get();
     * }
     * </pre>
     *
     * @see #get()
     */
    // @formatter:on
    public static class Builder extends AbstractStreamBuilder<UnsynchronizedByteArrayInputStream, Builder> {

        private int offset;
        private int length;

        /**
         * Constructs a builder of {@link UnsynchronizedByteArrayInputStream}.
         */
        public Builder() {
            // empty
        }

        /**
         * Builds a new {@link UnsynchronizedByteArrayInputStream}.
         * <p>
         * You must set an aspect that supports {@code byte[]} on this builder, otherwise, this method throws an exception.
         * </p>
         * <p>
         * This builder uses the following aspects:
         * </p>
         * <ul>
         * <li>{@code byte[]}</li>
         * <li>offset</li>
         * <li>length</li>
         * </ul>
         *
         * @return A new instance.
         * @throws UnsupportedOperationException if the origin cannot provide a {@code byte[]}.
         * @throws IllegalStateException         if the {@code origin} is {@code null}.
         * @throws IOException                   if an I/O error occurs converting to an {@code byte[]} using {@link AbstractOrigin#getByteArray()}.
         * @see AbstractOrigin#getByteArray()
         * @see #getUnchecked()
         */
        @Override
        public UnsynchronizedByteArrayInputStream get() throws IOException {
            return new UnsynchronizedByteArrayInputStream(this);
        }

        @Override
        public Builder setByteArray(final byte[] origin) {
            length = Objects.requireNonNull(origin, "origin").length;
            return super.setByteArray(origin);
        }

        /**
         * Sets the maximum number of bytes to read.
         *
         * <p>
         * If fewer bytes remain at the configured offset, the stream contains only those bytes.
         * </p>
         *
         * @param length The maximum number of bytes to read.
         * @return {@code this} instance.
         * @throws IllegalArgumentException if {@code length} is negative.
         */
        public Builder setLength(final int length) {
            if (length < 0) {
                throw new IllegalArgumentException("length cannot be negative");
            }
            this.length = length;
            return this;
        }

        /**
         * Sets the offset of the first byte to read.
         *
         * <p>
         * An offset at or beyond the end of the array produces an empty stream.
         * </p>
         *
         * @param offset The zero-based offset into the byte array.
         * @return {@code this} instance.
         * @throws IllegalArgumentException if {@code offset} is negative.
         */
        public Builder setOffset(final int offset) {
            if (offset < 0) {
                throw new IllegalArgumentException("offset cannot be negative");
            }
            this.offset = offset;
            return this;
        }

    }

    /**
     * The end of stream marker.
     */
    public static final int END_OF_STREAM = -1;

    /**
     * Constructs a new {@link Builder}.
     *
     * @return A new {@link Builder}.
     */
    public static Builder builder() {
        return new Builder();
    }

    private static int minPosLen(final byte[] data, final int defaultValue) {
        requireNonNegative(defaultValue, "defaultValue");
        return Math.min(defaultValue, data.length > 0 ? data.length : defaultValue);
    }

    private static int requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " cannot be negative");
        }
        return value;
    }

    /**
     * The underlying data buffer.
     */
    private final byte[] data;

    /**
     * End Of Data.
     *
     * Similar to data.length, which is the last readable offset + 1.
     */
    private final int eod;

    /**
     * Current offset in the data buffer.
     */
    private int offset;

    /**
     * The current mark (if any).
     */
    private int markedOffset;

    private UnsynchronizedByteArrayInputStream(final Builder builder) throws IOException {
        this(builder.getByteArray(), builder.offset, builder.length);
    }

    /**
     * Constructs a new byte array input stream.
     *
     * @param data The buffer.
     * @deprecated Use {@link #builder()}, {@link Builder}, and {@link Builder#get()}.
     */
    @Deprecated
    public UnsynchronizedByteArrayInputStream(final byte[] data) {
        this(data, data.length, 0, 0);
    }

    /**
     * Constructs a new byte array input stream.
     *
     * @param data   The buffer.
     * @param offset The offset into the buffer.
     * @throws IllegalArgumentException if the offset is less than zero.
     * @deprecated Use {@link #builder()}, {@link Builder}, and {@link Builder#get()}.
     */
    @Deprecated
    public UnsynchronizedByteArrayInputStream(final byte[] data, final int offset) {
        this(data, data.length, Math.min(requireNonNegative(offset, "offset"), minPosLen(data, offset)), minPosLen(data, offset));
    }

    /**
     * Constructs a new byte array input stream.
     *
     * <p>
     * The stream contains up to {@code length} bytes starting at {@code offset}. An offset at or beyond the end of the array produces an empty stream.
     * </p>
     *
     * @param data   The buffer.
     * @param offset The zero-based offset of the first byte to read.
     * @param length The maximum number of bytes to read, limited to the bytes remaining from {@code offset}.
     * @throws IllegalArgumentException if {@code offset} or {@code length} is negative.
     * @deprecated Use {@link #builder()}, {@link Builder}, and {@link Builder#get()}.
     */
    @Deprecated
    public UnsynchronizedByteArrayInputStream(final byte[] data, final int offset, final int length) {
        requireNonNegative(offset, "offset");
        requireNonNegative(length, "length");
        this.data = Objects.requireNonNull(data, "data");
        // Use long arithmetic: offset + length can exceed Integer.MAX_VALUE.
        this.eod = (int) Math.min((long) minPosLen(data, offset) + length, data.length);
        this.offset = minPosLen(data, offset);
        this.markedOffset = minPosLen(data, offset);
    }

    private UnsynchronizedByteArrayInputStream(final byte[] data, final int eod, final int offset, final int markedOffset) {
        this.data = Objects.requireNonNull(data, "data");
        this.eod = eod;
        this.offset = offset;
        this.markedOffset = markedOffset;
    }

    @Override
    public int available() {
        return remaining();
    }

    @SuppressWarnings("sync-override")
    @Override
    public void mark(final int readLimit) {
        this.markedOffset = this.offset;
    }

    @Override
    public boolean markSupported() {
        return true;
    }

    @Override
    public int read() {
        return offset < eod ? data[offset++] & 0xff : END_OF_STREAM;
    }

    @Override
    public int read(final byte[] dest) {
        Objects.requireNonNull(dest, "dest");
        return read(dest, 0, dest.length);
    }

    @Override
    public int read(final byte[] dest, final int off, final int len) {
        IOUtils.checkFromIndexSize(dest, off, len);
        if (len == 0) {
            return 0;
        }

        if (offset >= eod) {
            return END_OF_STREAM;
        }

        int actualLen = eod - offset;
        if (len < actualLen) {
            actualLen = len;
        }
        if (actualLen <= 0) {
            return 0;
        }
        System.arraycopy(data, offset, dest, off, actualLen);
        offset += actualLen;
        return actualLen;
    }

    /**
     * Reads all remaining bytes from this input stream.
     * <p>
     * This method copies directly from the underlying byte array. On Java 9 and later, it overrides {@code InputStream.readAllBytes()}; it is not annotated
     * with {@code @Override} because this class compiles on Java 8.
     * </p>
     *
     * @return A new byte array containing the remaining bytes, empty at the end of the stream.
     * @since 2.23.0
     */
    // No @Override: the superclass method is new in Java 9.
    public byte[] readAllBytes() {
        if (offset >= eod) {
            return IOUtils.EMPTY_BYTE_ARRAY;
        }
        final byte[] result = Arrays.copyOfRange(data, offset, eod);
        offset = eod;
        return result;
    }

    /**
     * Reads up to {@code len} bytes from this input stream into the given array.
     * <p>
     * Unlike {@link #read(byte[], int, int)}, this method returns {@code 0} instead of {@code -1} at the end of the stream.
     * </p>
     * <p>
     * This method copies directly from the underlying byte array. On Java 9 and later, it overrides {@code InputStream.readNBytes(byte[], int, int)}; it is not
     * annotated with {@code @Override} because this class compiles on Java 8.
     * </p>
     *
     * @param dest The destination array.
     * @param off  The start offset in {@code dest}.
     * @param len  The maximum number of bytes to read.
     * @return The number of bytes read, which is less than {@code len} only when the end of the stream is reached.
     * @throws NullPointerException      if {@code dest} is {@code null}.
     * @throws IndexOutOfBoundsException if {@code off} or {@code len} are negative, or if {@code off + len} is greater than {@code dest.length}.
     * @since 2.23.0
     */
    // No @Override: the superclass method is new in Java 9.
    public int readNBytes(final byte[] dest, final int off, final int len) {
        final int n = read(dest, off, len);
        return n == END_OF_STREAM ? 0 : n;
    }

    /**
     * Reads up to {@code len} bytes from this input stream.
     * <p>
     * This method copies directly from the underlying byte array. On Java 11 and later, it overrides {@code InputStream.readNBytes(int)}; it is not annotated
     * with {@code @Override} because this class compiles on Java 8.
     * </p>
     *
     * @param len The maximum number of bytes to read.
     * @return A new byte array containing the bytes read, shorter than {@code len} only when the end of the stream is reached.
     * @throws IllegalArgumentException if {@code len} is negative.
     * @since 2.23.0
     */
    // No @Override: the superclass method is new in Java 11.
    public byte[] readNBytes(final int len) {
        if (len < 0) {
            throw new IllegalArgumentException("len < 0");
        }
        final int actualLen = Math.min(len, remaining());
        if (actualLen == 0) {
            return IOUtils.EMPTY_BYTE_ARRAY;
        }
        final byte[] result = Arrays.copyOfRange(data, offset, offset + actualLen);
        offset += actualLen;
        return result;
    }

    /**
     * Gets the exact number of bytes left in this stream.
     * <p>
     * Internal callers use this instead of {@link #available()}, which a subclass may override and which is only an estimate by contract.
     * </p>
     *
     * @return The number of bytes left, never negative.
     */
    private int remaining() {
        return offset < eod ? eod - offset : 0;
    }

    @SuppressWarnings("sync-override")
    @Override
    public void reset() {
        this.offset = this.markedOffset;
    }

    /**
     * Skips up to {@code n} bytes from this input stream.
     *
     * <p>
     * The number of bytes skipped is limited to the remaining data. This method returns {@code 0} at the end of the stream and does not advance beyond it.
     * </p>
     *
     * <p>
     * Unlike {@link ByteArrayInputStream#skip(long)}, this method rejects negative counts instead of returning {@code 0}, as permitted by
     * {@link InputStream#skip(long)}.
     * </p>
     *
     * @param n The number of bytes to skip.
     * @return The number of bytes skipped, which is never negative.
     * @throws IllegalArgumentException if {@code n} is negative.
     */
    @Override
    public long skip(final long n) {
        if (n < 0) {
            throw new IllegalArgumentException("Skipping backward is not supported");
        }
        if (offset >= eod) {
            return 0;
        }
        final int actualSkip = (int) Math.min(n, eod - offset);
        offset += actualSkip;
        return actualSkip;
    }

    /**
     * Skips exactly {@code n} bytes from this input stream.
     * <p>
     * If {@code n} is zero or negative, no bytes are skipped. If fewer than {@code n} bytes remain, this method moves to the end of the stream and throws an
     * {@link EOFException}.
     * </p>
     * <p>
     * On Java 12 and later, this method overrides {@code InputStream.skipNBytes(long)}; it is not annotated with {@code @Override} because this class compiles
     * on Java 8.
     * </p>
     *
     * @param n The number of bytes to skip.
     * @throws EOFException if the end of the stream is reached before {@code n} bytes are skipped.
     * @throws IOException  declared for compatibility with {@code InputStream.skipNBytes(long)}.
     * @since 2.23.0
     */
    // No @Override: the superclass method is new in Java 12.
    public void skipNBytes(final long n) throws IOException {
        if (n <= 0) {
            return;
        }
        final int remaining = remaining();
        if (n > remaining) {
            offset += remaining;
            throw new EOFException();
        }
        offset += (int) n;
    }

    /**
     * Writes all remaining bytes from this input stream to the given output stream.
     * <p>
     * This method writes directly from the underlying byte array in a single call to {@link OutputStream#write(byte[], int, int)}. On Java 9 and later, it
     * overrides {@code InputStream.transferTo(OutputStream)}; it is not annotated with {@code @Override} because this class compiles on Java 8.
     * </p>
     *
     * @param out The output stream.
     * @return The number of bytes transferred.
     * @throws NullPointerException if {@code out} is {@code null}.
     * @throws IOException          if an I/O error occurs when writing.
     * @since 2.23.0
     */
    // No @Override: the superclass method is new in Java 9.
    public long transferTo(final OutputStream out) throws IOException {
        Objects.requireNonNull(out, "out");
        final int len = remaining();
        if (len > 0) {
            out.write(data, offset, len);
            offset += len;
        }
        return len;
    }
}
