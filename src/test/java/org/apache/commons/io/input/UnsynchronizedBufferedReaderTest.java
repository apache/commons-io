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

import static org.apache.commons.io.IOUtils.EOF;
import static org.apache.commons.lang3.StringUtils.CR;
import static org.apache.commons.lang3.StringUtils.LF;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.CharArrayReader;
import java.io.FilterReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PipedReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.ReadOnlyBufferException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link UnsynchronizedBufferedReader}.
 * <p>
 * Provenance: Apache Harmony {@code BufferedReaderTest}, copied, and modified.
 * </p>
 */
class UnsynchronizedBufferedReaderTest {

    /**
     * Records source operations and can fail a close before closing the source.
     */
    private static final class CloseTrackingReader extends FilterReader {

        private int readCalls;
        private int readyCalls;
        private int closeCalls;
        private IOException closeFailure;

        /**
         * Constructs a source with observable close behavior.
         *
         * @param data The source data.
         */
        private CloseTrackingReader(final String data) {
            super(new StringReader(data));
        }

        @Override
        public void close() throws IOException {
            closeCalls++;
            if (closeFailure != null) {
                final IOException failure = closeFailure;
                closeFailure = null;
                throw failure;
            }
            super.close();
        }

        @Override
        public int read(final char[] buffer, final int offset, final int length) throws IOException {
            readCalls++;
            return super.read(buffer, offset, length);
        }

        @Override
        public boolean ready() throws IOException {
            readyCalls++;
            return super.ready();
        }
    }

    /**
     * Supplies a line ending in CR before making its remaining input ready.
     */
    private static final class DeferredTailReader extends StringReader {

        private final int lineEnd;
        private final int sourceLength;
        private int sourcePosition;
        private int readCalls;
        private boolean tailReady;
        private boolean failNextRead;
        private IOException readyFailure;

        /**
         * Constructs a source with a separately controlled tail.
         *
         * @param line The line before the CR terminator.
         * @param tail The input after the CR terminator.
         */
        private DeferredTailReader(final String line, final String tail) {
            super(line + CR + tail);
            lineEnd = line.length() + 1;
            sourceLength = lineEnd + tail.length();
        }

        @Override
        public int read(final char[] chars, final int offset, final int length) throws IOException {
            readCalls++;
            if (sourcePosition >= lineEnd) {
                assertTrue(tailReady, "Attempted to read input that is not ready after a complete line ending in CR");
                if (failNextRead) {
                    failNextRead = false;
                    throw new IOException("Deferred input failure");
                }
            }
            final int allowed = sourcePosition < lineEnd ? Math.min(length, lineEnd - sourcePosition) : length;
            final int count = super.read(chars, offset, allowed);
            if (count > 0) {
                sourcePosition += count;
            }
            return count;
        }

        @Override
        public boolean ready() throws IOException {
            if (readyFailure != null) {
                final IOException failure = readyFailure;
                readyFailure = null;
                throw failure;
            }
            return tailReady && sourcePosition < sourceLength;
        }
    }

    /** All line endings in the test fixture are LF (\n).  */
    private static final String LINES =
            "Test_All_Tests\nTest_java_io_BufferedInputStream\nTest_java_io_BufferedOutputStream\nTest_java_io_ByteArrayInputStream\n"
            + "Test_java_io_ByteArrayOutputStream\nTest_java_io_DataInputStream\nTest_java_io_File\nTest_java_io_FileDescriptor\nTest_java_io_FileInputStream\n"
            + "Test_java_io_FileNotFoundException\nTest_java_io_FileOutputStream\nTest_java_io_FilterInputStream\nTest_java_io_FilterOutputStream\n"
            + "Test_java_io_InputStream\nTest_java_io_IOException\nTest_java_io_OutputStream\nTest_java_io_PrintStream\nTest_java_io_RandomAccessFile\n"
            + "Test_java_io_SyncFailedException\nTest_java_lang_AbstractMethodError\nTest_java_lang_ArithmeticException\n"
            + "Test_java_lang_ArrayIndexOutOfBoundsException\nTest_java_lang_ArrayStoreException\nTest_java_lang_Boolean\nTest_java_lang_Byte\n"
            + "Test_java_lang_Character\nTest_java_lang_Class\nTest_java_lang_ClassCastException\nTest_java_lang_ClassCircularityError\n"
            + "Test_java_lang_ClassFormatError\nTest_java_lang_ClassLoader\nTest_java_lang_ClassNotFoundException\nTest_java_lang_CloneNotSupportedException\n"
            + "Test_java_lang_Double\nTest_java_lang_Error\nTest_java_lang_Exception\nTest_java_lang_ExceptionInInitializerError\nTest_java_lang_Float\n"
            + "Test_java_lang_IllegalAccessError\nTest_java_lang_IllegalAccessException\nTest_java_lang_IllegalArgumentException\n"
            + "Test_java_lang_IllegalMonitorStateException\nTest_java_lang_IllegalThreadStateException\nTest_java_lang_IncompatibleClassChangeError\n"
            + "Test_java_lang_IndexOutOfBoundsException\nTest_java_lang_InstantiationError\nTest_java_lang_InstantiationException\nTest_java_lang_Integer\n"
            + "Test_java_lang_InternalError\nTest_java_lang_InterruptedException\nTest_java_lang_LinkageError\nTest_java_lang_Long\nTest_java_lang_Math\n"
            + "Test_java_lang_NegativeArraySizeException\nTest_java_lang_NoClassDefFoundError\nTest_java_lang_NoSuchFieldError\n"
            + "Test_java_lang_NoSuchMethodError\nTest_java_lang_NullPointerException\nTest_java_lang_Number\nTest_java_lang_NumberFormatException\n"
            + "Test_java_lang_Object\nTest_java_lang_OutOfMemoryError\nTest_java_lang_RuntimeException\nTest_java_lang_SecurityManager\nTest_java_lang_Short\n"
            + "Test_java_lang_StackOverflowError\nTest_java_lang_String\nTest_java_lang_StringBuffer\nTest_java_lang_StringIndexOutOfBoundsException\n"
            + "Test_java_lang_System\nTest_java_lang_Thread\nTest_java_lang_ThreadDeath\nTest_java_lang_ThreadGroup\nTest_java_lang_Throwable\n"
            + "Test_java_lang_UnknownError\nTest_java_lang_UnsatisfiedLinkError\nTest_java_lang_VerifyError\nTest_java_lang_VirtualMachineError\n"
            + "Test_java_lang_vm_Image\nTest_java_lang_vm_MemorySegment\nTest_java_lang_vm_ROMStoreException\nTest_java_lang_vm_VM\nTest_java_lang_Void\n"
            + "Test_java_net_BindException\nTest_java_net_ConnectException\nTest_java_net_DatagramPacket\nTest_java_net_DatagramSocket\n"
            + "Test_java_net_DatagramSocketImpl\nTest_java_net_InetAddress\nTest_java_net_NoRouteToHostException\nTest_java_net_PlainDatagramSocketImpl\n"
            + "Test_java_net_PlainSocketImpl\nTest_java_net_Socket\nTest_java_net_SocketException\nTest_java_net_SocketImpl\nTest_java_net_SocketInputStream\n"
            + "Test_java_net_SocketOutputStream\nTest_java_net_UnknownHostException\nTest_java_util_ArrayEnumerator\nTest_java_util_Date\n"
            + "Test_java_util_EventObject\nTest_java_util_HashEnumerator\nTest_java_util_Hashtable\nTest_java_util_Properties\nTest_java_util_ResourceBundle\n"
            + "Test_java_util_tm\nTest_java_util_Vector\n";

    private UnsynchronizedBufferedReader reader;

    /**
     * Tears down the fixture, for example, close a network connection. This method is called after a test is executed.
     */
    @AfterEach
    protected void afterEach() {
        IOUtils.closeQuietly(reader);
    }

    /**
     * Checks that closed operations fail without consulting the source.
     *
     * @param input The closed reader.
     */
    private void assertClosedOperations(final UnsynchronizedBufferedReader input) {
        assertTrue(input.isClosed());
        assertThrows(IOException.class, input::read);
        assertThrows(IOException.class, () -> input.read(new char[1]));
        assertThrows(IOException.class, () -> input.read(new char[0]));
        assertThrows(IOException.class, input::readLine);
        assertThrows(IOException.class, input::peek);
        assertThrows(IOException.class, () -> input.peek(new char[1]));
        assertThrows(IOException.class, () -> input.peek(new char[0]));
        assertThrows(IOException.class, input::ready);
        assertThrows(IOException.class, () -> input.skip(1));
        assertThrows(IOException.class, () -> input.skip(0));
        assertThrows(IOException.class, () -> input.mark(0));
        assertThrows(IOException.class, input::reset);
        for (final boolean direct : new boolean[] { false, true }) {
            assertThrows(IOException.class, () -> input.read(createCharBuffer(0, direct)));
            assertThrows(IOException.class, () -> input.read(createCharBuffer(1, direct)));
        }
    }

    /**
     * Creates combinations of reader buffers, destination buffers, and destination windows.
     *
     * @return The argument combinations.
     */
    private static Stream<Arguments> charBufferCases() {
        return IntStream.of(1, 2, 3, 8).boxed().flatMap(bufferSize ->
            Stream.of(false, true).flatMap(direct ->
                Stream.of(false, true).flatMap(sliced ->
                    IntStream.of(0, 1, bufferSize + 1, 16).mapToObj(length -> Arguments.of(bufferSize, direct, sliced, length)))));
    }

    /**
     * Creates combinations of reader buffer sizes and heap or direct destinations.
     *
     * @return The argument combinations.
     */
    private static Stream<Arguments> charBufferTypes() {
        return IntStream.of(1, 2, 3, 8).boxed().flatMap(bufferSize ->
            Stream.of(false, true).map(direct -> Arguments.of(bufferSize, direct)));
    }

    /**
     * Allocates a writable character buffer.
     *
     * @param capacity The buffer capacity.
     * @param direct Whether to use direct storage.
     * @return The buffer.
     */
    private CharBuffer createCharBuffer(final int capacity, final boolean direct) {
        return direct ? ByteBuffer.allocateDirect(capacity * Character.BYTES).asCharBuffer() : CharBuffer.allocate(capacity);
    }

    /**
     * Creates a source whose first readiness query fails.
     *
     * @param data The source data.
     * @param failure The readiness failure.
     * @return The source.
     */
    private StringReader createReadyFailingReader(final String data, final IOException failure) {
        return new StringReader(data) {
            private boolean failed;

            @Override
            public boolean ready() throws IOException {
                if (!failed) {
                    failed = true;
                    throw failure;
                }
                return super.ready();
            }
        };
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
    private StringReader createSourceWithGrowthChecks(final String data, final int bufferSize, final int chunkSize, final int markLimit,
            final AtomicInteger readCalls) {
        final AtomicReference<char[]> previousBuffer = new AtomicReference<>();
        return new StringReader(data) {
            @Override
            public boolean ready() throws IOException {
                return chunkSize != 1 && super.ready();
            }

            @Override
            public int read(final char[] buffer, final int offset, final int length) throws IOException {
                final char[] previous = previousBuffer.getAndSet(buffer);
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
     * Creates deferred LF cases for the operations following a line ending in CR.
     *
     * @return The argument combinations.
     */
    private static Stream<Arguments> deferredLineFeedCases() {
        return IntStream.of(1, 2, 3, 8).boxed().flatMap(bufferSize ->
            Stream.of("\nZ", "Z", "").flatMap(tail ->
                Stream.of("read", "bulk", "line", "skip", "peek", "peekArray").map(operation -> Arguments.of(bufferSize, tail, operation))));
    }

    /**
     * Combines buffer sizes and line endings with the control characters below CR that are not LF.
     *
     * @return The argument combinations.
     */
    private static Stream<Arguments> readLineControlCharacterCases() {
        return IntStream.of(1, 2, 3, 4, 8, 16).boxed().flatMap(bufferSize ->
            IntStream.range(0, '\r').filter(code -> code != '\n').boxed().flatMap(code ->
                Stream.of(Named.of("EOF", ""), Named.of("CR", CR), Named.of("LF", LF), Named.of("CRLF", CR + LF))
                    .map(eol -> Arguments.of(bufferSize, code, eol))));
    }

    private void assertLines(final String input, final int expectedEolLen, final String... expectedLines) throws IOException {
        assertReadLines(input, expectedEolLen, expectedLines);
        assertPeek(input, expectedLines);
    }

    private void assertPeek(final String input, final String... expectedLines) throws IOException {
        try (UnsynchronizedBufferedReader bufferedReader = new UnsynchronizedBufferedReader(new StringReader(input))) {
            assertEquals(0, bufferedReader.getPosition());
            for (final String expectedLine : expectedLines) {
                // all
                final char[] bufAFull = new char[expectedLine.length()];
                final long posPrePeek = bufferedReader.getPosition();
                assertEquals(bufAFull.length, bufferedReader.peek(bufAFull));
                assertEquals(posPrePeek, bufferedReader.getPosition());
                assertArrayEquals(expectedLine.toCharArray(), bufAFull);
                if (!expectedLine.isEmpty()) {
                    // one
                    assertEquals(expectedLine.charAt(0), bufferedReader.peek());
                    assertEquals(posPrePeek, bufferedReader.getPosition());
                    // array
                    for (int peekLen = 0; peekLen < expectedLine.length(); peekLen++) {
                        assertPeekArray(bufferedReader, peekLen, expectedLine);
                    }
                }
                // move test to the next fixture
                assertEquals(expectedLine, bufferedReader.readLine());
            }
            assertNull(bufferedReader.readLine());
        }
    }

    private void assertPeekArray(final UnsynchronizedBufferedReader bufferedReader, final int peekLen, final String line) throws IOException {
        final long posPrePeek = bufferedReader.getPosition();
        final char[] expectedBuf = new char[peekLen];
        final int srcPeekLen = Math.min(peekLen, line.length());
        line.getChars(0, srcPeekLen, expectedBuf, 0);
        final char[] actualBuf = new char[peekLen];
        final Supplier<String> msg = () -> String.format("len=%,d, line='%s'", peekLen, line);
        assertEquals(actualBuf.length, bufferedReader.peek(actualBuf), msg);
        assertArrayEquals(expectedBuf, actualBuf, msg);
        assertEquals(posPrePeek, bufferedReader.getPosition());
    }

    private void assertReadLines(final String input, final int expectedEolLen, final String... expectedLines) throws IOException {
        try (UnsynchronizedBufferedReader bufferedReader = new UnsynchronizedBufferedReader(new StringReader(input))) {
            int pos = 0;
            final AtomicInteger lineNo = new AtomicInteger(1);
            final Supplier<String> msg = () -> String.format("line %,d of %,d", lineNo.get(), expectedLines.length);
            final boolean lastLineEol = input.endsWith(CR) || input.endsWith(LF);
            assertEquals(pos, bufferedReader.getPosition(), msg);
            for (final String expectedLine : expectedLines) {
                assertEquals(pos, bufferedReader.getPosition(), msg);
                assertEquals(expectedLine, bufferedReader.readLine(), msg);
                final boolean atLastLine = lineNo.get() == expectedLines.length;
                pos += expectedLine.length();
                if (!atLastLine || lastLineEol) {
                    pos += expectedEolLen;
                }
                assertEquals(pos, bufferedReader.getPosition(), msg);
                lineNo.incrementAndGet();
            }
            assertNull(bufferedReader.readLine());
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#close()}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testClose() throws IOException {
        // Test for method void UnsynchronizedBufferedReader.close()
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        reader.close();
        assertThrows(IOException.class, reader::read);
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testCloseClosesSourceOnce(final int bufferSize) throws IOException {
        for (final boolean prefill : new boolean[] { false, true }) {
            final CloseTrackingReader source = new CloseTrackingReader("abcdef");
            try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, bufferSize)) {
                input.mark(6);
                if (prefill) {
                    assertEquals('a', input.read());
                }
                final long position = input.getPosition();
                final int reads = source.readCalls;
                final int readyCalls = source.readyCalls;
                input.close();
                assertEquals(1, source.closeCalls);
                assertClosedOperations(input);
                input.close();
                assertEquals(1, source.closeCalls);
                assertEquals(reads, source.readCalls);
                assertEquals(readyCalls, source.readyCalls);
                assertEquals(position, input.getPosition());
            }
            assertEquals(1, source.closeCalls);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testCloseFailureCanBeRetried(final int bufferSize) throws IOException {
        final IOException failure = new IOException("Close failure");
        final CloseTrackingReader source = new CloseTrackingReader("abcdef");
        source.closeFailure = failure;
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        reader.mark(6);
        assertEquals('a', reader.read());
        assertSame(failure, assertThrows(IOException.class, reader::close));
        assertEquals(1, source.closeCalls);
        assertFalse(reader.isClosed());
        assertEquals(1, reader.getPosition());
        assertTrue(reader.ready());
        assertEquals('b', reader.peek());
        reader.reset();
        assertEquals(0, reader.getPosition());
        final CharBuffer target = CharBuffer.allocate(3);
        assertEquals(3, reader.read(target));
        target.flip();
        assertEquals("abc", target.toString());
        assertEquals(3, reader.getPosition());
        reader.close();
        assertEquals(2, source.closeCalls);
        final int reads = source.readCalls;
        final int readyCalls = source.readyCalls;
        assertClosedOperations(reader);
        reader.close();
        assertEquals(2, source.closeCalls);
        assertEquals(reads, source.readCalls);
        assertEquals(readyCalls, source.readyCalls);
        assertEquals(3, reader.getPosition());
    }

    @Test
    void testEmptyInput() throws Exception {
        try (UnsynchronizedBufferedReader br = new UnsynchronizedBufferedReader(new StringReader(""))) {
            assertEquals(EOF, br.read());
            assertEquals(EOF, br.peek());
            assertNull(br.readLine());
            assertEquals(0, br.read(new char[10], 0, 0));
        }
    }

    @Test
    void testGetPosition() throws IOException {
        // new reader
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        assertEquals(0, reader.getPosition());
        reader.read();
        assertEquals(1, reader.getPosition());
        reader.read(new char[1]);
        assertEquals(2, reader.getPosition());
        reader.read(new char[1], 0, 1);
        assertEquals(3, reader.getPosition());
        reader.read(new char[2], 1, 1);
        assertEquals(4, reader.getPosition());
        reader.read(new char[10], 0, 10);
        assertEquals(14, reader.getPosition());
        IOUtils.toString(reader);
        assertEquals(LINES.length(), reader.getPosition());
        reader.close();
        // new reader
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        reader.mark(LINES.length());
        assertEquals(LINES, IOUtils.toString(reader));
        assertEquals(LINES.length(), reader.getPosition());
        reader.reset();
        assertEquals(LINES, IOUtils.toString(reader));
        assertEquals(LINES.length(), reader.getPosition());
        // new reader
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        reader.skip(1);
        assertEquals(1, reader.getPosition());
        reader.skip(Integer.MAX_VALUE);
        assertEquals(LINES.length(), reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 3, 4, 8, 16, 8192 })
    void testGetPositionReadLine(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("a\nbb\rccc\r\ndddd"), bufferSize);
        assertEquals(0, reader.getPosition());
        assertEquals("a", reader.readLine());
        assertEquals(2, reader.getPosition());
        assertEquals("bb", reader.readLine());
        assertEquals(5, reader.getPosition());
        assertEquals("ccc", reader.readLine());
        assertEquals(10, reader.getPosition());
        assertEquals("dddd", reader.readLine());
        assertEquals(14, reader.getPosition());
        assertNull(reader.readLine());
        assertEquals(14, reader.getPosition());
        assertNull(reader.readLine());
        assertEquals(14, reader.getPosition());
    }

    @Test
    void testIllegalSize() throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new UnsynchronizedBufferedReader(new StringReader(""), 0));
        assertThrows(IllegalArgumentException.class, () -> new UnsynchronizedBufferedReader(new StringReader(""), -1));
    }

    @Test
    void testMarkAcrossBufferGrowth() throws IOException {
        try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(new StringReader("12345"), 2)) {
            input.mark(5);
            for (int i = 0; i < 5; i++) {
                assertEquals('1' + i, input.read());
            }
            input.reset();
            for (int i = 0; i < 5; i++) {
                assertEquals('1' + i, input.read());
            }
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
                final StringReader source = createSourceWithGrowthChecks(data, bufferSize, chunkSize, markLimit, readCalls);
                try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, bufferSize)) {
                    for (int i = 0; i < prefixLength; i++) {
                        assertEquals(data.charAt(i), input.read());
                    }
                    input.mark(markLimit);
                    final char[] emptyRead = new char[destinationOffset + 2];
                    Arrays.fill(emptyRead, '\uffff');
                    final int callsBeforeEmptyRead = readCalls.get();
                    assertEquals(0, input.read(emptyRead, destinationOffset, 0));
                    assertEquals(callsBeforeEmptyRead, readCalls.get());
                    for (final char value : emptyRead) {
                        assertEquals('\uffff', value);
                    }
                    int consumed = 0;
                    while (consumed < markedLength) {
                        final int request = Math.min(requestSize, markedLength - consumed);
                        final char[] destination = new char[destinationOffset + request + 2];
                        Arrays.fill(destination, '\uffff');
                        final int count = input.read(destination, destinationOffset, request);
                        assertTrue(count > 0 && count <= request);
                        for (int i = 0; i < destination.length; i++) {
                            final int expected = i >= destinationOffset && i < destinationOffset + count
                                    ? data.charAt(prefixLength + consumed + i - destinationOffset) : '\uffff';
                            assertEquals(expected, destination[i]);
                        }
                        consumed += count;
                        assertEquals(prefixLength + consumed, input.getPosition());
                    }
                    final int callsBeforeReset = readCalls.get();
                    input.reset();
                    final char[] replay = new char[markedLength];
                    assertEquals(markedLength, input.read(replay));
                    assertArrayEquals(data.substring(prefixLength, prefixLength + markedLength).toCharArray(), replay);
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
        final StringReader source = createSourceWithGrowthChecks(data, bufferSize, chunkSize, markLimit, readCalls);
        try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, bufferSize)) {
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
                assertEquals(prefixLength + skipped, input.getPosition());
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
        final AtomicInteger bufferSize = new AtomicInteger();
        final StringReader source = new StringReader(data) {
            @Override
            public int read(final char[] buffer, final int offset, final int length) throws IOException {
                bufferSize.set(buffer.length);
                return super.read(buffer, offset, length);
            }
        };
        try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, 4)) {
            input.mark(Integer.MAX_VALUE);
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < data.length(); i++) {
                    assertEquals(data.charAt(i), input.read());
                }
                assertEquals(EOF, input.read());
                assertEquals(4, bufferSize.get());
                assertEquals(data.length(), input.getPosition());
                input.reset();
                assertEquals(0, input.getPosition());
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
        final AtomicInteger bufferSize = new AtomicInteger();
        final AtomicInteger readCalls = new AtomicInteger();
        final StringReader source = new StringReader(data) {
            @Override
            public int read(final char[] buffer, final int offset, final int length) throws IOException {
                bufferSize.set(buffer.length);
                readCalls.incrementAndGet();
                return super.read(buffer, offset, Math.min(chunkSize, length));
            }
        };
        try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, 4)) {
            for (int i = 0; i < prefixLength; i++) {
                assertEquals(data.charAt(i), input.read());
            }
            input.mark(markLimit);
            final int[] expectedSizes = { 4, 4, 4, 4, 8, 8, 8, 8, grownBufferSize };
            for (int i = 0; i < expectedSizes.length; i++) {
                assertEquals(data.charAt(prefixLength + i), input.read());
                assertEquals(expectedSizes[i], bufferSize.get());
            }
            assertEquals(prefixLength + expectedSizes.length, input.getPosition());
            final int callsBeforeReset = readCalls.get();
            input.reset();
            for (int i = 0; i < expectedSizes.length; i++) {
                assertEquals(data.charAt(prefixLength + i), input.read());
            }
            assertEquals(callsBeforeReset, readCalls.get());
            assertEquals(prefixLength + expectedSizes.length, input.getPosition());
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#mark(int)}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testMark() throws IOException {
        // Test for method void UnsynchronizedBufferedReader.mark(int)
        char[] buf = null;
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        reader.skip(500);
        reader.mark(1000);
        reader.skip(250);
        reader.reset();
        buf = new char[LINES.length()];
        reader.read(buf, 0, 500);
        assertTrue(LINES.substring(500, 1000).equals(new String(buf, 0, 500)));

        reader = new UnsynchronizedBufferedReader(new StringReader(LINES), 800);
        reader.skip(500);
        reader.mark(250);
        reader.read(buf, 0, 1000);
        assertThrows(IOException.class, reader::reset);

        final char[] chars = new char[256];
        for (int i = 0; i < 256; i++) {
            chars[i] = (char) i;
        }

        try (Reader in = new UnsynchronizedBufferedReader(new StringReader(new String(chars)), 12)) {
            in.skip(6);
            in.mark(14);
            in.read(new char[14], 0, 14);
            in.reset();
            assertTrue(in.read() == (char) 6 && in.read() == (char) 7);
        }
        try (Reader in = new UnsynchronizedBufferedReader(new StringReader(new String(chars)), 12)) {
            in.skip(6);
            in.mark(8);
            in.skip(7);
            in.reset();
            assertTrue(in.read() == (char) 6 && in.read() == (char) 7);
        }
        try (UnsynchronizedBufferedReader br = new UnsynchronizedBufferedReader(new StringReader("01234"), 2)) {
            br.mark(3);
            final char[] carray = new char[3];
            final int result = br.read(carray);
            assertEquals(3, result);
            assertEquals('0', carray[0]);
            assertEquals('1', carray[1]);
            assertEquals('2', carray[2]);
            assertEquals('3', br.read());
        }
        try (UnsynchronizedBufferedReader br = new UnsynchronizedBufferedReader(new StringReader("01234"), 2)) {
            br.mark(3);
            final char[] carray = new char[4];
            final int result = br.read(carray);
            assertEquals(4, result);
            assertEquals('0', carray[0]);
            assertEquals('1', carray[1]);
            assertEquals('2', carray[2]);
            assertEquals('3', carray[3]);
            assertEquals('4', br.read());
            assertEquals(-1, br.read());
        }
        try (UnsynchronizedBufferedReader reader = new UnsynchronizedBufferedReader(new StringReader("01234"))) {
            reader.mark(Integer.MAX_VALUE);
            reader.read();
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#mark(int)}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testMarkIllegal() throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        assertThrows(IllegalArgumentException.class, () -> reader.mark(-1));
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#markSupported()}.
     */
    @Test
    void testMarkSupported() {
        // Test for method boolean UnsynchronizedBufferedReader.markSupported()
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        assertTrue(reader.markSupported());
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#peek()}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testPeek() throws IOException {
        // Test for method int UnsynchronizedBufferedReader.read()
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        final int p = reader.peek();
        assertEquals(LINES.charAt(0), p);
        final int r = reader.read();
        assertEquals(LINES.charAt(0), r);
        reader = new UnsynchronizedBufferedReader(new StringReader(new String(new char[] { '\u8765' })));
        assertEquals(reader.peek(), '\u8765');
        assertEquals(reader.read(), '\u8765');
        // chars '\0'...'\255'
        final char[] chars = new char[256];
        for (int i = 0; i < 256; i++) {
            chars[i] = (char) i;
        }
        try (UnsynchronizedBufferedReader in = new UnsynchronizedBufferedReader(new StringReader(new String(chars)), 12)) {
            assertEquals(0, in.peek()); // Fill the buffer
            assertEquals(0, in.read()); // Fill the buffer
            final char[] buf = new char[14];
            in.read(buf, 0, 14); // Read greater than the buffer
            assertTrue(new String(buf).equals(new String(chars, 1, 14)));
            assertEquals(15, in.peek()); // Check next byte
            assertEquals(15, in.read()); // Check next byte
        }
        //
        // regression test for HARMONY-841
        try (UnsynchronizedBufferedReader reader = new UnsynchronizedBufferedReader(new CharArrayReader(new char[5], 1, 0), 2)) {
            assertEquals(reader.peek(), -1);
            assertEquals(reader.read(), -1);
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#peek()}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testPeekArray() throws IOException {
        // Test for method int UnsynchronizedBufferedReader.read()
        final char[] peekBuf1 = new char[1];
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        assertEquals(peekBuf1.length, reader.peek(peekBuf1));
        assertEquals(LINES.charAt(0), peekBuf1[0]);
        final int r = reader.read();
        assertEquals(LINES.charAt(0), r);
        reader = new UnsynchronizedBufferedReader(new StringReader(new String(new char[] { '\u8765' })));
        assertEquals(peekBuf1.length, reader.peek(peekBuf1));
        assertEquals(peekBuf1[0], '\u8765');
        assertEquals(reader.read(), '\u8765');
        // chars '\0'...'\255'
        final char[] chars = new char[256];
        for (int i = 0; i < 256; i++) {
            chars[i] = (char) i;
        }
        try (UnsynchronizedBufferedReader in = new UnsynchronizedBufferedReader(new StringReader(new String(chars)), 12)) {
            assertEquals(peekBuf1.length, in.peek(peekBuf1)); // Fill the buffer
            assertEquals(peekBuf1[0], 0);
            assertEquals(0, in.read()); // Fill the buffer
            final char[] peekBuf14 = new char[14];
            assertEquals(peekBuf14.length, in.peek(peekBuf14)); // Peek greater than the buffer
            assertTrue(new String(peekBuf14).equals(new String(chars, 1, 14)));
            final char[] buf = new char[14];
            in.read(buf, 0, 14); // Read greater than the buffer
            assertTrue(new String(buf).equals(new String(chars, 1, 14)));
            assertEquals(peekBuf1.length, in.peek(peekBuf1)); // Check next byte
            assertEquals(15, peekBuf1[0]);
            assertEquals(15, in.read()); // Check next byte
        }
        //
        // regression test for HARMONY-841
        try (UnsynchronizedBufferedReader reader = new UnsynchronizedBufferedReader(new CharArrayReader(new char[5], 1, 0), 2)) {
            assertEquals(reader.peek(), -1);
            assertEquals(reader.read(), -1);
        }
    }

    @ParameterizedTest
    @MethodSource("markGrowthCases")
    void testPeekPreservesMark(final int bufferSize, final int chunkSize, final int prefixLength, final int markLimit) throws IOException {
        final String data = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        for (final int peekLength : new int[] { -1, 0, 1, bufferSize + 1, data.length() + 1 }) {
            final StringReader source = new StringReader(data) {
                @Override
                public int read(final char[] chars, final int offset, final int length) throws IOException {
                    return super.read(chars, offset, Math.min(chunkSize, length));
                }

                @Override
                public boolean ready() throws IOException {
                    return chunkSize != 1 && super.ready();
                }
            };
            try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, bufferSize)) {
                assertEquals(prefixLength, input.skip(prefixLength));
                input.mark(markLimit);
                final int consumed = Math.min(markLimit, bufferSize + 1);
                assertEquals(consumed, input.skip(consumed));
                final int position = prefixLength + consumed;
                for (int repeat = 0; repeat < 2; repeat++) {
                    if (peekLength < 0) {
                        assertEquals(data.charAt(position), input.peek());
                    } else {
                        final char[] chars = new char[peekLength];
                        final int count = input.peek(chars);
                        if (peekLength == 0) {
                            assertEquals(0, count);
                        } else {
                            assertTrue(count > 0 && count <= Math.min(peekLength, data.length() - position));
                            assertEquals(data.substring(position, position + count), new String(chars, 0, count));
                        }
                    }
                    assertEquals(position, input.getPosition());
                }
                input.reset();
                assertEquals(prefixLength, input.getPosition());
                final int withinLimit = Math.min(markLimit, data.length() - prefixLength);
                assertEquals(withinLimit, input.skip(withinLimit));
                input.reset();
                assertEquals(prefixLength, input.getPosition());
                assertEquals(data.charAt(prefixLength), input.read());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testPeekDoesNotCreateMark(final int bufferSize) throws IOException {
        for (final String data : new String[] { "", "abcdef" }) {
            for (final int peekLength : new int[] { -1, 0, 1, 8 }) {
                try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(new StringReader(data), bufferSize)) {
                    assertThrows(IOException.class, input::reset);
                    if (peekLength < 0) {
                        assertEquals(data.isEmpty() ? EOF : data.charAt(0), input.peek());
                    } else {
                        final char[] chars = new char[peekLength];
                        final int count = input.peek(chars);
                        final int expected = peekLength == 0 ? 0 : data.isEmpty() ? EOF : Math.min(peekLength, data.length());
                        assertEquals(expected, count);
                        if (count > 0) {
                            assertEquals(data.substring(0, count), new String(chars, 0, count));
                        }
                    }
                    assertEquals(0, input.getPosition());
                    assertThrows(IOException.class, input::reset);
                    assertEquals(data, IOUtils.toString(input));
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testPeekPreservesInvalidatedMark(final int bufferSize) throws IOException {
        for (final int peekLength : new int[] { -1, 0, 1, 8 }) {
            try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(new StringReader(LINES), bufferSize)) {
                input.mark(1);
                assertEquals(bufferSize + 1, input.skip(bufferSize + 1));
                assertThrows(IOException.class, input::reset);
                if (peekLength < 0) {
                    assertEquals(LINES.charAt(bufferSize + 1), input.peek());
                } else {
                    assertEquals(peekLength, input.peek(new char[peekLength]));
                }
                assertEquals(bufferSize + 1, input.getPosition());
                assertThrows(IOException.class, input::reset);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, 0, 1, 8 })
    void testPeekPreservesMarkAtEndOfInput(final int peekLength) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abc"), 1);
        reader.mark(3);
        assertEquals(3, reader.skip(3));
        if (peekLength < 0) {
            assertEquals(EOF, reader.peek());
        } else {
            assertEquals(peekLength == 0 ? 0 : EOF, reader.peek(new char[peekLength]));
        }
        assertEquals(3, reader.getPosition());
        reader.reset();
        assertEquals(0, reader.getPosition());
        assertEquals("abc", IOUtils.toString(reader));
    }

    @Test
    void testPeekRestoresMarkLimit() throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("0123456789abcdef") {
            @Override
            public boolean ready() {
                return false;
            }
        }, 2);
        reader.mark(1);
        assertEquals('0', reader.read());
        final char[] chars = new char[8];
        assertEquals(1, reader.peek(chars));
        assertEquals('1', chars[0]);
        reader.reset();
        assertEquals(0, reader.getPosition());
        assertEquals(3, reader.skip(3));
        assertThrows(IOException.class, reader::reset);
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 3, 8 })
    void testPeekPreservesMarkWithDeferredLineFeed(final int bufferSize) throws IOException {
        for (final boolean markBeforeLine : new boolean[] { false, true }) {
            for (final int peekLength : new int[] { -1, 0, 1, 8 }) {
                final DeferredTailReader source = new DeferredTailReader("abc", "\nZ");
                try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, bufferSize)) {
                    if (markBeforeLine) {
                        input.mark(16);
                    }
                    assertEquals("abc", input.readLine());
                    if (!markBeforeLine) {
                        input.mark(2);
                    }
                    source.tailReady = true;
                    if (peekLength < 0) {
                        assertEquals('Z', input.peek());
                    } else {
                        final char[] chars = new char[peekLength];
                        assertEquals(peekLength == 0 ? 0 : 1, input.peek(chars));
                        if (peekLength > 0) {
                            assertEquals('Z', chars[0]);
                        }
                    }
                    assertEquals(4, input.getPosition());
                    assertEquals('Z', input.read());
                    assertEquals(6, input.getPosition());
                    assertEquals(EOF, input.peek());
                    input.reset();
                    assertEquals(markBeforeLine ? 0 : 4, input.getPosition());
                    if (markBeforeLine) {
                        assertEquals("abc", input.readLine());
                    }
                    assertEquals('Z', input.read());
                    assertEquals(6, input.getPosition());
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, 8 })
    void testPeekRestoresStateAfterReadFailure(final int peekLength) throws IOException {
        final IOException failure = new IOException("Peek failure");
        for (final boolean marked : new boolean[] { false, true }) {
            final StringReader source = new StringReader("abcdefghijk") {
                private int position;
                private boolean failed;

                @Override
                public int read(final char[] chars, final int offset, final int length) throws IOException {
                    final int failurePosition = peekLength < 0 ? 3 : 4;
                    if (!failed && position == failurePosition) {
                        failed = true;
                        throw failure;
                    }
                    final int count = super.read(chars, offset, failed ? length : Math.min(length, failurePosition - position));
                    if (count > 0) {
                        position += count;
                    }
                    return count;
                }
            };
            try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, 3)) {
                assertEquals('a', input.read());
                if (marked) {
                    input.mark(2);
                }
                assertEquals(2, input.skip(2));
                assertSame(failure, assertThrows(IOException.class, () -> {
                    if (peekLength < 0) {
                        input.peek();
                    } else {
                        input.peek(new char[peekLength]);
                    }
                }));
                assertEquals(3, input.getPosition());
                assertEquals('d', input.peek());
                assertEquals(3, input.getPosition());
                assertEquals('d', input.read());
                assertEquals(4, input.getPosition());
                if (marked) {
                    input.reset();
                    assertEquals(1, input.getPosition());
                    assertEquals('b', input.read());
                } else {
                    assertThrows(IOException.class, input::reset);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, 8 })
    void testPeekPreservesDeferredLineFeedAfterReadFailure(final int peekLength) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("abc", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, 1);
        reader.mark(16);
        assertEquals("abc", reader.readLine());
        source.tailReady = true;
        source.failNextRead = true;
        assertThrows(IOException.class, () -> {
            if (peekLength < 0) {
                reader.peek();
            } else {
                reader.peek(new char[peekLength]);
            }
        });
        assertEquals(4, reader.getPosition());
        assertEquals('Z', reader.read());
        assertEquals(6, reader.getPosition());
        reader.reset();
        assertEquals(0, reader.getPosition());
        assertEquals("abc", reader.readLine());
        assertEquals('Z', reader.read());
    }

    @Test
    void testInvalidPeekRequestsPreserveMark() throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abc"), 1);
        reader.mark(3);
        assertEquals('a', reader.read());
        assertThrows(NullPointerException.class, () -> reader.peek(null));
        assertEquals(1, reader.getPosition());
        reader.reset();
        assertEquals(0, reader.getPosition());
        reader.close();
        assertThrows(IOException.class, reader::peek);
        assertThrows(IOException.class, () -> reader.peek(new char[0]));
        assertThrows(IOException.class, () -> reader.peek(new char[1]));
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, 8 })
    void testPeekRestoresConsumedLineFeedAfterReadFailure(final int peekLength) throws IOException {
        final IOException failure = new IOException("Failure after deferred LF");
        final StringReader source = new StringReader("a\r\nZ") {
            private int position;
            private boolean failed;

            @Override
            public int read(final char[] chars, final int offset, final int length) throws IOException {
                if (position == 3 && !failed) {
                    failed = true;
                    throw failure;
                }
                final int count = super.read(chars, offset, Math.min(1, length));
                if (count > 0) {
                    position += count;
                }
                return count;
            }

            @Override
            public boolean ready() {
                return false;
            }
        };
        reader = new UnsynchronizedBufferedReader(source, 1);
        reader.mark(4);
        assertEquals("a", reader.readLine());
        assertEquals(2, reader.getPosition());
        assertSame(failure, assertThrows(IOException.class, () -> {
            if (peekLength < 0) {
                reader.peek();
            } else {
                reader.peek(new char[peekLength]);
            }
        }));
        assertEquals(2, reader.getPosition());
        assertEquals('Z', reader.read());
        assertEquals(4, reader.getPosition());
        reader.reset();
        assertEquals(0, reader.getPosition());
        assertEquals("a", reader.readLine());
        assertEquals('Z', reader.read());
        assertEquals(4, reader.getPosition());
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#read()}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testRead() throws IOException {
        // Test for method int UnsynchronizedBufferedReader.read()
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        final int r = reader.read();
        assertEquals(LINES.charAt(0), r);
        reader = new UnsynchronizedBufferedReader(new StringReader(new String(new char[] { '\u8765' })));
        assertEquals(reader.read(), '\u8765');
        //
        final char[] chars = new char[256];
        for (int i = 0; i < 256; i++) {
            chars[i] = (char) i;
        }
        try (Reader in = new UnsynchronizedBufferedReader(new StringReader(new String(chars)), 12)) {
            assertEquals(0, in.read()); // Fill the buffer
            final char[] buf = new char[14];
            in.read(buf, 0, 14); // Read greater than the buffer
            assertTrue(new String(buf).equals(new String(chars, 1, 14)));
            assertEquals(15, in.read()); // Check next byte
        }
        //
        // regression test for HARMONY-841
        try (Reader reader = new UnsynchronizedBufferedReader(new CharArrayReader(new char[5], 1, 0), 2)) {
            assertEquals(reader.read(), -1);
        }
    }

    @Test
    void testReadArray_HARMONY_54() throws IOException {
        // Regression for HARMONY-54
        final char[] ch = {};
        @SuppressWarnings("resource")
        final UnsynchronizedBufferedReader reader = new UnsynchronizedBufferedReader(new CharArrayReader(ch));
        // Check exception thrown when the reader is open.
        assertThrows(NullPointerException.class, () -> reader.read(null, 1, 0));

        // Now check IOException is thrown in preference to
        // NullPointerexception when the reader is closed.
        reader.close();
        assertThrows(IOException.class, () -> reader.read(null, 1, 0));

        // And check that the IOException is thrown before
        // ArrayIndexOutOfBoundException
        assertThrows(IOException.class, () -> reader.read(ch, 0, 42));
    }

    @Test
    void testReadArray_HARMONY_831() throws IOException {
        // regression for HARMONY-831
        try (Reader reader = new UnsynchronizedBufferedReader(new PipedReader(), 9)) {
            assertThrows(IndexOutOfBoundsException.class, () -> reader.read(new char[] {}, 7, 0));
        }
    }

    @ParameterizedTest
    @MethodSource("charBufferCases")
    void testReadCharBuffer(final int bufferSize, final boolean direct, final boolean sliced, final int length) throws IOException {
        final String data = "a\0\u00ff\u8765\uD83D\uDE00bcdefghijklmnopqrstuvwxyz";
        final CharBuffer storage = createCharBuffer(length + 6, direct);
        for (int i = 0; i < storage.capacity(); i++) {
            storage.put(i, '-');
        }
        final CharBuffer target;
        final int offset;
        if (sliced) {
            storage.position(2);
            storage.limit(storage.capacity() - 2);
            target = storage.slice();
            offset = 2;
        } else {
            target = storage;
            offset = 0;
        }
        target.position(1);
        target.limit(length + 1);
        reader = new UnsynchronizedBufferedReader(new StringReader(data), bufferSize);
        assertEquals('a', reader.read());
        reader.mark(data.length());
        assertEquals(length, reader.read(target));
        assertEquals(length + 1, target.position());
        assertEquals(length + 1, target.limit());
        assertEquals(length + 1, reader.getPosition());
        final CharBuffer contents = storage.duplicate();
        contents.clear();
        for (int i = 0; i < contents.capacity(); i++) {
            final char expected = i > offset && i <= offset + length ? data.charAt(i - offset) : '-';
            assertEquals(expected, contents.get(i));
        }
        reader.reset();
        assertEquals(1, reader.getPosition());
        assertEquals(data.charAt(1), reader.read());
    }

    @ParameterizedTest
    @MethodSource("charBufferTypes")
    void testReadCharBufferAtEndOfInput(final int bufferSize, final boolean direct) throws IOException {
        for (final String data : new String[] { "", "abc" }) {
            try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(new StringReader(data), bufferSize)) {
                final CharBuffer target = createCharBuffer(8, direct);
                assertEquals(data.isEmpty() ? EOF : data.length(), input.read(target));
                assertEquals(data.length(), target.position());
                assertEquals(data.length(), input.getPosition());
                assertEquals(EOF, input.read(target));
                assertEquals(data.length(), target.position());
                assertEquals(data.length(), input.getPosition());
                target.flip();
                assertEquals(data, target.toString());
                target.position(target.limit());
                assertEquals(0, input.read(target));
                assertEquals(data.length(), input.getPosition());
            }
        }
    }

    @Test
    void testReadCharBufferNull() throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abc"), 1);
        reader.mark(3);
        assertThrows(NullPointerException.class, () -> reader.read((CharBuffer) null));
        assertEquals(0, reader.getPosition());
        assertEquals('a', reader.read());
        reader.reset();
        assertEquals(0, reader.getPosition());
    }

    @ParameterizedTest
    @MethodSource("charBufferTypes")
    void testReadCharBufferReadOnly(final int bufferSize, final boolean direct) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abc"), bufferSize);
        final CharBuffer target = createCharBuffer(3, direct).asReadOnlyBuffer();
        assertThrows(ReadOnlyBufferException.class, () -> reader.read(target));
        assertEquals(0, target.position());
        assertEquals(3, target.limit());
        // The inherited Reader implementation may consume input before rejecting a read-only buffer on older JDKs.
        assertFalse(reader.isClosed());
    }

    @ParameterizedTest
    @MethodSource("charBufferTypes")
    void testReadCharBufferShortReads(final int bufferSize, final boolean direct) throws IOException {
        final String data = "abcdefghij";
        final StringReader source = new StringReader(data) {
            @Override
            public int read(final char[] buffer, final int offset, final int length) throws IOException {
                return super.read(buffer, offset, Math.min(2, length));
            }

            @Override
            public boolean ready() {
                return false;
            }
        };
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        final CharBuffer target = createCharBuffer(data.length() + 1, direct);
        int total = 0;
        int count;
        while ((count = reader.read(target)) != EOF) {
            assertTrue(count > 0 && count <= 2);
            total += count;
            assertEquals(total, target.position());
            assertEquals(total, reader.getPosition());
        }
        assertEquals(data.length(), total);
        target.flip();
        assertEquals(data, target.toString());
    }

    @ParameterizedTest
    @MethodSource("charBufferTypes")
    void testReadCharBufferWithDeferredLineFeed(final int bufferSize, final boolean direct) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("abc", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        assertEquals("abc", reader.readLine());
        assertEquals(4, reader.getPosition());
        final int reads = source.readCalls;
        assertEquals(0, reader.read(createCharBuffer(0, direct)));
        assertEquals(reads, source.readCalls);
        assertEquals(4, reader.getPosition());
        reader.mark(2);
        source.tailReady = true;
        final CharBuffer target = createCharBuffer(8, direct);
        assertEquals(1, reader.read(target));
        assertEquals('Z', target.get(0));
        assertEquals(1, target.position());
        assertEquals(6, reader.getPosition());
        reader.reset();
        assertEquals(4, reader.getPosition());
        target.clear();
        assertEquals(1, reader.read(target));
        assertEquals('Z', target.get(0));
        assertEquals(1, target.position());
        assertEquals(6, reader.getPosition());
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#read(char[], int, int)}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testReadArray1() throws IOException {
        final char[] ca = new char[2];
        try (UnsynchronizedBufferedReader toRet = new UnsynchronizedBufferedReader(new InputStreamReader(new ByteArrayInputStream(new byte[0])))) {
            /* Validate parameters, before returning 0 */
            assertThrows(NullPointerException.class, () -> toRet.read(null, 1, 0));
            assertThrows(IndexOutOfBoundsException.class, () -> toRet.read(ca, 1, 5));
            /* Read zero bytes should return 0 */
            assertEquals(0, toRet.read(ca, 0, 0));
            toRet.close();
            /*
             * After close, readers in java.io consistently throw IOException before checking parameters or returning 0.
             */
            assertThrows(IOException.class, () -> toRet.read(null, 1, 0));
            assertThrows(IOException.class, () -> toRet.read(ca, 1, 5));
            assertThrows(IOException.class, () -> toRet.read(ca, 0, 0));
        }
    }

    @Test
    void testReadArray2() throws IOException {
        final char[] ca = new char[2];
        // Test to ensure that a drained stream returns 0 at EOF
        try (UnsynchronizedBufferedReader reader = new UnsynchronizedBufferedReader(new InputStreamReader(new ByteArrayInputStream(new byte[2])))) {
            assertEquals(0, reader.getPosition());
            assertEquals(2, reader.read(ca, 0, 2));
            assertEquals(2, reader.getPosition());
            assertEquals(-1, reader.read(ca, 0, 2));
            assertEquals(2, reader.getPosition());
            assertEquals(0, reader.read(ca, 0, 0));
            assertEquals(2, reader.getPosition());
        }
    }

    @Test
    void testReadArray3() throws IOException {
        // Test for method int UnsynchronizedBufferedReader.read(char [], int, int)
        final char[] buf = new char[LINES.length()];
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        reader.read(buf, 50, 500);
        assertTrue(new String(buf, 50, 500).equals(LINES.substring(0, 500)));
    }

    @Test
    void testReadArray4() throws IOException {
        try (UnsynchronizedBufferedReader bufin = new UnsynchronizedBufferedReader(new Reader() {

            int size = 2;
            int pos;
            char[] contents = new char[size];

            @Override
            public void close() throws IOException {
                // Empty
            }

            @Override
            public int read() throws IOException {
                if (pos >= size) {
                    throw new IOException("Read past end of data");
                }
                return contents[pos++];
            }

            @Override
            public int read(final char[] buf, final int off, final int len) throws IOException {
                if (pos >= size) {
                    throw new IOException("Read past end of data");
                }
                int toRead = len;
                if (toRead > size - pos) {
                    toRead = size - pos;
                }
                System.arraycopy(contents, pos, buf, off, toRead);
                pos += toRead;
                return toRead;
            }

            @Override
            public boolean ready() throws IOException {
                return size - pos > 0;
            }
        })) {
            bufin.read();
            final int result = bufin.read(new char[2], 0, 2);
            assertEquals(result, 1);
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#read(char[], int, int)}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testReadArrayException() throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        final char[] nullCharArray = null;
        final char[] charArray = LINES.toCharArray();
        assertThrows(NullPointerException.class, () -> reader.read(nullCharArray, -1, 0));
        assertThrows(NullPointerException.class, () -> reader.read(nullCharArray, 0, -1));
        assertThrows(NullPointerException.class, () -> reader.read(nullCharArray, 1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(charArray, -1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(charArray, 0, -1));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(charArray, charArray.length, 1));

        reader.read(charArray, 0, 0);
        reader.read(charArray, 0, charArray.length);
        reader.read(charArray, charArray.length, 0);

        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(charArray, charArray.length + 1, 0));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(charArray, charArray.length + 1, 1));

        reader.close();

        assertThrows(IOException.class, () -> reader.read(nullCharArray, -1, -1));
        assertThrows(IOException.class, () -> reader.read(charArray, -1, 0));
        assertThrows(IOException.class, () -> reader.read(charArray, 0, -1));
    }

    @ParameterizedTest
    @MethodSource("deferredLineFeedCases")
    void testReadLineDoesNotWaitForOptionalLineFeed(final int bufferSize, final String tail, final String operation) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("abc", tail);
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        assertEquals("abc", reader.readLine());
        assertEquals(4, reader.getPosition());
        assertEquals(4, source.sourcePosition);
        final int callsAfterLine = source.readCalls;
        assertFalse(reader.ready());
        assertEquals(0, reader.read(new char[0]));
        assertEquals(0, reader.skip(0));
        assertEquals(0, reader.peek(new char[0]));
        assertEquals(4, reader.getPosition());
        assertEquals(callsAfterLine, source.readCalls);
        source.tailReady = true;
        final int expected = tail.isEmpty() ? EOF : 'Z';
        switch (operation) {
        case "read":
            assertEquals(expected, reader.read());
            break;
        case "bulk":
            final char[] data = { '!', '!', '!' };
            assertEquals(tail.isEmpty() ? EOF : 1, reader.read(data, 1, 1));
            assertArrayEquals(new char[] { '!', tail.isEmpty() ? '!' : 'Z', '!' }, data);
            break;
        case "line":
            assertEquals(tail.isEmpty() ? null : "Z", reader.readLine());
            break;
        case "skip":
            assertEquals(tail.isEmpty() ? 0 : 1, reader.skip(3));
            break;
        case "peek":
            assertEquals(expected, reader.peek());
            assertEquals(4, reader.getPosition());
            assertEquals(expected, reader.read());
            break;
        case "peekArray":
            for (final int length : new int[] { 1, 2 }) {
                final char[] peek = new char[length];
                assertEquals(tail.isEmpty() ? EOF : 1, reader.peek(peek));
                if (!tail.isEmpty()) {
                    assertEquals('Z', peek[0]);
                }
                assertEquals(4, reader.getPosition());
            }
            assertEquals(expected, reader.read());
            break;
        default:
            throw new IllegalArgumentException(operation);
        }
        assertEquals(4 + tail.length(), reader.getPosition());
        assertEquals(EOF, reader.read());
        assertEquals(4 + tail.length(), reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 3, 8 })
    void testMarkBeforeDeferredLineFeed(final int bufferSize) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("abc", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        reader.mark(16);
        assertEquals("abc", reader.readLine());
        assertEquals(4, reader.getPosition());
        source.tailReady = true;
        assertEquals('Z', reader.read());
        assertEquals(6, reader.getPosition());
        reader.reset();
        assertEquals(0, reader.getPosition());
        assertEquals("abc", reader.readLine());
        assertEquals(5, reader.getPosition());
        assertEquals('Z', reader.read());
        assertEquals(6, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 3, 8 })
    void testMarkAfterDeferredLineFeed(final int bufferSize) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("abc", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        assertEquals("abc", reader.readLine());
        reader.mark(4);
        source.tailReady = true;
        assertEquals('Z', reader.read());
        assertEquals(6, reader.getPosition());
        reader.reset();
        assertEquals(4, reader.getPosition());
        assertEquals('Z', reader.read());
        assertEquals(6, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testReadyWithOnlyDeferredLineFeed(final int bufferSize) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("a", "\n");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        assertEquals("a", reader.readLine());
        final int callsAfterLine = source.readCalls;
        source.tailReady = true;
        assertFalse(reader.ready());
        assertEquals(3, reader.getPosition());
        assertEquals(callsAfterLine + 1, source.readCalls);
        assertFalse(reader.ready());
        assertEquals(callsAfterLine + 1, source.readCalls);
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testReadyWithDataAfterDeferredLineFeed(final int bufferSize) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("a", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        assertEquals("a", reader.readLine());
        source.tailReady = true;
        assertTrue(reader.ready());
        assertEquals(3, reader.getPosition());
        assertEquals('Z', reader.peek());
        assertEquals(3, reader.getPosition());
        assertEquals('Z', reader.read());
        assertEquals(4, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testDeferredLineFeedSurvivesReadFailure(final int bufferSize) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("a", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        assertEquals("a", reader.readLine());
        source.tailReady = true;
        source.failNextRead = true;
        assertThrows(IOException.class, reader::read);
        assertEquals(2, reader.getPosition());
        assertEquals('Z', reader.read());
        assertEquals(4, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testInvalidRequestsPreserveDeferredLineFeed(final int bufferSize) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("a", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        assertEquals("a", reader.readLine());
        final int callsAfterLine = source.readCalls;
        assertThrows(NullPointerException.class, () -> reader.read(null, 0, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> reader.read(new char[1], -1, 1));
        assertThrows(IllegalArgumentException.class, () -> reader.skip(-1));
        assertThrows(IllegalArgumentException.class, () -> reader.mark(-1));
        assertEquals(callsAfterLine, source.readCalls);
        assertEquals(2, reader.getPosition());
        source.tailReady = true;
        assertEquals('Z', reader.read());
        assertEquals(4, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testClosedReaderWithDeferredLineFeed(final int bufferSize) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("a", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        assertEquals("a", reader.readLine());
        final int callsAfterLine = source.readCalls;
        reader.close();
        assertThrows(IOException.class, reader::read);
        assertThrows(IOException.class, reader::readLine);
        assertThrows(IOException.class, reader::ready);
        assertThrows(IOException.class, () -> reader.read(new char[0]));
        assertThrows(IOException.class, () -> reader.skip(0));
        assertThrows(IOException.class, () -> reader.mark(1));
        assertThrows(IOException.class, reader::reset);
        assertEquals(callsAfterLine, source.readCalls);
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testDeferredLineFeedPositionSaturates(final int bufferSize) throws IOException {
        final DeferredTailReader source = new DeferredTailReader("a", "\nZ");
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        reader.incPos(Long.MAX_VALUE - 3);
        assertEquals("a", reader.readLine());
        assertEquals(Long.MAX_VALUE - 1, reader.getPosition());
        source.tailReady = true;
        assertEquals('Z', reader.peek());
        assertEquals(Long.MAX_VALUE - 1, reader.getPosition());
        assertEquals('Z', reader.read());
        assertEquals(Long.MAX_VALUE, reader.getPosition());
        assertEquals(EOF, reader.read());
        assertEquals(Long.MAX_VALUE, reader.getPosition());
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#readLine()}.
     *
     * @throws IOException test failure.
     */
    @ParameterizedTest
    @ValueSource(strings = {LF, CR, "\r\n"})
    void testReadLine(final String eol) throws IOException {
        final int eolLen = eol.length();
        // All LINES are separated with LF
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES.replace(LF, eol)));
        int pos = 0;
        assertEquals(pos, reader.getPosition());
        String expected = "Test_All_Tests";
        assertEquals(expected, reader.readLine());
        pos += expected.length() + eolLen;
        assertEquals(pos, reader.getPosition());
        expected = "Test_java_io_BufferedInputStream";
        pos += expected.length() + eolLen;
        assertEquals(expected, reader.readLine());
        assertEquals(pos, reader.getPosition());
    }

    @ParameterizedTest(name = "bufferSize={0}, controlCode={1}, eol={2}")
    @MethodSource("readLineControlCharacterCases")
    void testReadLinePreservesControlCharacters(final int bufferSize, final int controlCode, final String eol) throws IOException {
        final char control = (char) controlCode;
        final String line = control + "ab" + control;
        final String tail = eol.isEmpty() ? "" : "Z";
        final String input = line + eol + tail;
        final int lineEnd = line.length() + eol.length();
        reader = new UnsynchronizedBufferedReader(new StringReader(input), bufferSize);
        reader.mark(input.length());
        assertEquals(line, reader.readLine());
        assertEquals(lineEnd, reader.getPosition());
        assertEquals(tail.isEmpty() ? null : tail, reader.readLine());
        assertNull(reader.readLine());

        reader.reset();
        assertEquals(0, reader.getPosition());
        assertEquals(1, reader.skip(1));
        assertEquals(line.substring(1), reader.readLine());
        assertEquals(lineEnd, reader.getPosition());
        assertEquals(tail.length(), reader.skip(Long.MAX_VALUE));
        assertEquals(input.length(), reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 4, 8 })
    void testReadLinePositionAfterRead(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abc\rZ"), bufferSize);
        assertEquals('a', reader.read());
        final char[] chars = new char[2];
        assertEquals(2, reader.read(chars));
        assertArrayEquals(new char[] { 'b', 'c' }, chars);
        assertEquals(3, reader.getPosition());
        assertEquals("", reader.readLine());
        assertEquals(4, reader.getPosition());
        assertEquals("Z", reader.readLine());
        assertEquals(5, reader.getPosition());
        assertNull(reader.readLine());
        assertEquals(5, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 4, 8 })
    void testReadLinePositionAfterReset(final int bufferSize) throws IOException {
        final String input = "xabc\r\nnext\nlast";
        reader = new UnsynchronizedBufferedReader(new StringReader(input), bufferSize);
        assertEquals('x', reader.read());
        reader.mark(input.length());
        for (int i = 0; i < 2; i++) {
            assertEquals(1, reader.getPosition());
            assertEquals("abc", reader.readLine());
            assertEquals(6, reader.getPosition());
            assertEquals("next", reader.readLine());
            assertEquals(11, reader.getPosition());
            assertEquals("last", reader.readLine());
            assertEquals(input.length(), reader.getPosition());
            assertNull(reader.readLine());
            assertEquals(input.length(), reader.getPosition());
            reader.reset();
        }
        assertEquals(1, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(strings = { "", LF, CR, "\r\n" })
    void testReadLinePositionAtEnd(final String eol) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abc" + eol), 2);
        final int expectedPosition = 3 + eol.length();
        assertEquals("abc", reader.readLine());
        assertEquals(expectedPosition, reader.getPosition());
        assertNull(reader.readLine());
        assertEquals(expectedPosition, reader.getPosition());
        assertNull(reader.readLine());
        assertEquals(expectedPosition, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 4, 8 })
    void testReadLinePositionEmptyLines(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("\r\n\n\r"), bufferSize);
        assertEquals("", reader.readLine());
        assertEquals(2, reader.getPosition());
        assertEquals("", reader.readLine());
        assertEquals(3, reader.getPosition());
        assertEquals("", reader.readLine());
        assertEquals(4, reader.getPosition());
        assertNull(reader.readLine());
        assertEquals(4, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 4, 8 })
    void testReadLinePositionSaturates(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abc\r\nz"), bufferSize);
        assertEquals(Long.MAX_VALUE - 2, reader.incPos(Long.MAX_VALUE - 2));
        assertEquals("abc", reader.readLine());
        assertEquals(Long.MAX_VALUE, reader.getPosition());
        assertEquals("z", reader.readLine());
        assertEquals(Long.MAX_VALUE, reader.getPosition());
        assertNull(reader.readLine());
        assertEquals(Long.MAX_VALUE, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testReadLinePositionShortReads(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("a\r\n\nbb\rccc") {
            @Override
            public int read(final char[] chars, final int offset, final int length) throws IOException {
                return super.read(chars, offset, Math.min(1, length));
            }
        }, bufferSize);
        assertEquals("a", reader.readLine());
        assertEquals(3, reader.getPosition());
        assertEquals("", reader.readLine());
        assertEquals(4, reader.getPosition());
        assertEquals("bb", reader.readLine());
        assertEquals(7, reader.getPosition());
        assertEquals("ccc", reader.readLine());
        assertEquals(10, reader.getPosition());
        assertNull(reader.readLine());
        assertEquals(10, reader.getPosition());
    }

    /**
     * The spec says that BufferedReader.readLine() considers only "\r", "\n" and "\r\n" to be line separators. We must not permit additional separator
     * characters.
     *
     * @throws IOException test failure.
     */
    @Test
    void testReadLineIgnoresEbcdic85Characters() throws IOException {
        assertLines("A\u0085B", 1, "A\u0085B");
    }

    @Test
    void testReadLineSeparators() throws IOException {
        assertLines("A\nB\nC", 1, "A", "B", "C");
        assertLines("A\rB\rC", 1, "A", "B", "C");
        assertLines("A\r\nB\r\nC", 2, "A", "B", "C");
        assertLines("A\n\rB\n\rC", 1, "A", "", "B", "", "C");
        assertLines("A\n\nB\n\nC", 1, "A", "", "B", "", "C");
        assertLines("A\r\rB\r\rC", 1, "A", "", "B", "", "C");
        assertLines("A\n\n", 1, "A", "");
        assertLines("A\n\r", 1, "A", "");
        assertLines("A\r\r", 1, "A", "");
        assertLines("A\r\n", 2, "A");
        assertLines("A\r\n\r\n", 2, "A", "");
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#ready()}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testReady() throws IOException {
        // Test for method boolean UnsynchronizedBufferedReader.ready()
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        assertEquals(0, reader.getPosition());
        assertTrue(reader.ready());
        assertEquals(0, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testReadyFailurePreservesMark(final int bufferSize) throws IOException {
        final IOException failure = new IOException("Ready failure");
        reader = new UnsynchronizedBufferedReader(createReadyFailingReader("abc", failure), bufferSize);
        reader.mark(3);
        assertSame(failure, assertThrows(IOException.class, reader::ready));
        assertEquals(0, reader.getPosition());
        assertFalse(reader.isClosed());
        assertTrue(reader.ready());
        assertEquals('a', reader.read());
        reader.reset();
        assertEquals(0, reader.getPosition());
        assertEquals('a', reader.read());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testReadyFailurePreservesDeferredLineFeed(final int bufferSize) throws IOException {
        for (final boolean markBeforeLine : new boolean[] { false, true }) {
            final IOException failure = new IOException("Deferred ready failure");
            final DeferredTailReader source = new DeferredTailReader("abc", "\nZ");
            try (UnsynchronizedBufferedReader input = new UnsynchronizedBufferedReader(source, bufferSize)) {
                if (markBeforeLine) {
                    input.mark(16);
                }
                assertEquals("abc", input.readLine());
                if (!markBeforeLine) {
                    input.mark(2);
                }
                source.tailReady = true;
                source.readyFailure = failure;
                final int reads = source.readCalls;
                assertSame(failure, assertThrows(IOException.class, input::ready));
                assertEquals(reads, source.readCalls);
                assertEquals(4, input.getPosition());
                assertTrue(input.ready());
                assertEquals(5, input.getPosition());
                assertEquals('Z', input.read());
                assertEquals(6, input.getPosition());
                input.reset();
                assertEquals(markBeforeLine ? 0 : 4, input.getPosition());
                if (markBeforeLine) {
                    assertEquals("abc", input.readLine());
                }
                assertEquals('Z', input.read());
                assertEquals(6, input.getPosition());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = { 2, 3, 8 })
    void testReadyUsesBufferedDataBeforeSource(final int bufferSize) throws IOException {
        final IOException failure = new IOException("Source not ready");
        final AtomicInteger readyCalls = new AtomicInteger();
        final String data = "abcdefghijklmnop";
        final StringReader source = new StringReader(data) {
            @Override
            public boolean ready() throws IOException {
                readyCalls.incrementAndGet();
                throw failure;
            }
        };
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        for (int i = 0; i < bufferSize; i++) {
            assertEquals(data.charAt(i), reader.read());
            if (i < bufferSize - 1) {
                assertTrue(reader.ready());
                assertEquals(i + 1, reader.getPosition());
                assertEquals(0, readyCalls.get());
            }
        }
        assertSame(failure, assertThrows(IOException.class, reader::ready));
        assertEquals(1, readyCalls.get());
        assertEquals(bufferSize, reader.getPosition());
        assertEquals(data.charAt(bufferSize), reader.read());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testPeekRestoresStateAfterReadyFailure(final int bufferSize) throws IOException {
        final IOException failure = new IOException("Peek ready failure");
        reader = new UnsynchronizedBufferedReader(createReadyFailingReader("abcdef", failure), bufferSize);
        assertEquals('a', reader.read());
        reader.mark(5);
        assertEquals('b', reader.read());
        assertSame(failure, assertThrows(IOException.class, () -> reader.peek(new char[8])));
        assertEquals(2, reader.getPosition());
        reader.reset();
        assertEquals(1, reader.getPosition());
        assertEquals('b', reader.read());
        final char[] chars = new char[8];
        assertEquals(4, reader.peek(chars));
        assertEquals("cdef", new String(chars, 0, 4));
        assertEquals(2, reader.getPosition());
        assertEquals('c', reader.read());
        reader.reset();
        assertEquals(1, reader.getPosition());
        assertEquals('b', reader.read());
    }

    @ParameterizedTest
    @MethodSource("charBufferTypes")
    void testReadCharBufferMarkSurvivesReadyFailure(final int bufferSize, final boolean direct) throws IOException {
        final IOException failure = new IOException("CharBuffer ready failure");
        reader = new UnsynchronizedBufferedReader(createReadyFailingReader("abcdef", failure), bufferSize);
        assertEquals('a', reader.read());
        reader.mark(5);
        assertEquals('b', reader.read());
        final CharBuffer target = createCharBuffer(8, direct);
        assertSame(failure, assertThrows(IOException.class, () -> reader.read(target)));
        assertEquals(0, target.position());
        assertEquals(8, target.limit());
        reader.reset();
        assertEquals(1, reader.getPosition());
        target.clear();
        assertEquals(5, reader.read(target));
        target.flip();
        assertEquals("bcdef", target.toString());
        assertEquals(6, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 2, 8 })
    void testReadLinePreservesDeferredLineFeedAfterReadyFailure(final int bufferSize) throws IOException {
        final IOException failure = new IOException("Line ready failure");
        final DeferredTailReader source = new DeferredTailReader("abc", "\nZ");
        source.readyFailure = failure;
        reader = new UnsynchronizedBufferedReader(source, bufferSize);
        reader.mark(16);
        assertSame(failure, assertThrows(IOException.class, reader::readLine));
        assertEquals(4, reader.getPosition());
        source.tailReady = true;
        assertEquals('Z', reader.read());
        assertEquals(6, reader.getPosition());
        reader.reset();
        assertEquals(0, reader.getPosition());
        assertEquals("abc", reader.readLine());
        assertEquals('Z', reader.read());
        assertEquals(6, reader.getPosition());
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#reset()}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testReset() throws IOException {
        // Test for method void UnsynchronizedBufferedReader.reset()
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        assertEquals(0, reader.getPosition());
        reader.skip(500);
        assertEquals(500, reader.getPosition());
        reader.mark(900);
        reader.skip(500);
        assertEquals(1_000, reader.getPosition());
        reader.reset();
        assertEquals(500, reader.getPosition());
        final char[] buf = new char[LINES.length()];
        reader.read(buf, 0, 500);
        assertEquals(1_000, reader.getPosition());
        assertTrue(LINES.substring(500, 1000).equals(new String(buf, 0, 500)));
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        reader.skip(500);
        assertThrows(IOException.class, reader::reset);
    }

    @Test
    void testReset_IOException() throws Exception {
        final int[] expected = { '1', '2', '3', '4', '5', '6', '7', '8', '9', '0', -1 };
        reader = new UnsynchronizedBufferedReader(new StringReader("1234567890"), 9);
        reader.mark(9);
        for (int i = 0; i < 11; i++) {
            assertEquals(i, reader.getPosition());
            assertEquals(expected[i], reader.read());
        }
        assertThrows(IOException.class, reader::reset);
        for (int i = 0; i < 11; i++) {
            assertEquals(10, reader.getPosition());
            assertEquals(-1, reader.read());
        }
        reader = new UnsynchronizedBufferedReader(new StringReader("1234567890"));
        reader.mark(10);
        for (int i = 0; i < 10; i++) {
            assertEquals(i, reader.getPosition());
            assertEquals(expected[i], reader.read());
        }
        reader.reset();
        for (int i = 0; i < 11; i++) {
            assertEquals(i, reader.getPosition());
            assertEquals(expected[i], reader.read());
        }
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#skip(long)}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testSkip() throws IOException {
        // Test for method long UnsynchronizedBufferedReader.skip(long)
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        reader.skip(500);
        final char[] buf = new char[LINES.length()];
        reader.read(buf, 0, 500);
        assertTrue(LINES.substring(500, 1000).equals(new String(buf, 0, 500)));
    }

    @ParameterizedTest
    @ValueSource(ints = { 2, 8 })
    void testSkipAfterPositionSaturates(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abcdef"), bufferSize);
        // Exercise saturation without consuming Long.MAX_VALUE characters.
        assertEquals(Long.MAX_VALUE - 1, reader.incPos(Long.MAX_VALUE - 1));
        assertEquals('a', reader.read());
        assertEquals(Long.MAX_VALUE, reader.getPosition());
        assertEquals(2, reader.skip(2));
        assertEquals(Long.MAX_VALUE, reader.getPosition());
        assertEquals('d', reader.read());
        assertEquals(2, reader.skip(Long.MAX_VALUE));
        assertEquals(Long.MAX_VALUE, reader.getPosition());
        assertEquals(0, reader.skip(1));
        assertEquals(Long.MAX_VALUE, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 2, 8 })
    void testSkipAfterResetReturnsCount(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abcdef"), bufferSize);
        assertEquals('a', reader.read());
        reader.mark(5);
        assertEquals(4, reader.skip(4));
        assertEquals(5, reader.getPosition());
        reader.reset();
        assertEquals(1, reader.getPosition());
        assertEquals(2, reader.skip(2));
        assertEquals(3, reader.getPosition());
        assertEquals('d', reader.read());
        reader.reset();
        assertEquals(1, reader.getPosition());
        assertEquals(5, reader.skip(Long.MAX_VALUE));
        assertEquals(6, reader.getPosition());
    }

    @Test
    void testSkipClosed() throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abcdef"));
        reader.close();
        assertThrows(IOException.class, () -> reader.skip(1));
        assertThrows(IOException.class, () -> reader.skip(0));
    }

    @ParameterizedTest
    @ValueSource(ints = { 2, 8 })
    void testSkipPastEndReturnsRemainingCount(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abcdef"), bufferSize);
        assertEquals('a', reader.read());
        assertEquals(5, reader.skip(Long.MAX_VALUE));
        assertEquals(6, reader.getPosition());
        assertEquals(EOF, reader.read());
        assertEquals(0, reader.skip(1));
        assertEquals(6, reader.getPosition());
        assertEquals(0, reader.skip(Long.MAX_VALUE));
        assertEquals(6, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 2, 8 })
    void testSkipReturnsCount(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abcdef"), bufferSize);
        assertEquals('a', reader.read());
        assertEquals(2, reader.skip(2));
        assertEquals(3, reader.getPosition());
        assertEquals('d', reader.read());
        assertEquals(1, reader.skip(1));
        assertEquals(5, reader.getPosition());
        assertEquals('f', reader.read());
        assertEquals(6, reader.getPosition());
    }

    @ParameterizedTest
    @ValueSource(ints = { 2, 8 })
    void testSkipZeroAndNegativeDoNotAdvance(final int bufferSize) throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader("abcdef"), bufferSize);
        assertEquals('a', reader.read());
        assertEquals(0, reader.skip(0));
        assertEquals(1, reader.getPosition());
        assertThrows(IllegalArgumentException.class, () -> reader.skip(-1));
        assertEquals(1, reader.getPosition());
        assertEquals('b', reader.read());
    }

    /**
     * Tests {@link UnsynchronizedBufferedReader#skip(int)}.
     *
     * @throws IOException test failure.
     */
    @Test
    void testSkipIllegal() throws IOException {
        reader = new UnsynchronizedBufferedReader(new StringReader(LINES));
        assertThrows(IllegalArgumentException.class, () -> reader.skip(-1));
    }

    @SuppressWarnings("resource")
    @Test
    void testUnwrap() throws IOException {
        final StringReader sReader = new StringReader(LINES);
        reader = new UnsynchronizedBufferedReader(sReader);
        assertSame(sReader, reader.unwrap());
    }
}
