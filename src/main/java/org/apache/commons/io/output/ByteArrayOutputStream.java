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
package org.apache.commons.io.output;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import org.apache.commons.io.IOUtils;

/**
 * A thread-safe implementation of {@link AbstractByteArrayOutputStream} that synchronizes on the stream instance.
 *
 * <p>
 * The stream allocates additional buffers as needed without copying previously written bytes.
 * Closing this stream has no effect.
 * </p>
 *
 * @see UnsynchronizedByteArrayOutputStream
 */
//@ThreadSafe
public class ByteArrayOutputStream extends AbstractByteArrayOutputStream<ByteArrayOutputStream> {

    /**
     * Reads all remaining bytes from {@code input} into memory using an initial buffer of 1024 bytes.
     *
     * <p>
     * This method leaves {@code input} open. The caller can close it as soon as this method returns.
     * </p>
     *
     * @param input The input stream to read from.
     * @return An input stream that reads directly from the buffers.
     * @throws NullPointerException if {@code input} is {@code null}.
     * @throws IOException if an I/O error occurs while reading {@code input}.
     * @since 2.0
     * @see #toBufferedInputStream(InputStream, int)
     */
    public static InputStream toBufferedInputStream(final InputStream input)
            throws IOException {
        return toBufferedInputStream(input, DEFAULT_SIZE);
    }

    /**
     * Reads all remaining bytes from {@code input} into memory using the specified initial buffer size.
     *
     * <p>
     * This method leaves {@code input} open. The caller can close it as soon as this method returns.
     * </p>
     *
     * @param input The input stream to read from.
     * @param size The initial buffer size in bytes. Zero selects 1024 bytes.
     * @return An input stream that reads directly from the buffers.
     * @throws IllegalArgumentException if {@code size} is negative. In this case, no bytes are read.
     * @throws NullPointerException if {@code input} is {@code null}.
     * @throws IOException if an I/O error occurs while reading {@code input}.
     * @since 2.5
     * @see #toBufferedInputStream(InputStream)
     */
    public static InputStream toBufferedInputStream(final InputStream input, final int size)
        throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream(size)) {
            output.write(input);
            return output.toInputStream();
        }
    }

    /**
     * Constructs a new byte array output stream with an initial capacity of 1024 bytes.
     */
    public ByteArrayOutputStream() {
        this(DEFAULT_SIZE);
    }

    /**
     * Constructs a new byte array output stream with the specified initial capacity.
     *
     * @param size The initial capacity in bytes. Zero selects 1024 bytes.
     * @throws IllegalArgumentException if {@code size} is negative.
     */
    public ByteArrayOutputStream(final int size) {
        if (size < 0) {
            throw new IllegalArgumentException("Negative initial size: " + size);
        }
        synchronized (this) {
            needNewBuffer(size);
        }
    }

    /**
     * @see java.io.ByteArrayOutputStream#reset()
     */
    @Override
    public synchronized void reset() {
        resetImpl();
    }

    @Override
    public synchronized int size() {
        return count;
    }

    @Override
    public synchronized byte[] toByteArray() {
        return toByteArrayImpl();
    }

    @Override
    public synchronized InputStream toInputStream() {
        return toInputStream(java.io.ByteArrayInputStream::new);
    }

    /**
     * Writes {@code len} bytes from {@code b} starting at offset {@code off} to this stream.
     *
     * <p>
     * This method validates the array and range even when {@code len} is zero.
     * </p>
     *
     * @param b The source array.
     * @param off The starting offset in the array.
     * @param len The number of bytes to write.
     * @throws NullPointerException if {@code b} is {@code null}.
     * @throws IndexOutOfBoundsException if {@code off} or {@code len} is negative, or if {@code len} exceeds {@code b.length - off}.
     */
    @Override
    public void write(final byte[] b, final int off, final int len) {
        IOUtils.checkFromIndexSize(b, off, len);
        if (len == 0) {
            return;
        }
        synchronized (this) {
            writeImpl(b, off, len);
        }
    }

    /**
     * Reads all remaining bytes from {@code in} directly into this stream's buffers and leaves {@code in} open.
     *
     * @param in The input stream to read from.
     * @return The number of bytes read from {@code in}.
     * @throws NullPointerException if {@code in} is {@code null}.
     * @throws IOException if an I/O error occurs while reading {@code in}.
     * @since 1.4
     */
    @Override
    public synchronized int write(final InputStream in) throws IOException {
        return writeImpl(in);
    }

    /**
     * Writes the low eight bits of {@code b} to this stream.
     *
     * @param b The byte to write.
     */
    @Override
    public synchronized void write(final int b) {
        writeImpl(b);
    }

    /**
     * Writes the entire contents of this stream to {@code out} without closing it.
     *
     * @param out The output stream to write to.
     * @throws NullPointerException if {@code out} is {@code null}.
     * @throws IOException if an I/O error occurs while writing to {@code out}.
     * @see java.io.ByteArrayOutputStream#writeTo(OutputStream)
     */
    @Override
    public synchronized void writeTo(final OutputStream out) throws IOException {
        writeToImpl(out);
    }
}
