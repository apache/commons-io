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

import static org.apache.commons.io.IOUtils.EMPTY_BYTE_ARRAY;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;

/**
 * Package-wide internals for input.
 */
final class Input {

    /**
     * Throws an {@link IOException} on false input.
     *
     * @param isOpen whether an input is open or not.
     * @throws IOException Thrown if {@code isOpen} is false indicating an input is closed.
     */
    static void checkOpen(final boolean isOpen) throws IOException {
        if (!isOpen) {
            throw new IOException("Closed");
        }
    }

    /**
     * Creates an empty read-only ByteBuffer.
     *
     * @return an empty read-only ByteBuffer.
     */
    static ByteBuffer emptyByteBuffer() {
        return ByteBuffer.wrap(EMPTY_BYTE_ARRAY).asReadOnlyBuffer();
    }

    /**
     * Computes the new length of a buffer that grows to honor a mark limit: double the current length, capped at the mark limit.
     * <p>
     * The doubling uses {@code long} arithmetic because {@code length * 2} overflows an {@code int} when {@code length} is 2<sup>30</sup> or more.
     * </p>
     *
     * @param length    The current buffer length.
     * @param markLimit The mark limit, greater than {@code length}.
     * @return The new buffer length.
     */
    static int growBufferLength(final int length, final int markLimit) {
        return (int) Math.min(length * 2L, markLimit);
    }

    /**
     * Converts an {@link InterruptedException} to an {@link InterruptedIOException}.
     * <p>
     * The cause of the returned InterruptedIOException is set to the original.
     * </p>
     *
     * @param e The InterruptedException to convert.
     * @return The converted InterruptedIOException.
     * @see InterruptedIOException
     * @see Throwable#initCause(Throwable)
     * @see Throwable#getCause()
     */
    static InterruptedIOException toInterruptedIOException(final InterruptedException e) {
        final InterruptedIOException iio = new InterruptedIOException(e.getMessage());
        iio.initCause(e);
        return iio;
    }
}
