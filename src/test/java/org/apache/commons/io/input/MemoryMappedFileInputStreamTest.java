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

import static org.apache.commons.lang3.ArrayUtils.EMPTY_BYTE_ARRAY;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.RandomUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Tests {@link MemoryMappedFileInputStream}.
 */
class MemoryMappedFileInputStreamTest {

    @TempDir
    Path tempDir;

    @AfterEach
    public void afterEach() {
        // Ask to run the garbage collector to clean up memory mapped buffers,
        // otherwise the temporary files won't be able to be removed when running on
        // Windows. Calling gc() is just a hint to the VM.
        System.gc();
        Thread.yield();
        System.runFinalization();
        Thread.yield();
        System.gc();
        Thread.yield();
        System.runFinalization();
        Thread.yield();
    }

    private Path createTestFile(final int size) throws IOException {
        return Files.write(Files.createTempFile(tempDir, null, null), RandomUtils.insecure().randomBytes(size));
    }

    private MemoryMappedFileInputStream newInputStream(final Path file) throws IOException {
        return MemoryMappedFileInputStream.builder().setPath(file).get();
    }

    private MemoryMappedFileInputStream newInputStream(final Path file, final int bufferSize) throws IOException {
        return MemoryMappedFileInputStream.builder().setPath(file).setBufferSize(bufferSize).get();
    }

    @Test
    void testAlternateBufferSize() throws IOException {
        // setup
        final Path file = createTestFile(1024 * 1024);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = newInputStream(file, 1024)) {
            // verify
            assertArrayEquals(expectedData, IOUtils.toByteArray(inputStream));
        }
    }

    @SuppressWarnings("resource")
    @ParameterizedTest
    @MethodSource(AbstractInputStreamTest.ARRAY_LENGTHS_NAME)
    void testAvailableAfterClose(final int len) throws Exception {
        final Path file = createTestFile(len);
        final InputStream shadow;
        try (InputStream inputStream = newInputStream(file, 1024)) {
            // verify
            assertEquals(0, inputStream.available());
            shadow = inputStream;
        }
        assertEquals(0, shadow.available());
    }

    @ParameterizedTest
    @MethodSource(AbstractInputStreamTest.ARRAY_LENGTHS_NAME)
    void testAvailableAfterOpen(final int len) throws Exception {
        final Path file = createTestFile(len);
        try (InputStream inputStream = newInputStream(file, 1024)) {
            // verify
            assertEquals(0, inputStream.available());
            inputStream.read();
            assertEquals(Math.max(len - 1, 0), inputStream.available());
            IOUtils.toByteArray(inputStream);
            assertEquals(0, inputStream.available());
        }
    }

    @Test
    void testCleanCalled() throws Exception {
        // setup
        final Path file = createTestFile(100);
        // test
        try (MockedStatic<ByteBufferCleaner> mocked = Mockito.mockStatic(ByteBufferCleaner.class);
             InputStream stream = MemoryMappedFileInputStream.builder().setPath(file).setClean(true).get()) {
            stream.close();
            mocked.verify(() -> ByteBufferCleaner.clean(any(ByteBuffer.class), eq(true)));
        }
    }

    @Test
    void testCleanCalledNever() throws Exception {
        // setup
        final Path file = createTestFile(100);
        // test
        try (MockedStatic<ByteBufferCleaner> mocked = Mockito.mockStatic(ByteBufferCleaner.class);
                InputStream stream = MemoryMappedFileInputStream.builder().setPath(file).setClean(false).get()) {
            stream.close();
            mocked.verify(() -> ByteBufferCleaner.sunClean(any(ByteBuffer.class)), never());
        }
    }

    @Test
    void testCleanCalledOnlyOnce() throws Exception {
        // setup
        final Path file = createTestFile(100);
        // test
        try (MockedStatic<ByteBufferCleaner> mocked = Mockito.mockStatic(ByteBufferCleaner.class);
             InputStream stream = MemoryMappedFileInputStream.builder().setPath(file).setClean(true).get()) {
            stream.close();
            stream.close();
            mocked.verify(() -> ByteBufferCleaner.clean(any(ByteBuffer.class), eq(true)), Mockito.times(1));
        }
    }

    @Test
    void testDefaultCleanIsTrue() throws Exception {
        // setup
        final Path file = createTestFile(100);
        // test
        try (MockedStatic<ByteBufferCleaner> mocked = Mockito.mockStatic(ByteBufferCleaner.class);
             InputStream stream = MemoryMappedFileInputStream.builder().setPath(file).get()) {
            stream.close();
            mocked.verify(() -> ByteBufferCleaner.clean(any(ByteBuffer.class), eq(true)));
        }
    }

    @Test
    void testEmptyFile() throws IOException {
        // setup
        final Path file = createTestFile(0);
        // test
        try (InputStream inputStream = newInputStream(file)) {
            // verify
            assertArrayEquals(EMPTY_BYTE_ARRAY, IOUtils.toByteArray(inputStream));
        }
    }

    @Test
    void testLargerFile() throws IOException {
        // setup
        final Path file = createTestFile(1024 * 1024);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = newInputStream(file)) {
            // verify
            assertArrayEquals(expectedData, IOUtils.toByteArray(inputStream));
        }
    }

    @Test
    void testReadAfterClose() throws IOException {
        // setup
        final Path file = createTestFile(1 * 1024 * 1024);
        // test
        try (InputStream inputStream = newInputStream(file, 1024)) {
            inputStream.close();
            // verify
            assertThrows(IOException.class, () -> IOUtils.toByteArray(inputStream));
        }
    }

    @ParameterizedTest
    @MethodSource(AbstractInputStreamTest.ARRAY_LENGTHS_NAME)
    void testReadAfterClose(final int len) throws Exception {
        final Path file = createTestFile(len);
        try (InputStream inputStream = newInputStream(file, 1024)) {
            inputStream.close();
            assertThrows(IOException.class, inputStream::read);
        }
    }

    @Test
    void testReadSingleByte() throws IOException {
        // setup
        final Path file = createTestFile(2);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = newInputStream(file, 1024)) {
            final int b1 = inputStream.read();
            final int b2 = inputStream.read();
            assertEquals(-1, inputStream.read());
            // verify
            assertArrayEquals(expectedData, new byte[] {(byte) b1, (byte) b2});
        }
    }

    @Test
    void testReadSingleByteIsUnsigned() throws IOException {
        final byte[] expectedData = { 0x00, 0x01, 0x7F, (byte) 0x80, (byte) 0xAB, (byte) 0xFE, (byte) 0xFF };
        final Path file = Files.write(Files.createTempFile(tempDir, null, null), expectedData);
        try (InputStream inputStream = newInputStream(file, 4)) {
            for (final byte expected : expectedData) {
                assertEquals(expected & 0xFF, inputStream.read());
            }
            assertEquals(IOUtils.EOF, inputStream.read());
        }
    }

    @Test
    void testSkipAfterFileRegrowth() throws IOException {
        final Path path = createTestFile(4);
        try (FileChannel writer = FileChannel.open(path, StandardOpenOption.WRITE);
             InputStream input = newInputStream(path, 2)) {
            // Skip to EOF without creating a mapping, so truncation is supported on all platforms.
            assertEquals(4, input.skip(4));
            writer.truncate(1);
            assertEquals(0, input.skip(1));
            writer.position(4);
            writer.write(ByteBuffer.wrap(new byte[] {11, 12}));
            assertEquals(11, input.read());
            assertEquals(12, input.read());
            assertEquals(0, input.available());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "0, 1",
        "1, 1",
        "7, 1",
        "8, 1",
        "0, 9223372036854775807",
        "1, 9223372036854775807",
        "1, 0",
        "1, -1",
        "1, -9223372036854775808"
    })
    void testSkipAfterTruncation(final int newLength, final long request) throws IOException {
        final Path path = createTestFile(8);
        try (FileChannel writer = FileChannel.open(path, StandardOpenOption.WRITE);
             InputStream input = newInputStream(path, 2)) {
            // No mapped buffer is created before truncating the file.
            assertEquals(8, input.skip(8));
            writer.truncate(newLength);
            assertEquals(0, input.skip(request));
            assertEquals(0, input.skip(1));
            assertEquals(0, input.available());
            assertEquals(-1, input.read());
            assertEquals(newLength, writer.size());
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 0, 1, 3, 4, Long.MAX_VALUE})
    void testSkipAfterTruncationWithBufferedBytes(final long request) throws IOException {
        final Path path = Files.write(tempDir.resolve("buffered.bin"), new byte[] {1, 2, 3, 4, 5, 6});
        final FileChannel channel = Mockito.mock(FileChannel.class);
        try (FileChannel actualChannel = FileChannel.open(path, StandardOpenOption.READ);
             MockedStatic<FileChannel> channels = Mockito.mockStatic(FileChannel.class)) {
            final List<ByteBuffer> mappings = new ArrayList<>();
            // Simulate truncation through size(), leaving the actual mappings accessible on every platform.
            channels.when(() -> FileChannel.open(path, StandardOpenOption.READ)).thenReturn(channel);
            Mockito.when(channel.size()).thenReturn(6L);
            Mockito.when(channel.map(Mockito.eq(FileChannel.MapMode.READ_ONLY), Mockito.anyLong(), Mockito.anyLong())).thenAnswer(invocation -> {
                final ByteBuffer mapping = actualChannel.map(FileChannel.MapMode.READ_ONLY, invocation.getArgument(1), invocation.getArgument(2));
                mappings.add(mapping);
                return mapping;
            });
            try (InputStream input = MemoryMappedFileInputStream.builder().setPath(path).setBufferSize(4).setClean(false).get()) {
                assertEquals(1, input.read());
                Mockito.when(channel.size()).thenReturn(1L);
                final long expectedSkip = request <= 0 ? 0 : Math.min(3, request);
                assertEquals(expectedSkip, input.skip(request));
                assertEquals(3 - expectedSkip, input.available());
                Mockito.when(channel.size()).thenReturn(6L);
                for (long value = 2 + expectedSkip; value <= 6; value++) {
                    assertEquals(value, input.read());
                }
                assertEquals(-1, input.read());
                assertEquals(0, input.skip(1));
            } finally {
                // Release mappings discarded at EOF as well as the last buffer, after all stream access has stopped.
                for (final ByteBuffer mapping : mappings) {
                    ByteBufferCleaner.clean(mapping, true);
                }
            }
        }
    }

    @Test
    void testSkipAtStart() throws IOException {
        // setup
        final Path file = createTestFile(100);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = newInputStream(file, 10)) {
            assertEquals(1, inputStream.skip(1));
            final byte[] data = IOUtils.toByteArray(inputStream);
            // verify
            assertArrayEquals(Arrays.copyOfRange(expectedData, 1, expectedData.length), data);
        }
    }

    @Test
    void testSkipClosedStream() throws IOException {
        final Path file = createTestFile(1);
        try (InputStream input = newInputStream(file)) {
            input.close();
            assertThrows(IOException.class, () -> input.skip(1));
        }
    }

    @Test
    void testSkipEmpty() throws IOException {
        // setup
        final Path file = createTestFile(0);
        // test
        try (InputStream inputStream = newInputStream(file)) {
            assertEquals(0, inputStream.skip(5));
            // verify
            assertArrayEquals(EMPTY_BYTE_ARRAY, IOUtils.toByteArray(inputStream));
        }
    }

    @Test
    void testSkipInCurrentBuffer() throws IOException {
        // setup
        final Path file = createTestFile(100);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = newInputStream(file, 10)) {
            IOUtils.toByteArray(inputStream, 5);
            assertEquals(3, inputStream.skip(3));
            final byte[] data = IOUtils.toByteArray(inputStream);
            // verify
            assertArrayEquals(Arrays.copyOfRange(expectedData, 8, expectedData.length), data);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {-5, -1, 0})
    void testSkipNoop(final int amountToSkip) throws IOException {
        // setup
        final Path file = createTestFile(10);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = newInputStream(file)) {
            assertEquals(0, inputStream.skip(amountToSkip));
            // verify
            assertArrayEquals(expectedData, IOUtils.toByteArray(inputStream));
        }
    }

    @Test
    void testSkipOutOfCurrentBuffer() throws IOException {
        // setup
        final Path file = createTestFile(100);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = newInputStream(file, 10)) {
            IOUtils.toByteArray(inputStream, 5);
            assertEquals(6, inputStream.skip(6));
            final byte[] data = IOUtils.toByteArray(inputStream);
            // verify
            assertArrayEquals(Arrays.copyOfRange(expectedData, 11, expectedData.length), data);
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {96, Long.MAX_VALUE})
    void testSkipPastEof(final long request) throws IOException {
        // setup
        final Path file = createTestFile(100);
        // test
        try (InputStream inputStream = newInputStream(file, 10)) {
            IOUtils.toByteArray(inputStream, 5);
            assertEquals(95, inputStream.skip(request));
            // verify
            assertArrayEquals(EMPTY_BYTE_ARRAY, IOUtils.toByteArray(inputStream));
        }
    }

    @Test
    void testSkipToEndOfCurrentBuffer() throws IOException {
        // setup
        final Path file = createTestFile(100);
        final byte[] expectedData = Files.readAllBytes(file);

        // test
        try (InputStream inputStream = newInputStream(file, 10)) {
            IOUtils.toByteArray(inputStream, 5);
            assertEquals(5, inputStream.skip(5));
            final byte[] data = IOUtils.toByteArray(inputStream);
            // verify
            assertArrayEquals(Arrays.copyOfRange(expectedData, 10, expectedData.length), data);
        }
    }

    @Test
    void testSkipToEndOfCurrentBufferBuilder() throws IOException {
        // setup
        final Path file = createTestFile(100);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (MemoryMappedFileInputStream inputStream = MemoryMappedFileInputStream.builder().setPath(file).setBufferSize(10).get()) {
            assertEquals(10, inputStream.getBufferSize());
            IOUtils.toByteArray(inputStream, 5);
            assertEquals(5, inputStream.skip(5));
            final byte[] data = IOUtils.toByteArray(inputStream);
            // verify
            assertArrayEquals(Arrays.copyOfRange(expectedData, 10, expectedData.length), data);
        }
    }

    @Test
    void testSmallFileBuilder() throws IOException {
        // setup
        final Path file = createTestFile(100);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = MemoryMappedFileInputStream.builder().setFile(file.toFile()).get()) {
            // verify
            assertArrayEquals(expectedData, IOUtils.toByteArray(inputStream));
        }
    }

    @Test
    void testSmallPath() throws IOException {
        // setup
        final Path file = createTestFile(100);
        final byte[] expectedData = Files.readAllBytes(file);

        // test
        try (InputStream inputStream = newInputStream(file)) {
            // verify
            assertArrayEquals(expectedData, IOUtils.toByteArray(inputStream));
        }
    }

    @Test
    void testSmallPathBuilder() throws IOException {
        // setup
        final Path file = createTestFile(100);
        final byte[] expectedData = Files.readAllBytes(file);
        // test
        try (InputStream inputStream = MemoryMappedFileInputStream.builder().setPath(file).get()) {
            // verify
            assertArrayEquals(expectedData, IOUtils.toByteArray(inputStream));
        }
    }
}
