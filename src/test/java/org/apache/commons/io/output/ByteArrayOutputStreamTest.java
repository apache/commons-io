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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.function.IOFunction;
import org.apache.commons.io.input.BrokenInputStream;
import org.apache.commons.io.input.ClosedInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests the alternative {@link ByteArrayOutputStream} implementations.
 */
class ByteArrayOutputStreamTest {

    private interface BAOSFactory<T extends AbstractByteArrayOutputStream<T>> {

        T newInstance();

        T newInstance(int size);
    }

    private static final class ByteArrayOutputStreamFactory implements BAOSFactory<ByteArrayOutputStream> {

        @Override
        public ByteArrayOutputStream newInstance() {
            return new ByteArrayOutputStream();
        }

        @Override
        public ByteArrayOutputStream newInstance(final int size) {
            return new ByteArrayOutputStream(size);
        }
    }

    /**
     * Checks that the stream holds its own monitor when delegating to the buffer implementation.
     */
    private static final class LockCheckingByteArrayOutputStream extends ByteArrayOutputStream {

        private int arrayWriteCount;

        @Override
        protected void needNewBuffer(final int newCount) {
            assertTrue(Thread.holdsLock(this));
            super.needNewBuffer(newCount);
        }

        @Override
        protected void resetImpl() {
            assertTrue(Thread.holdsLock(this));
            super.resetImpl();
        }

        @Override
        protected byte[] toByteArrayImpl() {
            assertTrue(Thread.holdsLock(this));
            return super.toByteArrayImpl();
        }

        @Override
        protected <S extends InputStream> InputStream toInputStream(final InputStreamConstructor<S> isConstructor) {
            assertTrue(Thread.holdsLock(this));
            return super.toInputStream(isConstructor);
        }

        @Override
        protected void writeImpl(final byte[] b, final int off, final int len) {
            assertTrue(Thread.holdsLock(this));
            arrayWriteCount++;
            super.writeImpl(b, off, len);
        }

        @Override
        protected int writeImpl(final InputStream in) throws IOException {
            assertTrue(Thread.holdsLock(this));
            return super.writeImpl(in);
        }

        @Override
        protected void writeImpl(final int b) {
            assertTrue(Thread.holdsLock(this));
            super.writeImpl(b);
        }

        @Override
        protected void writeToImpl(final OutputStream out) throws IOException {
            assertTrue(Thread.holdsLock(this));
            super.writeToImpl(out);
        }
    }

    /**
     * Records the first read buffer size and whether the caller closed the stream.
     */
    private static final class TrackingInputStream extends ByteArrayInputStream {

        private boolean closed;
        private int initialBufferSize;

        private TrackingInputStream(final byte[] data) {
            super(data);
        }

        @Override
        public void close() throws IOException {
            closed = true;
            super.close();
        }

        @Override
        public int read(final byte[] b, final int off, final int len) {
            if (initialBufferSize == 0) {
                initialBufferSize = b.length;
            }
            return super.read(b, off, len);
        }
    }

    private static final class UnsynchronizedByteArrayOutputStreamFactory implements BAOSFactory<UnsynchronizedByteArrayOutputStream> {

        @Override
        public UnsynchronizedByteArrayOutputStream newInstance() {
            return new UnsynchronizedByteArrayOutputStream();
        }

        @Override
        public UnsynchronizedByteArrayOutputStream newInstance(final int size) {
            return new UnsynchronizedByteArrayOutputStream(size);
        }
    }

    private static final byte[] ASCII_DATA;
    static {
        ASCII_DATA = new byte[64];
        for (byte i = 0; i < ASCII_DATA.length; i++) {
            ASCII_DATA[i] = (byte) (char) ('0' + i);
        }
    }

    private static void assertBufferedInputStream(final int expectedSize, final IOFunction<InputStream, InputStream> factory) throws IOException {
        try (TrackingInputStream input = new TrackingInputStream(ASCII_DATA)) {
            try (InputStream buffered = factory.apply(input)) {
                assertEquals(expectedSize, input.initialBufferSize);
                assertEquals(0, input.available());
                assertArrayEquals(ASCII_DATA, IOUtils.toByteArray(buffered));
            }
            assertFalse(input.closed);
        }
    }

    private static void assertInitialBufferSize(final int expected, final AbstractByteArrayOutputStream<?> output) throws IOException {
        output.write(42);
        try (InputStream input = output.toInputStream((buffer, offset, length) -> {
            assertEquals(expected, buffer.length);
            return new ByteArrayInputStream(buffer, offset, length);
        })) {
            assertEquals(42, input.read());
        }
    }

    private static Stream<Arguments> baosFactories() {
        return Stream.of(Arguments.of(ByteArrayOutputStream.class.getSimpleName(), new ByteArrayOutputStreamFactory()),
                Arguments.of(UnsynchronizedByteArrayOutputStream.class.getSimpleName(), new UnsynchronizedByteArrayOutputStreamFactory()));
    }

    private static boolean byteCmp(final byte[] src, final byte[] cmp) {
        for (int i = 0; i < cmp.length; i++) {
            if (src[i] != cmp[i]) {
                return false;
            }
        }
        return true;
    }

    private static Stream<Arguments> toBufferedInputStreamFunctionFactories() {
        final IOFunction<InputStream, InputStream> syncBaosToBufferedInputStream = ByteArrayOutputStream::toBufferedInputStream;
        final IOFunction<InputStream, InputStream> syncBaosToBufferedInputStreamWithSize = is -> ByteArrayOutputStream.toBufferedInputStream(is, 1024);
        final IOFunction<InputStream, InputStream> syncBaosToBufferedInputStreamWith0Size = is -> ByteArrayOutputStream.toBufferedInputStream(is, 0);
        final IOFunction<InputStream, InputStream> unSyncBaosToBufferedInputStream = UnsynchronizedByteArrayOutputStream::toBufferedInputStream;
        final IOFunction<InputStream, InputStream> unSyncBaosToBufferedInputStreamWithSize = is -> UnsynchronizedByteArrayOutputStream.toBufferedInputStream(is,
                1024);
        final IOFunction<InputStream, InputStream> unSyncBaosToBufferedInputStreamWith0Size = is -> UnsynchronizedByteArrayOutputStream
                .toBufferedInputStream(is, 0);
        return Stream.of(Arguments.of("ByteArrayOutputStream.toBufferedInputStream(InputStream)", syncBaosToBufferedInputStream),
                Arguments.of("ByteArrayOutputStream.toBufferedInputStream(InputStream, int)", syncBaosToBufferedInputStreamWithSize),
                Arguments.of("ByteArrayOutputStream.toBufferedInputStream(InputStream, 0)", syncBaosToBufferedInputStreamWith0Size),
                Arguments.of("UnsynchronizedByteArrayOutputStream.toBufferedInputStream(InputStream)", unSyncBaosToBufferedInputStream),
                Arguments.of("UnsynchronizedByteArrayOutputStream.toBufferedInputStream(InputStream, int)", unSyncBaosToBufferedInputStreamWithSize),
                Arguments.of("UnsynchronizedByteArrayOutputStream.toBufferedInputStream(InputStream, 0)", unSyncBaosToBufferedInputStreamWith0Size));
    }

    private void checkByteArrays(final byte[] expected, final byte[] actual) {
        if (expected.length != actual.length) {
            fail("Resulting byte arrays are not equally long");
        }
        if (!byteCmp(expected, actual)) {
            fail("Resulting byte arrays are not equal");
        }
    }

    private void checkStreams(final AbstractByteArrayOutputStream<?> actual, final java.io.ByteArrayOutputStream expected) {
        assertEquals(expected.size(), actual.size(), "Sizes are not equal");
        final byte[] buf = actual.toByteArray();
        final byte[] refbuf = expected.toByteArray();
        checkByteArrays(buf, refbuf);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testCloseNoOp(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        final AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(1);
        baout.write(1);
        baout.close();
        baout.write(2);
        assertArrayEquals(new byte[] { 1, 2 }, baout.toByteArray());
        baout.reset();
        baout.write(3);
        assertArrayEquals(new byte[] { 3 }, baout.toByteArray());
    }

    @Test
    void testDefaultInitialBufferSize() throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
                ByteArrayOutputStream zero = new ByteArrayOutputStream(0)) {
            assertInitialBufferSize(AbstractByteArrayOutputStream.DEFAULT_SIZE, output);
            assertInitialBufferSize(AbstractByteArrayOutputStream.DEFAULT_SIZE, zero);
        }
    }

    @Test
    void testInitialBufferSize() throws IOException {
        final int size = 7;
        try (ByteArrayOutputStream sync = new ByteArrayOutputStream(size);
                UnsynchronizedByteArrayOutputStream unsync = UnsynchronizedByteArrayOutputStream.builder().setBufferSize(size).get()) {
            assertInitialBufferSize(size, sync);
            assertInitialBufferSize(size, unsync);
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testInvalidParameterizedConstruction(final String baosName, final BAOSFactory<?> baosFactory) {
        assertThrows(IllegalArgumentException.class, () -> baosFactory.newInstance(-1));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testInvalidWriteLenUnder(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            assertThrows(IndexOutOfBoundsException.class, () -> baout.write(new byte[1], 0, -1));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testInvalidWriteOffsetAndLenOver(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            assertThrows(IndexOutOfBoundsException.class, () -> baout.write(new byte[1], 0, 2));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testInvalidWriteOffsetAndLenUnder(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            assertThrows(IndexOutOfBoundsException.class, () -> baout.write(new byte[1], 1, -2));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testInvalidWriteOffsetOver(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            assertThrows(IndexOutOfBoundsException.class, () -> baout.write(IOUtils.EMPTY_BYTE_ARRAY, 1, 0));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testInvalidWriteOffsetUnder(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            assertThrows(IndexOutOfBoundsException.class, () -> baout.write(IOUtils.EMPTY_BYTE_ARRAY, -1, 0));
        }
    }

    @Test
    void testSynchronizedOperations() throws IOException {
        try (ByteArrayOutputStream output = new LockCheckingByteArrayOutputStream();
                ByteArrayInputStream input = new ByteArrayInputStream(new byte[] { 3 })) {
            output.write(1);
            output.write(new byte[] { 2 });
            assertEquals(1, output.write(input));
            final byte[] expected = { 1, 2, 3 };
            assertArrayEquals(expected, output.toByteArray());
            try (InputStream snapshot = output.toInputStream()) {
                assertArrayEquals(expected, IOUtils.toByteArray(snapshot));
            }
            final java.io.ByteArrayOutputStream copy = new java.io.ByteArrayOutputStream();
            output.writeTo(copy);
            assertArrayEquals(expected, copy.toByteArray());
            output.reset();
            assertEquals(0, output.size());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("toBufferedInputStreamFunctionFactories")
    void testToBufferedInputStream(final String baosName, final IOFunction<InputStream, InputStream> toBufferedInputStreamFunction) throws IOException {
        final byte[] data = { (byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE };
        try (ByteArrayInputStream bain = new ByteArrayInputStream(data)) {
            assertEquals(data.length, bain.available());
            try (InputStream buffered = toBufferedInputStreamFunction.apply(bain)) {
                assertEquals(data.length, buffered.available());
                assertArrayEquals(data, IOUtils.toByteArray(buffered));
            }
        }
    }

    @Test
    void testToBufferedInputStreamBufferSizeAndOwnership() throws IOException {
        assertBufferedInputStream(AbstractByteArrayOutputStream.DEFAULT_SIZE, ByteArrayOutputStream::toBufferedInputStream);
        assertBufferedInputStream(AbstractByteArrayOutputStream.DEFAULT_SIZE, input -> ByteArrayOutputStream.toBufferedInputStream(input, 0));
        assertBufferedInputStream(3, input -> ByteArrayOutputStream.toBufferedInputStream(input, 3));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("toBufferedInputStreamFunctionFactories")
    void testToBufferedInputStreamEmpty(final String baosName, final IOFunction<InputStream, InputStream> toBufferedInputStreamFunction) throws IOException {
        try (ByteArrayInputStream bain = new ByteArrayInputStream(IOUtils.EMPTY_BYTE_ARRAY)) {
            assertEquals(0, bain.available());
            try (InputStream buffered = toBufferedInputStreamFunction.apply(bain)) {
                assertEquals(0, buffered.available());
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("toBufferedInputStreamFunctionFactories")
    void testToBufferedInputStreamEmptyFile(final String baosName, final IOFunction<InputStream, InputStream> toBufferedInputStreamFunction,
            final @TempDir Path temporaryFolder) throws IOException {
        final Path emptyFile = Files.createTempFile(temporaryFolder, getClass().getSimpleName(), "-empty.txt");
        try (InputStream is = Files.newInputStream(emptyFile)) {
            assertEquals(0, is.available());
            try (InputStream buffered = toBufferedInputStreamFunction.apply(is)) {
                assertEquals(0, buffered.available());
                assertArrayEquals(IOUtils.EMPTY_BYTE_ARRAY, IOUtils.toByteArray(buffered));
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("toBufferedInputStreamFunctionFactories")
    void testToBufferedInputStreamFailure(final String baosName, final IOFunction<InputStream, InputStream> toBufferedInputStreamFunction) {
        final IOException failure = new IOException("read");
        assertSame(failure, assertThrows(IOException.class, () -> toBufferedInputStreamFunction.apply(new BrokenInputStream(() -> failure))));
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, Integer.MIN_VALUE })
    void testToBufferedInputStreamRejectsNegativeSizeBeforeReading(final int size) {
        assertThrows(IllegalArgumentException.class, () -> ByteArrayOutputStream.toBufferedInputStream(BrokenInputStream.INSTANCE, size));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testToByteArrayReturnsCopyWhenBufferIsFull(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        final byte[] data = { 1, 2 };
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(data.length)) {
            baout.write(data);
            final byte[] copy = baout.toByteArray();
            assertArrayEquals(data, copy);
            copy[0] = 3;
            assertArrayEquals(data, baout.toByteArray());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testToInputStream(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(); java.io.ByteArrayOutputStream ref = new java.io.ByteArrayOutputStream()) {
            // Write 8224 bytes
            writeByteArrayIndex(baout, ref, 32);
            for (int i = 0; i < 128; i++) {
                writeByteArrayIndex(baout, ref, 64);
            }
            // Get data before more writes
            try (InputStream in = baout.toInputStream()) {
                byte[] refData = ref.toByteArray();
                // Write some more data
                writeByteArrayIndex(baout, ref, new int[] { 2, 4, 8, 16 });
                // Check original data
                byte[] baoutData = IOUtils.toByteArray(in);
                assertEquals(8224, baoutData.length);
                checkByteArrays(refData, baoutData);
                // Check all data written
                try (InputStream in2 = baout.toInputStream()) {
                    baoutData = IOUtils.toByteArray(in2);
                }
                refData = ref.toByteArray();
                assertEquals(8254, baoutData.length);
                checkByteArrays(refData, baoutData);
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testToInputStreamEmpty(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance();
                // Get data before more writes
                InputStream in = baout.toInputStream()) {
            assertEquals(0, in.available());
            assertInstanceOf(ClosedInputStream.class, in);
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testToInputStreamWithReset(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        // Make sure reset() do not destroy InputStream returned from toInputStream()
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(); java.io.ByteArrayOutputStream ref = new java.io.ByteArrayOutputStream()) {
            // Write 8224 bytes
            writeByteArrayIndex(baout, ref, 32);
            for (int i = 0; i < 128; i++) {
                writeByteArrayIndex(baout, ref, 64);
            }
            // Get data before reset
            try (InputStream in = baout.toInputStream()) {
                byte[] refData = ref.toByteArray();
                // Reset and write some new data
                baout.reset();
                ref.reset();
                writeByteArrayIndex(baout, ref, new int[] { 2, 4, 8, 16 });
                // Check original data
                byte[] baoutData = IOUtils.toByteArray(in);
                assertEquals(8224, baoutData.length);
                checkByteArrays(refData, baoutData);
                // Check new data written after reset
                try (InputStream in2 = baout.toInputStream()) {
                    baoutData = IOUtils.toByteArray(in2);
                }
                refData = ref.toByteArray();
                assertEquals(30, baoutData.length);
                checkByteArrays(refData, baoutData);
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testToStringUnsupportedEncoding(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            baout.write(1);
            assertThrows(UnsupportedEncodingException.class, () -> baout.toString("unsupported-encoding"));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteByte(final String baosName, final BAOSFactory<?> baosFactory) throws Exception {
        int written;
        // The ByteArrayOutputStream is initialized with 32 bytes to match
        // the original more closely for this test.
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(32); java.io.ByteArrayOutputStream ref = new java.io.ByteArrayOutputStream()) {
            // First three writes
            written = writeByte(baout, ref, new int[] { 4, 10, 22 });
            assertEquals(36, written);
            checkStreams(baout, ref);
            // Another two writes to see if there are any bad effects after toByteArray()
            written = writeByte(baout, ref, new int[] { 20, 12 });
            assertEquals(32, written);
            checkStreams(baout, ref);
            // Now reset the streams
            baout.reset();
            ref.reset();
            // Test again to see if reset() had any bad effects
            written = writeByte(baout, ref, new int[] { 5, 47, 33, 60, 1, 0, 8 });
            assertEquals(155, written);
            checkStreams(baout, ref);
            // Test the readFrom(InputStream) method
            baout.reset();
            written = baout.write(new ByteArrayInputStream(ref.toByteArray()));
            assertEquals(155, written);
            checkStreams(baout, ref);
            // Write the commons Byte[]OutputStream to a java.io.Byte[]OutputStream
            // and vice-versa to test the writeTo() method.
            try (AbstractByteArrayOutputStream<?> baout1 = baosFactory.newInstance(32)) {
                ref.writeTo(baout1);
                final java.io.ByteArrayOutputStream ref1 = new java.io.ByteArrayOutputStream();
                baout.writeTo(ref1);
                checkStreams(baout1, ref1);
                // Testing toString(String)
                final String baoutString = baout.toString("ASCII");
                final String refString = ref.toString("ASCII");
                assertEquals(refString, baoutString, "ASCII decoded String must be equal");
                // Make sure that empty ByteArrayOutputStreams really don't create garbage
                // on toByteArray()
                try (AbstractByteArrayOutputStream<?> baos1 = baosFactory.newInstance(); AbstractByteArrayOutputStream<?> baos2 = baosFactory.newInstance()) {
                    assertSame(baos1.toByteArray(), baos2.toByteArray());
                }
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteByteArray(final String baosName, final BAOSFactory<?> baosFactory) throws Exception {
        int written;
        // The ByteArrayOutputStream is initialized with 32 bytes to match
        // the original more closely for this test.
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(32); java.io.ByteArrayOutputStream ref = new java.io.ByteArrayOutputStream()) {
            // First three writes
            written = writeByteArray(baout, ref, new int[] { 4, 10, 22 });
            assertEquals(36, written);
            checkStreams(baout, ref);
            // Another two writes to see if there are any bad effects after toByteArray()
            written = writeByteArray(baout, ref, new int[] { 20, 12 });
            assertEquals(32, written);
            checkStreams(baout, ref);
            // Now reset the streams
            baout.reset();
            ref.reset();
            // Test again to see if reset() had any bad effects
            written = writeByteArray(baout, ref, new int[] { 5, 47, 33, 60, 1, 0, 8 });
            assertEquals(155, written);
            checkStreams(baout, ref);
            // Test the readFrom(InputStream) method
            baout.reset();
            written = baout.write(new ByteArrayInputStream(ref.toByteArray()));
            assertEquals(155, written);
            checkStreams(baout, ref);
            // Write the commons Byte[]OutputStream to a java.io.Byte[]OutputStream
            // and vice-versa to test the writeTo() method.
            try (AbstractByteArrayOutputStream<?> baout1 = baosFactory.newInstance(32)) {
                ref.writeTo(baout1);
                final java.io.ByteArrayOutputStream ref1 = new java.io.ByteArrayOutputStream();
                baout.writeTo(ref1);
                checkStreams(baout1, ref1);
                // Testing toString(String)
                final String baoutString = baout.toString("ASCII");
                final String refString = ref.toString("ASCII");
                assertEquals(refString, baoutString, "ASCII decoded String must be equal");
                // Make sure that empty ByteArrayOutputStreams really don't create garbage
                // on toByteArray()
                try (AbstractByteArrayOutputStream<?> baos1 = baosFactory.newInstance(); AbstractByteArrayOutputStream<?> baos2 = baosFactory.newInstance()) {
                    assertSame(baos1.toByteArray(), baos2.toByteArray());
                }
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteByteArrayIndex(final String baosName, final BAOSFactory<?> baosFactory) throws Exception {
        int written;
        // The ByteArrayOutputStream is initialized with 32 bytes to match
        // the original more closely for this test.
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(32); java.io.ByteArrayOutputStream ref = new java.io.ByteArrayOutputStream()) {
            // First three writes
            written = writeByteArrayIndex(baout, ref, new int[] { 4, 10, 22 });
            assertEquals(36, written);
            checkStreams(baout, ref);
            // Another two writes to see if there are any bad effects after toByteArray()
            written = writeByteArrayIndex(baout, ref, new int[] { 20, 12 });
            assertEquals(32, written);
            checkStreams(baout, ref);
            // Now reset the streams
            baout.reset();
            ref.reset();
            // Test again to see if reset() had any bad effects
            written = writeByteArrayIndex(baout, ref, new int[] { 5, 47, 33, 60, 1, 0, 8 });
            assertEquals(155, written);
            checkStreams(baout, ref);
            // Test the readFrom(InputStream) method
            baout.reset();
            written = baout.write(new ByteArrayInputStream(ref.toByteArray()));
            assertEquals(155, written);
            checkStreams(baout, ref);
            // Write the commons Byte[]OutputStream to a java.io.Byte[]OutputStream
            // and vice-versa to test the writeTo() method.
            try (AbstractByteArrayOutputStream<?> baout1 = baosFactory.newInstance(32)) {
                ref.writeTo(baout1);
                final java.io.ByteArrayOutputStream ref1 = new java.io.ByteArrayOutputStream();
                baout.writeTo(ref1);
                checkStreams(baout1, ref1);
                // Testing toString(String)
                final String baoutString = baout.toString("ASCII");
                final String refString = ref.toString("ASCII");
                assertEquals(refString, baoutString, "ASCII decoded String must be equal");
                // Make sure that empty ByteArrayOutputStreams really don't create garbage
                // on toByteArray()
                try (AbstractByteArrayOutputStream<?> baos1 = baosFactory.newInstance(); AbstractByteArrayOutputStream<?> baos2 = baosFactory.newInstance()) {
                    assertSame(baos1.toByteArray(), baos2.toByteArray());
                }
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteByteArrayWithOffset(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(2)) {
            baout.write(1);
            baout.write(new byte[] { 9, 8, 2, 3, 4, 7 }, 2, 3);
            assertEquals(4, baout.size());
            assertArrayEquals(new byte[] { 1, 2, 3, 4 }, baout.toByteArray());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteCharSequenceMultibyte(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        final String text = "A\u20ACB";
        final Charset charset = StandardCharsets.UTF_16LE;
        // Split the two bytes of the euro sign across buffers.
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(3)) {
            assertSame(baout, baout.write(new StringBuilder(text), charset));
            assertArrayEquals(text.getBytes(charset), baout.toByteArray());
            assertEquals(text, baout.toString(charset));
            assertEquals(text, baout.toString(charset.name()));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteCharSequenceNullCharset(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        final String text = "caf\u00E9";
        final Charset charset = Charset.defaultCharset();
        final byte[] expected = text.getBytes(charset);
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            assertSame(baout, baout.write(text, null));
            assertArrayEquals(expected, baout.toByteArray());
            assertEquals(new String(expected, charset), String.valueOf(baout));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteInputStreamAppend(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(2);
                ByteArrayInputStream input = new ByteArrayInputStream(new byte[] { 2, 3, 4 })) {
            baout.write(1);
            assertEquals(3, baout.write(input));
            assertEquals(0, baout.write(input));
            assertEquals(4, baout.size());
            assertArrayEquals(new byte[] { 1, 2, 3, 4 }, baout.toByteArray());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteInputStreamFailure(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        final IOException failure = new IOException("read");
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(2);
                InputStream input = new InputStream() {
                    private boolean first = true;

                    @Override
                    public int read() throws IOException {
                        if (first) {
                            first = false;
                            return 2;
                        }
                        throw failure;
                    }
                }) {
            baout.write(1);
            assertSame(failure, assertThrows(IOException.class, () -> baout.write(input)));
            assertArrayEquals(new byte[] { 1, 2 }, baout.toByteArray());
            baout.write(3);
            assertArrayEquals(new byte[] { 1, 2, 3 }, baout.toByteArray());
        }
    }

    @Test
    void testWriteNullByteArray() throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            assertThrows(NullPointerException.class, () -> output.write((byte[]) null));
            assertThrows(NullPointerException.class, () -> output.write(null, 0, 1));
            assertThrows(NullPointerException.class, () -> output.write(null, 0, 0));
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteRepeat(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        // Write a byte 0 times - no bytes should be written
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            baout.writeRepeat('A', 0);
            assertEquals(0, baout.size());
            assertArrayEquals(IOUtils.EMPTY_BYTE_ARRAY, baout.toByteArray());
        }
        // Write a single byte 1 time
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            baout.writeRepeat('X', 1);
            assertEquals(1, baout.size());
            assertArrayEquals(new byte[] { 'X' }, baout.toByteArray());
        }
        // Write a byte multiple times and verify the content
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            final int repeatCount = 10;
            baout.writeRepeat('Z', repeatCount);
            assertEquals(repeatCount, baout.size());
            final byte[] expected = new byte[repeatCount];
            Arrays.fill(expected, (byte) 'Z');
            assertArrayEquals(expected, baout.toByteArray());
        }
        // Verify that writeRepeat returns 'this' (fluent API)
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            assertSame(baout, baout.writeRepeat('A', 3));
        }
        // Write across buffer boundaries (DEFAULT_SIZE is 1024)
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(4)) {
            final int repeatCount = 100;
            baout.writeRepeat((byte) 0xFF, repeatCount);
            assertEquals(repeatCount, baout.size());
            final byte[] expected = new byte[repeatCount];
            Arrays.fill(expected, (byte) 0xFF);
            assertArrayEquals(expected, baout.toByteArray());
        }
        // Combine writeRepeat with other writes
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            baout.writeRepeat('A', 3);
            baout.writeRepeat('B', 2);
            assertEquals(5, baout.size());
            assertArrayEquals(new byte[] { 'A', 'A', 'A', 'B', 'B' }, baout.toByteArray());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteRepeatNegativeCount(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            baout.write('A');
            assertSame(baout, baout.writeRepeat('B', -1));
            assertArrayEquals(new byte[] { 'A' }, baout.toByteArray());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteStringCharset(final String baosName, final BAOSFactory<?> baosFactory) throws Exception {
        int written;
        // The ByteArrayOutputStream is initialized with 32 bytes to match
        // the original more closely for this test.
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(32); java.io.ByteArrayOutputStream ref = new java.io.ByteArrayOutputStream()) {
            // First three writes
            written = writeStringCharset(baout, ref, new int[] { 4, 10, 22 });
            assertEquals(36, written);
            checkStreams(baout, ref);
            // Another two writes to see if there are any bad effects after toByteArray()
            written = writeStringCharset(baout, ref, new int[] { 20, 12 });
            assertEquals(32, written);
            checkStreams(baout, ref);
            // Now reset the streams
            baout.reset();
            ref.reset();
            // Test again to see if reset() had any bad effects
            written = writeStringCharset(baout, ref, new int[] { 5, 47, 33, 60, 1, 0, 8 });
            assertEquals(155, written);
            checkStreams(baout, ref);
            // Test the readFrom(InputStream) method
            baout.reset();
            written = baout.write(new ByteArrayInputStream(ref.toByteArray()));
            assertEquals(155, written);
            checkStreams(baout, ref);
            // Write the commons Byte[]OutputStream to a java.io.Byte[]OutputStream
            // and vice-versa to test the writeTo() method.
            try (AbstractByteArrayOutputStream<?> baout1 = baosFactory.newInstance(32)) {
                ref.writeTo(baout1);
                final java.io.ByteArrayOutputStream ref1 = new java.io.ByteArrayOutputStream();
                baout.writeTo(ref1);
                checkStreams(baout1, ref1);
                // Testing toString(String)
                final String baoutString = baout.toString("ASCII");
                final String refString = ref.toString("ASCII");
                assertEquals(refString, baoutString, "ASCII decoded String must be equal");
                // Make sure that empty ByteArrayOutputStreams really don't create garbage
                // on toByteArray()
                try (AbstractByteArrayOutputStream<?> baos1 = baosFactory.newInstance(); AbstractByteArrayOutputStream<?> baos2 = baosFactory.newInstance()) {
                    assertSame(baos1.toByteArray(), baos2.toByteArray());
                }
            }
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteToFailure(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        final IOException failure = new IOException("write");
        final byte[] data = { 1, 2, 3 };
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(2)) {
            baout.write(data);
            assertSame(failure, assertThrows(IOException.class, () -> baout.writeTo(new BrokenOutputStream(method -> failure))));
            assertArrayEquals(data, baout.toByteArray());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteToSelf(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(1)) {
            // Fill both buffers so copying the first one allocates a third.
            baout.write(1);
            baout.write(2);
            baout.write(3);
            baout.writeTo(baout);
            assertArrayEquals(new byte[] { 1, 2, 3, 1, 2, 3 }, baout.toByteArray());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteToSelfThroughProxy(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance(2);
                ProxyOutputStream proxy = new ProxyOutputStream(baout)) {
            // Leave one byte free in the second buffer so the first write spans two buffers.
            baout.write(new byte[] { 1, 2, 3 });
            baout.write(new byte[] { 4, 5 });
            baout.writeTo(proxy);
            assertArrayEquals(new byte[] { 1, 2, 3, 4, 5, 1, 2, 3, 4, 5 }, baout.toByteArray());
        }
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("baosFactories")
    void testWriteZero(final String baosName, final BAOSFactory<?> baosFactory) throws IOException {
        try (AbstractByteArrayOutputStream<?> baout = baosFactory.newInstance()) {
            baout.write(IOUtils.EMPTY_BYTE_ARRAY, 0, 0);
            assertEquals(0, baout.size());
            assertArrayEquals(IOUtils.EMPTY_BYTE_ARRAY, baout.toByteArray());
            final byte[] data = { 1, 2, 3 };
            baout.write(data);
            baout.write(data, data.length, 0);
            assertEquals(data.length, baout.size());
            assertArrayEquals(data, baout.toByteArray());
        }
    }

    @Test
    void testWriteZeroSkipsWriteImpl() throws IOException {
        try (LockCheckingByteArrayOutputStream output = new LockCheckingByteArrayOutputStream()) {
            final byte[] data = { 1 };
            output.write(data, 0, 1);
            assertEquals(1, output.arrayWriteCount);
            output.write(data, data.length, 0);
            assertEquals(1, output.arrayWriteCount);
        }
    }

    private int writeByte(final AbstractByteArrayOutputStream<?> baout, final java.io.ByteArrayOutputStream ref, final int count) {
        if (count > ASCII_DATA.length) {
            throw new IllegalArgumentException("Requesting too many bytes");
        }
        if (count == 0) {
            baout.write(100);
            ref.write(100);
            return 1;
        }
        for (int i = 0; i < count; i++) {
            baout.write(ASCII_DATA[i]);
            ref.write(ASCII_DATA[i]);
        }
        return count;
    }

    private int writeByte(final AbstractByteArrayOutputStream<?> baout, final java.io.ByteArrayOutputStream ref, final int[] instructions) {
        int written = 0;
        for (final int instruction : instructions) {
            written += writeByte(baout, ref, instruction);
        }
        return written;
    }

    private int writeByteArray(final AbstractByteArrayOutputStream<?> baout, final java.io.ByteArrayOutputStream ref, final int count) throws IOException {
        if (count > ASCII_DATA.length) {
            throw new IllegalArgumentException("Requesting too many bytes");
        }
        if (count == 0) {
            // length 1 data
            baout.write(new byte[] { 100 });
            ref.write(new byte[] { 100 });
            return 1;
        }
        baout.write(Arrays.copyOf(ASCII_DATA, count));
        ref.write(Arrays.copyOf(ASCII_DATA, count));
        return count;
    }

    private int writeByteArray(final AbstractByteArrayOutputStream<?> baout, final java.io.ByteArrayOutputStream ref, final int[] instructions)
            throws IOException {
        int written = 0;
        for (final int instruction : instructions) {
            written += writeByteArray(baout, ref, instruction);
        }
        return written;
    }

    private int writeByteArrayIndex(final AbstractByteArrayOutputStream<?> baout, final java.io.ByteArrayOutputStream ref, final int count) {
        if (count > ASCII_DATA.length) {
            throw new IllegalArgumentException("Requesting too many bytes");
        }
        if (count == 0) {
            // length 1 data
            baout.write(100);
            ref.write(100);
            return 1;
        }
        baout.write(ASCII_DATA, 0, count);
        ref.write(ASCII_DATA, 0, count);
        return count;
    }

    private int writeByteArrayIndex(final AbstractByteArrayOutputStream<?> baout, final java.io.ByteArrayOutputStream ref, final int[] instructions) {
        int written = 0;
        for (final int instruction : instructions) {
            written += writeByteArrayIndex(baout, ref, instruction);
        }
        return written;
    }

    private int writeStringCharset(final AbstractByteArrayOutputStream<?> baout, final java.io.ByteArrayOutputStream ref, final int count) throws IOException {
        if (count > ASCII_DATA.length) {
            throw new IllegalArgumentException("Requesting too many bytes");
        }
        if (count == 0) {
            // length 1 data
            final String data = "a";
            baout.write(data, StandardCharsets.UTF_8);
            ref.write(data.getBytes(StandardCharsets.UTF_8));
            return 1;
        }
        final String data = new String(ASCII_DATA, StandardCharsets.UTF_8).substring(0, count);
        assertEquals(count, data.length(), () -> String.format("[%,d]:'%s'", count, data));
        baout.write(data, StandardCharsets.UTF_8);
        final byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        // For now, test assumes 1-1 size mapping from chars to bytes.
        assertEquals(count, bytes.length, () -> String.format("[%,d]:'%s'", count, data));
        ref.write(bytes);
        return count;
    }

    private int writeStringCharset(final AbstractByteArrayOutputStream<?> baout, final java.io.ByteArrayOutputStream ref, final int[] instructions)
            throws IOException {
        int written = 0;
        for (final int instruction : instructions) {
            written += writeStringCharset(baout, ref, instruction);
        }
        return written;
    }
}
