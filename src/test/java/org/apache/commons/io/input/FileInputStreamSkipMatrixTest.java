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
import java.nio.ByteBuffer;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Crosses five buffer states, six post-truncation lengths, and nine skip requests for each file stream (270 scenarios each).
 * Every scenario restores the file length and checks every remaining byte. Active mappings are never physically truncated.
 */
class FileInputStreamSkipMatrixTest {

    private static final byte[] DATA = {1, 2, 3, 4, 5, 6, 7, 8};
    private static final int[] LENGTHS = {0, 1, 3, 4, 5, 8};
    private static final long[] REQUESTS = {Long.MIN_VALUE, -1, 0, 1, 2, 3, 4, 5, Long.MAX_VALUE};

    @TempDir
    Path directory;

    /** Builds the logical bytes still accessible from the cache followed by the remaining file. */
    private int accessibleBytes(final int read, final int length) {
        final List<Integer> accessible = new ArrayList<>();
        if (read > 0) {
            for (int i = read; i < 4; i++) {
                accessible.add((int) DATA[i]);
            }
        }
        for (int i = read == 0 ? 0 : 4; i < length; i++) {
            accessible.add((int) DATA[i]);
        }
        return accessible.size();
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 0, 1, 2, 3, 4, 5, Long.MAX_VALUE})
    void testBufferedLongPositionsWithBufferedBytes(final long request) throws IOException {
        final long start = Long.MAX_VALUE - 5;
        final AtomicLong position = new AtomicLong(start);
        final FileChannel channel = Mockito.mock(FileChannel.class);
        Mockito.when(channel.isOpen()).thenReturn(true);
        Mockito.when(channel.size()).thenReturn(Long.MAX_VALUE);
        Mockito.when(channel.position()).thenAnswer(invocation -> position.get());
        Mockito.when(channel.position(Mockito.anyLong())).thenAnswer(invocation -> {
            position.set(invocation.getArgument(0));
            return channel;
        });
        Mockito.when(channel.read(Mockito.any(ByteBuffer.class))).thenAnswer(invocation -> {
            final ByteBuffer buffer = invocation.getArgument(0);
            final int index = (int) (position.get() - start);
            if (index == 5) {
                return -1;
            }
            final int count = Math.min(buffer.remaining(), 5 - index);
            buffer.put(DATA, index, count);
            position.addAndGet(count);
            return count;
        });
        try (InputStream input = BufferedFileChannelInputStream.builder().setFileChannel(channel).setBufferSize(4).get()) {
            assertEquals(1, input.read());
            assertEquals(Long.MAX_VALUE - 1, position.get());
            final long expected = request <= 0 ? 0 : Math.min(4, request);
            assertEquals(expected, input.skip(request));
            assertEquals(Long.MAX_VALUE - 1 + Math.max(0, expected - 3), position.get());
            for (int i = 1 + (int) expected; i < 5; i++) {
                assertEquals(DATA[i], input.read());
            }
            assertEquals(-1, input.read());
            assertEquals(Long.MAX_VALUE, position.get());
            assertEquals(0, input.skip(Long.MAX_VALUE));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4})
    void testBufferedTruncationAndRegrowth(final int read) throws IOException {
        final Path path = directory.resolve("buffered.bin");
        for (final int length : LENGTHS) {
            for (final long request : REQUESTS) {
                Files.write(path, DATA);
                try (FileChannel writer = FileChannel.open(path, StandardOpenOption.WRITE);
                     FileChannel channel = FileChannel.open(path, StandardOpenOption.READ);
                     InputStream input = BufferedFileChannelInputStream.builder().setFileChannel(channel).setBufferSize(4).get()) {
                    for (int i = 0; i < read; i++) {
                        assertEquals(DATA[i], input.read());
                    }
                    writer.truncate(length);
                    final long expected = request <= 0 ? 0 : Math.min(request, accessibleBytes(read, length));
                    final String context = "read=" + read + ", length=" + length + ", skip=" + request;
                    assertEquals(expected, input.skip(request), context);
                    assertEquals(length, channel.size(), context);
                    writer.position(0);
                    final ByteBuffer contents = ByteBuffer.wrap(DATA);
                    while (contents.hasRemaining()) {
                        writer.write(contents);
                    }
                    for (int i = read + (int) expected; i < DATA.length; i++) {
                        assertEquals(DATA[i], input.read(), context);
                    }
                    assertEquals(-1, input.read(), context);
                    assertEquals(0, input.skip(1), context);
                    assertEquals(DATA.length, channel.position(), context);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 0, 1, Long.MAX_VALUE})
    void testClosedSkipPolicies(final long request) throws IOException {
        final Path path = Files.write(directory.resolve("closed.bin"), DATA);
        try (InputStream buffered = BufferedFileChannelInputStream.builder().setPath(path).get();
             InputStream mapped = MemoryMappedFileInputStream.builder().setPath(path).get()) {
            buffered.close();
            mapped.close();
            if (request <= 0) {
                assertEquals(0, buffered.skip(request));
            } else {
                assertThrows(IOException.class, () -> buffered.skip(request));
            }
            assertThrows(IOException.class, () -> mapped.skip(request));
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 0, 1, 2, 3, Long.MAX_VALUE})
    void testMappedLongPositions(final long request) throws IOException {
        final Path path = Files.write(directory.resolve("large-position.bin"), DATA);
        final FileChannel channel = Mockito.mock(FileChannel.class);
        try (FileChannel actual = FileChannel.open(path, StandardOpenOption.READ);
             MockedStatic<FileChannel> channels = Mockito.mockStatic(FileChannel.class)) {
            final MappedByteBuffer mapping = actual.map(FileChannel.MapMode.READ_ONLY, 0, 2);
            channels.when(() -> FileChannel.open(path, StandardOpenOption.READ)).thenReturn(channel);
            Mockito.when(channel.size()).thenReturn(Long.MAX_VALUE);
            Mockito.when(channel.map(FileChannel.MapMode.READ_ONLY, Long.MAX_VALUE - 2, 2)).thenReturn(mapping);
            try (InputStream input = MemoryMappedFileInputStream.builder().setPath(path).setBufferSize(4).setClean(false).get()) {
                assertEquals(Long.MAX_VALUE - 2, input.skip(Long.MAX_VALUE - 2));
                assertEquals(1, input.read());
                assertEquals(request <= 0 ? 0 : 1, input.skip(request));
                if (request <= 0) {
                    assertEquals(2, input.read());
                }
                assertEquals(-1, input.read());
                assertEquals(0, input.skip(Long.MAX_VALUE));
                Mockito.when(channel.size()).thenReturn(0L);
                assertEquals(0, input.skip(Long.MAX_VALUE));
                Mockito.when(channel.size()).thenReturn(Long.MAX_VALUE);
                assertEquals(-1, input.read());
                Mockito.verify(channel, Mockito.times(1)).map(Mockito.eq(FileChannel.MapMode.READ_ONLY), Mockito.anyLong(), Mockito.anyLong());
            } finally {
                ByteBufferCleaner.clean(mapping, true);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4})
    void testMappedTruncationAndRegrowth(final int read) throws IOException {
        final Path path = Files.write(directory.resolve("mapped.bin"), DATA);
        try (FileChannel actual = FileChannel.open(path, StandardOpenOption.READ);
             MockedStatic<FileChannel> channels = Mockito.mockStatic(FileChannel.class)) {
            for (final int length : LENGTHS) {
                for (final long request : REQUESTS) {
                    final FileChannel channel = Mockito.mock(FileChannel.class);
                    final List<ByteBuffer> mappings = new ArrayList<>();
                    channels.when(() -> FileChannel.open(path, StandardOpenOption.READ)).thenReturn(channel);
                    Mockito.when(channel.size()).thenReturn((long) DATA.length);
                    Mockito.when(channel.map(Mockito.eq(FileChannel.MapMode.READ_ONLY), Mockito.anyLong(), Mockito.anyLong())).thenAnswer(invocation -> {
                        final ByteBuffer buffer = actual.map(FileChannel.MapMode.READ_ONLY, invocation.getArgument(1), invocation.getArgument(2));
                        mappings.add(buffer);
                        return buffer;
                    });
                    // Keep the real file intact. Report truncation via size(), and release every mapping after the stream closes.
                    try (InputStream input = MemoryMappedFileInputStream.builder().setPath(path).setBufferSize(4).setClean(false).get()) {
                        for (int i = 0; i < read; i++) {
                            assertEquals(DATA[i], input.read());
                        }
                        Mockito.when(channel.size()).thenReturn((long) length);
                        final long expected = request <= 0 ? 0 : Math.min(request, accessibleBytes(read, length));
                        final String context = "read=" + read + ", length=" + length + ", skip=" + request;
                        assertEquals(expected, input.skip(request), context);
                        Mockito.when(channel.size()).thenReturn((long) DATA.length);
                        for (int i = read + (int) expected; i < DATA.length; i++) {
                            assertEquals(DATA[i], input.read(), context);
                        }
                        assertEquals(0, input.available(), context);
                        assertEquals(-1, input.read(), context);
                        assertEquals(0, input.skip(1), context);
                    } finally {
                        // Cleaning is deferred until no stream can access a mapping, including mappings discarded at EOF.
                        for (final ByteBuffer mapping : mappings) {
                            ByteBufferCleaner.clean(mapping, true);
                        }
                    }
                }
            }
        }
    }
}
