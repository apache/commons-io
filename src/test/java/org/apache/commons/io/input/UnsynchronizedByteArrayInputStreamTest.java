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
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Basic unit tests for the alternative ByteArrayInputStream implementation.
 */
class UnsynchronizedByteArrayInputStreamTest {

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

    /**
     * Tests IO-900: the bulk methods must have the signatures of the {@link InputStream} methods added in Java 9 and later, so that they override them when
     * running on those versions. This class compiles on Java 8, so the methods cannot be annotated with {@code @Override}.
     */
    @Test
    void testBulkMethodsOverrideInputStream() throws ReflectiveOperationException, IOException {
        final Object[][] signatures = {
            { "readAllBytes" },
            { "readNBytes", byte[].class, int.class, int.class },
            { "readNBytes", int.class },
            { "skipNBytes", long.class },
            { "transferTo", OutputStream.class } };
        for (final Object[] signature : signatures) {
            final String name = (String) signature[0];
            final Class<?>[] parameterTypes = new Class<?>[signature.length - 1];
            System.arraycopy(signature, 1, parameterTypes, 0, parameterTypes.length);
            final Method method = UnsynchronizedByteArrayInputStream.class.getMethod(name, parameterTypes);
            assertSame(UnsynchronizedByteArrayInputStream.class, method.getDeclaringClass(), name);
            final Method superMethod;
            try {
                superMethod = InputStream.class.getMethod(name, parameterTypes);
            } catch (final NoSuchMethodException e) {
                // Java version without this InputStream method.
                continue;
            }
            assertSame(superMethod.getReturnType(), method.getReturnType(), name);
            // For transferTo, call through the InputStream method to check that it dispatches to this class.
            final byte[] data = new byte[100_000];
            try (UnsynchronizedByteArrayInputStream is = newStream(data)) {
                if (name.equals("transferTo")) {
                    final int[] writeCount = { 0 };
                    final OutputStream out = new OutputStream() {

                        @Override
                        public void write(final byte[] b, final int off, final int len) {
                            writeCount[0]++;
                        }

                        @Override
                        public void write(final int b) {
                            fail("Unexpected single byte write.");
                        }
                    };
                    assertEquals((long) data.length, superMethod.invoke(is, out));
                    // The InputStream implementation writes in chunks.
                    assertEquals(1, writeCount[0]);
                }
            }
        }
    }

    /**
     * Tests that the bulk methods use the exact number of bytes left, not {@link InputStream#available()}, which a subclass may override.
     */
    @Test
    @SuppressWarnings("deprecation")
    void testBulkMethodsIgnoreAvailableOverride() throws IOException {
        final byte[] data = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
        try (UnsynchronizedByteArrayInputStream is = new UnsynchronizedByteArrayInputStream(data) {

            @Override
            public int available() {
                return 0;
            }
        }) {
            assertEquals(0, is.available());
            assertArrayEquals(new byte[] { 0, 1 }, is.readNBytes(2));
            is.skipNBytes(2);
            assertEquals(4, is.read());
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertEquals(5, is.transferTo(out));
            assertArrayEquals(new byte[] { 5, 6, 7, 8, 9 }, out.toByteArray());
            assertEquals(END_OF_STREAM, is.read());
        }
    }

    @Test
    void testReadAllBytes() throws IOException {
        final byte[] data = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
        try (UnsynchronizedByteArrayInputStream is = newStream(data)) {
            final byte[] all = is.readAllBytes();
            assertArrayEquals(data, all);
            assertNotSame(data, all);
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
            assertEquals(0, is.readAllBytes().length);
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 2, 5)) {
            assertEquals(2, is.read());
            is.mark(0);
            assertArrayEquals(new byte[] { 3, 4, 5, 6 }, is.readAllBytes());
            assertEquals(0, is.readAllBytes().length);
            is.reset();
            assertArrayEquals(new byte[] { 3, 4, 5, 6 }, is.readAllBytes());
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY)) {
            assertEquals(0, is.readAllBytes().length);
        }
        // offset past the end of the data
        try (UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY, 5, 5)) {
            assertEquals(0, is.readAllBytes().length);
        }
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 20, 5)) {
            assertEquals(0, is.readAllBytes().length);
        }
    }

    @Test
    void testReadNBytesArray() throws IOException {
        final byte[] data = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 2, 5)) {
            final byte[] dest = new byte[8];
            assertEquals(0, is.readNBytes(dest, 0, 0));
            assertEquals(3, is.readNBytes(dest, 1, 3));
            assertArrayEquals(new byte[] { 0, 2, 3, 4, 0, 0, 0, 0 }, dest);
            // fewer bytes than requested remain
            assertEquals(2, is.readNBytes(dest, 4, 4));
            assertArrayEquals(new byte[] { 0, 2, 3, 4, 5, 6, 0, 0 }, dest);
            // end of stream: 0, not -1
            assertEquals(0, is.readNBytes(dest, 0, dest.length));
            assertEquals(0, is.readNBytes(dest, 0, 0));
            assertThrows(NullPointerException.class, () -> is.readNBytes(null, 0, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> is.readNBytes(dest, -1, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> is.readNBytes(dest, 0, -1));
            assertThrows(IndexOutOfBoundsException.class, () -> is.readNBytes(dest, 1, dest.length));
        }
    }

    @Test
    void testReadNBytesInt() throws IOException {
        final byte[] data = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 2, 5)) {
            assertEquals(0, is.readNBytes(0).length);
            assertArrayEquals(new byte[] { 2, 3, 4 }, is.readNBytes(3));
            assertEquals(2, is.available());
            assertThrows(IllegalArgumentException.class, () -> is.readNBytes(-1));
            assertEquals(2, is.available());
            // fewer bytes than requested remain
            assertArrayEquals(new byte[] { 5, 6 }, is.readNBytes(Integer.MAX_VALUE));
            assertEquals(0, is.readNBytes(1).length);
            assertEquals(0, is.readNBytes(Integer.MAX_VALUE).length);
            assertEquals(END_OF_STREAM, is.read());
        }
        // offset past the end of the data
        try (UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY, 5, 5)) {
            assertEquals(0, is.readNBytes(1).length);
        }
    }

    @Test
    void testSkipNBytes() throws IOException {
        final byte[] data = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 2, 5)) {
            is.skipNBytes(0);
            is.skipNBytes(-1);
            is.skipNBytes(Long.MIN_VALUE);
            assertEquals(5, is.available());
            is.skipNBytes(2);
            assertEquals(4, is.read());
            is.mark(0);
            is.skipNBytes(2);
            assertEquals(0, is.available());
            is.skipNBytes(0);
            assertThrows(EOFException.class, () -> is.skipNBytes(1));
            is.reset();
            // too many: moves to the end of the stream
            assertThrows(EOFException.class, () -> is.skipNBytes(3));
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
            is.reset();
            assertThrows(EOFException.class, () -> is.skipNBytes(Long.MAX_VALUE));
            assertEquals(0, is.available());
        }
        // offset past the end of the data
        try (UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY, 5, 5)) {
            is.skipNBytes(0);
            assertThrows(EOFException.class, () -> is.skipNBytes(1));
            assertEquals(0, is.available());
        }
    }

    @Test
    void testTransferTo() throws IOException {
        final byte[] data = { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9 };
        try (UnsynchronizedByteArrayInputStream is = newStream(data, 2, 5)) {
            assertThrows(NullPointerException.class, () -> is.transferTo(null));
            assertEquals(2, is.read());
            is.mark(0);
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertEquals(4, is.transferTo(out));
            assertArrayEquals(new byte[] { 3, 4, 5, 6 }, out.toByteArray());
            assertEquals(0, is.available());
            assertEquals(END_OF_STREAM, is.read());
            // end of stream
            assertEquals(0, is.transferTo(out));
            assertEquals(4, out.size());
            is.reset();
            assertEquals(4, is.transferTo(out));
            assertEquals(8, out.size());
        }
        // offset past the end of the data
        try (UnsynchronizedByteArrayInputStream is = newStream(IOUtils.EMPTY_BYTE_ARRAY, 5, 5)) {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            assertEquals(0, is.transferTo(out));
            assertEquals(0, out.size());
        }
    }
}
