/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.commons.io.input;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.FilterReader;
import java.io.IOException;
import java.io.LineNumberReader;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.ReadOnlyBufferException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link BoundedReader}.
 */
class BoundedReaderTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static final String STRING_END_NO_EOL = "0\n1\n2";

    private static final String STRING_END_EOL = "0\n1\n2\n";

    @TempDir
    Path tempDir;

    private final Reader bufReader1 = new BufferedReader(new StringReader("01234567890"));

    private final Reader bufReader0 = new BufferedReader(new StringReader("01"));

    private static CharBuffer newCharBuffer(final boolean direct, final int capacity) {
        return direct ? ByteBuffer.allocateDirect(capacity * Character.BYTES).asCharBuffer() : CharBuffer.allocate(capacity);
    }

    @Test
    void testCloseTest() throws IOException {
        final AtomicBoolean closed = new AtomicBoolean();
        try (Reader sr = new BufferedReader(new StringReader("01234567890")) {
            @Override
            public void close() throws IOException {
                closed.set(true);
                super.close();
            }
        }) {

            try (BoundedReader mr = new BoundedReader(sr, 3)) {
                // nothing
            }
        }
        assertTrue(closed.get());
    }

    @Test
    void testCopyStopsAtBound() throws IOException {
        final StringWriter writer = new StringWriter();
        try (StringReader source = new StringReader("01234567890"); BoundedReader reader = new BoundedReader(source, 3)) {
            assertEquals(3, IOUtils.copy(reader, writer));
            assertEquals("012", writer.toString());
            assertEquals('3', source.read());
        }
    }

    private void testLineNumberReader(final Reader source) throws IOException {
        try (LineNumberReader reader = new LineNumberReader(new BoundedReader(source, 10_000_000))) {
            while (reader.readLine() != null) {
                // noop
            }
        }
    }

    void testLineNumberReaderAndFileReaderLastLine(final String data) throws IOException {
        final Path path = Files.createTempFile(tempDir, getClass().getSimpleName(), ".txt");
        final File file = path.toFile();
        FileUtils.write(file, data, StandardCharsets.ISO_8859_1);
        try (Reader source = Files.newBufferedReader(file.toPath())) {
            testLineNumberReader(source);
        }
    }

    @Test
    void testLineNumberReaderAndFileReaderLastLineEolNo() {
        assertTimeout(TIMEOUT, () -> testLineNumberReaderAndFileReaderLastLine(STRING_END_NO_EOL));
    }

    @Test
    void testLineNumberReaderAndFileReaderLastLineEolYes() {
        assertTimeout(TIMEOUT, () -> testLineNumberReaderAndFileReaderLastLine(STRING_END_EOL));
    }

    @Test
    void testLineNumberReaderAndStringReaderLastLineEolNo() {
        assertTimeout(TIMEOUT, () -> testLineNumberReader(new StringReader(STRING_END_NO_EOL)));
    }

    @Test
    void testLineNumberReaderAndStringReaderLastLineEolYes() {
        assertTimeout(TIMEOUT, () -> testLineNumberReader(new StringReader(STRING_END_EOL)));
    }

    @Test
    void testMarkReset() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            mr.mark(3);
            mr.read();
            mr.read();
            mr.read();
            mr.reset();
            mr.read();
            mr.read();
            mr.read();
            assertEquals(-1, mr.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2, 5 })
    void testMarkResetAfterInitialRead(final int offset) throws IOException {
        try (BoundedReader mr = new BoundedReader(new BufferedReader(new StringReader("01234567890"), 2), 10)) {
            for (int i = 0; i < offset; i++) {
                assertEquals('0' + i, mr.read());
            }
            mr.mark(2);
            for (int i = 0; i < 2; i++) {
                assertEquals('0' + offset, mr.read());
                assertEquals('1' + offset, mr.read());
                assertEquals(-1, mr.read());
                mr.reset();
            }
        }
    }

    @Test
    void testMarkResetAfterInitialSkip() throws IOException {
        try (BoundedReader mr = new BoundedReader(new BufferedReader(new StringReader("01234567890"), 2), 10)) {
            assertEquals(5, mr.skip(5));
            mr.mark(2);
            final char[] cbuf = new char[4];
            assertEquals(2, mr.read(cbuf, 0, cbuf.length));
            assertEquals('5', cbuf[0]);
            assertEquals('6', cbuf[1]);
            assertEquals(-1, mr.read());
            mr.reset();
            assertEquals('5', mr.read());
        }
    }

    @Test
    void testMarkResetFromOffset1() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            mr.mark(3);
            mr.read();
            mr.read();
            mr.read();
            assertEquals(-1, mr.read());
            mr.reset();
            mr.mark(1);
            mr.read();
            assertEquals(-1, mr.read());
        }
    }

    @Test
    void testMarkResetMarkMore() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            mr.mark(4);
            mr.read();
            mr.read();
            mr.read();
            mr.reset();
            mr.read();
            mr.read();
            mr.read();
            assertEquals(-1, mr.read());
        }
    }

    @Test
    void testMarkResetWithMarkOutsideBoundedReaderMax() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            mr.mark(4);
            mr.read();
            mr.read();
            mr.read();
            assertEquals(-1, mr.read());
        }
    }

    @Test
    void testMarkResetWithMarkOutsideBoundedReaderMaxAndInitialOffset() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            assertEquals('0', mr.read());
            mr.mark(3);
            for (int i = 0; i < 2; i++) {
                assertEquals('1', mr.read());
                assertEquals('2', mr.read());
                assertEquals(-1, mr.read());
                mr.reset();
            }
        }
    }

    @Test
    void testReadAfterSkipWithinReadAheadLimit() throws IOException {
        try (BoundedReader mr = new BoundedReader(new BufferedReader(new StringReader("01234567890"), 2), 10)) {
            assertEquals('0', mr.read());
            mr.mark(4);
            assertEquals(2, mr.skip(2));
            assertEquals('3', mr.read());
            assertEquals('4', mr.read());
            assertEquals(-1, mr.read());
            mr.reset();
            assertEquals('1', mr.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 3, 11, 12 })
    void testReadArray(final int bound) throws IOException {
        final String input = "01234567890";
        try (StringReader source = new StringReader(input); BoundedReader reader = new BoundedReader(source, bound)) {
            final char[] buffer = new char[input.length() + 1];
            Arrays.fill(buffer, 'X');
            assertEquals(0, reader.read(new char[0]));
            final int count = Math.min(bound, input.length());
            assertEquals(count == 0 ? -1 : count, reader.read(buffer));
            final char[] expected = new char[buffer.length];
            Arrays.fill(expected, 'X');
            input.getChars(0, count, expected, 0);
            assertArrayEquals(expected, buffer);
            assertEquals(-1, reader.read(buffer));
            assertArrayEquals(expected, buffer);
            assertEquals(0, reader.read(new char[0]));
            assertEquals(count < input.length() ? input.charAt(count) : -1, source.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 2, 10 })
    void testReadArrayMarkReset(final int readAheadLimit) throws IOException {
        try (BoundedReader reader = new BoundedReader(new StringReader("01234567890"), 4)) {
            assertEquals('0', reader.read());
            reader.mark(readAheadLimit);
            final int count = Math.min(readAheadLimit, 3);
            for (int i = 0; i < 2; i++) {
                final char[] buffer = new char[5];
                assertEquals(count == 0 ? -1 : count, reader.read(buffer));
                assertEquals("123".substring(0, count), new String(buffer, 0, count));
                assertEquals(-1, reader.read());
                reader.reset();
            }
        }
    }

    @Test
    void testReadArrayUpdatesCount() throws IOException {
        try (StringReader source = new StringReader("01234567890"); BoundedReader reader = new BoundedReader(source, 5)) {
            assertEquals('0', reader.read());
            final char[] buffer = new char[2];
            assertEquals(2, reader.read(buffer));
            assertArrayEquals(new char[] { '1', '2' }, buffer);
            assertEquals(1, reader.skip(1));
            assertEquals(1, reader.read(buffer, 0, buffer.length));
            assertEquals('4', buffer[0]);
            assertEquals(-1, reader.read(buffer));
            assertEquals('5', source.read());
        }
    }

    @Test
    void testReadBulkIOException() throws IOException {
        final IOException failure = new IOException("read failure");
        try (BoundedReader reader = new BoundedReader(new BrokenReader(() -> failure) {
            @Override
            public void close() {
                // Allow the read failure to be checked independently of closing.
            }
        }, 3)) {
            assertSame(failure, assertThrows(IOException.class, () -> reader.read(new char[1])));
            assertSame(failure, assertThrows(IOException.class, () -> reader.read(newCharBuffer(false, 1))));
            assertSame(failure, assertThrows(IOException.class, () -> reader.read(newCharBuffer(true, 1))));
        }
    }

    @Test
    void testReadBytesEOF() {
        assertTimeout(TIMEOUT, () -> {
            final BoundedReader mr = new BoundedReader(bufReader1, 3);
            try (BufferedReader br = new BufferedReader(mr)) {
                br.readLine();
                br.readLine();
            }
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testReadCharBuffer(final boolean direct) throws IOException {
        try (StringReader source = new StringReader("01234567890"); BoundedReader reader = new BoundedReader(source, 3)) {
            final CharBuffer target = newCharBuffer(direct, 4);
            target.put("XXXX").flip();
            assertEquals(3, reader.read(target));
            assertEquals(3, target.position());
            assertEquals(4, target.limit());
            assertEquals('0', target.get(0));
            assertEquals('1', target.get(1));
            assertEquals('2', target.get(2));
            assertEquals('X', target.get(3));
            assertEquals(-1, reader.read(target));
            assertEquals(3, target.position());
            assertEquals('X', target.get(3));
            assertEquals('3', source.read());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testReadCharBufferCharValues(final boolean direct) throws IOException {
        try (StringReader source = new StringReader("\u0000\uffffX"); BoundedReader reader = new BoundedReader(source, 2)) {
            final CharBuffer target = newCharBuffer(direct, 3);
            assertEquals(2, reader.read(target));
            assertEquals('\u0000', target.get(0));
            assertEquals('\uffff', target.get(1));
            assertEquals(-1, reader.read(target));
            assertEquals('X', source.read());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testReadCharBufferEmpty(final boolean direct) throws IOException {
        try (StringReader source = new StringReader("01"); BoundedReader reader = new BoundedReader(source, 1)) {
            final CharBuffer target = newCharBuffer(direct, 2);
            target.position(1);
            target.limit(1);
            assertEquals(0, reader.read(target));
            assertEquals(1, target.position());
            assertEquals('0', reader.read());
            assertEquals(0, reader.read(target));
            assertEquals(1, target.position());
            assertEquals(1, target.limit());
            assertEquals(0, reader.read(newCharBuffer(direct, 0)));
            assertEquals(-1, reader.read());
            assertEquals('1', source.read());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testReadCharBufferLargerThanBound(final boolean direct) throws IOException {
        // Exercise a destination much larger than the bound without relying on a particular heap size or garbage collector.
        final CharBuffer target = newCharBuffer(direct, IOUtils.DEFAULT_BUFFER_SIZE);
        target.put(3, 'X');
        try (StringReader source = new StringReader("012345"); BoundedReader reader = new BoundedReader(source, 3)) {
            assertEquals(3, reader.read(target));
            assertEquals(3, target.position());
            assertEquals('0', target.get(0));
            assertEquals('1', target.get(1));
            assertEquals('2', target.get(2));
            assertEquals('X', target.get(3));
            assertEquals(-1, reader.read(target));
            assertEquals(3, target.position());
            assertEquals('X', target.get(3));
            assertEquals('3', source.read());
        }
    }

    @ParameterizedTest
    @CsvSource({ "false, 0", "false, 2", "false, 10", "true, 0", "true, 2", "true, 10" })
    void testReadCharBufferMarkReset(final boolean direct, final int readAheadLimit) throws IOException {
        try (BoundedReader reader = new BoundedReader(new StringReader("01234567890"), 4)) {
            assertEquals('0', reader.read());
            reader.mark(readAheadLimit);
            final int count = Math.min(readAheadLimit, 3);
            for (int i = 0; i < 2; i++) {
                final CharBuffer target = newCharBuffer(direct, 5);
                assertEquals(count == 0 ? -1 : count, reader.read(target));
                target.flip();
                assertEquals("123".substring(0, count), target.toString());
                assertEquals(-1, reader.read());
                reader.reset();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({ "false, 0", "false, 3", "true, 0", "true, 3" })
    void testReadCharBufferReadOnly(final boolean direct, final int capacity) throws IOException {
        try (StringReader source = new StringReader("01"); BoundedReader reader = new BoundedReader(source, 1)) {
            final CharBuffer target = newCharBuffer(direct, capacity).asReadOnlyBuffer();
            assertThrows(ReadOnlyBufferException.class, () -> reader.read(target));
            assertEquals(0, target.position());
            assertEquals('0', reader.read());
            assertThrows(ReadOnlyBufferException.class, () -> reader.read(target));
            assertEquals(-1, reader.read());
            assertEquals('1', source.read());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testReadCharBufferShortSource(final boolean direct) throws IOException {
        try (BoundedReader reader = new BoundedReader(new StringReader("01"), 5)) {
            final CharBuffer target = newCharBuffer(direct, 4);
            assertEquals(2, reader.read(target));
            assertEquals(2, target.position());
            assertEquals('0', target.get(0));
            assertEquals('1', target.get(1));
            assertEquals(-1, reader.read(target));
            assertEquals(2, target.position());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testReadCharBufferSlice(final boolean direct) throws IOException {
        final CharBuffer parent = newCharBuffer(direct, 8);
        parent.put("XXXXXXXX");
        parent.position(2);
        parent.limit(7);
        final CharBuffer target = parent.slice();
        target.position(1);
        target.limit(3);
        target.mark();
        try (StringReader source = new StringReader("012345"); BoundedReader reader = new BoundedReader(source, 3)) {
            assertEquals(2, reader.read(target));
            assertEquals(3, target.position());
            assertEquals(3, target.limit());
            assertEquals(2, parent.position());
            assertEquals(7, parent.limit());
            parent.clear();
            assertEquals("XXX01XXX", parent.toString());
            target.reset();
            assertEquals(1, target.position());
            assertEquals(1, reader.read(target));
            assertEquals(2, target.position());
            assertEquals(-1, reader.read(target));
            assertEquals(2, target.position());
            assertEquals("XXX21XXX", parent.toString());
            assertEquals('3', source.read());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testReadCharBufferUpdatesCount(final boolean direct) throws IOException {
        try (StringReader source = new StringReader("01234567890"); BoundedReader reader = new BoundedReader(source, 5)) {
            assertEquals('0', reader.read());
            final CharBuffer target = newCharBuffer(direct, 2);
            assertEquals(2, reader.read(target));
            target.flip();
            assertEquals("12", target.toString());
            assertEquals(1, reader.skip(1));
            target.clear();
            assertEquals(1, reader.read(target));
            assertEquals('4', target.get(0));
            assertEquals(-1, reader.read(new char[1]));
            assertEquals(-1, reader.read());
            assertEquals('5', source.read());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testReadCharBufferZeroBound(final boolean direct) throws IOException {
        try (StringReader source = new StringReader("01"); BoundedReader reader = new BoundedReader(source, 0)) {
            final CharBuffer target = newCharBuffer(direct, 2);
            assertEquals(-1, reader.read(target));
            assertEquals(0, target.position());
            assertEquals('0', source.read());
        }
    }

    @Test
    void testReadMulti() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            final char[] cbuf = new char[4];
            Arrays.fill(cbuf, 'X');
            final int read = mr.read(cbuf, 0, 4);
            assertEquals(3, read);
            assertEquals('0', cbuf[0]);
            assertEquals('1', cbuf[1]);
            assertEquals('2', cbuf[2]);
            assertEquals('X', cbuf[3]);
        }
    }

    @Test
    void testReadMultiWithOffset() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            final char[] cbuf = new char[4];
            Arrays.fill(cbuf, 'X');
            final int read = mr.read(cbuf, 1, 2);
            assertEquals(2, read);
            assertEquals('X', cbuf[0]);
            assertEquals('0', cbuf[1]);
            assertEquals('1', cbuf[2]);
            assertEquals('X', cbuf[3]);
        }
    }

    @Test
    void testReadNullBuffers() throws IOException {
        try (BoundedReader reader = new BoundedReader(new StringReader("01"), 1)) {
            assertThrows(NullPointerException.class, () -> reader.read((char[]) null));
            assertThrows(NullPointerException.class, () -> reader.read((CharBuffer) null));
            assertEquals('0', reader.read());
            assertThrows(NullPointerException.class, () -> reader.read((char[]) null));
            assertThrows(NullPointerException.class, () -> reader.read((CharBuffer) null));
            assertEquals(-1, reader.read());
        }
    }

    @Test
    void testReadTillEnd() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            mr.read();
            mr.read();
            mr.read();
            assertEquals(-1, mr.read());
        }
    }

    @Test
    void testResetAfterInvalidatedMarkPreservesLimit() throws IOException {
        try (BoundedReader reader = new BoundedReader(new BufferedReader(new StringReader("abc"), 1), 2)) {
            reader.mark(1);
            assertEquals(2, reader.skip(2));
            assertThrows(IOException.class, reader::reset);
            assertEquals(0, reader.skip(1));
            assertEquals(-1, reader.read());
        }
    }

    @Test
    void testResetBeforeMark() throws IOException {
        try (BoundedReader reader = new BoundedReader(new StringReader("abc"), 1)) {
            assertEquals('a', reader.read());
            reader.reset();
            assertEquals('a', reader.read());
            assertEquals(-1, reader.read());
        }
    }

    @Test
    void testResetFailurePreservesLimit() throws IOException {
        try (BoundedReader reader = new BoundedReader(new BufferedReader(new StringReader("abc")), 1)) {
            assertEquals('a', reader.read());
            assertThrows(IOException.class, reader::reset);
            assertEquals(-1, reader.read());
        }
    }

    @Test
    void testResetFailurePreservesRemainingLimit() throws IOException {
        try (BoundedReader reader = new BoundedReader(new BufferedReader(new StringReader("abc")), 2)) {
            assertEquals('a', reader.read());
            assertThrows(IOException.class, reader::reset);
            assertEquals('b', reader.read());
            assertEquals(-1, reader.read());
        }
    }

    @Test
    void testShortReader() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader0, 3)) {
            mr.read();
            mr.read();
            assertEquals(-1, mr.read());
        }
    }

    @Test
    void testSkipDoesNotExceedBound() throws IOException {
        try (BoundedReader mr = new BoundedReader(new StringReader("01234567890"), 3)) {
            assertEquals(3, mr.skip(100));
            assertEquals(-1, mr.read());
        }
    }

    @Test
    void testSkipDoesNotOverflowCharsRead() throws IOException {
        try (BoundedReader mr = new BoundedReader(new StringReader("01234567890"), 3)) {
            assertEquals(3, mr.skip(Long.MAX_VALUE));
            assertEquals(-1, mr.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2, 5 })
    void testSkipIgnoresReadAheadLimit(final int offset) throws IOException {
        try (BoundedReader mr = new BoundedReader(new StringReader("01234567890"), 10)) {
            assertEquals(offset, mr.skip(offset));
            mr.mark(2);
            assertEquals(3, mr.skip(3));
            assertEquals(7 - offset, mr.skip(Long.MAX_VALUE));
            assertEquals(0, mr.skip(1));
            mr.reset();
            assertEquals('0' + offset, mr.read());
        }
    }

    @Test
    void testSkipTest() throws IOException {
        try (BoundedReader mr = new BoundedReader(bufReader1, 3)) {
            mr.skip(2);
            mr.read();
            assertEquals(-1, mr.read());
        }
    }

    @Test
    void testSkipUsesActualSkippedCount() throws IOException {
        try (BoundedReader mr = new BoundedReader(new FilterReader(new StringReader("01234567890")) {
            @Override
            public long skip(final long n) throws IOException {
                return super.skip(Math.min(n, 2));
            }
        }, 5)) {
            assertEquals(2, mr.skip(5));
            assertEquals('2', mr.read());
        }
    }

    @Test
    void testSkipWithMarkUsesActualSkippedCount() throws IOException {
        try (BoundedReader mr = new BoundedReader(new FilterReader(new StringReader("01234567890")) {
            @Override
            public long skip(final long n) throws IOException {
                return super.skip(Math.min(n, 2));
            }
        }, 5)) {
            mr.mark(1);
            assertEquals(2, mr.skip(4));
            assertEquals(2, mr.skip(4));
            assertEquals(1, mr.skip(4));
            assertEquals(0, mr.skip(1));
            mr.reset();
            assertEquals('0', mr.read());
        }
    }

    @Test
    void testSkipWithZeroReadAheadLimit() throws IOException {
        try (BoundedReader mr = new BoundedReader(new StringReader("01234567890"), 3)) {
            mr.mark(0);
            assertEquals(2, mr.skip(2));
            assertEquals(1, mr.skip(2));
            assertEquals(0, mr.skip(1));
        }
    }
}
