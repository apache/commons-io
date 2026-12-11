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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Exhausts sequences of four operations over nine operations and 32 configurations: eight count/limit states,
 * two delegate chunk sizes, and both close-propagation settings. Longer seeded walks also use extreme skips.
 * Expectations use an arbitrary-precision model; all production access is through public APIs.
 */
class BoundedInputStreamStateTest {

    private enum Operation {
        READ, BULK, EMPTY, FORWARD, BACKWARD, MARK, RESET, AVAILABLE, CLOSE, MAX_SKIP, MIN_SKIP, ZERO_SKIP
    }

    /** A finite virtual file with small reads, signed skips, and repeatable marks. */
    private static final class VirtualInputStream extends InputStream {
        private final int chunk;
        private final BigInteger length = ORIGIN.add(BigInteger.valueOf(4));
        private BigInteger position = ORIGIN;
        private BigInteger mark;
        private boolean closed;
        private int reads;
        private int skips;
        private int closes;

        private VirtualInputStream(final int chunk) {
            this.chunk = chunk;
        }

        private void checkOpen() throws IOException {
            if (closed) {
                throw new IOException("Closed virtual file");
            }
        }

        @Override
        public int available() throws IOException {
            checkOpen();
            return length.subtract(position).min(BigInteger.valueOf(Integer.MAX_VALUE)).intValue();
        }

        @Override
        public void close() {
            closed = true;
            closes++;
        }

        @Override
        public void mark(final int limit) {
            mark = position;
        }

        @Override
        public boolean markSupported() {
            return true;
        }

        @Override
        public int read() throws IOException {
            reads++;
            checkOpen();
            if (position.equals(length)) {
                return -1;
            }
            position = position.add(BigInteger.ONE);
            return 7;
        }

        @Override
        public int read(final byte[] bytes, final int offset, final int length) throws IOException {
            reads++;
            IOUtils.checkFromIndexSize(bytes, offset, length);
            if (length == 0) {
                return 0;
            }
            checkOpen();
            if (position.equals(this.length)) {
                return -1;
            }
            final int actual = this.length.subtract(position).min(BigInteger.valueOf(Math.min(chunk, length))).intValue();
            Arrays.fill(bytes, offset, offset + actual, (byte) 7);
            position = position.add(BigInteger.valueOf(actual));
            return actual;
        }

        @Override
        public void reset() throws IOException {
            checkOpen();
            if (mark == null) {
                throw new IOException("Unmarked virtual file");
            }
            position = mark;
        }

        @Override
        public long skip(final long n) throws IOException {
            skips++;
            checkOpen();
            final BigInteger requested = BigInteger.valueOf(n);
            final BigInteger actual = n < 0 ? requested.max(position.negate())
                    : requested.min(BigInteger.valueOf(chunk)).min(length.subtract(position));
            position = position.add(actual);
            return actual.longValue();
        }
    }

    /** Independent reference state, including the delegate position and observable notifications. */
    private static final class Model {
        private final long limit;
        private final int chunk;
        private final boolean propagateClose;
        private final List<Integer> afterReads = new ArrayList<>();
        private final List<Long> limits = new ArrayList<>();
        private BigInteger count;
        private BigInteger position;
        private BigInteger markedCount;
        private BigInteger markedPosition;
        private boolean closed;
        private int reads;
        private int skips;
        private int closes;

        private Model(final long limit, final long count, final int chunk, final boolean propagateClose) {
            this.limit = limit;
            this.count = BigInteger.valueOf(count);
            this.position = ORIGIN.add(BigInteger.valueOf(Math.min(0, count)));
            this.chunk = chunk;
            this.propagateClose = propagateClose;
        }

        private int available() {
            return closed ? 0 : (int) Math.min(Integer.MAX_VALUE, Math.min(remaining(), ORIGIN.add(BigInteger.valueOf(4)).subtract(position)
                    .min(MAX).longValue()));
        }

        private long remaining() {
            return limit < 0 ? Long.MAX_VALUE : BigInteger.valueOf(limit).subtract(count).max(BigInteger.ZERO).min(MAX).longValue();
        }

        /** Returns null when the delegate should throw IOException. */
        private Long step(final Operation operation) {
            switch (operation) {
            case MARK:
                markedCount = count;
                markedPosition = position;
                return 0L;
            case RESET:
                if (closed || markedPosition == null) {
                    return null;
                }
                position = markedPosition;
                count = markedCount;
                return 0L;
            case CLOSE:
                if (propagateClose) {
                    closed = true;
                    closes++;
                }
                return 0L;
            case AVAILABLE:
                return (long) available();
            default:
                break;
            }
            final boolean reading = operation == Operation.READ || operation == Operation.BULK || operation == Operation.EMPTY;
            if (limit >= 0 && count.compareTo(BigInteger.valueOf(limit)) >= 0) {
                if (reading) {
                    limits.add(count.longValue());
                }
                return reading ? -1L : 0L;
            }
            if (reading) {
                reads++;
                if (operation == Operation.EMPTY) {
                    afterReads.add(0);
                    return 0L;
                }
            } else {
                skips++;
            }
            if (closed) {
                return null;
            }
            final BigInteger fileRemaining = ORIGIN.add(BigInteger.valueOf(4)).subtract(position);
            if (reading && fileRemaining.signum() == 0) {
                afterReads.add(-1);
                return -1L;
            }
            final BigInteger delta;
            if (reading) {
                final int requested = operation == Operation.READ ? 1 : Math.min(3, chunk);
                delta = fileRemaining.min(BigInteger.valueOf(requested)).min(BigInteger.valueOf(remaining()));
                afterReads.add(delta.intValue());
            } else {
                final long request = operation == Operation.BACKWARD ? -2 : operation == Operation.MIN_SKIP ? Long.MIN_VALUE
                        : operation == Operation.MAX_SKIP ? Long.MAX_VALUE : operation == Operation.ZERO_SKIP ? 0 : 3;
                delta = request < 0 ? BigInteger.valueOf(request).max(position.negate())
                        : BigInteger.valueOf(request).min(BigInteger.valueOf(chunk)).min(fileRemaining).min(BigInteger.valueOf(remaining()));
            }
            position = position.add(delta);
            count = count.add(delta).max(MIN).min(MAX);
            return operation == Operation.READ ? 7L : delta.longValue();
        }
    }

    private static final BigInteger MIN = BigInteger.valueOf(Long.MIN_VALUE);
    private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);
    private static final BigInteger ORIGIN = BigInteger.ONE.shiftLeft(65);

    private static long apply(final BoundedInputStream input, final Operation operation) throws IOException {
        switch (operation) {
        case READ: return input.read();
        case BULK: return input.read(new byte[5], 1, 3);
        case EMPTY: return input.read(new byte[0]);
        case FORWARD: return input.skip(3);
        case BACKWARD: return input.skip(-2);
        case MAX_SKIP: return input.skip(Long.MAX_VALUE);
        case MIN_SKIP: return input.skip(Long.MIN_VALUE);
        case ZERO_SKIP: return input.skip(0);
        case MARK: input.mark(8); return 0;
        case RESET: input.reset(); return 0;
        case CLOSE: input.close(); return 0;
        case AVAILABLE: return input.available();
        default: throw new AssertionError(operation);
        }
    }

    static Stream<Arguments> testAllShortSequences() {
        return Stream.of(new long[] {-1, 0}, new long[] {-1, Long.MAX_VALUE - 1}, new long[] {-1, Long.MAX_VALUE},
                new long[] {-1, Long.MIN_VALUE + 1}, new long[] {0, 0}, new long[] {2, 0}, new long[] {Long.MAX_VALUE, -1},
                new long[] {Long.MAX_VALUE, Long.MAX_VALUE - 1}).flatMap(state -> Stream.of(1, 4)
                        .flatMap(chunk -> Stream.of(false, true).map(close -> Arguments.of(state[0], state[1], chunk, close))));
    }

    private void verifySequence(final long limit, final long count, final int chunk, final boolean propagateClose, final Operation[] operations)
            throws IOException {
        final Model model = new Model(limit, count, chunk, propagateClose);
        final List<Integer> reads = new ArrayList<>();
        final List<Long> limits = new ArrayList<>();
        final BoundedInputStream[] reference = new BoundedInputStream[1];
        try (VirtualInputStream source = new VirtualInputStream(chunk);
             BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setMaxCount(limit).setCount(Math.max(0, count))
                     .setPropagateClose(propagateClose).setAfterRead(n -> {
                         assertEquals(model.count.longValue(), reference[0].getCount(), "Count visible to afterRead");
                         reads.add(n);
                     }).setOnMaxCount((max, current) -> {
                         assertEquals(limit, max.longValue());
                         assertEquals(model.count.longValue(), current.longValue());
                         limits.add(current);
                     }).get()) {
            reference[0] = input;
            if (count < 0) {
                assertEquals(count, input.skip(count));
                source.skips = 0;
            }
            for (int i = 0; i < operations.length; i++) {
                final Operation operation = operations[i];
                final Long result = model.step(operation);
                final String context = Arrays.toString(operations) + " at " + i;
                if (result == null) {
                    assertThrows(IOException.class, () -> apply(input, operation), context);
                } else {
                    assertEquals(result.longValue(), apply(input, operation), context);
                }
                assertEquals(model.count.longValue(), input.getCount(), context);
                assertEquals(model.remaining(), input.getRemaining(), context);
                assertEquals(model.available(), input.available(), context);
                assertEquals(model.position, source.position, context);
                assertEquals(model.reads, source.reads, context);
                assertEquals(model.skips, source.skips, context);
                assertEquals(model.closes, source.closes, context);
                assertEquals(model.afterReads, reads, context);
                assertEquals(model.limits, limits, context);
            }
        }
    }

    @ParameterizedTest
    @MethodSource
    void testAllShortSequences(final long limit, final long count, final int chunk, final boolean propagateClose) throws IOException {
        final Operation[] alphabet = Arrays.copyOf(Operation.values(), 9);
        final Operation[] operations = new Operation[4];
        for (int encoded = 0; encoded < 6_561; encoded++) {
            int value = encoded;
            for (int i = 0; i < operations.length; i++) {
                operations[i] = alphabet[value % alphabet.length];
                value /= alphabet.length;
            }
            verifySequence(limit, count, chunk, propagateClose, operations);
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {1, 17, 896954})
    void testLongSeededSequences(final long seed) throws IOException {
        final Random random = new Random(seed);
        final long[] limits = {-1, 0, 2, Long.MAX_VALUE};
        final long[] counts = {0, 1, Long.MAX_VALUE - 1, Long.MAX_VALUE, Long.MIN_VALUE + 1};
        for (int walk = 0; walk < 100; walk++) {
            final long count = counts[random.nextInt(counts.length)];
            final long limit = count < 0 ? -1 : limits[random.nextInt(limits.length)];
            final Operation[] operations = new Operation[100];
            for (int i = 0; i < operations.length; i++) {
                operations[i] = Operation.values()[random.nextInt(Operation.values().length)];
            }
            verifySequence(limit, count, random.nextBoolean() ? 1 : 4, random.nextBoolean(), operations);
        }
    }
}
