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

import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

/**
 * Tests counter arithmetic and stream behavior at the boundaries of {@link BoundedInputStream}.
 */
class BoundedInputStreamCounterTest {

    /**
     * Accepts arbitrary signed skips without allocating data or requiring platform-specific file positions.
     */
    private static final class SkipInputStream extends InputStream {

        @Override
        public int available() {
            return Integer.MAX_VALUE;
        }

        @Override
        public int read() {
            return 0;
        }

        @Override
        public boolean markSupported() {
            return true;
        }

        @Override
        public void reset() {
            // The generated content is independent of position.
        }

        @Override
        public long skip(final long n) {
            return n;
        }
    }

    private static final long[] LONG_BOUNDARIES = {Long.MIN_VALUE, Long.MIN_VALUE + 1, Integer.MIN_VALUE, -1, 0, 1, Integer.MAX_VALUE,
        Long.MAX_VALUE - 1, Long.MAX_VALUE};

    /**
     * Computes expectations using arbitrary precision, independently of the production long arithmetic.
     */
    private static long clampCount(final BigInteger value) {
        return value.max(BigInteger.valueOf(Long.MIN_VALUE)).min(BigInteger.valueOf(Long.MAX_VALUE)).longValue();
    }

    static Stream<Arguments> testBulkReadCounterBounds() {
        return Arrays.stream(new long[] {0, 1, Long.MAX_VALUE - 3, Long.MAX_VALUE - 1, Long.MAX_VALUE}).boxed()
                .flatMap(count -> Arrays.stream(new int[] {0, 1, 2, 4}).mapToObj(length -> Arguments.of(count, length)));
    }

    static Stream<Arguments> testRemainingAfterBackwardSkip() {
        return Arrays.stream(new long[] {Long.MIN_VALUE, Long.MIN_VALUE + 1, Integer.MIN_VALUE, -2, -1}).boxed()
                .flatMap(count -> Arrays.stream(new long[] {1, 2, Integer.MAX_VALUE, Long.MAX_VALUE - 1, Long.MAX_VALUE})
                        .mapToObj(maxCount -> Arguments.of(count, maxCount)));
    }

    static Stream<Arguments> testSkipCounterBounds() {
        return Arrays.stream(LONG_BOUNDARIES).boxed()
                .flatMap(count -> Arrays.stream(LONG_BOUNDARIES).mapToObj(delta -> Arguments.of(count, delta)));
    }

    static Stream<Arguments> testSkipOverflowThresholds() {
        return Arrays.stream(LONG_BOUNDARIES).boxed().flatMap(count -> Stream.of(Long.MIN_VALUE, 0L, Long.MAX_VALUE)
                .flatMap(endpoint -> Stream.of(-1L, 0L, 1L).map(offset -> BigInteger.valueOf(endpoint).subtract(BigInteger.valueOf(count))
                        .add(BigInteger.valueOf(offset))))
                .filter(delta -> delta.bitLength() < Long.SIZE)
                .map(delta -> Arguments.of(count, delta.longValue())));
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void testAfterReadConsumerFailure(final long count) throws IOException {
        final IOException exception = new IOException("After read failed");
        try (ByteArrayInputStream source = new ByteArrayInputStream(new byte[] {1, 2});
             BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(count).setAfterRead(n -> {
                 throw exception;
             }).get()) {
            assertSame(exception, assertThrows(IOException.class, input::read));
            assertEquals(Long.MAX_VALUE, input.getCount());
            assertEquals(1, source.available());
            assertSame(exception, assertThrows(IOException.class, () -> input.read(new byte[1])));
            assertEquals(Long.MAX_VALUE, input.getCount());
            assertEquals(0, source.available());
        }
    }

    @Test
    void testAfterReadConsumerReceivesActualCounts() throws IOException {
        final List<Integer> counts = new ArrayList<>();
        try (BoundedInputStream input = BoundedInputStream.builder().setByteArray(new byte[] {1, 2, 3, 4}).setCount(Long.MAX_VALUE)
                .setAfterRead(counts::add).setOnMaxCount((max, count) -> {
                    throw new AssertionError("Counter saturation must not impose a stream limit");
                }).get()) {
            assertEquals(1, input.read());
            assertEquals(2, input.read(new byte[2]));
            assertEquals(0, input.read(new byte[0]));
            assertEquals(1, input.skip(1));
            assertEquals(-1, input.read());
            assertEquals(-1, input.read(new byte[1]));
            assertEquals(Arrays.asList(1, 2, 0, -1, -1), counts);
            assertEquals(Long.MAX_VALUE, input.getCount());
            assertEquals(Long.MAX_VALUE, input.getRemaining());
        }
    }

    @Test
    void testBackwardSkipAfterSaturation(@TempDir final Path directory) throws IOException {
        final Path path = Files.write(directory.resolve("count.bin"), new byte[] {1, 2, 3, 4});
        try (FileInputStream file = new FileInputStream(path.toFile());
             BoundedInputStream input = BoundedInputStream.builder().setInputStream(file).setCount(Long.MAX_VALUE - 1).get()) {
            assertEquals(1, input.read());
            assertEquals(2, input.read());
            assertEquals(Long.MAX_VALUE, input.getCount());
            assertEquals(-1, input.skip(-1));
            assertEquals(Long.MAX_VALUE - 1, input.getCount());
            assertEquals(1, file.getChannel().position());
            assertEquals(2, input.read());
            assertEquals(Long.MAX_VALUE, input.getCount());
            assertEquals(2, input.skip(2));
            assertEquals(-1, input.read());
            input.close();
            assertThrows(IOException.class, () -> input.skip(1));
            assertEquals(Long.MAX_VALUE, input.getCount());
        }
    }

    @ParameterizedTest
    @MethodSource
    void testBulkReadCounterBounds(final long count, final int length) throws IOException {
        // Exercise both bulk-read overloads, including nonzero offsets and unchanged bytes outside the read region.
        for (int offset = 0; offset <= 1; offset++) {
            final byte[] bytes = new byte[length + 2 * offset];
            Arrays.fill(bytes, (byte) -1);
            try (BoundedInputStream input = BoundedInputStream.builder().setByteArray(new byte[] {1, 2, 3}).setCount(count).get()) {
                input.mark(3);
                final int expectedRead = Math.min(3, length);
                assertEquals(expectedRead, offset == 0 ? input.read(bytes) : input.read(bytes, offset, length));
                assertEquals(clampCount(BigInteger.valueOf(count).add(BigInteger.valueOf(expectedRead))), input.getCount());
                for (int i = 0; i < bytes.length; i++) {
                    assertEquals(i >= offset && i < offset + expectedRead ? i - offset + 1 : -1, bytes[i]);
                }
                assertEquals(3 - expectedRead, input.available());
                assertEquals(3 - expectedRead, input.skip(Long.MAX_VALUE));
                final long finalCount = clampCount(BigInteger.valueOf(count).add(BigInteger.valueOf(3)));
                assertEquals(finalCount, input.getCount());
                assertEquals(-1, input.read());
                assertEquals(-1, input.read(new byte[1]));
                // Preserve the byte-array delegate's EOF behavior for an empty read.
                assertEquals(-1, input.read(new byte[0]));
                assertEquals(0, input.skip(1));
                assertEquals(finalCount, input.getCount());
                input.reset();
                assertEquals(count, input.getCount());
                assertEquals(1, input.read());
                assertEquals(clampCount(BigInteger.valueOf(count).add(BigInteger.ONE)), input.getCount());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void testDelegateFailuresDoNotChangeCount(final long count) throws IOException {
        final IOException exception = new IOException("Delegate failed");
        try (InputStream source = new InputStream() {
            @Override
            public int read() throws IOException {
                throw exception;
            }

            @Override
            public void reset() throws IOException {
                throw exception;
            }

            @Override
            public long skip(final long n) throws IOException {
                throw exception;
            }
        }; BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(count).get()) {
            assertSame(exception, assertThrows(IOException.class, input::read));
            assertEquals(count, input.getCount());
            assertSame(exception, assertThrows(IOException.class, () -> input.read(new byte[1])));
            assertEquals(count, input.getCount());
            assertSame(exception, assertThrows(IOException.class, () -> input.skip(Long.MAX_VALUE)));
            assertEquals(count, input.getCount());
            assertSame(exception, assertThrows(IOException.class, input::reset));
            assertEquals(count, input.getCount());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void testFiniteCounterBounds(final long maxCount) throws IOException {
        final long initialCount = Math.max(0, maxCount - 1);
        final List<Long> notifications = new ArrayList<>();
        try (BoundedInputStream input = BoundedInputStream.builder().setByteArray(new byte[] {7, 8, 9}).setCount(initialCount).setMaxCount(maxCount)
                .setOnMaxCount((max, count) -> {
                    assertEquals(maxCount, max.longValue());
                    notifications.add(count);
                }).get()) {
            input.mark(3);
            if (maxCount > 0) {
                assertEquals(7, input.read());
            }
            assertEquals(maxCount, input.getCount());
            assertEquals(-1, input.read());
            assertEquals(Arrays.asList(maxCount), notifications);
            assertEquals(0, input.skip(Long.MAX_VALUE));
            assertEquals(0, input.available());
            assertEquals(0, input.getRemaining());
            input.reset();
            assertEquals(initialCount, input.getCount());
            assertEquals(maxCount > 0 ? 1 : -1, input.read(new byte[3]));
            assertEquals(maxCount, input.getCount());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {0, Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void testFailedResetThenRecovery(final long count) throws IOException {
        final IOException exception = new IOException("Reset failed once");
        final boolean[] failReset = {true};
        try (InputStream source = new FilterInputStream(new ByteArrayInputStream(new byte[] {1, 2, 3})) {
            @Override
            public synchronized void reset() throws IOException {
                if (failReset[0]) {
                    throw exception;
                }
                super.reset();
            }
        }; BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(count).get()) {
            input.mark(3);
            assertEquals(2, input.read(new byte[2]));
            final long advanced = clampCount(BigInteger.valueOf(count).add(BigInteger.valueOf(2)));
            assertSame(exception, assertThrows(IOException.class, input::reset));
            assertEquals(advanced, input.getCount());
            assertEquals(1, source.available());
            failReset[0] = false;
            input.reset();
            assertEquals(count, input.getCount());
            assertEquals(1, input.read());
            input.reset();
            assertEquals(count, input.getCount());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {2, 3, Long.MAX_VALUE})
    void testLimitCallbackFailure(final long count) throws IOException {
        final IOException exception = new IOException("Limit callback failed");
        try (ByteArrayInputStream source = new ByteArrayInputStream(new byte[] {1, 2});
             BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(count).setMaxCount(2)
                     .setAfterRead(n -> {
                         throw new AssertionError("No delegated read at the limit");
                     }).setOnMaxCount((max, current) -> {
                         assertEquals(2, max.longValue());
                         assertEquals(count, current.longValue());
                         throw exception;
                     }).get()) {
            assertSame(exception, assertThrows(IOException.class, input::read));
            assertSame(exception, assertThrows(IOException.class, () -> input.read(new byte[0])));
            assertEquals(0, input.skip(1));
            assertEquals(count, input.getCount());
            assertEquals(2, source.available());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {0, Long.MAX_VALUE - 1, Long.MAX_VALUE})
    void testPartialReadAndZeroProgressSkip(final long count) throws IOException {
        final boolean[] zeroSkip = {true};
        try (InputStream source = new ByteArrayInputStream(new byte[] {1, 2, 3, 4}) {
            @Override
            public synchronized int read(final byte[] bytes, final int offset, final int length) {
                return super.read(bytes, offset, Math.min(1, length));
            }

            @Override
            public synchronized long skip(final long n) {
                return zeroSkip[0] ? 0 : super.skip(Math.min(1, n));
            }
        }; BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(count).get()) {
            assertEquals(0, input.skip(Long.MAX_VALUE));
            assertEquals(count, input.getCount());
            assertEquals(4, input.available());
            assertEquals(1, input.read(new byte[4]));
            assertEquals(clampCount(BigInteger.valueOf(count).add(BigInteger.ONE)), input.getCount());
            zeroSkip[0] = false;
            assertEquals(1, input.skip(Long.MAX_VALUE));
            assertEquals(clampCount(BigInteger.valueOf(count).add(BigInteger.valueOf(2))), input.getCount());
            assertEquals(3, input.read());
            assertEquals(1, input.available());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, Long.MIN_VALUE + 1, 0, 1, Long.MAX_VALUE})
    void testPartialSignedSkips(final long count) throws IOException {
        final boolean[] partial = {false};
        try (InputStream source = new InputStream() {
            @Override
            public int read() {
                return 7;
            }

            @Override
            public long skip(final long n) {
                return !partial[0] ? n : n < 0 ? Math.max(-2, n) : Math.min(2, n);
            }
        }; BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(Math.max(0, count)).get()) {
            if (count < 0) {
                assertEquals(count, input.skip(count));
            }
            partial[0] = true;
            long expected = count;
            for (final long request : new long[] {Long.MIN_VALUE, -1, 0, Long.MAX_VALUE}) {
                final long actual = request < 0 ? Math.max(-2, request) : Math.min(2, request);
                assertEquals(actual, input.skip(request));
                expected = clampCount(BigInteger.valueOf(expected).add(BigInteger.valueOf(actual)));
                assertEquals(expected, input.getCount());
            }
            assertEquals(7, input.read());
            assertEquals(clampCount(BigInteger.valueOf(expected).add(BigInteger.ONE)), input.getCount());
        }
    }

    @Test
    void testReadAndSkipKeepConfiguredLimitWhenRemainingIsOverridden() throws IOException {
        try (ByteArrayInputStream source = new ByteArrayInputStream(new byte[] {1, 2, 3, 4});
             BoundedInputStream input = Mockito.spy(BoundedInputStream.builder().setInputStream(source).setMaxCount(3).get())) {
            // getRemaining() is overridable, but read and skip have always enforced the configured bound independently.
            Mockito.doReturn(0L).when(input).getRemaining();
            assertEquals(2, input.read(new byte[2]));
            assertEquals(2, input.getCount());
            assertEquals(1, input.skip(Long.MAX_VALUE));
            assertEquals(3, input.getCount());
            assertEquals(-1, input.read());
            assertEquals(0, input.skip(1));
            assertEquals(1, source.available());
        }
    }

    @Test
    void testGeneratedArithmetic() throws IOException {
        final Random random = new Random(0x896954L);
        for (int i = 0; i < 100_000; i++) {
            long count = random.nextLong();
            long delta = random.nextLong();
            if (i % 4 == 1) {
                count = Long.MAX_VALUE - random.nextInt(16);
                delta = random.nextInt(32);
            } else if (i % 4 == 2) {
                count = Long.MIN_VALUE + random.nextInt(16);
                delta = -random.nextInt(32);
            }
            testSkipCounterBounds(count, delta);
            final long maxCount = Math.max(1, random.nextLong() & Long.MAX_VALUE);
            try (InputStream source = new SkipInputStream();
                 BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(Math.max(0, count)).setMaxCount(maxCount).get()) {
                if (count < 0) {
                    assertEquals(count, input.skip(count));
                }
                final long expected = BigInteger.valueOf(maxCount).subtract(BigInteger.valueOf(count)).max(BigInteger.ZERO)
                        .min(BigInteger.valueOf(Long.MAX_VALUE)).longValue();
                assertEquals(expected, input.getRemaining());
                assertEquals(Math.min(Integer.MAX_VALUE, expected), input.available());
            }
        }
    }

    @Test
    void testMarkResetAfterSaturation() throws IOException {
        try (BoundedInputStream input = BoundedInputStream.builder().setByteArray(new byte[] {1, 2, 3, 4}).setCount(Long.MAX_VALUE - 1).get()) {
            input.mark(4);
            assertEquals(2, input.read(new byte[2]));
            assertEquals(Long.MAX_VALUE, input.getCount());
            input.reset();
            assertEquals(Long.MAX_VALUE - 1, input.getCount());
            assertEquals(1, input.read());
            input.mark(3);
            assertEquals(3, input.skip(Long.MAX_VALUE));
            assertEquals(Long.MAX_VALUE, input.getCount());
            input.reset();
            assertEquals(Long.MAX_VALUE, input.getCount());
            assertEquals(2, input.read());
            assertEquals(Long.MAX_VALUE, input.getCount());
        }
    }

    @Test
    void testNegativeMarkReset() throws IOException {
        try (InputStream source = new SkipInputStream();
             BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).get()) {
            assertEquals(Long.MIN_VALUE + 1, input.skip(Long.MIN_VALUE + 1));
            input.mark(1);
            assertEquals(-2, input.skip(-2));
            assertEquals(Long.MIN_VALUE, input.getCount());
            input.reset();
            assertEquals(Long.MIN_VALUE + 1, input.getCount());
            assertEquals(-1, input.skip(-1));
            input.mark(1);
            assertEquals(0, input.read());
            input.reset();
            assertEquals(Long.MIN_VALUE, input.getCount());
        }
    }

    @Test
    void testRealFileNegativeCount(@TempDir final Path directory) throws IOException {
        final Path path = Files.write(directory.resolve("negative.bin"), new byte[] {1, 2, 3, 4});
        try (FileInputStream file = new FileInputStream(path.toFile());
             BoundedInputStream input = BoundedInputStream.builder().setInputStream(file).setMaxCount(Long.MAX_VALUE).get()) {
            file.getChannel().position(1);
            assertEquals(-1, input.skip(-1));
            assertEquals(-1, input.getCount());
            assertEquals(Long.MAX_VALUE, input.getRemaining());
            assertEquals(4, input.available());
            assertEquals(4, input.read(new byte[4]));
            assertEquals(3, input.getCount());
            assertEquals(Long.MAX_VALUE - 3, input.getRemaining());
        }
    }

    @Test
    void testRemainingThresholds() throws IOException {
        for (final long maxCount : new long[] {1, 2, Integer.MAX_VALUE - 1L, Integer.MAX_VALUE, Integer.MAX_VALUE + 1L,
                Long.MAX_VALUE - 2, Long.MAX_VALUE - 1, Long.MAX_VALUE}) {
            for (final BigInteger pivot : new BigInteger[] {BigInteger.valueOf(maxCount),
                    BigInteger.valueOf(maxCount).subtract(BigInteger.valueOf(Long.MAX_VALUE))}) {
                for (int offset = -1; offset <= 1; offset++) {
                    final BigInteger initial = pivot.add(BigInteger.valueOf(offset));
                    if (initial.bitLength() >= Long.SIZE) {
                        continue;
                    }
                    final long count = initial.longValue();
                    try (InputStream source = new SkipInputStream();
                         BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(Math.max(0, count))
                                 .setMaxCount(maxCount).get()) {
                        if (count < 0) {
                            assertEquals(count, input.skip(count));
                        }
                        final long expected = BigInteger.valueOf(maxCount).subtract(initial).max(BigInteger.ZERO)
                                .min(BigInteger.valueOf(Long.MAX_VALUE)).longValue();
                        assertEquals(expected, input.getRemaining());
                        assertEquals(Math.min(Integer.MAX_VALUE, expected), input.available());
                        assertEquals(Math.min(3, expected), input.skip(3));
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @MethodSource
    void testRemainingAfterBackwardSkip(final long count, final long maxCount) throws IOException {
        try (InputStream source = new SkipInputStream();
             BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setMaxCount(maxCount).get()) {
            assertEquals(count, input.skip(count));
            assertEquals(count, input.getCount());
            final long remaining = clampCount(BigInteger.valueOf(maxCount).subtract(BigInteger.valueOf(count)));
            assertEquals(remaining, input.getRemaining());
            assertEquals(Math.min(Integer.MAX_VALUE, remaining), input.available());
            final int expectedRead = (int) Math.min(4, remaining);
            assertEquals(expectedRead, input.read(new byte[4]));
            long expectedCount = count + expectedRead;
            assertEquals(expectedCount, input.getCount());
            // At most two positive skips are needed after the read, even when the allowance initially exceeds Long.MAX_VALUE.
            for (int i = 0; i < 2; i++) {
                final long expectedSkip = clampCount(BigInteger.valueOf(maxCount).subtract(BigInteger.valueOf(expectedCount)));
                assertEquals(expectedSkip, input.getRemaining());
                assertEquals(expectedSkip, input.skip(Long.MAX_VALUE));
                expectedCount = clampCount(BigInteger.valueOf(expectedCount).add(BigInteger.valueOf(expectedSkip)));
                assertEquals(expectedCount, input.getCount());
            }
            assertEquals(maxCount, input.getCount());
            assertEquals(0, input.getRemaining());
            assertEquals(-1, input.read());
        }
    }

    @ParameterizedTest
    @MethodSource
    void testSkipCounterBounds(final long count, final long delta) throws IOException {
        try (InputStream source = new SkipInputStream();
             BoundedInputStream input = BoundedInputStream.builder().setInputStream(source).setCount(Math.max(0, count)).get()) {
            if (count < 0) {
                assertEquals(count, input.skip(count));
            }
            assertEquals(count, input.getCount());
            assertEquals(delta, input.skip(delta));
            final long expected = clampCount(BigInteger.valueOf(count).add(BigInteger.valueOf(delta)));
            assertEquals(expected, input.getCount());
            assertEquals(Long.MAX_VALUE, input.getRemaining());
            assertEquals(Integer.MAX_VALUE, input.available());
            assertEquals(0, input.skip(0));
            assertEquals(expected, input.getCount());
            assertEquals(0, input.read());
            assertEquals(clampCount(BigInteger.valueOf(expected).add(BigInteger.ONE)), input.getCount());
        }
    }

    @ParameterizedTest
    @MethodSource
    void testSkipOverflowThresholds(final long count, final long delta) throws IOException {
        testSkipCounterBounds(count, delta);
    }
}
