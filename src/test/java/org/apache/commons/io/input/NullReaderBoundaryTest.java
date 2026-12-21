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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertThrowsExactly;

import java.io.EOFException;
import java.io.IOException;
import java.math.BigInteger;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link NullReader} at position and mark boundaries and over all 400,000 four-step sequences of ten operations,
 * ten sizes, both mark-support settings, and both EOF modes.
 */
class NullReaderBoundaryTest {

    /** Computes positions and mark limits using arbitrary precision, including sums beyond {@link Long#MAX_VALUE}. */
    private static final class Model {
        private final BigInteger size;
        private final boolean markSupported;
        private final boolean throwEof;
        private BigInteger position;
        private BigInteger mark;
        private boolean closed;
        private Class<? extends Exception> failure;

        private Model(final long size, final boolean markSupported, final boolean throwEof) {
            this.size = BigInteger.valueOf(size);
            this.markSupported = markSupported;
            this.throwEof = throwEof;
            position = BigInteger.valueOf(Math.max(0, size - 2));
        }

        private long step(final Operation operation) {
            failure = null;
            if (closed) {
                if (operation != Operation.CLOSE) {
                    failure = IOException.class;
                }
                return 0;
            }
            switch (operation) {
            case EMPTY_READ:
            case ZERO_SKIP:
                return 0;
            case NEGATIVE_SKIP:
                failure = IllegalArgumentException.class;
                return 0;
            case MARK:
                if (markSupported) {
                    mark = position;
                } else {
                    failure = IOException.class;
                }
                return 0;
            case RESET:
                if (!markSupported) {
                    failure = IOException.class;
                } else if (mark == null || position.compareTo(mark.add(BigInteger.ONE)) > 0) {
                    failure = IOException.class;
                } else {
                    position = mark;
                }
                return 0;
            case CLOSE:
                closed = true;
                mark = null;
                return 0;
            default:
                break;
            }
            if (position.equals(size)) {
                if (throwEof) {
                    failure = EOFException.class;
                    return 0;
                }
                return operation == Operation.SKIP || operation == Operation.MAX_SKIP ? 0 : -1;
            }
            final long request = operation == Operation.BULK_READ ? 3 : operation == Operation.MAX_SKIP ? Long.MAX_VALUE : 1;
            final BigInteger start = position;
            position = start.add(BigInteger.valueOf(request)).min(size);
            return operation == Operation.READ ? 0 : position.subtract(start).longValueExact();
        }
    }

    /** Operations used in the bounded sequences. */
    private enum Operation {
        READ, BULK_READ, EMPTY_READ, SKIP, MAX_SKIP, ZERO_SKIP, NEGATIVE_SKIP, MARK, RESET, CLOSE;

        private long apply(final NullReader reader) throws IOException {
            switch (this) {
            case READ: return reader.read();
            case BULK_READ: return reader.read(new char[5], 1, 3);
            case EMPTY_READ: return reader.read(new char[0]);
            case SKIP: return reader.skip(1);
            case MAX_SKIP: return reader.skip(Long.MAX_VALUE);
            case ZERO_SKIP: return reader.skip(0);
            case NEGATIVE_SKIP: return reader.skip(Long.MIN_VALUE);
            case MARK: reader.mark(1); return 0;
            case RESET: reader.reset(); return 0;
            case CLOSE: reader.close(); return 0;
            default: throw new AssertionError(this);
            }
        }
    }

    private static void assertInvalidReads(final NullReader reader) throws IOException {
        final long position = reader.getPosition();
        final char[] chars = {'a', 'b'};
        assertThrows(NullPointerException.class, () -> reader.read((char[]) null));
        assertThrows(NullPointerException.class, () -> reader.read(null, 0, 0));
        assertThrows(NullPointerException.class, () -> reader.read(null, 0, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(chars, -1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(chars, 0, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(chars, 1, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(chars, 3, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(chars, 1, Integer.MAX_VALUE));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(chars, Integer.MAX_VALUE, 1));
        assertEquals(0, reader.read(chars, chars.length, 0));
        assertArrayEquals(new char[] {'a', 'b'}, chars);
        assertEquals(position, reader.getPosition());
    }

    private static void assertSequence(final long size, final boolean markSupported, final boolean throwEof, final Operation... sequence) throws IOException {
        final Model model = new Model(size, markSupported, throwEof);
        try (NullReader reader = new NullReader(size, markSupported, throwEof)) {
            final long start = model.position.longValueExact();
            assertEquals(start, reader.skip(start));
            for (int step = 0; step < sequence.length; step++) {
                final Operation operation = sequence[step];
                final long expected = model.step(operation);
                try {
                    if (model.failure == null) {
                        assertEquals(expected, operation.apply(reader));
                    } else {
                        assertThrowsExactly(model.failure, () -> operation.apply(reader));
                    }
                    assertEquals(model.position.longValueExact(), reader.getPosition());
                    assertEquals(size, reader.getSize());
                    assertEquals(markSupported, reader.markSupported());
                    if (model.closed) {
                        assertThrowsExactly(IOException.class, reader::ready);
                    } else {
                        assertEquals(model.position.compareTo(model.size) < 0, reader.ready());
                    }
                } catch (final AssertionError | IOException | RuntimeException ex) {
                    throw new AssertionError("Step " + (step + 1) + " of " + Arrays.toString(sequence), ex);
                }
            }
        }
    }

    private static long expectedCount(final long size, final long position, final long request) {
        final BigInteger start = BigInteger.valueOf(position);
        return start.add(BigInteger.valueOf(request)).min(BigInteger.valueOf(size)).subtract(start).longValueExact();
    }

    static Stream<Arguments> testAllShortSequences() {
        return Stream.of(0L, 1L, 2L, 3L, 4L, Integer.MAX_VALUE - 1L, (long) Integer.MAX_VALUE, Integer.MAX_VALUE + 1L, Long.MAX_VALUE - 1, Long.MAX_VALUE)
                .flatMap(size -> Stream.of(false, true).flatMap(mark -> Stream.of(false, true).map(eof -> Arguments.of(size, mark, eof))));
    }

    @ParameterizedTest(name = "size={0}, markSupported={1}, throwEof={2}")
    @MethodSource
    void testAllShortSequences(final long size, final boolean markSupported, final boolean throwEof) throws IOException {
        final Operation[] operations = Operation.values();
        for (final Operation first : operations) {
            for (final Operation second : operations) {
                for (final Operation third : operations) {
                    for (final Operation fourth : operations) {
                        assertSequence(size, markSupported, throwEof, first, second, third, fourth);
                    }
                }
            }
        }
    }

    @Test
    void testCloseAtEof() throws IOException {
        try (NullReader reader = new NullReader(Long.MAX_VALUE)) {
            assertEquals(Long.MAX_VALUE - 1, reader.skip(Long.MAX_VALUE - 1));
            reader.mark(1);
            assertEquals(0, reader.read());
            assertEquals(-1, reader.read());
            reader.close();
            assertThrowsExactly(IOException.class, reader::reset);
            assertThrowsExactly(IOException.class, reader::read);
            assertThrowsExactly(IOException.class, () -> reader.skip(1));
            assertEquals(Long.MAX_VALUE, reader.getPosition());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, Long.MAX_VALUE - Integer.MAX_VALUE - 1, Long.MAX_VALUE - Integer.MAX_VALUE, Long.MAX_VALUE - Integer.MAX_VALUE + 1,
        Long.MAX_VALUE - 2, Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void testMarkDistanceThresholds(final long position) throws IOException {
        final BigInteger start = BigInteger.valueOf(position);
        for (final int limit : new int[] {Integer.MIN_VALUE, -1, 0, 1, 2, Integer.MAX_VALUE}) {
            final BigInteger lastValid = start.add(BigInteger.valueOf(limit));
            final Set<Long> advances = new LinkedHashSet<>(Arrays.asList(0L, 1L, 2L, limit - 1L, (long) limit, limit + 1L));
            for (final long advance : advances) {
                final BigInteger end = start.add(BigInteger.valueOf(advance));
                if (advance < 0 || end.compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0) {
                    continue;
                }
                final String context = "limit=" + limit + ", advance=" + advance;
                try (NullReader reader = new NullReader(Long.MAX_VALUE)) {
                    assertEquals(position, reader.skip(position));
                    reader.mark(limit);
                    assertEquals(advance, reader.skip(advance), context);
                    if (end.compareTo(lastValid) <= 0) {
                        reader.reset();
                        assertEquals(position, reader.getPosition(), context);
                        reader.reset();
                        assertEquals(position, reader.getPosition(), context);
                    } else {
                        assertThrowsExactly(IOException.class, reader::reset, context);
                        assertEquals(end.longValueExact(), reader.getPosition(), context);
                    }
                }
            }
        }
    }

    @Test
    void testMarkReplacement() throws IOException {
        try (NullReader reader = new NullReader(10)) {
            reader.mark(5);
            assertEquals(2, reader.skip(2));
            reader.mark(1);
            assertEquals(0, reader.read());
            reader.reset();
            assertEquals(2, reader.getPosition());
            assertEquals(2, reader.skip(2));
            assertThrowsExactly(IOException.class, reader::reset);
            assertEquals(4, reader.getPosition());
            reader.mark(3);
            assertEquals(3, reader.read(new char[3]));
            reader.reset();
            assertEquals(4, reader.getPosition());
        }
    }

    static Stream<Arguments> testPositionThresholds() {
        return Stream.of(0L, 1L, 2L, Integer.MAX_VALUE - 1L, (long) Integer.MAX_VALUE, Integer.MAX_VALUE + 1L, 1L << 32,
                Long.MAX_VALUE - 2, Long.MAX_VALUE - 1, Long.MAX_VALUE).flatMap(size -> {
            final Stream<Long> positions = Stream.of(0L, 1L, size - Integer.MAX_VALUE - 1, size - 2, size - 1, size);
            return positions.filter(position -> position >= 0 && position <= size).distinct()
                    .flatMap(position -> Stream.of(false, true)
                            .flatMap(mark -> Stream.of(false, true).map(eof -> Arguments.of(size, position, mark, eof))));
        });
    }

    @ParameterizedTest(name = "size={0}, position={1}, markSupported={2}, throwEof={3}")
    @MethodSource
    void testPositionThresholds(final long size, final long position, final boolean markSupported, final boolean throwEof) throws IOException {
        for (final long request : new long[] {Long.MIN_VALUE, -1, 0, 1, 2, 3, Integer.MAX_VALUE, Integer.MAX_VALUE + 1L, Long.MAX_VALUE}) {
            final String context = "skip(" + request + ")";
            try (NullReader reader = new NullReader(size, markSupported, throwEof)) {
                assertEquals(position, reader.skip(position));
                if (request < 0) {
                    assertThrows(IllegalArgumentException.class, () -> reader.skip(request), context);
                    assertEquals(position, reader.getPosition(), context);
                    continue;
                }
                final long expected = expectedCount(size, position, request);
                if (throwEof && position == size && request > 0) {
                    assertThrowsExactly(EOFException.class, () -> reader.skip(request), context);
                } else {
                    assertEquals(expected, reader.skip(request), context);
                }
                assertEquals(position + expected, reader.getPosition(), context);
            }
        }
        for (final int length : new int[] {0, 1, 2, 3, 4}) {
            for (final int offset : new int[] {0, 1, 2}) {
                final String context = "offset=" + offset + ", length=" + length;
                try (NullReader reader = new NullReader(size, markSupported, throwEof)) {
                    assertEquals(position, reader.skip(position));
                    final char[] chars = new char[offset + length + 1];
                    Arrays.fill(chars, 'x');
                    final char[] expected = chars.clone();
                    final int count = Math.toIntExact(expectedCount(size, position, length));
                    Arrays.fill(expected, offset, offset + count, '\0');
                    final boolean atEof = position == size && length > 0;
                    if (throwEof && atEof) {
                        assertThrowsExactly(EOFException.class, () -> reader.read(chars, offset, length), context);
                    } else {
                        assertEquals(atEof ? -1 : count, reader.read(chars, offset, length), context);
                    }
                    assertEquals(position + count, reader.getPosition(), context);
                    assertArrayEquals(expected, chars, context);
                }
            }
        }
    }

    @Test
    void testProcessCharFailureAtLongLimit() throws IOException {
        final IllegalStateException failure = new IllegalStateException("Processing failed");
        try (NullReader reader = new NullReader(Long.MAX_VALUE) {
            @Override
            protected int processChar() {
                assertEquals(Long.MAX_VALUE, getPosition());
                throw failure;
            }
        }) {
            assertEquals(Long.MAX_VALUE - 1, reader.skip(Long.MAX_VALUE - 1));
            reader.mark(1);
            assertSame(failure, assertThrows(IllegalStateException.class, reader::read));
            assertEquals(Long.MAX_VALUE, reader.getPosition());
            assertEquals(-1, reader.read());
            reader.reset();
            assertEquals(Long.MAX_VALUE - 1, reader.getPosition());
        }
    }

    @Test
    void testProcessCharsFailureAtLongLimit() throws IOException {
        final IllegalStateException failure = new IllegalStateException("Processing failed");
        final char[] chars = new char[4];
        try (NullReader reader = new NullReader(Long.MAX_VALUE) {
            @Override
            protected void processChars(final char[] buffer, final int offset, final int length) {
                assertSame(chars, buffer);
                assertEquals(1, offset);
                assertEquals(1, length);
                assertEquals(Long.MAX_VALUE, getPosition());
                throw failure;
            }
        }) {
            assertEquals(Long.MAX_VALUE - 1, reader.skip(Long.MAX_VALUE - 1));
            reader.mark(1);
            assertEquals(0, reader.read(chars, 1, 0));
            assertSame(failure, assertThrows(IllegalStateException.class, () -> reader.read(chars, 1, 3)));
            assertEquals(Long.MAX_VALUE, reader.getPosition());
            assertEquals(-1, reader.read(chars));
            reader.reset();
            assertEquals(Long.MAX_VALUE - 1, reader.getPosition());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testReadValidationBeforeAndAfterEof(final boolean throwEof) throws IOException {
        try (NullReader reader = new NullReader(Long.MAX_VALUE, true, throwEof)) {
            assertEquals(Long.MAX_VALUE - 1, reader.skip(Long.MAX_VALUE - 1));
            reader.mark(1);
            assertInvalidReads(reader);
            assertEquals(0, reader.read());
            for (int i = 0; i < 2; i++) {
                assertInvalidReads(reader);
                if (throwEof) {
                    assertThrowsExactly(EOFException.class, reader::read);
                } else {
                    assertEquals(-1, reader.read());
                }
            }
            reader.reset();
            assertEquals(Long.MAX_VALUE - 1, reader.getPosition());
        }
    }
}
