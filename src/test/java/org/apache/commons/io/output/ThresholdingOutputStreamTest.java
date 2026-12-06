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

package org.apache.commons.io.output;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests {@link ThresholdingOutputStream}. See also the subclass {@link DeferredFileOutputStream}.
 *
 * @see DeferredFileOutputStream
 */
class ThresholdingOutputStreamTest {

    static Stream<Arguments> closeFailures() {
        final IOException same = new IOException("same");
        return Stream.of(
                Arguments.of(new IOException("flush"), null),
                Arguments.of(new IOException("flush"), new IOException("close")),
                Arguments.of(new IOException("flush"), new IllegalStateException("close")),
                Arguments.of(new IllegalStateException("flush"), new AssertionError("close")),
                Arguments.of(new AssertionError("flush"), new IOException("close")),
                Arguments.of(same, same));
    }

    /**
     * Asserts initial state without changing it.
     *
     * @param out The stream to test.
     * @param expectedThreshold The expected threshold.
     * @param expectedByeCount The expected byte count.
     */
    static void assertThresholdingInitialState(final ThresholdingOutputStream out, final int expectedThreshold, final int expectedByeCount) {
        assertFalse(out.isThresholdExceeded());
        assertEquals(expectedThreshold, out.getThreshold());
        assertEquals(expectedByeCount, out.getByteCount());
    }

    @Test
    void testCloseFailureOnly() {
        final IOException failure = new IOException("close");
        final AtomicInteger closes = new AtomicInteger();
        final OutputStream delegate = new BrokenOutputStream(method -> {
            closes.incrementAndGet();
            return failure;
        }) {
            @Override
            public void flush() {
                // Successful flush.
            }
        };
        final ThresholdingOutputStream out = new ThresholdingOutputStream(1, null, ignored -> delegate);
        assertSame(failure, assertThrows(IOException.class, out::close));
        assertEquals(1, closes.get());
        assertEquals(0, failure.getSuppressed().length);
    }

    @ParameterizedTest
    @MethodSource("closeFailures")
    void testCloseFlushFailure(final Throwable failure, final Throwable closeFailure) {
        final AtomicInteger closes = new AtomicInteger();
        final OutputStream delegate = new BrokenOutputStream(failure) {
            @Override
            public void close() throws IOException {
                closes.incrementAndGet();
                if (closeFailure != null) {
                    new BrokenOutputStream(closeFailure).close();
                }
            }
        };
        final ThresholdingOutputStream out = new ThresholdingOutputStream(1, null, ignored -> delegate);
        assertSame(failure, assertThrows(failure.getClass(), out::close));
        assertEquals(1, closes.get());
        if (closeFailure == null || closeFailure == failure) {
            assertEquals(0, failure.getSuppressed().length);
        } else {
            assertEquals(1, failure.getSuppressed().length);
            assertSame(closeFailure, failure.getSuppressed()[0]);
        }
    }

    @Test
    void testCloseFlushOverrideAndStreamAccessorFailure() {
        final IOException failure = new IOException("flush");
        final IOException closeFailure = new IOException("get stream");
        final AtomicInteger accesses = new AtomicInteger();
        final ThresholdingOutputStream out = new ThresholdingOutputStream(1) {
            @Override
            public void flush() throws IOException {
                throw failure;
            }

            @Override
            protected OutputStream getOutputStream() throws IOException {
                accesses.incrementAndGet();
                throw closeFailure;
            }
        };
        assertSame(failure, assertThrows(IOException.class, out::close));
        assertEquals(1, accesses.get());
        assertEquals(1, failure.getSuppressed().length);
        assertSame(closeFailure, failure.getSuppressed()[0]);
    }

    @Test
    void testCloseReportsPartialBufferedWrite() throws IOException {
        final IOException failure = new IOException("partial write");
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final AtomicInteger writes = new AtomicInteger();
        final AtomicInteger closes = new AtomicInteger();
        final OutputStream delegate = new OutputStream() {
            @Override
            public void close() {
                closes.incrementAndGet();
            }

            @Override
            public void write(final byte[] data, final int offset, final int length) throws IOException {
                if (writes.getAndIncrement() == 0) {
                    bytes.write(data, offset, 1);
                    throw failure;
                }
                bytes.write(data, offset, length);
            }

            @Override
            public void write(final int value) {
                bytes.write(value);
            }
        };
        final BufferedOutputStream buffered = new BufferedOutputStream(delegate);
        final ThresholdingOutputStream out = new ThresholdingOutputStream(100, null, ignored -> buffered);
        out.write("abc".getBytes(StandardCharsets.UTF_8));
        assertSame(failure, assertThrows(IOException.class, out::close));
        assertEquals(1, closes.get());
        // Closing the delegate retries its buffered bytes; the failure must still be reported.
        assertEquals("aabc", bytes.toString(StandardCharsets.UTF_8));
    }

    @Test
    void testResetByteCount() throws IOException {
        final int threshold = 1;
        final AtomicInteger counter = new AtomicInteger();
        try (ByteArrayOutputStream os = new ByteArrayOutputStream(); ThresholdingOutputStream out = new ThresholdingOutputStream(threshold, tos -> {
            counter.incrementAndGet();
            tos.resetByteCount();
        }, o -> os)) {
            assertThresholdingInitialState(out, threshold, 0);
            assertEquals(0, counter.get());
            out.write('a');
            assertFalse(out.isThresholdExceeded());
            out.write('a');
            assertEquals(1, counter.get());
            assertFalse(out.isThresholdExceeded());
            out.write('a');
            out.write('a');
            assertEquals(3, counter.get());
        }
    }

    @Test
    void testResetByteCountBrokenOutputStream() {
        final int threshold = 1;
        final AtomicInteger counter = new AtomicInteger();
        final IOException e = assertThrows(IOException.class, () -> {
            try (ByteArrayOutputStream os = new ByteArrayOutputStream(); ThresholdingOutputStream out = new ThresholdingOutputStream(threshold, tos -> {
                counter.incrementAndGet();
                tos.resetByteCount();
            }, o -> BrokenOutputStream.INSTANCE)) {
                assertThresholdingInitialState(out, threshold, 0);
                assertEquals(0, counter.get());
                assertThrows(IOException.class, () -> out.write('a'));
                assertFalse(out.isThresholdExceeded());
                assertThrows(IOException.class, () -> out.write('a'));
                assertEquals(0, counter.get());
                assertFalse(out.isThresholdExceeded());
                assertThrows(IOException.class, () -> out.write('a'));
                assertThrows(IOException.class, () -> out.write('a'));
                assertEquals(0, counter.get());
            }
        });
        assertEquals("Broken output stream: flush()", e.getMessage());
        assertEquals(1, e.getSuppressed().length);
        assertEquals("Broken output stream: close()", e.getSuppressed()[0].getMessage());
    }

    @Test
    void testSetByteCountOutputStream() throws IOException {
        final AtomicBoolean reached = new AtomicBoolean();
        final int initCount = 2;
        final int threshold = 3;
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold) {
            {
                setByteCount(initCount);
            }

            @Override
            protected OutputStream getOutputStream() throws IOException {
                return new ByteArrayOutputStream(4);
            }

            @Override
            protected void thresholdReached() throws IOException {
                reached.set(true);
            }
        }) {
            assertThresholdingInitialState(out, threshold, initCount);
            out.write('a');
            assertFalse(reached.get());
            assertFalse(out.isThresholdExceeded());
            out.write('a');
            assertTrue(reached.get());
            assertTrue(out.isThresholdExceeded());
        }
    }

    @Test
    void testSetByteCountStream() throws IOException {
        final AtomicBoolean reached = new AtomicBoolean();
        final AtomicInteger closes = new AtomicInteger();
        final ByteArrayOutputStream delegate = new ByteArrayOutputStream(4) {
            @Override
            public void close() throws IOException {
                closes.incrementAndGet();
                super.close();
            }
        };
        final int initCount = 2;
        final int threshold = 3;
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold) {
            {
                setByteCount(initCount);
            }

            @Override
            protected OutputStream getStream() throws IOException {
                return delegate;
            }

            @Override
            protected void thresholdReached() throws IOException {
                reached.set(true);
            }
        }) {
            assertThresholdingInitialState(out, threshold, initCount);
            out.write('a');
            assertFalse(reached.get());
            assertFalse(out.isThresholdExceeded());
            out.write('a');
            assertTrue(reached.get());
            assertTrue(out.isThresholdExceeded());
        }
        assertEquals(1, closes.get());
    }

    @Test
    void testThresholdIOConsumer() throws IOException {
        final int threshold = 1;
        // Null threshold consumer
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold, null,
            os -> new ByteArrayOutputStream(4))) {
            assertThresholdingInitialState(out, threshold, 0);
            out.write('a');
            assertFalse(out.isThresholdExceeded());
            out.write('a');
            assertTrue(out.isThresholdExceeded());
        }
        // Null output stream function
        final AtomicBoolean reached = new AtomicBoolean();
        reached.set(false);
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold, os -> reached.set(true), null)) {
            assertThresholdingInitialState(out, threshold, 0);
            out.write('a');
            assertFalse(reached.get());
            assertFalse(out.isThresholdExceeded());
            out.write('a');
            assertTrue(reached.get());
            assertTrue(out.isThresholdExceeded());
        }
        // non-null inputs.
        reached.set(false);
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold, os -> reached.set(true),
            os -> new ByteArrayOutputStream(4))) {
            assertThresholdingInitialState(out, threshold, 0);
            out.write('a');
            assertFalse(reached.get());
            assertFalse(out.isThresholdExceeded());
            out.write('a');
            assertTrue(reached.get());
            assertTrue(out.isThresholdExceeded());
        }
    }

    @Test
    void testThresholdIOConsumerIOException() throws IOException {
        final int threshold = 1;
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold, os -> {
            throw new IOException("Threshold reached.");
        }, os -> new ByteArrayOutputStream(4))) {
            assertThresholdingInitialState(out, threshold, 0);
            out.write('a');
            assertFalse(out.isThresholdExceeded());
            assertThrows(IOException.class, () -> out.write('a'));
            assertFalse(out.isThresholdExceeded());
        }
    }

    @Test
    void testThresholdIOConsumerUncheckedException() throws IOException {
        final int threshold = 1;
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold, os -> {
            throw new IllegalStateException("Threshold reached.");
        }, os -> new ByteArrayOutputStream(4))) {
            assertThresholdingInitialState(out, threshold, 0);
            out.write('a');
            assertFalse(out.isThresholdExceeded());
            assertThrows(IllegalStateException.class, () -> out.write('a'));
            assertFalse(out.isThresholdExceeded());
            assertInstanceOf(ByteArrayOutputStream.class, out.getOutputStream());
            assertFalse(out.isThresholdExceeded());
        }
    }

    /**
     * Tests the case where the threshold is negative.
     * The threshold is not reached until something is written to the stream.
     */
    @Test
    void testThresholdLessThanZero() throws IOException {
        final AtomicBoolean reached = new AtomicBoolean();
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(-1) {
            @Override
            protected void thresholdReached() throws IOException {
                reached.set(true);
            }
        }) {
            assertThresholdingInitialState(out, 0, 0);
            assertFalse(reached.get());
            out.write(89);
            assertTrue(reached.get());
            assertTrue(out.isThresholdExceeded());
            assertInstanceOf(NullOutputStream.class, out.getOutputStream());
            assertTrue(out.isThresholdExceeded());
        }
    }

    @Test
    void testThresholdReachedRetriedAfterException() throws IOException {
        final int threshold = 1;
        final AtomicInteger counter = new AtomicInteger();
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold, tos -> {
            if (counter.incrementAndGet() == 1) {
                throw new IOException("Threshold reached.");
            }
        }, os -> new ByteArrayOutputStream(4))) {
            assertThresholdingInitialState(out, threshold, 0);
            out.write('a');
            assertFalse(out.isThresholdExceeded());
            assertThrows(IOException.class, () -> out.write('a'));
            assertFalse(out.isThresholdExceeded());
            out.write('a');
            assertEquals(2, counter.get());
            assertTrue(out.isThresholdExceeded());
        }
    }

    @Test
    void testThresholdZero() throws IOException {
        final AtomicBoolean reached = new AtomicBoolean();
        final int threshold = 0;
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold) {
            @Override
            protected void thresholdReached() throws IOException {
                reached.set(true);
            }
        }) {
            assertThresholdingInitialState(out, threshold, 0);
            out.write(89);
            assertTrue(reached.get());
            assertTrue(out.isThresholdExceeded());
            assertInstanceOf(NullOutputStream.class, out.getOutputStream());
            assertTrue(out.isThresholdExceeded());
        }
    }

    /**
     * Tests the case where no bytes are written.
     * The threshold is not reached until something is written to the stream.
     */
    @Test
    void testThresholdZeroWrite() throws IOException {
        final AtomicBoolean reached = new AtomicBoolean();
        final int threshold = 7;
        try (ThresholdingOutputStream out = new ThresholdingOutputStream(threshold) {
            @Override
            protected void thresholdReached() throws IOException {
                super.thresholdReached();
                reached.set(true);
            }
        }) {
            assertThresholdingInitialState(out, threshold, 0);
            assertFalse(reached.get());
            out.write(new byte[0]);
            assertFalse(out.isThresholdExceeded());
            assertFalse(reached.get());
            assertInstanceOf(NullOutputStream.class, out.getOutputStream());
            assertFalse(out.isThresholdExceeded());
        }
    }
}
