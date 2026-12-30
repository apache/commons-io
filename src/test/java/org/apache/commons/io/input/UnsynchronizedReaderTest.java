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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link UnsynchronizedReader} directly through a minimal concrete reader.
 */
class UnsynchronizedReaderTest {

    /**
     * Supplies optionally short reads and records the buffers used by the inherited skip implementation.
     */
    private static class TestReader extends UnsynchronizedReader {

        private final StringReader source;
        private final int chunkSize;
        private final List<char[]> readBuffers = new ArrayList<>();
        private final List<Integer> readLengths = new ArrayList<>();

        /**
         * Constructs a reader that returns as many characters as requested.
         *
         * @param data The source data.
         */
        private TestReader(final String data) {
            this(data, Integer.MAX_VALUE);
        }

        /**
         * Constructs a reader with a limit on each read.
         *
         * @param data The source data.
         * @param chunkSize The maximum number of characters returned by a read.
         */
        private TestReader(final String data, final int chunkSize) {
            source = new StringReader(data);
            this.chunkSize = chunkSize;
        }

        private char[] getLastReadBuffer() {
            return readBuffers.get(readBuffers.size() - 1);
        }

        @Override
        public int read(final char[] buffer, final int offset, final int length) throws IOException {
            checkOpen();
            assertFalse(Thread.holdsLock(lock), "Reading must not hold the reader lock");
            readBuffers.add(buffer);
            readLengths.add(length);
            return source.read(buffer, offset, Math.min(length, chunkSize));
        }
    }

    /**
     * Creates input lengths, short-read sizes, and skip requests around the skip-buffer boundary.
     *
     * @return The argument combinations.
     */
    private static Stream<Arguments> skipCases() {
        final int size = IOUtils.DEFAULT_BUFFER_SIZE;
        return IntStream.of(0, 1, 7, size - 1, size, size + 1, 2 * size + 3).boxed().flatMap(dataLength ->
            IntStream.of(1, 3, size).boxed().flatMap(chunkSize ->
                Stream.of(0L, 1L, 2L, size - 1L, (long) size, size + 1L, Long.MAX_VALUE)
                    .map(amount -> Arguments.of(dataLength, chunkSize, amount))));
    }

    @Test
    void testClose() throws IOException {
        try (TestReader reader = new TestReader("abc")) {
            assertFalse(reader.isClosed());
            assertDoesNotThrow(reader::checkOpen);
            reader.close();
            assertTrue(reader.isClosed());
            assertThrows(IOException.class, reader::checkOpen);
            reader.close();
            assertTrue(reader.isClosed());
            assertThrows(IOException.class, reader::checkOpen);
        }
    }

    @Test
    void testSetClosed() throws IOException {
        try (TestReader reader = new TestReader("abc")) {
            reader.setClosed(true);
            assertTrue(reader.isClosed());
            assertThrows(IOException.class, reader::checkOpen);
            reader.setClosed(false);
            assertFalse(reader.isClosed());
            assertDoesNotThrow(reader::checkOpen);
            assertEquals('a', reader.read());
            reader.close();
            assertTrue(reader.isClosed());
            reader.setClosed(false);
            assertFalse(reader.isClosed());
            assertDoesNotThrow(reader::checkOpen);
            assertEquals('b', reader.read());
        }
    }

    @ParameterizedTest
    @MethodSource("skipCases")
    void testSkip(final int dataLength, final int chunkSize, final long amount) throws IOException {
        final StringBuilder data = new StringBuilder(dataLength);
        for (int i = 0; i < dataLength; i++) {
            data.append((char) ('a' + i % 26));
        }
        try (TestReader reader = new TestReader(data.toString(), chunkSize)) {
            final int expected = (int) Math.min(amount, dataLength);
            assertEquals(expected, reader.skip(amount));
            if (amount == 0) {
                assertTrue(reader.readBuffers.isEmpty());
            } else {
                assertFalse(reader.readBuffers.isEmpty());
                final char[] buffer = reader.readBuffers.get(0);
                assertTrue(buffer.length <= IOUtils.DEFAULT_BUFFER_SIZE);
                for (int i = 0; i < reader.readBuffers.size(); i++) {
                    assertSame(buffer, reader.readBuffers.get(i));
                    assertTrue(reader.readLengths.get(i) > 0);
                    assertTrue(reader.readLengths.get(i) <= Math.min(amount, IOUtils.DEFAULT_BUFFER_SIZE));
                    assertTrue(reader.readLengths.get(i) <= buffer.length);
                }
            }
            assertEquals(expected < dataLength ? data.charAt(expected) : EOF, reader.read());
        }
    }

    @Test
    void testSkipAfterEndOfInput() throws IOException {
        try (TestReader reader = new TestReader("abc", 1)) {
            assertEquals(3, reader.skip(Long.MAX_VALUE));
            assertEquals(0, reader.skip(1));
            assertEquals(0, reader.skip(Long.MAX_VALUE));
            assertEquals(EOF, reader.read());
            final int readCalls = reader.readBuffers.size();
            assertEquals(0, reader.skip(0));
            assertEquals(readCalls, reader.readBuffers.size());
        }
    }

    @Test
    void testSkipBufferReuseAndGrowth() throws IOException {
        final int size = IOUtils.DEFAULT_BUFFER_SIZE;
        try (TestReader reader = new TestReader(new String(new char[2 * size]))) {
            assertEquals(2, reader.skip(2));
            final char[] smallBuffer = reader.getLastReadBuffer();
            assertEquals(1, reader.skip(1));
            assertSame(smallBuffer, reader.getLastReadBuffer());
            assertEquals(4, reader.skip(4));
            final char[] largerBuffer = reader.getLastReadBuffer();
            assertNotSame(smallBuffer, largerBuffer);
            assertTrue(largerBuffer.length > smallBuffer.length);
            assertEquals(3, reader.skip(3));
            assertSame(largerBuffer, reader.getLastReadBuffer());
            assertEquals(size + 1, reader.skip(size + 1L));
            final char[] cappedBuffer = reader.getLastReadBuffer();
            assertNotSame(largerBuffer, cappedBuffer);
            assertTrue(cappedBuffer.length <= size);
            assertEquals(1, reader.skip(1));
            assertSame(cappedBuffer, reader.getLastReadBuffer());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = { 1, IOUtils.DEFAULT_BUFFER_SIZE, Long.MAX_VALUE })
    void testSkipClosed(final long amount) throws IOException {
        try (TestReader reader = new TestReader("abc")) {
            reader.close();
            assertThrows(IOException.class, () -> reader.skip(amount));
            assertTrue(reader.isClosed());
            assertTrue(reader.readBuffers.isEmpty());
            reader.setClosed(false);
            assertEquals('a', reader.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2 })
    void testSkipPropagatesReadFailure(final int successfulReads) throws IOException {
        final IOException failure = new IOException("Read failure");
        try (TestReader reader = new TestReader("abcdef", 2) {
            private int readCalls;
            private boolean failed;

            @Override
            public int read(final char[] buffer, final int offset, final int length) throws IOException {
                if (!failed && readCalls++ == successfulReads) {
                    failed = true;
                    throw failure;
                }
                return super.read(buffer, offset, length);
            }
        }) {
            assertSame(failure, assertThrows(IOException.class, () -> reader.skip(Long.MAX_VALUE)));
            assertFalse(reader.isClosed());
            assertEquals("abcdef".charAt(2 * successfulReads), reader.read());
            assertEquals(5 - 2 * successfulReads, reader.skip(Long.MAX_VALUE));
            assertEquals(EOF, reader.read());
        }
    }

    @Test
    void testSkipInterleavedWithReads() throws IOException {
        try (TestReader reader = new TestReader("abcdef", 2)) {
            assertEquals('a', reader.read());
            assertEquals(2, reader.skip(2));
            assertEquals('d', reader.read());
            final char[] buffer = new char[1];
            assertEquals(1, reader.read(buffer));
            assertEquals('e', buffer[0]);
            assertEquals(1, reader.skip(Long.MAX_VALUE));
            assertEquals(EOF, reader.read());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = { -1, Long.MIN_VALUE })
    void testSkipNegative(final long amount) throws IOException {
        for (final boolean closed : new boolean[] { false, true }) {
            try (TestReader reader = new TestReader("abc")) {
                reader.setClosed(closed);
                assertThrows(IllegalArgumentException.class, () -> reader.skip(amount));
                assertEquals(closed, reader.isClosed());
                assertTrue(reader.readBuffers.isEmpty());
                reader.setClosed(false);
                assertEquals('a', reader.read());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testSkipZero(final boolean closed) throws IOException {
        try (TestReader reader = new TestReader("abc")) {
            reader.setClosed(closed);
            assertEquals(0, reader.skip(0));
            assertEquals(closed, reader.isClosed());
            assertTrue(reader.readBuffers.isEmpty());
            reader.setClosed(false);
            assertEquals('a', reader.read());
        }
    }
}
