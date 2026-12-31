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

import static org.apache.commons.io.input.UnsynchronizedByteArrayInputStream.END_OF_STREAM;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.input.UnsynchronizedByteArrayInputStream.Builder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Basic unit tests for the alternative ByteArrayInputStream implementation.
 */
class UnsynchronizedByteArrayInputStreamTest {

    private static void assertConstructorThrows(final Class<? extends RuntimeException> expected, final Executable executable) {
        assertInstanceOf(expected, assertThrows(InvocationTargetException.class, executable).getCause());
    }

    private UnsynchronizedByteArrayInputStream newStream(final byte[] buffer) {
        try {
            return UnsynchronizedByteArrayInputStream.builder().setByteArray(buffer).get();
        } catch (final IOException e) {
            fail("Should never happen because no conversion is needed.", e);
            return null;
        }
    }

    private UnsynchronizedByteArrayInputStream newStream(final byte[] buffer, final int offset) {
        try {
            return UnsynchronizedByteArrayInputStream.builder().setByteArray(buffer).setOffset(offset).get();
        } catch (final IOException e) {
            fail("Should never happen because no conversion is needed.", e);
            return null;
        }
    }

    private UnsynchronizedByteArrayInputStream newStream(final byte[] buffer, final int offset, final int length) {
        try {
            return UnsynchronizedByteArrayInputStream.builder().setByteArray(buffer).setOffset(offset).setLength(length).get();
        } catch (final IOException e) {
            fail("Should never happen because no conversion is needed.", e);
            return null;
        }
    }

    @Test
    void testBuilderDefaultLengthForFileAndPath(@TempDir final Path directory) throws IOException {
        final byte[] data = { 1, 2, 3 };
        final Path path = Files.write(directory.resolve("input.bin"), data);
        try (UnsynchronizedByteArrayInputStream input = UnsynchronizedByteArrayInputStream.builder().setFile(path.toFile()).get()) {
            assertArrayEquals(data, IOUtils.toByteArray(input));
        }
        try (UnsynchronizedByteArrayInputStream input = UnsynchronizedByteArrayInputStream.builder().setPath(path).get()) {
            assertArrayEquals(data, IOUtils.toByteArray(input));
        }
    }

    @Test
    void testBuilderDefaultLengthForInputStreamWithOffset() throws IOException {
        try (ByteArrayInputStream source = new ByteArrayInputStream(new byte[] { 1, 2, 3 });
             UnsynchronizedByteArrayInputStream input = UnsynchronizedByteArrayInputStream.builder().setInputStream(source).setOffset(1).get()) {
            assertEquals(2, input.available());
            assertArrayEquals(new byte[] { 2, 3 }, IOUtils.toByteArray(input));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, Integer.MAX_VALUE })
    void testBuilderLengthIndependentOfSetterOrder(final int length) throws IOException {
        final byte[] data = { 1, 2, 3, 4 };
        final byte[] expected = Arrays.copyOfRange(data, 1, 1 + Math.min(length, data.length - 1));
        final Builder lengthFirst = UnsynchronizedByteArrayInputStream.builder().setLength(length).setOffset(1).setByteArray(data);
        final Builder arrayFirst = UnsynchronizedByteArrayInputStream.builder().setByteArray(data).setOffset(1).setLength(length);
        try (UnsynchronizedByteArrayInputStream first = lengthFirst.get();
             UnsynchronizedByteArrayInputStream second = arrayFirst.get()) {
            assertArrayEquals(expected, IOUtils.toByteArray(first));
            assertArrayEquals(expected, IOUtils.toByteArray(second));
        }
    }

    @Test
    void testBuilderRejectsNullByteArray() {
        assertThrows(NullPointerException.class, () -> UnsynchronizedByteArrayInputStream.builder().setByteArray(null));
    }

    @Test
    void testBuilderReuseWithDifferentOrigins() throws IOException {
        final Builder builder = UnsynchronizedByteArrayInputStream.builder().setByteArray(new byte[] { 1 });
        try (UnsynchronizedByteArrayInputStream input = builder.get()) {
            assertEquals(1, input.available());
        }
        final byte[] data = { 2, 3, 4 };
        try (ByteArrayInputStream source = new ByteArrayInputStream(data);
             UnsynchronizedByteArrayInputStream input = builder.setInputStream(source).get()) {
            assertArrayEquals(data, IOUtils.toByteArray(input));
        }
    }

    @Test
    void testConstructor1() throws IOException {
        final byte[] empty = IOUtils.EMPTY_BYTE_ARRAY;
        final byte[] one = new byte[1];
        final byte[] some = new byte[25];

        try (UnsynchronizedByteArrayInputStream is = newStream(empty)) {
            assertEquals(empty.length, is.available());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(one)) {
            assertEquals(one.length, is.available());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(some)) {
            assertEquals(some.length, is.available());
        }
    }

    @Test
    @SuppressWarnings("resource") // not necessary to close these resources
    void testConstructor2() {
        final byte[] empty = IOUtils.EMPTY_BYTE_ARRAY;
        final byte[] one = new byte[1];
        final byte[] some = new byte[25];

        UnsynchronizedByteArrayInputStream is = newStream(empty, 0);
        assertEquals(empty.length, is.available());
        is = newStream(empty, 1);
        assertEquals(0, is.available());

        is = newStream(one, 0);
        assertEquals(one.length, is.available());
        is = newStream(one, 1);
        assertEquals(0, is.available());
        is = newStream(one, 2);
        assertEquals(0, is.available());

        is = newStream(some, 0);
        assertEquals(some.length, is.available());
        is = newStream(some, 1);
        assertEquals(some.length - 1, is.available());
        is = newStream(some, 10);
        assertEquals(some.length - 10, is.available());
        is = newStream(some, some.length);
        assertEquals(0, is.available());
    }

    @Test
    @SuppressWarnings("resource") // not necessary to close these resources
    void testConstructor3() {
        final byte[] empty = IOUtils.EMPTY_BYTE_ARRAY;
        final byte[] one = new byte[1];
        final byte[] some = new byte[25];

        UnsynchronizedByteArrayInputStream is = newStream(empty, 0);
        assertEquals(empty.length, is.available());
        is = newStream(empty, 1);
        assertEquals(0, is.available());
        is = newStream(empty, 0, 1);
        assertEquals(0, is.available());
        is = newStream(empty, 1, 1);
        assertEquals(0, is.available());

        is = newStream(one, 0);
        assertEquals(one.length, is.available());
        is = newStream(one, 1);
        assertEquals(one.length - 1, is.available());
        is = newStream(one, 2);
        assertEquals(0, is.available());
        is = newStream(one, 0, 1);
        assertEquals(1, is.available());
        is = newStream(one, 1, 1);
        assertEquals(0, is.available());
        is = newStream(one, 0, 2);
        assertEquals(1, is.available());
        is = newStream(one, 2, 1);
        assertEquals(0, is.available());
        is = newStream(one, 2, 2);
        assertEquals(0, is.available());

        is = newStream(some, 0);
        assertEquals(some.length, is.available());
        is = newStream(some, 1);
        assertEquals(some.length - 1, is.available());
        is = newStream(some, 10);
        assertEquals(some.length - 10, is.available());
        is = newStream(some, some.length);
        assertEquals(0, is.available());
        is = newStream(some, some.length, some.length);
        assertEquals(0, is.available());
        is = newStream(some, some.length - 1, some.length);
        assertEquals(1, is.available());
        is = newStream(some, 0, 7);
        assertEquals(7, is.available());
        is = newStream(some, 7, 7);
        assertEquals(7, is.available());
        is = newStream(some, 0, some.length * 2);
        assertEquals(some.length, is.available());
        is = newStream(some, some.length - 1, 7);
        assertEquals(1, is.available());
    }

    /**
     * Tests IO-897: {@code offset + length} must not overflow.
     */
    @Test
    void testConstructor3LengthOverflow() throws IOException {
        final byte[] data = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 5, Integer.MAX_VALUE)) {
            assertEquals(5, is.available());
            assertEquals(5, is.read());
            assertEquals(2, is.skip(2));
            assertArrayEquals(new byte[] { 8, 9 }, IOUtils.toByteArray(is));
            assertEquals(END_OF_STREAM, is.read());
            is.reset();
            assertEquals(5, is.available());
            assertArrayEquals(new byte[] { 5, 6, 7, 8, 9 }, IOUtils.toByteArray(is));
            is.reset();
            assertEquals(5, is.skip(Long.MAX_VALUE));
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 1, Integer.MAX_VALUE)) {
            assertEquals(9, is.available());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 5, Integer.MAX_VALUE - 5)) {
            assertEquals(5, is.available());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 5, Integer.MAX_VALUE - 4)) {
            assertEquals(5, is.available());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(data, data.length, Integer.MAX_VALUE)) {
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(data, Integer.MAX_VALUE, Integer.MAX_VALUE)) {
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY, 5, Integer.MAX_VALUE)) {
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
        }
    }

    /**
     * Tests IO-897: {@code offset + length} must not overflow.
     */
    @Test
    @SuppressWarnings("deprecation")
    void testConstructor3LengthOverflowDeprecated() throws IOException {
        final byte[] data = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
        try (UnsynchronizedByteArrayInputStream is = new UnsynchronizedByteArrayInputStream(data, 5, Integer.MAX_VALUE)) {
            assertEquals(5, is.available());
            assertArrayEquals(new byte[] { 5, 6, 7, 8, 9 }, IOUtils.toByteArray(is));
        }
    }

    @Test
    void testDeprecatedConstructorByteArray() throws IOException, ReflectiveOperationException {
        final byte[] data = { 1, 2, 3 };
        try (UnsynchronizedByteArrayInputStream input = UnsynchronizedByteArrayInputStream.class.getConstructor(byte[].class).newInstance(data)) {
            assertEquals(data.length, input.available());
            assertArrayEquals(data, IOUtils.toByteArray(input));
            input.reset();
            assertEquals(1, input.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 3, 4, Integer.MAX_VALUE })
    void testDeprecatedConstructorByteArrayOffset(final int offset) throws IOException, ReflectiveOperationException {
        final byte[] data = { 1, 2, 3 };
        final byte[] expected = Arrays.copyOfRange(data, Math.min(offset, data.length), data.length);
        final Constructor<UnsynchronizedByteArrayInputStream> constructor = UnsynchronizedByteArrayInputStream.class.getConstructor(byte[].class, int.class);
        try (UnsynchronizedByteArrayInputStream input = constructor.newInstance(data, offset)) {
            assertEquals(expected.length, input.available());
            assertArrayEquals(expected, IOUtils.toByteArray(input));
            assertEquals(END_OF_STREAM, input.read());
            input.reset();
            assertArrayEquals(expected, IOUtils.toByteArray(input));
        }
    }

    @Test
    void testDeprecatedConstructorsRejectInvalidArguments() throws NoSuchMethodException {
        final Class<UnsynchronizedByteArrayInputStream> type = UnsynchronizedByteArrayInputStream.class;
        final Constructor<UnsynchronizedByteArrayInputStream> array = type.getConstructor(byte[].class);
        final Constructor<UnsynchronizedByteArrayInputStream> offset = type.getConstructor(byte[].class, int.class);
        final Constructor<UnsynchronizedByteArrayInputStream> slice = type.getConstructor(byte[].class, int.class, int.class);
        assertConstructorThrows(NullPointerException.class, () -> array.newInstance((byte[]) null));
        assertConstructorThrows(NullPointerException.class, () -> offset.newInstance(null, 0));
        assertConstructorThrows(NullPointerException.class, () -> slice.newInstance(null, 0, 0));
        assertConstructorThrows(IllegalArgumentException.class, () -> offset.newInstance(IOUtils.EMPTY_BYTE_ARRAY, -1));
        assertConstructorThrows(IllegalArgumentException.class, () -> slice.newInstance(IOUtils.EMPTY_BYTE_ARRAY, -1, 0));
        assertConstructorThrows(IllegalArgumentException.class, () -> slice.newInstance(IOUtils.EMPTY_BYTE_ARRAY, 0, -1));
    }

    @Test
    void testInvalidConstructor2OffsetUnder() {
        assertThrows(IllegalArgumentException.class, () -> newStream(IOUtils.EMPTY_BYTE_ARRAY, -1));
    }

    @Test
    void testInvalidConstructor3LengthUnder() {
        assertThrows(IllegalArgumentException.class, () -> newStream(IOUtils.EMPTY_BYTE_ARRAY, 0, -1));
    }

    @Test
    void testInvalidConstructor3OffsetUnder() {
        assertThrows(IllegalArgumentException.class, () -> newStream(IOUtils.EMPTY_BYTE_ARRAY, -1, 1));
    }

    @Test
    @SuppressWarnings("resource") // not necessary to close these resources
    void testInvalidReadArrayExplicitLenUnder() {
        final byte[] buf = IOUtils.EMPTY_BYTE_ARRAY;
        final UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertThrows(IndexOutOfBoundsException.class, () -> is.read(buf, 0, -1));
    }

    @Test
    void testInvalidReadArrayExplicitOffsetUnder() {
        final byte[] buf = IOUtils.EMPTY_BYTE_ARRAY;
        @SuppressWarnings("resource") // not necessary to close these resources
        final UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertThrows(IndexOutOfBoundsException.class, () -> is.read(buf, -1, 1));
    }

    @Test
    void testInvalidReadArrayExplicitRangeOver() {
        final byte[] buf = IOUtils.EMPTY_BYTE_ARRAY;
        @SuppressWarnings("resource") // not necessary to close these resources
        final UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertThrows(IndexOutOfBoundsException.class, () -> is.read(buf, 0, 1));
    }

    @Test
    void testInvalidReadArrayNull() {
        final byte[] buf = null;
        @SuppressWarnings("resource") // not necessary to close these resources
        final UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertThrows(NullPointerException.class, () -> is.read(buf));
    }

    @ParameterizedTest
    @ValueSource(longs = { -1, Long.MIN_VALUE })
    void testInvalidSkipNUnder(final long count) throws IOException {
        try (UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc })) {
            assertThrows(IllegalArgumentException.class, () -> is.skip(count));
            assertEquals(3, is.available());
            assertEquals(0xa, is.read());
            assertEquals(2, is.skip(2));
            assertThrows(IllegalArgumentException.class, () -> is.skip(count));
            assertEquals(END_OF_STREAM, is.read());
        }
    }

    @Test
    void testMarkReset() {
        @SuppressWarnings("resource") // not necessary to close these resources
        final UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertTrue(is.markSupported());
        assertEquals(0xa, is.read());
        assertTrue(is.markSupported());

        is.mark(10);

        assertEquals(0xb, is.read());
        assertEquals(0xc, is.read());

        is.reset();

        assertEquals(0xb, is.read());
        assertEquals(0xc, is.read());
        assertEquals(END_OF_STREAM, is.read());

        is.reset();

        assertEquals(0xb, is.read());
        assertEquals(0xc, is.read());
        assertEquals(END_OF_STREAM, is.read());
    }

    @Test
    void testReadArray() {
        byte[] buf = new byte[10];
        UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY);
        int read = is.read(buf);
        assertEquals(END_OF_STREAM, read);
        assertArrayEquals(new byte[10], buf);

        buf = IOUtils.EMPTY_BYTE_ARRAY;
        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        read = is.read(buf);
        assertEquals(0, read);

        buf = new byte[10];
        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        read = is.read(buf);
        assertEquals(3, read);
        assertEquals(0xa, buf[0]);
        assertEquals(0xb, buf[1]);
        assertEquals(0xc, buf[2]);
        assertEquals(0, buf[3]);

        buf = new byte[2];
        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        read = is.read(buf);
        assertEquals(2, read);
        assertEquals(0xa, buf[0]);
        assertEquals(0xb, buf[1]);
        read = is.read(buf);
        assertEquals(1, read);
        assertEquals(0xc, buf[0]);
    }

    @Test
    void testReadArrayExplicit() {
        byte[] buf = new byte[10];
        UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY);
        int read = is.read(buf, 0, 10);
        assertEquals(END_OF_STREAM, read);
        assertArrayEquals(new byte[10], buf);

        buf = new byte[10];
        is = newStream(IOUtils.EMPTY_BYTE_ARRAY);
        read = is.read(buf, 4, 2);
        assertEquals(END_OF_STREAM, read);
        assertArrayEquals(new byte[10], buf);

        buf = new byte[10];
        is = newStream(IOUtils.EMPTY_BYTE_ARRAY);
        read = is.read(buf, 4, 6);
        assertEquals(END_OF_STREAM, read);
        assertArrayEquals(new byte[10], buf);

        buf = IOUtils.EMPTY_BYTE_ARRAY;
        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        read = is.read(buf, 0, 0);
        assertEquals(0, read);

        buf = new byte[10];
        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        read = is.read(buf, 0, 2);
        assertEquals(2, read);
        assertEquals(0xa, buf[0]);
        assertEquals(0xb, buf[1]);
        assertEquals(0, buf[2]);
        read = is.read(buf, 0, 10);
        assertEquals(1, read);
        assertEquals(0xc, buf[0]);
    }

    @Test
    void testReadArrayWithDestinationOffset() throws IOException {
        final byte[] buffer = { 9, 8, 7, 6, 5 };
        try (UnsynchronizedByteArrayInputStream input = newStream(new byte[] { 1, 2, 3, 4, 5 }, 1, 3)) {
            assertEquals(2, input.read(buffer, 2, 2));
            assertArrayEquals(new byte[] { 9, 8, 2, 3, 5 }, buffer);
            assertEquals(1, input.read(buffer, 1, 3));
            assertArrayEquals(new byte[] { 9, 4, 2, 3, 5 }, buffer);
            assertEquals(END_OF_STREAM, input.read());
        }
    }

    @Test
    void testReadArrayZeroLengthAtEndOfStream() throws IOException {
        final byte[] buffer = { 1, 2 };
        try (UnsynchronizedByteArrayInputStream input = newStream(new byte[] { 3 })) {
            assertEquals(3, input.read());
            assertEquals(0, input.read(IOUtils.EMPTY_BYTE_ARRAY));
            assertEquals(0, input.read(buffer, buffer.length, 0));
            assertEquals(END_OF_STREAM, input.read(buffer));
            assertArrayEquals(new byte[] { 1, 2 }, buffer);
        }
    }

    @Test
    void testReadSingle() {
        UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY);
        assertEquals(END_OF_STREAM, is.read());

        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertEquals(0xa, is.read());
        assertEquals(0xb, is.read());
        assertEquals(0xc, is.read());
        assertEquals(END_OF_STREAM, is.read());
    }

    @Test
    void testReadSingleUnsigned() throws IOException {
        final byte[] data = new byte[256];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) i;
        }
        try (UnsynchronizedByteArrayInputStream input = newStream(data)) {
            for (int i = 0; i < data.length; i++) {
                assertEquals(i, input.read());
            }
            assertEquals(END_OF_STREAM, input.read());
        }
    }

    @Test
    void testSkip() {
        UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertEquals(3, is.available());

        assertEquals(1, is.skip(1));
        assertEquals(2, is.available());
        assertEquals(0xb, is.read());

        assertEquals(1, is.skip(1));
        assertEquals(0, is.available());
        assertEquals(END_OF_STREAM, is.read());

        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertEquals(3, is.available());
        assertEquals(0, is.skip(0));
        assertEquals(3, is.available());
        assertEquals(0xa, is.read());

        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertEquals(3, is.available());
        assertEquals(2, is.skip(2));
        assertEquals(1, is.available());
        assertEquals(0xc, is.read());
        assertEquals(END_OF_STREAM, is.read());

        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertEquals(3, is.available());
        assertEquals(3, is.skip(3));
        assertEquals(0, is.available());
        assertEquals(END_OF_STREAM, is.read());

        is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        assertEquals(3, is.available());
        assertEquals(3, is.skip(999));
        assertEquals(0, is.available());
        assertEquals(END_OF_STREAM, is.read());
    }

    @Test
    void testSkipAfterRead() throws IOException {
        try (UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc })) {
            assertEquals(0xa, is.read());
            assertEquals(2, is.skip(Long.MAX_VALUE));
            assertEquals(0, is.available());
            assertEquals(0, is.skip(1));
            assertEquals(END_OF_STREAM, is.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 3 })
    void testSkipEmptySlice(final int offset) throws IOException {
        try (UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc }, offset, 0)) {
            assertEquals(0, is.skip(Long.MAX_VALUE));
            assertEquals(0, is.skip(1));
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, Integer.MAX_VALUE })
    void testSkipEmptyStream(final int offset) throws IOException {
        try (UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY, offset, 0)) {
            assertEquals(0, is.skip(0));
            assertEquals(0, is.skip(1));
            assertEquals(0, is.skip(Long.MAX_VALUE));
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
            assertEquals(END_OF_STREAM, is.read(new byte[1]));
            is.reset();
            assertEquals(0, is.skip(1));
        }
    }

    @Test
    void testSkipOnClosedStream() throws IOException {
        final UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc });
        is.close();
        assertEquals(3, is.skip(5));
        assertEquals(0, is.skip(1));
        assertEquals(END_OF_STREAM, is.read());
    }

    @ParameterizedTest
    @ValueSource(longs = { 4, Integer.MAX_VALUE, Integer.MAX_VALUE + 1L, Long.MAX_VALUE })
    void testSkipPastEndOfStream(final long count) throws IOException {
        try (UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc })) {
            assertEquals(3, is.skip(count));
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
            assertEquals(END_OF_STREAM, is.read(new byte[1]));
            assertEquals(0, is.skip(0));
            assertEquals(0, is.skip(1));
            assertEquals(0, is.skip(Long.MAX_VALUE));
        }
    }

    @Test
    void testSkipSlice() throws IOException {
        try (UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc, (byte) 0xd, (byte) 0xe }, 1, 3)) {
            assertEquals(1, is.skip(1));
            final byte[] buffer = new byte[3];
            assertEquals(2, is.read(buffer));
            assertArrayEquals(new byte[] { (byte) 0xc, (byte) 0xd, 0 }, buffer);
            assertEquals(END_OF_STREAM, is.read());
            is.reset();
            assertEquals(3, is.skip(Long.MAX_VALUE));
            assertEquals(0, is.available());
            assertEquals(0, is.skip(1));
            assertEquals(END_OF_STREAM, is.read());
        }
    }

    @Test
    void testSkipWithMarkReset() throws IOException {
        try (UnsynchronizedByteArrayInputStream is = newStream(new byte[] { (byte) 0xa, (byte) 0xb, (byte) 0xc })) {
            assertEquals(0xa, is.read());
            is.mark(0);
            assertEquals(2, is.skip(999));
            assertEquals(END_OF_STREAM, is.read());
            is.reset();
            assertEquals(2, is.available());
            assertEquals(0xb, is.read());
            assertEquals(1, is.skip(Long.MAX_VALUE));
            assertEquals(END_OF_STREAM, is.read());
            is.mark(0);
            assertEquals(0, is.skip(1));
            is.reset();
            assertEquals(0, is.skip(0));
            assertEquals(END_OF_STREAM, is.read());
        }
    }
}
