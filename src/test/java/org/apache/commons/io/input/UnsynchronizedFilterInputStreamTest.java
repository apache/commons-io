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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests {@link UnsynchronizedFilterInputStream}.
 * <p>
 * Provenance: Apache Harmony and modified.
 * </p>
 */
class UnsynchronizedFilterInputStreamTest {

    /**
     * Creates a stream containing the bytes 1, 2, and 3.
     *
     * @return A new stream.
     * @throws IOException Thrown on construction failure.
     */
    private static UnsynchronizedFilterInputStream createInputStream() throws IOException {
        return UnsynchronizedFilterInputStream.builder().setByteArray(new byte[] { 1, 2, 3 }).get();
    }

    /**
     * Tests {@link UnsynchronizedFilterInputStream#available()} as the source is consumed.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void testAvailable() throws IOException {
        try (UnsynchronizedFilterInputStream input = createInputStream()) {
            assertEquals(3, input.available());
            assertEquals(1, input.read());
            assertEquals(2, input.available());
            assertEquals(2, input.skip(2));
            assertEquals(0, input.available());
        }
    }

    @Test
    void testBuilderRequiresOrigin() {
        assertThrows(IllegalStateException.class, UnsynchronizedFilterInputStream.builder()::get);
    }

    /**
     * Tests that {@link UnsynchronizedFilterInputStream#close()} closes the source.
     *
     * @param directory The temporary directory.
     * @throws IOException Thrown on test failure.
     */
    @Test
    void testClose(@TempDir final Path directory) throws IOException {
        final Path file = Files.write(directory.resolve("test.bin"), new byte[] { 1 });
        try (InputStream source = Files.newInputStream(file);
             UnsynchronizedFilterInputStream input = UnsynchronizedFilterInputStream.builder().setInputStream(source).get()) {
            input.close();
            assertThrows(IOException.class, source::read);
            assertThrows(IOException.class, input::read);
        }
    }

    @Test
    void testIOExceptionPropagation() {
        final IOException failure = new IOException("Source failed");
        final UnsynchronizedFilterInputStream input = new UnsynchronizedFilterInputStream(new BrokenInputStream(() -> failure));
        assertSame(failure, assertThrows(IOException.class, input::available));
        assertSame(failure, assertThrows(IOException.class, input::read));
        assertSame(failure, assertThrows(IOException.class, () -> input.read(new byte[1])));
        assertSame(failure, assertThrows(IOException.class, () -> input.read(new byte[3], 1, 1)));
        assertSame(failure, assertThrows(IOException.class, input::reset));
        assertSame(failure, assertThrows(IOException.class, () -> input.skip(1)));
        assertSame(failure, assertThrows(IOException.class, input::close));
    }

    /**
     * Tests {@link UnsynchronizedFilterInputStream#mark(int)} and {@link UnsynchronizedFilterInputStream#reset()} at a nonzero position.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void testMarkAndReset() throws IOException {
        try (UnsynchronizedFilterInputStream input = createInputStream()) {
            assertTrue(input.markSupported());
            assertEquals(1, input.read());
            input.mark(2);
            assertEquals(2, input.read());
            assertEquals(3, input.read());
            input.reset();
            assertEquals(2, input.read());
            assertEquals(3, input.read());
            assertEquals(EOF, input.read());
        }
    }

    @Test
    void testMarkForwardsReadLimit() throws IOException {
        try (UnsynchronizedFilterInputStream input = new UnsynchronizedFilterInputStream(new NullInputStream(4))) {
            input.mark(2);
            assertEquals(2, input.skip(2));
            input.reset();
            assertEquals(3, input.skip(3));
            assertThrows(IOException.class, input::reset);
        }
    }

    /**
     * Tests {@link UnsynchronizedFilterInputStream#markSupported()} and {@link UnsynchronizedFilterInputStream#reset()} when the source cannot reset.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void testMarkNotSupported() throws IOException {
        try (UnsynchronizedFilterInputStream input = new UnsynchronizedFilterInputStream(ClosedInputStream.INSTANCE)) {
            assertFalse(input.markSupported());
            input.mark(1);
            assertThrows(IOException.class, input::reset);
        }
    }

    /**
     * Tests {@link UnsynchronizedFilterInputStream#read()} with unsigned byte values and EOF.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void testRead() throws IOException {
        try (UnsynchronizedFilterInputStream input = UnsynchronizedFilterInputStream.builder().setByteArray(new byte[] { 0, (byte) 0xFF }).get()) {
            assertEquals(0, input.read());
            assertEquals(255, input.read());
            assertEquals(EOF, input.read());
        }
    }

    /**
     * Tests {@link UnsynchronizedFilterInputStream#read(byte[])} with a short final read.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void testReadByteArray() throws IOException {
        try (UnsynchronizedFilterInputStream input = createInputStream()) {
            final byte[] buffer = new byte[2];
            assertEquals(0, input.read(new byte[0]));
            assertEquals(2, input.read(buffer));
            assertArrayEquals(new byte[] { 1, 2 }, buffer);
            assertEquals(1, input.read(buffer));
            assertArrayEquals(new byte[] { 3, 2 }, buffer);
            assertEquals(EOF, input.read(buffer));
            assertArrayEquals(new byte[] { 3, 2 }, buffer);
        }
    }

    @Test
    void testReadByteArrayUsesOverriddenRead() throws IOException {
        final byte[] buffer = { -1, -1, -1 };
        try (UnsynchronizedFilterInputStream input = new UnsynchronizedFilterInputStream(new ByteArrayInputStream(new byte[] { 1, 2, 3 })) {
            @Override
            public int read(final byte[] bytes, final int offset, final int length) throws IOException {
                assertSame(buffer, bytes);
                assertEquals(0, offset);
                assertEquals(buffer.length, length);
                return super.read(bytes, offset, Math.min(length, 2));
            }
        }) {
            assertEquals(2, input.read(buffer));
            assertArrayEquals(new byte[] { 1, 2, -1 }, buffer);
            assertEquals(3, input.read());
        }
    }

    /**
     * Tests {@link UnsynchronizedFilterInputStream#read(byte[], int, int)} with a nonzero offset and untouched bytes on both sides.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void testReadByteArrayWithOffset() throws IOException {
        try (UnsynchronizedFilterInputStream input = createInputStream()) {
            final byte[] buffer = { -1, -1, -1, -1 };
            assertEquals(0, input.read(buffer, 1, 0));
            assertArrayEquals(new byte[] { -1, -1, -1, -1 }, buffer);
            assertEquals(2, input.read(buffer, 1, 2));
            assertArrayEquals(new byte[] { -1, 1, 2, -1 }, buffer);
            assertEquals(1, input.read(buffer, 1, 2));
            assertArrayEquals(new byte[] { -1, 3, 2, -1 }, buffer);
            assertEquals(EOF, input.read(buffer, 1, 2));
            assertArrayEquals(new byte[] { -1, 3, 2, -1 }, buffer);
        }
    }

    /**
     * Tests the return value of {@link UnsynchronizedFilterInputStream#skip(long)} and the resulting stream position.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void testSkip() throws IOException {
        try (UnsynchronizedFilterInputStream input = createInputStream()) {
            assertEquals(0, input.skip(0));
            assertEquals(1, input.skip(1));
            assertEquals(2, input.read());
            assertEquals(1, input.skip(4));
            assertEquals(0, input.skip(1));
            assertEquals(EOF, input.read());
        }
    }

    @Test
    void testSkipBeyondIntegerMaxValue() throws IOException {
        final long count = (long) Integer.MAX_VALUE + 1;
        try (UnsynchronizedFilterInputStream input = new UnsynchronizedFilterInputStream(new NullInputStream(count + 1))) {
            assertEquals(count, input.skip(count));
            assertEquals(1, input.available());
        }
    }
}
