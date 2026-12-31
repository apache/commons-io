/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package org.apache.commons.io.input;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.file.PathUtils;
import org.apache.commons.io.input.UnsynchronizedBufferedInputStream.Builder;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link UnsynchronizedBufferedInputStream}.
 * <p>
 * Provenance: Apache Harmony and modified.
 * </p>
 */
class UnsynchronizedBufferedInputStreamTest {

    private static final int BUFFER_SIZE = 4096;

    public static final String DATA = StringUtils.repeat("This is a test.", 500);

    Path fileName;

    private UnsynchronizedBufferedInputStream is;

    private InputStream isFile;

    byte[] ibuf = new byte[BUFFER_SIZE];

    /**
     * Checks that operations requiring a source fail when the source is unavailable.
     *
     * @param input The stream to test.
     */
    private static void assertSourceUnavailable(final UnsynchronizedBufferedInputStream input) {
        assertThrows(IOException.class, input::available);
        assertThrows(IOException.class, input::read);
        assertThrows(IOException.class, () -> input.read(new byte[1]));
        assertThrows(IOException.class, () -> input.skip(1));
    }

    /**
     * Creates combinations of buffer sizes, source read sizes, mark positions, and limits.
     *
     * @return The argument combinations.
     */
    private static Stream<Arguments> markGrowthCases() {
        return IntStream.of(1, 2, 3, 8, 16).boxed().flatMap(bufferSize ->
            IntStream.of(1, 2, bufferSize).distinct().boxed().flatMap(chunkSize ->
                IntStream.of(0, 1, bufferSize - 1, bufferSize).distinct().boxed().flatMap(prefixLength ->
                    IntStream.of(0, 1, Math.max(1, bufferSize - 1), bufferSize, bufferSize + 1, 2 * bufferSize, 2 * bufferSize + 1, Integer.MAX_VALUE)
                        .distinct().mapToObj(markLimit -> Arguments.of(bufferSize, chunkSize, prefixLength, markLimit)))));
    }

    private Builder builder() {
        return new UnsynchronizedBufferedInputStream.Builder();
    }

    /**
     * Creates a buffered stream whose source fails once on its second read.
     *
     * @param bufferSize The initial buffer size.
     * @param failure The exception to throw.
     * @param data The source bytes.
     * @return The buffered stream.
     * @throws IOException Thrown on construction failure.
     */
    private UnsynchronizedBufferedInputStream createStreamWithRefillFailure(final int bufferSize, final IOException failure, final byte[] data)
            throws IOException {
        final InputStream source = new FilterInputStream(new ByteArrayInputStream(data)) {
            private int readCalls;

            @Override
            public int read(final byte[] buffer, final int offset, final int length) throws IOException {
                if (++readCalls == 2) {
                    throw failure;
                }
                return super.read(buffer, offset, length);
            }
        };
        return builder().setInputStream(source).setBufferSize(bufferSize).get();
    }

    /**
     * Sets up the fixture, for example, open a network connection. This method is called before a test is executed.
     *
     * @throws IOException Thrown on test failure.
     */
    @BeforeEach
    protected void setUp() throws IOException {
        fileName = Files.createTempFile(getClass().getSimpleName(), ".tst");
        Files.write(fileName, DATA.getBytes(StandardCharsets.UTF_8));

        isFile = Files.newInputStream(fileName);
        is = builder().setInputStream(isFile).get();
    }

    /**
     * Tears down the fixture, for example, close a network connection. This method is called after a test is executed.
     *
     * @throws IOException Thrown on test failure.
     */
    @AfterEach
    protected void tearDown() throws IOException {
        IOUtils.closeQuietly(is);
        PathUtils.deleteIfExists(fileName);
    }

    /**
     * Creates a short-reading source that checks buffer growth while a mark is preserved.
     *
     * @param data The source data.
     * @param bufferSize The initial buffer size.
     * @param chunkSize The maximum source read size.
     * @param markLimit The mark limit.
     * @param readCalls The source read counter.
     * @return The source.
     */
    private ByteArrayInputStream createSourceWithGrowthChecks(final String data, final int bufferSize, final int chunkSize, final int markLimit,
            final AtomicInteger readCalls) {
        final AtomicReference<byte[]> previousBuffer = new AtomicReference<>();
        return new ByteArrayInputStream(data.getBytes(StandardCharsets.US_ASCII)) {
            @Override
            public int available() {
                return chunkSize == 1 ? 0 : super.available();
            }

            @Override
            public int read(final byte[] buffer, final int offset, final int length) {
                final byte[] previous = previousBuffer.getAndSet(buffer);
                if (previous == null) {
                    assertEquals(bufferSize, buffer.length);
                } else if (previous != buffer) {
                    assertEquals(previous.length, offset, "Buffer grew before it was full");
                    assertTrue(buffer.length > previous.length);
                    assertTrue(buffer.length <= markLimit);
                }
                readCalls.incrementAndGet();
                return super.read(buffer, offset, Math.min(chunkSize, length));
            }
        };
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#available()}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_available() throws IOException {
        assertEquals(DATA.length(), is.available(), "Returned incorrect number of available bytes");

        // Test that a closed stream throws an IOE for available()
        final UnsynchronizedBufferedInputStream bis = builder()
                .setInputStream(new ByteArrayInputStream(new byte[] { 'H', 'e', 'l', 'l', 'o', ' ', 'W', 'o', 'r', 'l', 'd' })).get();
        final int available = bis.available();
        bis.close();
        assertTrue(available != 0);

        assertThrows(IOException.class, () -> bis.available(), "Expected test to throw IOE.");
    }

    @Test
    void testAvailableAfterMarkReset() throws IOException {
        try (NullInputStream source = new NullInputStream((long) Integer.MAX_VALUE + 2);
             UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(2).get()) {
            input.mark(4);
            assertEquals(3, input.read(new byte[3]));
            assertEquals(Integer.MAX_VALUE - 1, input.available());
            input.reset();
            assertEquals(Integer.MAX_VALUE, input.available());
            assertEquals(4, input.skip(4));
            assertEquals(Integer.MAX_VALUE - 2, input.available());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "0, 2, 0, 0",
        "1, 2, 1, 0",
        "3, 2, 1, 2",
        "3, 4, 1, 2",
        "2147483646, 2, 1, 2147483645",
        "2147483647, 2, 1, 2147483646",
        "2147483648, 2, 1, 2147483647",
        "2147483649, 2, 1, 2147483647",
        "2147483648, 16, 1, 2147483647",
        "2147483664, 16, 1, 2147483647",
        "9223372036854775807, 2, 1, 2147483647"
    })
    void testAvailableBounds(final long size, final int bufferSize, final int reads, final int expected) throws IOException {
        try (NullInputStream source = new NullInputStream(size);
             UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(bufferSize).get()) {
            for (int i = 0; i < reads; i++) {
                assertEquals(0, input.read());
            }
            final long position = source.getPosition();
            assertEquals(expected, input.available());
            assertEquals(expected, input.available());
            assertEquals(position, source.getPosition());
            input.close();
            assertThrows(IOException.class, input::available);
        }
    }

    @Test
    void testAvailablePropagatesIOException() throws IOException {
        final IOException exception = new IOException("Available failed");
        try (InputStream source = new InputStream() {
            @Override
            public int available() throws IOException {
                throw exception;
            }

            @Override
            public int read() {
                return 7;
            }
        }; UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(2).get()) {
            assertEquals(7, input.read());
            assertSame(exception, assertThrows(IOException.class, input::available));
            assertEquals(7, input.read());
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, 0 })
    void testBuilderRejectsNonPositiveCheckedBufferSize(final int checkedSize) {
        final Builder builder = builder().setByteArray(IOUtils.EMPTY_BYTE_ARRAY).setBufferSizeChecker(size -> checkedSize).setBufferSize(1);
        assertThrows(IllegalArgumentException.class, builder::get);
    }

    @Test
    void testBuilderReturnsNullSource() throws IOException {
        final Builder builder = new Builder() {
            @Override
            public InputStream getInputStream() {
                return null;
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder.get()) {
            assertSourceUnavailable(input);
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#close()}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_close() throws IOException {
        builder().setInputStream(isFile).get().close();

        try (InputStream in = new InputStream() {
            Object lock = new Object();

            @Override
            public void close() {
                synchronized (lock) {
                    lock.notifyAll();
                }
            }

            @Override
            public int read() {
                return 1;
            }

            @Override
            public int read(final byte[] buf, final int offset, final int length) {
                synchronized (lock) {
                    try {
                        lock.wait(3000);
                    } catch (final InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return 1;
            }
        }) {
            final UnsynchronizedBufferedInputStream bufin = builder().setInputStream(in).get();
            final Thread thread = new Thread(() -> {
                try {
                    Thread.sleep(1000);
                    bufin.close();
                } catch (final Exception e) {
                    // Ignored
                }
            }, "commons-io-UnsynchronizedBufferedInputStream-close");
            thread.start();
            assertThrows(IOException.class, () -> bufin.read(new byte[100], 0, 99), "Should throw IOException");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void testCloseClosesSourceOnce(final boolean failOnClose) throws IOException {
        final AtomicInteger closeCalls = new AtomicInteger();
        final IOException failure = new IOException("Close failed");
        final InputStream source = new ByteArrayInputStream(new byte[] { 1, 2 }) {
            @Override
            public void close() throws IOException {
                closeCalls.incrementAndGet();
                if (failOnClose) {
                    throw failure;
                }
                super.close();
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(2).get()) {
            input.mark(2);
            assertEquals(1, input.read());
            if (failOnClose) {
                assertSame(failure, assertThrows(IOException.class, input::close));
            } else {
                input.close();
            }
            assertEquals(1, closeCalls.get());
            assertSourceUnavailable(input);
            assertThrows(IOException.class, input::reset);
        }
        assertEquals(1, closeCalls.get());
    }

    /*
     * Tests {@link UnsynchronizedBufferedInputStream#Builder()}.
     */
    @Test
    void test_ConstructorLjava_io_InputStream() {
        assertThrows(NullPointerException.class, () -> builder().setInputStream(null).get());
    }

    /*
     * Tests {@link UnsynchronizedBufferedInputStream#Builder()}.
     */
    @Test
    void test_ConstructorLjava_io_InputStreamI() throws IOException {
        assertThrows(NullPointerException.class, () -> builder().setInputStream(null).setBufferSize(1).get());

        // Test for method UnsynchronizedBufferedInputStream(InputStream, int)

        // Create buffer with exact size of file
        is = builder().setInputStream(isFile).setBufferSize(DATA.length()).get();
        // Ensure buffer gets filled by evaluating one read
        is.read();
        // Close underlying FileInputStream, all but 1 buffered bytes should
        // still be available.
        isFile.close();
        // Read the remaining buffered characters, no IOException should
        // occur.
        is.skip(DATA.length() - 2);
        is.read();
        // is.read should now throw an exception because it will have to be filled.
        assertThrows(IOException.class, () -> is.read());

        assertThrows(NullPointerException.class, () -> builder().setInputStream(null).setBufferSize(100).get());
        assertThrows(NullPointerException.class, () -> builder().setInputStream(null));
    }

    @Test
    void testMarkAcrossBufferGrowth() throws IOException {
        final byte[] data = { 1, 2, 3, 4, 5 };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(new ByteArrayInputStream(data)).setBufferSize(2).get()) {
            input.mark(data.length);
            for (final byte value : data) {
                assertEquals(value, input.read());
            }
            input.reset();
            for (final byte value : data) {
                assertEquals(value, input.read());
            }
        }
    }

    @Test
    void testMarkAfterBulkReadFailure() throws IOException {
        final IOException failure = new IOException("Refill failed");
        try (UnsynchronizedBufferedInputStream input = createStreamWithRefillFailure(3, failure, new byte[] { 1, 2, 3, 4, 5 })) {
            assertEquals(1, input.read());
            input.mark(5);
            final byte[] bytes = new byte[2];
            assertEquals(2, input.read(bytes));
            assertArrayEquals(new byte[] { 2, 3 }, bytes);
            assertSame(failure, assertThrows(IOException.class, () -> input.read(bytes)));
            input.reset();
            assertArrayEquals(new byte[] { 2, 3, 4, 5 }, IOUtils.toByteArray(input));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2 })
    void testMarkAfterReadFailure(final int bufferSize) throws IOException {
        final InterruptedIOException failure = new InterruptedIOException("Refill interrupted");
        try (UnsynchronizedBufferedInputStream input = createStreamWithRefillFailure(bufferSize, failure, new byte[] { 1 })) {
            input.mark(4);
            assertEquals(1, input.read());
            assertSame(failure, assertThrows(InterruptedIOException.class, input::read));
            assertEquals(0, input.available());
            assertEquals(0, input.skip(1));
            input.reset();
            assertEquals(1, input.read());
            assertEquals(-1, input.read());
        }
    }

    @Test
    void testMarkAfterSkipFailure() throws IOException {
        final IOException failure = new IOException("Refill failed");
        final byte[] data = { 1, 2, 3, 4 };
        try (UnsynchronizedBufferedInputStream input = createStreamWithRefillFailure(2, failure, data)) {
            input.mark(4);
            assertEquals(2, input.skip(2));
            assertSame(failure, assertThrows(IOException.class, () -> input.skip(1)));
            assertEquals(1, input.skip(1));
            assertEquals(4, input.read());
            input.reset();
            assertArrayEquals(data, IOUtils.toByteArray(input));
        }
    }

    @ParameterizedTest
    @MethodSource("markGrowthCases")
    void testMarkBufferGrowthDuringBulkReads(final int bufferSize, final int chunkSize, final int prefixLength, final int markLimit) throws IOException {
        final String data = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
        final int markedLength = Math.min(markLimit, 2 * bufferSize + 1);
        for (final int destinationOffset : new int[] { 0, 2 }) {
            for (final int requestSize : new int[] { 1, bufferSize + 1 }) {
                final AtomicInteger readCalls = new AtomicInteger();
                final ByteArrayInputStream source = createSourceWithGrowthChecks(data, bufferSize, chunkSize, markLimit, readCalls);
                try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(bufferSize).get()) {
                    for (int i = 0; i < prefixLength; i++) {
                        assertEquals(data.charAt(i), input.read());
                    }
                    input.mark(markLimit);
                    final byte[] emptyRead = new byte[destinationOffset + 2];
                    Arrays.fill(emptyRead, (byte) -1);
                    final int callsBeforeEmptyRead = readCalls.get();
                    assertEquals(0, input.read(emptyRead, destinationOffset, 0));
                    assertEquals(callsBeforeEmptyRead, readCalls.get());
                    for (final byte value : emptyRead) {
                        assertEquals(-1, value);
                    }
                    int consumed = 0;
                    while (consumed < markedLength) {
                        final int request = Math.min(requestSize, markedLength - consumed);
                        final byte[] destination = new byte[destinationOffset + request + 2];
                        Arrays.fill(destination, (byte) -1);
                        final int count = input.read(destination, destinationOffset, request);
                        assertTrue(count > 0 && count <= request);
                        for (int i = 0; i < destination.length; i++) {
                            final int expected = i >= destinationOffset && i < destinationOffset + count
                                    ? data.charAt(prefixLength + consumed + i - destinationOffset) : -1;
                            assertEquals(expected, destination[i]);
                        }
                        consumed += count;
                    }
                    final int callsBeforeReset = readCalls.get();
                    input.reset();
                    final byte[] replay = new byte[markedLength];
                    assertEquals(markedLength, input.read(replay));
                    assertArrayEquals(data.substring(prefixLength, prefixLength + markedLength).getBytes(StandardCharsets.US_ASCII), replay);
                    assertEquals(callsBeforeReset, readCalls.get());
                    assertEquals(data.charAt(prefixLength + markedLength), input.read());
                }
            }
        }
    }

    @ParameterizedTest
    @MethodSource("markGrowthCases")
    void testMarkBufferGrowthDuringSkip(final int bufferSize, final int chunkSize, final int prefixLength, final int markLimit) throws IOException {
        final String data = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
        final int markedLength = Math.min(markLimit, 2 * bufferSize + 1);
        final AtomicInteger readCalls = new AtomicInteger();
        final ByteArrayInputStream source = createSourceWithGrowthChecks(data, bufferSize, chunkSize, markLimit, readCalls);
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(bufferSize).get()) {
            for (int i = 0; i < prefixLength; i++) {
                assertEquals(data.charAt(i), input.read());
            }
            input.mark(markLimit);
            final int callsBeforeEmptySkip = readCalls.get();
            assertEquals(0, input.skip(0));
            assertEquals(callsBeforeEmptySkip, readCalls.get());
            long skipped = 0;
            while (skipped < markedLength) {
                final long requested = markedLength - skipped;
                final long count = input.skip(requested);
                assertTrue(count > 0 && count <= requested);
                skipped += count;
            }
            assertEquals(markedLength, skipped);
            final int callsBeforeReset = readCalls.get();
            input.reset();
            for (int i = 0; i < markedLength; i++) {
                assertEquals(data.charAt(prefixLength + i), input.read());
            }
            assertEquals(callsBeforeReset, readCalls.get());
            assertEquals(data.charAt(prefixLength + markedLength), input.read());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "ab" })
    void testMarkDoesNotGrowBufferAtEnd(final String data) throws IOException {
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(new ByteArrayInputStream(data.getBytes(StandardCharsets.US_ASCII)))
                .setBufferSize(4).get()) {
            final byte[] buffer = input.getBuffer();
            input.mark(Integer.MAX_VALUE);
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < data.length(); i++) {
                    assertEquals(data.charAt(i), input.read());
                }
                assertEquals(-1, input.read());
                assertSame(buffer, input.getBuffer());
                input.reset();
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
        "1, 0, 9, 9",
        "2, 0, 9, 9",
        "4, 0, 9, 9",
        "1, 0, 2147483647, 16",
        "2, 1, 2147483647, 16",
        "4, 1, 9, 9"
    })
    void testMarkGrowsBufferOnlyWhenFull(final int chunkSize, final int prefixLength, final int markLimit, final int grownBufferSize) throws IOException {
        final String data = "0123456789";
        final AtomicInteger readCalls = new AtomicInteger();
        final ByteArrayInputStream source = new ByteArrayInputStream(data.getBytes(StandardCharsets.US_ASCII)) {
            @Override
            public int read(final byte[] buffer, final int offset, final int length) {
                readCalls.incrementAndGet();
                return super.read(buffer, offset, Math.min(chunkSize, length));
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(4).get()) {
            for (int i = 0; i < prefixLength; i++) {
                assertEquals(data.charAt(i), input.read());
            }
            input.mark(markLimit);
            final int[] expectedSizes = { 4, 4, 4, 4, 8, 8, 8, 8, grownBufferSize };
            for (int i = 0; i < expectedSizes.length; i++) {
                assertEquals(data.charAt(prefixLength + i), input.read());
                assertEquals(expectedSizes[i], input.getBuffer().length);
            }
            final int callsBeforeReset = readCalls.get();
            input.reset();
            for (int i = 0; i < expectedSizes.length; i++) {
                assertEquals(data.charAt(prefixLength + i), input.read());
            }
            assertEquals(callsBeforeReset, readCalls.get());
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#mark(int)}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_markI() throws IOException {
        final byte[] buf1 = new byte[100];
        final byte[] buf2 = new byte[100];
        is.skip(3000);
        is.mark(1000);
        is.read(buf1, 0, buf1.length);
        is.reset();
        is.read(buf2, 0, buf2.length);
        is.reset();
        assertTrue(new String(buf1, 0, buf1.length).equals(new String(buf2, 0, buf2.length)), "Failed to mark correct position");

        byte[] bytes = new byte[256];
        for (int i = 0; i < 256; i++) {
            bytes[i] = (byte) i;
        }
        InputStream in = builder().setInputStream(new ByteArrayInputStream(bytes)).setBufferSize(12).get();
        in.skip(6);
        in.mark(14);
        in.read(new byte[14], 0, 14);
        in.reset();
        assertTrue(in.read() == 6 && in.read() == 7, "Wrong bytes");

        in = builder().setInputStream(new ByteArrayInputStream(bytes)).setBufferSize(12).get();
        in.skip(6);
        in.mark(8);
        in.skip(7);
        in.reset();
        assertTrue(in.read() == 6 && in.read() == 7, "Wrong bytes 2");

        UnsynchronizedBufferedInputStream buf = builder().setInputStream(new ByteArrayInputStream(new byte[] { 0, 1, 2, 3, 4 })).setBufferSize(2).get();
        buf.mark(3);
        bytes = new byte[3];
        int result = buf.read(bytes);
        assertEquals(3, result);
        assertEquals(0, bytes[0], "Assert 0:");
        assertEquals(1, bytes[1], "Assert 1:");
        assertEquals(2, bytes[2], "Assert 2:");
        assertEquals(3, buf.read(), "Assert 3:");

        buf = builder().setInputStream(new ByteArrayInputStream(new byte[] { 0, 1, 2, 3, 4 })).setBufferSize(2).get();
        buf.mark(3);
        bytes = new byte[4];
        result = buf.read(bytes);
        assertEquals(4, result);
        assertEquals(0, bytes[0], "Assert 4:");
        assertEquals(1, bytes[1], "Assert 5:");
        assertEquals(2, bytes[2], "Assert 6:");
        assertEquals(3, bytes[3], "Assert 7:");
        assertEquals(4, buf.read(), "Assert 8:");
        assertEquals(-1, buf.read(), "Assert 9:");

        buf = builder().setInputStream(new ByteArrayInputStream(new byte[] { 0, 1, 2, 3, 4 })).setBufferSize(2).get();
        buf.mark(Integer.MAX_VALUE);
        buf.read();
        buf.close();
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#markSupported()}.
     */
    @Test
    void test_markSupported() {
        assertTrue(is.markSupported(), "markSupported returned incorrect value");
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#read()}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_read() throws IOException {
        final InputStreamReader isr = new InputStreamReader(is);
        final int c = isr.read();
        assertEquals(DATA.charAt(0), c, "read returned incorrect char");

        final byte[] bytes = new byte[256];
        for (int i = 0; i < 256; i++) {
            bytes[i] = (byte) i;
        }
        final InputStream in = builder().setInputStream(new ByteArrayInputStream(bytes)).setBufferSize(12).get();
        assertEquals(0, in.read(), "Wrong initial byte"); // Fill the buffer
        final byte[] buf = new byte[14];
        in.read(buf, 0, 14); // Read greater than the buffer
        assertTrue(new String(buf, 0, 14).equals(new String(bytes, 1, 14)), "Wrong block read data");
        assertEquals(15, in.read(), "Wrong bytes"); // Check next byte
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#read(byte[], int, int)}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_read$BII() throws IOException {
        final byte[] buf1 = new byte[100];
        is.skip(3000);
        is.mark(1000);
        is.read(buf1, 0, buf1.length);
        assertTrue(new String(buf1, 0, buf1.length).equals(DATA.substring(3000, 3100)), "Failed to read correct data");

        try (UnsynchronizedBufferedInputStream bufin = builder().setInputStream(new InputStream() {
            int size = 2;
            int pos;

            byte[] contents = new byte[size];

            @Override
            public int available() {
                return size - pos;
            }

            @Override
            public int read() throws IOException {
                if (pos >= size) {
                    throw new IOException("Read past end of data");
                }
                return contents[pos++];
            }

            @Override
            public int read(final byte[] buf, final int off, final int len) throws IOException {
                if (pos >= size) {
                    throw new IOException("Read past end of data");
                }
                int toRead = len;
                if (toRead > available()) {
                    toRead = available();
                }
                System.arraycopy(contents, pos, buf, off, toRead);
                pos += toRead;
                return toRead;
            }
        }).get()) {
            bufin.read();
            final int result = bufin.read(new byte[2], 0, 2);
            assertEquals(1, result, () -> "Incorrect result: " + result);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 2, 8 })
    void testReadBulkAtEndOfStream(final int bufferSize) throws IOException {
        // Overestimate availability so the stream tries to read again after a short read.
        final InputStream source = new ByteArrayInputStream(new byte[] { 1, 2 }) {
            @Override
            public int available() {
                return 1;
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(bufferSize).get()) {
            // A four-byte request bypasses the smaller buffer and uses the larger one.
            final byte[] dest = { -1, -1, -1, -1, -1, -1 };
            final byte[] expected = { -1, 1, 2, -1, -1, -1 };
            assertEquals(2, input.read(dest, 1, 4));
            assertArrayEquals(expected, dest);
            assertEquals(-1, input.read(dest, 1, 4));
            assertArrayEquals(expected, dest);
        }
    }

    @Test
    void testReadClosedDuringRefill() throws IOException {
        final AtomicReference<InputStream> wrapper = new AtomicReference<>();
        final InputStream source = new InputStream() {
            @Override
            public int read() throws IOException {
                wrapper.get().close();
                return 1;
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(1).get()) {
            wrapper.set(input);
            assertThrows(IOException.class, input::read);
            assertSourceUnavailable(input);
        }
    }

    @Test
    void testReadWhenSourceReturnsZero() throws IOException {
        final InputStream source = new ByteArrayInputStream(new byte[] { (byte) 0xFF }) {
            private boolean first = true;

            @Override
            public int read(final byte[] buffer, final int offset, final int length) {
                if (first) {
                    first = false;
                    return 0;
                }
                return super.read(buffer, offset, length);
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).get()) {
            assertEquals(-1, input.read());
            assertEquals(255, input.read());
            assertEquals(-1, input.read());
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#reset()}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_reset() throws IOException {
        final byte[] buf1 = new byte[10];
        final byte[] buf2 = new byte[10];
        is.mark(2000);
        is.read(buf1, 0, 10);
        is.reset();
        is.read(buf2, 0, 10);
        is.reset();
        assertTrue(new String(buf1, 0, buf1.length).equals(new String(buf2, 0, buf2.length)), "Reset failed");

        final UnsynchronizedBufferedInputStream bIn = builder().setInputStream(new ByteArrayInputStream("1234567890".getBytes())).get();
        bIn.mark(10);
        for (int i = 0; i < 11; i++) {
            bIn.read();
        }
        bIn.reset();
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#reset()}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_reset_scenario1() throws IOException {
        final byte[] input = "12345678900".getBytes();
        final UnsynchronizedBufferedInputStream bufin = builder().setInputStream(new ByteArrayInputStream(input)).get();
        bufin.read();
        bufin.mark(5);
        bufin.skip(5);
        bufin.reset();
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#reset()}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_reset_scenario2() throws IOException {
        final byte[] input = "12345678900".getBytes();
        final UnsynchronizedBufferedInputStream bufin = builder().setInputStream(new ByteArrayInputStream(input)).get();
        bufin.mark(5);
        bufin.skip(6);
        bufin.reset();
    }

    @Test
    void testSkipDelegatesAfterMarkInvalidation() throws IOException {
        final String data = "0123456789";
        final AtomicLong requestedSkip = new AtomicLong();
        final ByteArrayInputStream source = new ByteArrayInputStream(data.getBytes(StandardCharsets.US_ASCII)) {
            @Override
            public long skip(final long amount) {
                requestedSkip.set(amount);
                return super.skip(amount);
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(2).get()) {
            input.mark(1);
            assertEquals('0', input.read());
            assertEquals('1', input.read());
            assertEquals('2', input.read());
            assertEquals(7, input.skip(Long.MAX_VALUE));
            assertEquals(Long.MAX_VALUE - 1, requestedSkip.get());
            assertThrows(IOException.class, input::reset);
            assertEquals(-1, input.read());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = { 5, Long.MAX_VALUE })
    void testSkipDelegatesWithoutMark(final long amount) throws IOException {
        final String data = "0123456789";
        final AtomicInteger skipCalls = new AtomicInteger();
        final AtomicLong requestedSkip = new AtomicLong();
        final ByteArrayInputStream source = new ByteArrayInputStream(data.getBytes(StandardCharsets.US_ASCII)) {
            @Override
            public long skip(final long request) {
                skipCalls.incrementAndGet();
                requestedSkip.set(request);
                return super.skip(request);
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(4).get()) {
            final long expected = Math.min(amount, data.length());
            assertEquals(expected, input.skip(amount));
            assertEquals(1, skipCalls.get());
            assertEquals(amount, requestedSkip.get());
            assertEquals(expected == data.length() ? -1 : data.charAt((int) expected), input.read());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = { 5, Long.MAX_VALUE })
    void testSkipPreservesMarkWithShortSourceSkip(final long amount) throws IOException {
        final String data = "01234567";
        final AtomicInteger skipCalls = new AtomicInteger();
        final ByteArrayInputStream source = new ByteArrayInputStream(data.getBytes(StandardCharsets.US_ASCII)) {
            @Override
            public long skip(final long request) {
                skipCalls.incrementAndGet();
                return super.skip(Math.min(2, request));
            }
        };
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(source).setBufferSize(4).get()) {
            input.mark(4);
            final long skipped = input.skip(amount);
            assertTrue(skipped > 0 && skipped <= 4);
            assertEquals(data.length() - skipped, input.available());
            assertEquals(0, skipCalls.get());
            input.reset();
            for (int i = 0; i < skipped; i++) {
                assertEquals(data.charAt(i), input.read());
            }
            assertEquals(data.charAt((int) skipped), input.read());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "4, 3, 0, 4, 5",
        "4, 3, 0, 3, 4",
        "2, 3, 1, 4, 5",
        "2, 3, 1, 2, 3",
        "1, 3, 0, 4, 9223372036854775807",
        "3, 7, 1, 8, 9",
        "8, 7, 2, 8, 9223372036854775807",
        "4, 0, 0, 4, 5",
        "4, 4, 4, 4, 5"
    })
    void testSkipRequestExceedingMarkLimit(final int bufferSize, final int sourceLength, final int prefixLength, final int markLimit, final long amount)
            throws IOException {
        final byte[] data = "0123456789".substring(0, sourceLength).getBytes(StandardCharsets.US_ASCII);
        try (UnsynchronizedBufferedInputStream input = builder().setInputStream(new ByteArrayInputStream(data)).setBufferSize(bufferSize).get()) {
            for (int i = 0; i < prefixLength; i++) {
                assertEquals(data[i], input.read());
            }
            input.mark(markLimit);
            final long skipped = input.skip(amount);
            assertTrue(skipped >= 0 && skipped <= sourceLength - prefixLength);
            assertEquals(sourceLength - prefixLength - skipped, input.available());
            if (prefixLength < sourceLength) {
                assertTrue(skipped > 0);
            }
            input.reset();
            for (int i = 0; i < skipped; i++) {
                assertEquals(data[prefixLength + i], input.read());
            }
            input.reset();
            assertArrayEquals(Arrays.copyOfRange(data, prefixLength, data.length), IOUtils.toByteArray(input));
            input.reset();
            for (int i = prefixLength; i < data.length; i++) {
                assertEquals(data[i], input.read());
            }
            assertEquals(-1, input.read());
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#skip(long)}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_skip_NullInputStream() throws IOException {
        assertThrows(NullPointerException.class, () -> builder().setInputStream(null).setBufferSize(5).get());
    }

    /**
     * Tests {@link UnsynchronizedBufferedInputStream#skip(long)}.
     *
     * @throws IOException Thrown on test failure.
     */
    @Test
    void test_skipJ() throws IOException {
        final byte[] buf1 = new byte[10];
        is.mark(2000);
        is.skip(1000);
        is.read(buf1, 0, buf1.length);
        is.reset();
        assertTrue(new String(buf1, 0, buf1.length).equals(DATA.substring(1000, 1010)), "Failed to skip to correct position");
    }
}
