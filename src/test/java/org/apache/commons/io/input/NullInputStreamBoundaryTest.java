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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
 * Covers finite-position arithmetic and mark-limit thresholds, and all 160,000 four-operation sequences over ten operations,
 * four sizes, both EOF policies, and both mark-support settings. Large positions are reached by constant-time skips.
 */
class NullInputStreamBoundaryTest {

    /** Reference state uses arbitrary precision for position and mark-distance calculations. */
    private static final class Model {
        private final BigInteger size;
        private final boolean throwEof;
        private final boolean markSupported;
        private BigInteger position;
        private BigInteger mark;
        private boolean closed;
        private Class<? extends Throwable> failure;

        private Model(final long size, final boolean throwEof, final boolean markSupported) {
            this.size = BigInteger.valueOf(size);
            this.position = BigInteger.valueOf(Math.max(0, size - 2));
            this.throwEof = throwEof;
            this.markSupported = markSupported;
        }

        private long step(final int operation) {
            failure = null;
            switch (operation) {
            case 3: // Non-positive skip.
            case 9: // Empty read.
                return 0;
            case 4:
                if (!markSupported) {
                    failure = UnsupportedOperationException.class;
                } else {
                    mark = position;
                }
                return 0;
            case 5:
                if (!markSupported) {
                    failure = UnsupportedOperationException.class;
                } else if (mark == null || position.subtract(mark).compareTo(BigInteger.valueOf(2)) > 0) {
                    failure = IOException.class;
                } else {
                    position = mark;
                    closed = false;
                }
                return 0;
            case 6:
                closed = true;
                mark = null;
                return 0;
            case 7:
                closed = false;
                position = BigInteger.ZERO;
                mark = null;
                return 0;
            case 8:
                return closed ? 0 : size.subtract(position).min(BigInteger.valueOf(Integer.MAX_VALUE)).longValue();
            default:
                break;
            }
            if (closed && operation != 2) {
                failure = IOException.class;
                return 0;
            }
            if (closed || position.equals(size)) {
                if (throwEof) {
                    failure = EOFException.class;
                }
                return -1;
            }
            final long requested = operation == 0 ? 1 : operation == 1 ? 3 : Long.MAX_VALUE;
            final BigInteger advance = size.subtract(position).min(BigInteger.valueOf(requested));
            position = position.add(advance);
            return operation == 0 ? 0 : advance.longValue();
        }
    }

    private static long apply(final NullInputStream input, final int operation) throws IOException {
        switch (operation) {
        case 0: return input.read();
        case 1: return input.read(new byte[5], 1, 3);
        case 2: return input.skip(Long.MAX_VALUE);
        case 3: return input.skip(Long.MIN_VALUE);
        case 4: input.mark(2); return 0;
        case 5: input.reset(); return 0;
        case 6: input.close(); return 0;
        case 7: input.init(); return 0;
        case 8: return input.available();
        case 9: return input.read(new byte[0]);
        default: throw new AssertionError(operation);
        }
    }

    static Stream<Arguments> testAllShortSequences() {
        return Stream.of(0L, 1L, Long.MAX_VALUE - 1, Long.MAX_VALUE)
                .flatMap(size -> Stream.of(false, true).flatMap(eof -> Stream.of(false, true).map(mark -> Arguments.of(size, eof, mark))));
    }

    @ParameterizedTest
    @MethodSource
    void testAllShortSequences(final long size, final boolean throwEof, final boolean markSupported) throws IOException {
        for (int encoded = 0; encoded < 10_000; encoded++) {
            final Model model = new Model(size, throwEof, markSupported);
            try (NullInputStream input = new NullInputStream(size, markSupported, throwEof)) {
                if (model.position.signum() > 0) {
                    assertEquals(model.position.longValue(), input.skip(model.position.longValue()));
                }
                int sequence = encoded;
                for (int step = 0; step < 4; step++) {
                    final int operation = sequence % 10;
                    sequence /= 10;
                    final long expected = model.step(operation);
                    final String context = "Sequence " + encoded + ", step " + step;
                    if (model.failure == null) {
                        assertEquals(expected, apply(input, operation), context);
                    } else {
                        assertThrows(model.failure, () -> apply(input, operation), context);
                    }
                    assertEquals(model.position.longValue(), input.getPosition(), context);
                    assertEquals(size, input.getSize(), context);
                    assertEquals(model.closed, input.isClosed(), context);
                    assertEquals(model.closed ? 0 : model.size.subtract(model.position).min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue(),
                            input.available(), context);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 2, Integer.MAX_VALUE - 1L, Integer.MAX_VALUE, Integer.MAX_VALUE + 1L,
        Long.MAX_VALUE - 2, Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void testPositionThresholds(final long size) throws IOException {
        final Set<Long> positions = new LinkedHashSet<>(Arrays.asList(0L, Math.max(0, size - 2), Math.max(0, size - 1), size));
        for (final long position : positions) {
            for (final boolean throwEof : new boolean[] {false, true}) {
                for (final boolean closed : new boolean[] {false, true}) {
                    for (final long request : new long[] {Long.MIN_VALUE, -1, 0, 1, 2, 3, Integer.MAX_VALUE, Long.MAX_VALUE}) {
                        try (NullInputStream input = new NullInputStream(size, true, throwEof)) {
                            if (position > 0) {
                                assertEquals(position, input.skip(position));
                            }
                            if (closed) {
                                input.close();
                            }
                            final long expected = request <= 0 ? 0 : closed || position == size ? -1
                                    : BigInteger.valueOf(size).subtract(BigInteger.valueOf(position)).min(BigInteger.valueOf(request)).longValue();
                            if (expected < 0 && throwEof) {
                                assertThrows(EOFException.class, () -> input.skip(request));
                            } else {
                                assertEquals(expected, input.skip(request));
                            }
                            assertEquals(position + Math.max(0, expected), input.getPosition());
                        }
                    }
                    for (int length = 0; length <= 4; length++) {
                        final int requested = length;
                        for (int offset = 0; offset <= 2; offset++) {
                            final int start = offset;
                            try (NullInputStream input = new NullInputStream(size, true, throwEof)) {
                                if (position > 0) {
                                    assertEquals(position, input.skip(position));
                                }
                                if (closed) {
                                    input.close();
                                }
                                final byte[] bytes = new byte[offset + length + 1];
                                Arrays.fill(bytes, (byte) 7);
                                final int expected = length == 0 ? 0 : position == size ? -1
                                        : BigInteger.valueOf(size).subtract(BigInteger.valueOf(position)).min(BigInteger.valueOf(length)).intValue();
                                if (length > 0 && closed) {
                                    assertThrows(IOException.class, () -> input.read(bytes, start, requested));
                                } else if (expected < 0 && throwEof) {
                                    assertThrows(EOFException.class, () -> input.read(bytes, start, requested));
                                } else {
                                    assertEquals(expected, input.read(bytes, offset, length));
                                }
                                assertEquals(position + (closed ? 0 : Math.max(0, expected)), input.getPosition());
                                for (final byte value : bytes) {
                                    assertEquals(7, value);
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    void testMarkDistanceThresholds() throws IOException {
        for (final long position : new long[] {0, 1, Long.MAX_VALUE - Integer.MAX_VALUE - 1, Long.MAX_VALUE - Integer.MAX_VALUE,
                Long.MAX_VALUE - 2, Long.MAX_VALUE - 1, Long.MAX_VALUE}) {
            for (final int limit : new int[] {Integer.MIN_VALUE, -1, 0, 1, 2, Integer.MAX_VALUE}) {
                final Set<Long> advances = new LinkedHashSet<>(Arrays.asList(0L, 1L, 2L, (long) limit - 1, (long) limit, (long) limit + 1));
                for (final long advance : advances) {
                    if (advance < 0 || BigInteger.valueOf(position).add(BigInteger.valueOf(advance)).compareTo(BigInteger.valueOf(Long.MAX_VALUE)) > 0) {
                        continue;
                    }
                    try (NullInputStream input = new NullInputStream(Long.MAX_VALUE)) {
                        assertEquals(position, input.skip(position));
                        input.mark(limit);
                        if (advance > 0) {
                            assertEquals(advance, input.skip(advance));
                        }
                        if (BigInteger.valueOf(advance).compareTo(BigInteger.valueOf(limit)) <= 0) {
                            input.reset();
                            assertEquals(position, input.getPosition());
                            input.reset();
                            assertEquals(position, input.getPosition());
                        } else {
                            assertThrows(IOException.class, input::reset);
                            assertEquals(position + advance, input.getPosition());
                        }
                    }
                }
            }
        }
    }

    @Test
    void testValidationAndCallbackFailureAtLongLimit() throws IOException {
        final IllegalStateException exception = new IllegalStateException("Processing failed");
        try (NullInputStream input = new NullInputStream(Long.MAX_VALUE) {
            @Override
            protected void processBytes(final byte[] bytes, final int offset, final int length) {
                assertEquals(1, length);
                assertEquals(Long.MAX_VALUE, getPosition());
                throw exception;
            }
        }) {
            assertEquals(Long.MAX_VALUE - 1, input.skip(Long.MAX_VALUE - 1));
            assertThrows(NullPointerException.class, () -> input.read(null, 0, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> input.read(new byte[2], 1, Integer.MAX_VALUE));
            assertThrows(IndexOutOfBoundsException.class, () -> input.read(new byte[2], -1, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> input.read(new byte[2], 0, -1));
            assertEquals(Long.MAX_VALUE - 1, input.getPosition());
            assertSame(exception, assertThrows(IllegalStateException.class, () -> input.read(new byte[2])));
            assertEquals(Long.MAX_VALUE, input.getPosition());
        }
    }
}
