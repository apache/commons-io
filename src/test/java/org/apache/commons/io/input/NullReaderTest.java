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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.EOFException;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.ReadOnlyBufferException;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link NullReader}.
 */
class NullReaderTest {

    private static final class TestNullReader extends NullReader {
        TestNullReader(final int size) {
            super(size);
        }

        @Override
        protected int processChar() {
            return (int) getPosition() - 1;
        }

        @Override
        protected void processChars(final char[] chars, final int offset, final int length) {
            final int startPos = (int) getPosition() - length;
            for (int i = 0; i < length; i++) {
                chars[offset + i] = (char) (startPos + i);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testClose(final boolean markSupported) throws IOException {
        final NullReader reader = new NullReader(2, markSupported, false);
        assertEquals(0, reader.read());
        if (markSupported) {
            reader.mark(1);
        }
        reader.close();
        reader.close();
        assertThrows(IOException.class, reader::read);
        assertThrows(IOException.class, () -> reader.read(new char[1]));
        assertThrows(IOException.class, () -> reader.read(new char[0]));
        assertThrows(IOException.class, () -> reader.read(new char[1], 0, 1));
        assertThrows(IOException.class, () -> reader.read(new char[1], 1, 0));
        assertThrows(IOException.class, () -> reader.read(CharBuffer.allocate(1)));
        assertThrows(IOException.class, () -> reader.read(CharBuffer.allocate(0)));
        assertThrows(IOException.class, () -> reader.skip(1));
        assertThrows(IOException.class, () -> reader.skip(0));
        assertThrows(IOException.class, reader::ready);
        assertThrows(IOException.class, () -> reader.mark(1));
        assertThrows(IOException.class, reader::reset);
        assertEquals(1, reader.getPosition());
        assertEquals(2, reader.getSize());
        assertEquals(markSupported, reader.markSupported());
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1})
    void testConstructorNegativeSize(final long size) {
        assertThrows(IllegalArgumentException.class, () -> new NullReader(size));
        assertThrows(IllegalArgumentException.class, () -> new NullReader(size, false, false));
        assertThrows(IllegalArgumentException.class, () -> new NullReader(size, false, true));
        assertThrows(IllegalArgumentException.class, () -> new NullReader(size, true, false));
        assertThrows(IllegalArgumentException.class, () -> new NullReader(size, true, true));
    }

    @Test
    void testDeprecatedSingleton() throws ReflectiveOperationException {
        final Field instance = NullReader.class.getField("INSTANCE");
        assertTrue(instance.isAnnotationPresent(Deprecated.class));
        assertNotNull(instance.get(null));
    }

    @Test
    void testEmptyReader() throws IOException {
        try (NullReader reader = new NullReader()) {
            assertTrue(reader.markSupported());
            assertFalse(reader.ready());
            assertEquals(0, reader.getSize());
            reader.mark(0);
            assertEquals(-1, reader.read());
            assertEquals(0, reader.skip(Long.MAX_VALUE));
            reader.reset();
            assertEquals(-1, reader.read());
            assertEquals(0, reader.getPosition());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testEofException(final boolean markSupported) throws IOException {
        try (NullReader reader = new NullReader(2, markSupported, true)) {
            assertEquals(markSupported, reader.markSupported());
            assertEquals(0, reader.read());
            final char[] chars = {'a', 'b', 'c'};
            assertEquals(1, reader.read(chars, 1, 2));
            assertArrayEquals(new char[] {'a', 0, 'c'}, chars);
            assertFalse(reader.ready());
            assertThrowsExactly(EOFException.class, reader::read);
            assertThrowsExactly(EOFException.class, () -> reader.read(chars));
            assertThrowsExactly(EOFException.class, () -> reader.read(chars, 0, 1));
            assertThrowsExactly(EOFException.class, () -> reader.skip(Long.MAX_VALUE));
            assertEquals(0, reader.read(new char[0]));
            assertEquals(0, reader.read(chars, chars.length, 0));
            assertEquals(0, reader.skip(0));
            assertThrows(IllegalArgumentException.class, () -> reader.skip(-1));
            assertThrowsExactly(EOFException.class, reader::read);
            assertArrayEquals(new char[] {'a', 0, 'c'}, chars);
            assertEquals(2, reader.getPosition());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testEofExceptionCharBuffer(final boolean direct) throws IOException {
        final CharBuffer target = direct ? ByteBuffer.allocateDirect(4).asCharBuffer() : CharBuffer.allocate(2);
        target.put(0, 'a');
        target.put(1, 'b');
        try (NullReader reader = new NullReader(1, true, true)) {
            reader.mark(1);
            assertEquals(1, reader.read(target));
            assertEquals(0, target.get(0));
            assertThrowsExactly(EOFException.class, () -> reader.read(target));
            assertEquals(1, target.position());
            assertEquals('b', target.get(1));
            assertThrows(ReadOnlyBufferException.class, () -> reader.read(target.asReadOnlyBuffer()));
            reader.reset();
            assertEquals(1, reader.read(target));
            assertEquals(0, target.get(1));
            assertEquals(0, reader.read(target));
            assertThrowsExactly(EOFException.class, reader::read);
        }
    }

    @Test
    void testMarkAndReset() throws Exception {
        int position = 0;
        final int readLimit = 10;
        try (Reader reader = new TestNullReader(100)) {

            assertTrue(reader.markSupported(), "Mark Should be Supported");

            // No Mark
            final IOException resetException = assertThrows(IOException.class, reader::reset);
            assertEquals("No position has been marked", resetException.getMessage(), "No Mark IOException message");

            for (; position < 3; position++) {
                assertEquals(position, reader.read(), "Read Before Mark [" + position + "]");
            }

            // Mark
            reader.mark(readLimit);

            // Read further
            for (int i = 0; i < 3; i++) {
                assertEquals(position + i, reader.read(), "Read After Mark [" + i + "]");
            }

            // Reset
            reader.reset();

            // Read From marked position
            for (int i = 0; i < readLimit + 1; i++) {
                assertEquals(position + i, reader.read(), "Read After Reset [" + i + "]");
            }

            // Reset after read limit passed
            final IOException e = assertThrows(IOException.class, reader::reset);
            assertEquals("Marked position [" + position + "] is no longer valid - passed the read limit [" + readLimit + "]", e.getMessage(),
                    "Read limit IOException message");
        }
    }

    @Test
    void testMarkNotSupported() throws IOException {
        try (NullReader reader = new NullReader(1, false, false)) {
            assertFalse(reader.markSupported());
            assertThrowsExactly(IOException.class, () -> reader.mark(1));
            assertThrowsExactly(IOException.class, reader::reset);
            assertEquals(0, reader.read());
            assertEquals(-1, reader.read());
            assertEquals(0, reader.skip(1));
            assertThrowsExactly(IOException.class, () -> reader.mark(1));
            assertThrowsExactly(IOException.class, reader::reset);
            assertEquals(1, reader.getPosition());
        }
    }

    @Test
    void testRead() throws IOException {
        try (TestNullReader reader = new TestNullReader(5)) {
            for (int i = 0; i < 5; i++) {
                assertTrue(reader.ready());
                assertEquals(i, reader.read());
            }
            assertFalse(reader.ready());
            assertEquals(-1, reader.read());
            assertEquals(-1, reader.read());
            assertEquals(5, reader.getPosition());
        }
    }

    @Test
    void testReadCharArray() throws IOException {
        final char[] chars = new char[10];
        try (Reader reader = new TestNullReader(15)) {
            assertEquals(chars.length, reader.read(chars));
            for (int i = 0; i < chars.length; i++) {
                assertEquals(i, chars[i]);
            }
            assertEquals(5, reader.read(chars));
            assertArrayEquals(new char[] {10, 11, 12, 13, 14, 5, 6, 7, 8, 9}, chars);
            assertEquals(-1, reader.read(chars));
            assertEquals(-1, reader.read(chars));
        }
        try (Reader reader = new TestNullReader(15)) {
            Arrays.fill(chars, 'x');
            assertEquals(4, reader.read(chars, 2, 4));
            assertArrayEquals(new char[] {'x', 'x', 0, 1, 2, 3, 'x', 'x', 'x', 'x'}, chars);
        }
    }

    @Test
    void testReadCharArrayAtEof() throws IOException {
        try (NullReader reader = new NullReader(1)) {
            final char[] chars = {'a', 'b', 'c'};
            reader.mark(1);
            assertEquals(1, reader.read(chars, 1, 2));
            assertArrayEquals(new char[] {'a', 0, 'c'}, chars);
            assertEquals(0, reader.read(chars, 1, 0));
            assertEquals(-1, reader.read(chars));
            assertEquals(-1, reader.read(chars, 0, 1));
            assertEquals(0, reader.read(new char[0]));
            assertEquals(0, reader.skip(1));
            assertEquals(-1, reader.read());
            assertEquals(1, reader.getPosition());
            assertArrayEquals(new char[] {'a', 0, 'c'}, chars);
            reader.reset();
            assertTrue(reader.ready());
            assertEquals(0, reader.read());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void testReadCharArrayBounds(final long size) throws IOException {
        try (NullReader reader = new NullReader(size) {
            @Override
            protected void processChars(final char[] chars, final int offset, final int length) {
                assertEquals(size, getPosition());
                Arrays.fill(chars, offset, offset + length, 'x');
            }
        }) {
            assertEquals(size - 1, reader.skip(size - 1));
            reader.mark(1);
            final char[] chars = new char[4];
            assertEquals(1, reader.read(chars, 1, 3));
            assertArrayEquals(new char[] {0, 'x', 0, 0}, chars);
            assertEquals(size, reader.getPosition());
            assertEquals(0, reader.skip(1));
            reader.reset();
            assertEquals(size - 1, reader.getPosition());
            assertEquals(1, reader.skip(1));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testReadCharBuffer(final boolean direct) throws IOException {
        final CharBuffer storage = direct ? ByteBuffer.allocateDirect(12).asCharBuffer() : CharBuffer.allocate(6);
        storage.put("abcdef");
        storage.position(1);
        final CharBuffer target = storage.slice();
        target.position(1);
        target.limit(4);
        target.mark();
        try (NullReader reader = new NullReader(2)) {
            assertEquals(2, reader.read(target));
            assertEquals(3, target.position());
            assertEquals(4, target.limit());
            assertEquals("b\0\0ef", storage.toString());
            assertEquals(-1, reader.read(target));
            assertEquals(-1, reader.read(target));
            assertEquals(3, target.position());
            target.reset();
            assertEquals(1, target.position());
            target.limit(1);
            assertEquals(0, reader.read(target));
            assertEquals(2, reader.getPosition());
        }
    }

    @Test
    void testReadCharBufferValidation() throws IOException {
        try (NullReader reader = new NullReader(2)) {
            assertThrows(NullPointerException.class, () -> reader.read((CharBuffer) null));
            assertThrows(ReadOnlyBufferException.class, () -> reader.read(CharBuffer.wrap("ab")));
            assertThrows(ReadOnlyBufferException.class, () -> reader.read(CharBuffer.wrap("")));
            assertEquals(0, reader.read(CharBuffer.allocate(0)));
            assertEquals(0, reader.getPosition());
            assertEquals(2, reader.skip(2));
            assertThrows(ReadOnlyBufferException.class, () -> reader.read(CharBuffer.wrap("a")));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, Integer.MAX_VALUE})
    void testResetAtReadLimit(final int readLimit) throws IOException {
        final long position = Long.MAX_VALUE - readLimit - 1;
        try (NullReader reader = new NullReader(Long.MAX_VALUE)) {
            assertEquals(position, reader.skip(position));
            reader.mark(readLimit);
            assertEquals(readLimit, reader.skip(readLimit));
            reader.reset();
            assertEquals(position, reader.getPosition());
            assertEquals(readLimit + 1L, reader.skip(readLimit + 1L));
            assertThrows(IOException.class, reader::reset);
            assertEquals(Long.MAX_VALUE, reader.getPosition());
        }
    }

    @Test
    void testResetWithinLargeReadLimit() throws IOException {
        try (NullReader reader = new NullReader(Long.MAX_VALUE)) {
            assertEquals(Long.MAX_VALUE - 100, reader.skip(Long.MAX_VALUE - 100));
            reader.mark(Integer.MAX_VALUE);
            assertEquals(1, reader.skip(1));
            reader.reset();
            assertEquals(Long.MAX_VALUE - 100, reader.getPosition());
        }
    }

    @Test
    void testSkip() throws IOException {
        try (Reader reader = new TestNullReader(10)) {
            assertEquals(0, reader.read());
            assertEquals(1, reader.read());
            assertEquals(5, reader.skip(5));
            assertEquals(7, reader.read());
            assertEquals(2, reader.skip(5));
            assertEquals(0, reader.skip(5));
            assertEquals(0, reader.skip(5));
            assertEquals(-1, reader.read());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "0, 0, 1, 0",
        "10, 1, 0, 0",
        "10, 1, 9223372036854775807, 9",
        "9223372036854775807, 9223372036854775806, 2, 1",
        "9223372036854775807, 9223372036854775806, 9223372036854775807, 1"
    })
    void testSkipBounds(final long size, final long position, final long request, final long expected) throws IOException {
        try (NullReader reader = new NullReader(size)) {
            if (position > 0) {
                assertEquals(position, reader.skip(position));
            }
            assertEquals(expected, reader.skip(request));
            assertEquals(position + expected, reader.getPosition());
            assertEquals(size, reader.getSize());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1})
    void testSkipNegative(final long request) throws IOException {
        try (NullReader reader = new NullReader(2)) {
            assertThrows(IllegalArgumentException.class, () -> reader.skip(request));
            assertEquals(0, reader.getPosition());
            assertEquals(1, reader.skip(1));
            assertThrows(IllegalArgumentException.class, () -> reader.skip(request));
            assertEquals(1, reader.getPosition());
            assertEquals(1, reader.skip(1));
            assertThrows(IllegalArgumentException.class, () -> reader.skip(request));
            assertEquals(2, reader.getPosition());
        }
    }

    @Test
    void testSkipThrowAtEof() throws IOException {
        try (NullReader reader = new NullReader(Long.MAX_VALUE, true, true)) {
            assertEquals(Long.MAX_VALUE - 1, reader.skip(Long.MAX_VALUE - 1));
            reader.mark(1);
            assertEquals(1, reader.skip(Long.MAX_VALUE));
            assertThrowsExactly(EOFException.class, () -> reader.skip(1));
            assertEquals(0, reader.skip(0));
            assertThrowsExactly(EOFException.class, () -> reader.skip(Long.MAX_VALUE));
            assertEquals(Long.MAX_VALUE, reader.getPosition());
            reader.reset();
            assertEquals(0, reader.read());
            assertThrowsExactly(EOFException.class, reader::read);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 8, 128})
    void testStringReaderAgreement(final int size) throws IOException {
        try (Reader expected = new StringReader(new String(new char[size])); NullReader actual = new NullReader(size)) {
            expected.mark(size);
            actual.mark(size);
            assertEquals(expected.read(), actual.read());
            assertEquals(expected.skip(2), actual.skip(2));
            final char[] left = "abcdef".toCharArray();
            final char[] right = left.clone();
            assertEquals(expected.read(left, 1, 4), actual.read(right, 1, 4));
            assertArrayEquals(left, right);
            assertEquals(expected.skip(size), actual.skip(size));
            assertEquals(expected.read(), actual.read());
            assertEquals(expected.read(left), actual.read(right));
            assertEquals(expected.skip(1), actual.skip(1));
            expected.reset();
            actual.reset();
            assertEquals(expected.read(left), actual.read(right));
            assertArrayEquals(left, right);
        }
    }
}
