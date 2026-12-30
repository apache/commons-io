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
package org.apache.commons.io.input.buffer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link CircularByteBuffer}.
 */
class CircularByteBufferTest {

    /**
     * Tests that a bulk add exceeding the remaining capacity leaves the buffered bytes and available space unchanged.
     */
    @Test
    void testAddByteArrayInsufficientSpace() {
        final CircularByteBuffer cbb = new CircularByteBuffer(3);
        cbb.add((byte) 1);
        assertThrows(IllegalStateException.class, () -> cbb.add(new byte[] { 2, 3, 4 }, 0, 3));
        assertEquals(1, cbb.getCurrentNumberOfBytes());
        assertEquals(2, cbb.getSpace());
        assertEquals(1, cbb.read());
    }

    @Test
    void testAddByteArrayOffsetPlusLengthOutOfBounds() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        // offset + length walks past the end of the source array: must fail up front,
        // without advancing the ring state.
        assertThrows(IllegalArgumentException.class, () -> cbb.add(new byte[] { 1, 2, 3 }, 1, 3));
        assertEquals(0, cbb.getCurrentNumberOfBytes());
        // The ring invariants are intact: a valid add/read still works.
        cbb.add(new byte[] { 4, 5 }, 0, 2);
        assertEquals(4, cbb.read());
        assertEquals(5, cbb.read());
    }

    @Test
    void testAddByteSmallestBuffer() {
        final CircularByteBuffer cbb = new CircularByteBuffer(1);
        cbb.add((byte) 1);
        assertEquals(1, cbb.read());
        cbb.add((byte) 2);
        assertEquals(2, cbb.read());
    }

    @Test
    void testAddInvalidOffset() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        assertThrows(IllegalArgumentException.class, () -> cbb.add(new byte[] { 1, 2, 3 }, -1, 3));
        assertThrows(IllegalArgumentException.class, () -> cbb.add(new byte[1], 1, 0));
        assertThrows(IllegalArgumentException.class, () -> cbb.add(new byte[0], 0, 0));
    }

    @Test
    void testAddInvalidRangePreservesWrappedContents() {
        final CircularByteBuffer buffer = new CircularByteBuffer(4);
        buffer.add(new byte[] { 1, 2, 3, 4 }, 0, 4);
        assertEquals(1, buffer.read());
        assertEquals(2, buffer.read());
        assertEquals(3, buffer.read());
        buffer.add((byte) 5);
        assertThrows(IllegalArgumentException.class, () -> buffer.add(new byte[] { 9 }, 0, 2));
        assertEquals(2, buffer.getCurrentNumberOfBytes());
        assertEquals(2, buffer.getSpace());
        buffer.add(new byte[] { 6, 7 }, 0, 2);
        for (int expected = 4; expected <= 7; expected++) {
            assertEquals(expected, buffer.read());
        }
        assertFalse(buffer.hasBytes());
    }

    @Test
    void testAddNegativeLength() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        final byte[] targetBuffer = { 1, 2, 3 };
        assertThrows(IllegalArgumentException.class, () -> cbb.add(targetBuffer, 0, -1));
    }

    @Test
    void testAddNullBuffer() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        assertThrows(NullPointerException.class, () -> cbb.add(null, 0, 3));
    }

    /**
     * Tests that {@link CircularByteBuffer#add(byte[], int, int)} validates the source range before checking available space.
     *
     * <p>
     * The exception message must report the required array size even when it exceeds {@link Integer#MAX_VALUE}.
     * </p>
     */
    @Test
    void testAddRangeOverflowPrecedesCapacityCheck() {
        final CircularByteBuffer cbb = new CircularByteBuffer(1);
        cbb.add((byte) 7);
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> cbb.add(new byte[2], 1, Integer.MAX_VALUE));
        assertEquals("The supplied byte array contains only 2 bytes, but offset 1 and length 2147483647 would require 2147483648", e.getMessage());
        assertEquals(7, cbb.read());
    }

    /**
     * Tests for add function with 3 arguments of type byte[], int and int.
     */
    @Test
    void testAddValidData() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        final int length = 3;
        cbb.add(new byte[] { 3, 6, 9 }, 0, length);
        assertEquals(length, cbb.getCurrentNumberOfBytes());
    }

    /**
     * Tests that a bulk add rejects one byte too many and accepts an exact fit at every fill level, preserving byte order on readback.
     *
     * @param capacity The buffer capacity in bytes, including zero.
     */
    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2, 3, 4 })
    void testBulkRangeBoundaries(final int capacity) {
        final byte[] data = { 1, 2, 3, 4 };
        for (int count = 0; count <= capacity; count++) {
            final CircularByteBuffer cbb = new CircularByteBuffer(capacity);
            cbb.add(data, 0, count);
            final int remaining = capacity - count;
            assertTrue(cbb.hasSpace(remaining));
            assertFalse(cbb.hasSpace(remaining + 1));
            assertFalse(cbb.hasSpace(Integer.MAX_VALUE));
            assertThrows(IllegalStateException.class, () -> cbb.add(new byte[remaining + 1], 0, remaining + 1));
            cbb.add(data, 0, remaining);
            assertEquals(capacity, cbb.getCurrentNumberOfBytes());
            assertThrows(IllegalStateException.class, () -> cbb.add((byte) 9));
            final byte[] expected = new byte[capacity + 1];
            System.arraycopy(data, 0, expected, 0, count);
            System.arraycopy(data, 0, expected, count, remaining);
            final byte[] actual = new byte[capacity + 1];
            cbb.read(actual, 0, capacity);
            assertArrayEquals(expected, actual);
            assertThrows(IllegalStateException.class, cbb::read);
        }
    }

    @Test
    void testClear() {
       final byte[] data = { 1, 2, 3 };
       final CircularByteBuffer buffer = new CircularByteBuffer(10);
       assertEquals(0, buffer.getCurrentNumberOfBytes());
       assertFalse(buffer.hasBytes());

       buffer.add(data, 0, data.length);
       assertEquals(3, buffer.getCurrentNumberOfBytes());
       assertEquals(7, buffer.getSpace());
       assertTrue(buffer.hasBytes());
       assertTrue(buffer.hasSpace());

       buffer.clear();
       assertEquals(0, buffer.getCurrentNumberOfBytes());
       assertEquals(10, buffer.getSpace());
       assertFalse(buffer.hasBytes());
       assertTrue(buffer.hasSpace());
    }

    /**
     * Tests {@link CircularByteBuffer#fits(int, int, int)} against {@code long} addition for exact fits, overruns and sums that overflow an {@code int}.
     *
     * @param capacity The capacity in bytes to test without allocating a buffer of that size.
     */
    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2, 3, 4, Integer.MAX_VALUE / 2, Integer.MAX_VALUE / 2 + 1, Integer.MAX_VALUE - 1, Integer.MAX_VALUE })
    void testFitsIntOverflow(final int capacity) {
        final int[] boundaries = { 0, 1, 2, 3, 4, 5, Integer.MAX_VALUE / 2, Integer.MAX_VALUE / 2 + 1, Integer.MAX_VALUE - 1, Integer.MAX_VALUE };
        for (final int offset : boundaries) {
            if (offset > capacity) {
                break;
            }
            for (final int length : boundaries) {
                assertEquals((long) offset + length <= capacity, CircularByteBuffer.fits(offset, length, capacity),
                        () -> "offset=" + offset + ", length=" + length + ", capacity=" + capacity);
            }
        }
    }

    @Test
    void testHasSpace() {
        final CircularByteBuffer cbb = new CircularByteBuffer(1);
        assertTrue(cbb.hasSpace());
        cbb.add((byte) 1);
        assertFalse(cbb.hasSpace());
        assertEquals(1, cbb.read());
        assertTrue(cbb.hasSpace());
        cbb.add((byte) 2);
        assertFalse(cbb.hasSpace());
        assertEquals(2, cbb.read());
        assertTrue(cbb.hasSpace());
    }

    @Test
    void testHasSpaceInt() {
        final CircularByteBuffer cbb = new CircularByteBuffer(1);
        assertTrue(cbb.hasSpace(1));
        cbb.add((byte) 1);
        assertFalse(cbb.hasSpace(1));
        assertEquals(1, cbb.read());
        assertTrue(cbb.hasSpace(1));
        cbb.add((byte) 2);
        assertFalse(cbb.hasSpace(1));
        assertEquals(2, cbb.read());
        assertTrue(cbb.hasSpace(1));
    }

    /**
     * Tests that {@link CircularByteBuffer#hasSpace(int)} returns false when the requested and buffered byte counts sum to more than
     * {@link Integer#MAX_VALUE} (IO-898).
     */
    @Test
    void testHasSpaceIntOverflow() {
        final CircularByteBuffer cbb = new CircularByteBuffer(10);
        assertTrue(cbb.hasSpace(10));
        assertFalse(cbb.hasSpace(11));
        assertFalse(cbb.hasSpace(Integer.MAX_VALUE));
        cbb.add((byte) 1);
        assertTrue(cbb.hasSpace(9));
        assertFalse(cbb.hasSpace(10));
        assertFalse(cbb.hasSpace(Integer.MAX_VALUE - 1));
        assertFalse(cbb.hasSpace(Integer.MAX_VALUE));
        cbb.add(new byte[9], 0, 9);
        assertTrue(cbb.hasSpace(0));
        assertFalse(cbb.hasSpace(1));
        assertFalse(cbb.hasSpace(Integer.MAX_VALUE - 10));
        assertFalse(cbb.hasSpace(Integer.MAX_VALUE - 9));
        assertFalse(cbb.hasSpace(Integer.MAX_VALUE));
    }

    @Test
    void testPeekDoesNotMatchStaleBytesAfterWrap() {
        final CircularByteBuffer buffer = new CircularByteBuffer(4);
        buffer.add(new byte[] { 1, 2, 3, 4 }, 0, 4);
        assertEquals(1, buffer.read());
        assertEquals(2, buffer.read());
        assertEquals(3, buffer.read());
        buffer.add((byte) 5);
        assertFalse(buffer.peek(new byte[] { 4, 5, 2, 3 }, 0, 4));
        assertTrue(buffer.peek(new byte[] { 4, 5 }, 0, 2));
        assertEquals(4, buffer.read());
        assertEquals(5, buffer.read());
        assertFalse(buffer.peek(new byte[] { 2, 3 }, 0, 2));
    }

    @Test
    void testPeekDoesNotMatchStaleBytesPastValidData() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        cbb.add(new byte[] { 1, 2 }, 0, 2);
        // Only 2 bytes are in the buffer; a 4-byte peek must not compare the (zero-initialized)
        // cells past the valid data and report a match.
        assertFalse(cbb.peek(new byte[] { 1, 2, 0, 0 }, 0, 4));
        // Exact match still works.
        assertTrue(cbb.peek(new byte[] { 1, 2 }, 0, 2));
    }

    @Test
    void testPeekSourceRangePastEndOfSourceBuffer() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        cbb.add(new byte[] { 1, 2, 3 }, 0, 3);
        // offset + length exceeds sourceBuffer.length: bytes that do not exist cannot match.
        assertFalse(cbb.peek(new byte[] { 9, 1 }, 1, 3));
    }

    @Test
    void testPeekWithExcessiveLength() {
        assertFalse(new CircularByteBuffer().peek(new byte[] { 1, 3, 5, 7, 9 }, 0, 6));
        assertThrows(IllegalArgumentException.class, () -> new CircularByteBuffer(2).peek(new byte[3], 0, 3));
    }

    @Test
    void testPeekWithInvalidOffset() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> cbb.peek(new byte[] { 2, 4, 6, 8, 10 }, -1, 5));
        assertEquals("Illegal offset: -1", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> cbb.peek(new byte[1], 1, 0));
        assertThrows(IllegalArgumentException.class, () -> cbb.peek(new byte[0], 0, 0));
    }

    @Test
    void testPeekWithNegativeLength() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> cbb.peek(new byte[] { 1, 4, 3 }, 0, -1));
        assertEquals("Illegal length: -1", e.getMessage());
    }

    /**
     * Tests that {@link CircularByteBuffer#peek(byte[], int, int)} rejects a null source array even when comparing zero bytes.
     */
    @Test
    void testPeekWithNullBuffer() {
        assertThrows(NullPointerException.class, () -> new CircularByteBuffer().peek(null, 0, 0));
    }

    @Test
    void testPeekWithValidArguments() {
        assertFalse(new CircularByteBuffer().peek(new byte[] { 5, 10, 15, 20, 25 }, 0, 5));
    }

    @Test
    void testReadByteArray() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        final String string = "0123456789";
        final byte[] bytesIn = string.getBytes(StandardCharsets.UTF_8);
        cbb.add(bytesIn, 0, 10);
        final byte[] bytesOut = new byte[10];
        cbb.read(bytesOut, 0, 10);
        assertEquals(string, new String(bytesOut, StandardCharsets.UTF_8));
    }

    @Test
    void testReadByteArrayIllegalArgumentException() {
        final CircularByteBuffer cbb = new CircularByteBuffer();
        final byte[] bytesOut = new byte[10];
        // targetOffset < 0
        assertThrows(IllegalArgumentException.class, () -> cbb.read(bytesOut, -1, 10));
        // targetOffset >= targetBuffer.length
        assertThrows(IllegalArgumentException.class, () -> cbb.read(bytesOut, bytesOut.length, 0));
        assertThrows(IllegalArgumentException.class, () -> cbb.read(new byte[0], 0, 0));
        assertThrows(IllegalArgumentException.class, () -> cbb.read(bytesOut, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> cbb.read(bytesOut, 1, Integer.MAX_VALUE));
        // targetOffset + length > targetBuffer.length
        assertThrows(IllegalArgumentException.class, () -> cbb.read(bytesOut, 0, bytesOut.length + 1));
        final IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> cbb.read(bytesOut, 5, 6));
        assertEquals("The supplied byte array contains only 10 bytes, but offset 5 and length 6 would require 11", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> cbb.read(bytesOut, bytesOut.length - 1, 2));
    }

    /**
     * Tests that {@link CircularByteBuffer#read(byte[], int, int)} rejects a null destination array even when reading zero bytes.
     */
    @Test
    void testReadByteArrayNullBuffer() {
        assertThrows(NullPointerException.class, () -> new CircularByteBuffer().read(null, 0, 0));
    }

    /**
     * Tests bulk adds, peeks and reads at nonzero array offsets when the buffered bytes wrap around the end of the ring.
     *
     * <p>
     * Failed and zero-length reads must leave both the buffered bytes and the destination array unchanged.
     * </p>
     */
    @Test
    void testWrappedRangeBoundaries() {
        final CircularByteBuffer cbb = new CircularByteBuffer(3);
        final byte[] source = { 9, 1, 2, 3 };
        final byte[] target = { 8, 7, 6, 5 };
        cbb.add((byte) 9);
        assertEquals(9, cbb.read());
        // Start at ring index 1 so that both the add and the read wrap.
        cbb.add(source, 1, 3);
        assertTrue(cbb.peek(source, 1, 3));
        assertFalse(cbb.peek(new byte[] { 9, 1, 2 }, 1, 3));
        assertFalse(cbb.peek(new byte[] { 9, 1, 2, 4 }, 1, 3));
        assertThrows(IllegalArgumentException.class, () -> cbb.read(target, 2, 3));
        cbb.read(target, 3, 0);
        assertArrayEquals(new byte[] { 8, 7, 6, 5 }, target);
        assertEquals(3, cbb.getCurrentNumberOfBytes());
        cbb.read(target, 1, 3);
        assertArrayEquals(new byte[] { 8, 1, 2, 3 }, target);
        assertTrue(cbb.peek(source, 3, 0));
        assertThrows(IllegalStateException.class, () -> cbb.read(target, 1, 3));
        assertArrayEquals(new byte[] { 8, 1, 2, 3 }, target);
    }
}
