/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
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
import static org.junit.jupiter.api.Assertions.assertTrue;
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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Tests functionality of {@link BufferedFileChannelInputStream}.
 *
 * This class was ported and adapted from Apache Spark commit 933dc6cb7b3de1d8ccaf73d124d6eb95b947ed19 where it was called
 * {@code BufferedFileChannelInputStreamSuite}.
 */
class BufferedFileChannelInputStreamTest extends AbstractInputStreamTest {

    @SuppressWarnings("resource")
    @BeforeEach
    public void setUpInputStreams() throws IOException {
        // @formatter:off
        inputStreams = new InputStream[] {
            new BufferedFileChannelInputStream(InputPath), // default
            new BufferedFileChannelInputStream(InputPath, 123), // small, unaligned buffer size
            BufferedFileChannelInputStream.builder().setPath(InputPath).get(), // default
            BufferedFileChannelInputStream.builder().setPath(InputPath).setBufferSize(123).get(), // small, unaligned buffer size
            BufferedFileChannelInputStream.builder().setURI(InputPath.toUri()).setBufferSize(1024).get(), // URI and buffer size
            BufferedFileChannelInputStream.builder().setPath(InputPath).setOpenOptions(StandardOpenOption.READ).get(), // open options
            BufferedFileChannelInputStream.builder().setFileChannel(FileChannel.open(InputPath)).get(), // FileChannel
        };
        //@formatter:on
    }

    @Override
    @Test
    void testAvailableAfterOpen() throws Exception {
        for (final InputStream inputStream : inputStreams) {
            assertTrue(inputStream.available() > 0);
        }
    }

    @Test
    void testBuilderGet() {
        // java.lang.IllegalStateException: origin == null
        assertThrows(IllegalStateException.class, () -> BufferedFileChannelInputStream.builder().get());
    }

    @Test
    void testCleanCalledNever() throws Exception {
        // test
        try (MockedStatic<ByteBufferCleaner> mocked = Mockito.mockStatic(ByteBufferCleaner.class);
                InputStream stream = BufferedFileChannelInputStream.builder().setPath(InputPath).setClean(false).get()) {
            stream.close();
            mocked.verify(() -> ByteBufferCleaner.sunClean(any(ByteBuffer.class)), never());
        }
    }

    /**
     * Tests that the {@code clean(ByteBuffer)} method only performs buffer cleaning once, even when {@link BufferedFileChannelInputStream#close()} is invoked
     * multiple times. The private {@code clean} boolean field is inspected via reflection: it must be {@code false} before any close, {@code true} after the
     * first close, and remain {@code true} after a second close, confirming that {@code ByteBufferCleaner.clean()} is never called more than once.
     */
    @Test
    void testCleanCalledOnlyOnce() throws Exception {
        try (MockedStatic<ByteBufferCleaner> mocked = Mockito.mockStatic(ByteBufferCleaner.class);
                InputStream stream = BufferedFileChannelInputStream.builder().setPath(InputPath).setClean(true).get()) {
            stream.close();
            stream.close();
            mocked.verify(() -> ByteBufferCleaner.clean(any(ByteBuffer.class), eq(true)), Mockito.times(1));
        }
    }

    @Test
    void testDefaultCleanIsTrue() throws Exception {
        try (MockedStatic<ByteBufferCleaner> mocked = Mockito.mockStatic(ByteBufferCleaner.class);
                InputStream stream = BufferedFileChannelInputStream.builder().setPath(InputPath).get()) {
            stream.close();
            mocked.verify(() -> ByteBufferCleaner.clean(any(ByteBuffer.class), eq(true)));
        }
    }

    @Test
    void testReadAfterClose() throws Exception {
        for (final InputStream inputStream : inputStreams) {
            inputStream.close();
            assertThrows(IOException.class, inputStream::read);
        }
    }

    @Test
    void testSkipAfterTruncationPreservesPosition(@TempDir final Path directory) throws IOException {
        final Path path = Files.write(directory.resolve("truncated.bin"), new byte[] {1, 2, 3, 4, 5, 6});
        try (FileChannel writer = FileChannel.open(path, StandardOpenOption.WRITE);
             FileChannel channel = FileChannel.open(path, StandardOpenOption.READ);
             InputStream input = BufferedFileChannelInputStream.builder().setFileChannel(channel).setBufferSize(4).get()) {
            assertEquals(1, input.read());
            assertEquals(4, channel.position());
            writer.truncate(1);
            // The three bytes already buffered can still be skipped, but the channel must not move backward.
            assertEquals(3, input.skip(Long.MAX_VALUE));
            assertEquals(4, channel.position());
            assertEquals(0, input.skip(1));
            assertEquals(0, input.available());
            writer.position(4);
            writer.write(ByteBuffer.wrap(new byte[] {11, 12}));
            assertEquals(11, input.read());
            assertEquals(12, input.read());
            assertEquals(-1, input.read());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "0, 0, 1, 0, 0",
        "0, 1, 1, 0, 1",
        "3, 0, 1, 1, 1",
        "3, 1, 1, 1, 2",
        "3, 1, 9223372036854775807, 2, 3",
        "3, 3, 9223372036854775807, 0, 3",
        "3, 4, 1, 0, 4",
        "3, 4, 9223372036854775807, 0, 4",
        "3, 2147483649, 1, 0, 2147483649",
        "3, 4, 0, 0, 4",
        "3, 4, -1, 0, 4",
        "3, 4, -9223372036854775808, 0, 4"
    })
    void testSkipAtFilePositions(final int size, final long position, final long request, final long expectedSkip, final long expectedPosition,
            @TempDir final Path directory) throws IOException {
        final Path path = Files.write(directory.resolve("skip.bin"), new byte[size]);
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.READ);
             InputStream input = BufferedFileChannelInputStream.builder().setFileChannel(channel).setBufferSize(2).get()) {
            channel.position(position);
            assertEquals(expectedSkip, input.skip(request));
            assertEquals(expectedPosition, channel.position());
            assertEquals(size, channel.size());
        }
    }

    @Test
    void testSkipClosedChannel(@TempDir final Path directory) throws IOException {
        final Path path = Files.write(directory.resolve("closed.bin"), new byte[] {1});
        try (InputStream input = BufferedFileChannelInputStream.builder().setPath(path).get()) {
            input.close();
            assertThrows(IOException.class, () -> input.skip(1));
        }
    }

    @ParameterizedTest
    @CsvSource({
        "9223372036854775807, 9223372036854775805, 1, 1",
        "9223372036854775807, 9223372036854775805, 2, 2",
        "9223372036854775807, 9223372036854775805, 9223372036854775807, 2",
        "9223372036854775807, 9223372036854775807, 1, 0",
        "0, 9223372036854775807, 9223372036854775807, 0"
    })
    void testSkipLongPositions(final long size, final long position, final long request, final long expectedSkip) throws IOException {
        // Simulate large positions without requiring a huge file or platform-specific seek support.
        final FileChannel channel = Mockito.mock(FileChannel.class);
        Mockito.when(channel.position()).thenReturn(position);
        Mockito.when(channel.size()).thenReturn(size);
        try (InputStream input = BufferedFileChannelInputStream.builder().setFileChannel(channel).setBufferSize(2).get()) {
            assertEquals(expectedSkip, input.skip(request));
            if (expectedSkip == 0) {
                Mockito.verify(channel, never()).position(Mockito.anyLong());
            } else {
                Mockito.verify(channel).position(position + expectedSkip);
            }
        }
    }
}
