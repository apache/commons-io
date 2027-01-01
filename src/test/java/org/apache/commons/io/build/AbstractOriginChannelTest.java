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

package org.apache.commons.io.build;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.ByteBuffer;
import java.nio.channels.AsynchronousFileChannel;
import java.nio.channels.Channel;
import java.nio.channels.Channels;
import java.nio.channels.NonWritableChannelException;
import java.nio.channels.SeekableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.build.AbstractOrigin.ByteArrayOrigin;
import org.apache.commons.io.build.AbstractOrigin.ChannelOrigin;
import org.apache.commons.io.build.AbstractOrigin.CharSequenceOrigin;
import org.apache.commons.io.build.AbstractOrigin.FileOrigin;
import org.apache.commons.io.build.AbstractOrigin.InputStreamOrigin;
import org.apache.commons.io.build.AbstractOrigin.OutputStreamOrigin;
import org.apache.commons.io.build.AbstractOrigin.PathOrigin;
import org.apache.commons.io.build.AbstractOrigin.RandomAccessFileOrigin;
import org.apache.commons.io.build.AbstractOrigin.ReaderOrigin;
import org.apache.commons.io.build.AbstractOrigin.URIOrigin;
import org.apache.commons.io.build.AbstractOrigin.WriterOrigin;
import org.apache.commons.io.test.ThrowOnCloseInputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests channel access and resource ownership in {@link AbstractOrigin#getChannel(Class, OpenOption...)}.
 */
class AbstractOriginChannelTest {

    private static final Path PATH = Paths.get(AbstractOriginTest.FILE_NAME_RO);

    private static UnsupportedOperationException assertChannelRejected(final AbstractOrigin<?, ?> origin) {
        return assertThrows(UnsupportedOperationException.class, () -> origin.getChannel(AsynchronousFileChannel.class));
    }

    private static void assertReadOnlyChannel(final AbstractOrigin<?, ?> origin, final OpenOption... options) throws IOException {
        final byte[] expected = origin.getByteArray().clone();
        try (SeekableByteChannel channel = origin.getChannel(SeekableByteChannel.class, options)) {
            channel.position(1);
            assertThrows(NonWritableChannelException.class, () -> channel.write(ByteBuffer.wrap(new byte[] { 42 })));
            assertThrows(NonWritableChannelException.class, () -> channel.truncate(0));
            assertEquals(1, channel.position());
            assertEquals(expected.length, channel.size());
            final ByteBuffer buffer = ByteBuffer.allocate(expected.length);
            channel.position(0);
            assertEquals(expected.length, channel.read(buffer));
            assertArrayEquals(expected, buffer.array());
            assertArrayEquals(expected, origin.getByteArray());
        }
    }

    static Stream<AbstractOrigin<?, ?>> readOnlyOrigins() {
        return Stream.of(new ByteArrayOrigin(new byte[] { 1, 2, 3 }), new CharSequenceOrigin("abc"));
    }

    private Channel openedChannel;

    private void assertChannelClosed(final AbstractOrigin<?, ?> origin) throws IOException {
        try {
            assertChannelRejected(origin);
            assertNotNull(openedChannel);
            assertFalse(openedChannel.isOpen());
        } finally {
            IOUtils.close(openedChannel);
        }
    }

    @Test
    void testCloseFailureSuppressed() {
        final URIOrigin origin = new URIOrigin(PATH.toUri()) {
            @Override
            protected Channel getChannel(final OpenOption... options) {
                return Channels.newChannel(new ThrowOnCloseInputStream());
            }
        };
        final UnsupportedOperationException exception = assertChannelRejected(origin);
        assertEquals(1, exception.getSuppressed().length);
        assertInstanceOf(IOException.class, exception.getSuppressed()[0]);
    }

    @Test
    void testClosesFileChannel() throws IOException {
        assertChannelClosed(new FileOrigin(PATH.toFile()) {
            @Override
            protected Channel getChannel(final OpenOption... options) throws IOException {
                openedChannel = super.getChannel(options);
                return openedChannel;
            }
        });
    }

    @Test
    void testClosesPathChannel() throws IOException {
        assertChannelClosed(new PathOrigin(PATH) {
            @Override
            protected Channel getChannel(final OpenOption... options) throws IOException {
                openedChannel = super.getChannel(options);
                return openedChannel;
            }
        });
    }

    @Test
    void testClosesURIChannel() throws IOException {
        assertChannelClosed(new URIOrigin(PATH.toUri()) {
            @Override
            protected Channel getChannel(final OpenOption... options) throws IOException {
                openedChannel = super.getChannel(options);
                return openedChannel;
            }
        });
    }

    @Test
    void testGetChannelUnsupportedByDefault() {
        class TestOrigin extends AbstractOrigin<Path, TestOrigin> {
            TestOrigin() {
                super(PATH);
            }
        }
        assertThrows(UnsupportedOperationException.class, () -> new TestOrigin().getChannel(Channel.class));
    }

    @Test
    void testKeepsChannelOpen() throws IOException {
        try (SeekableByteChannel channel = Files.newByteChannel(PATH)) {
            assertChannelRejected(new ChannelOrigin(channel));
            assertTrue(channel.isOpen());
        }
    }

    @Test
    void testKeepsRandomAccessFileOpen() throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(PATH.toFile(), "r")) {
            assertChannelRejected(new RandomAccessFileOrigin(file));
            assertEquals('1', file.read());
        }
    }

    @Test
    void testKeepsReaderAndWriterOpen() throws IOException {
        try (StringReader reader = new StringReader("a"); BufferedWriter writer = new BufferedWriter(new StringWriter())) {
            assertChannelRejected(new ReaderOrigin(reader));
            assertEquals('a', reader.read());
            assertChannelRejected(new WriterOrigin(writer));
            writer.write('a');
        }
    }

    @Test
    void testKeepsStreamsOpen(@TempDir final Path dir) throws IOException {
        try (InputStream input = Files.newInputStream(PATH); OutputStream output = Files.newOutputStream(dir.resolve("out"))) {
            assertChannelRejected(new InputStreamOrigin(input));
            assertEquals('1', input.read());
            assertChannelRejected(new OutputStreamOrigin(output));
            output.write('a');
        }
    }

    @ParameterizedTest
    @MethodSource("readOnlyOrigins")
    void testReadOnlyChannel(final AbstractOrigin<?, ?> origin) throws IOException {
        assertReadOnlyChannel(origin, StandardOpenOption.READ);
    }

    @ParameterizedTest
    @MethodSource("readOnlyOrigins")
    void testReadOnlyChannelByDefault(final AbstractOrigin<?, ?> origin) throws IOException {
        assertReadOnlyChannel(origin);
    }

    @ParameterizedTest
    @MethodSource("readOnlyOrigins")
    void testReadOnlyChannelRejectsWriteOptions(final AbstractOrigin<?, ?> origin) {
        assertThrows(UnsupportedOperationException.class, () -> origin.getChannel(SeekableByteChannel.class, StandardOpenOption.APPEND));
        assertThrows(UnsupportedOperationException.class,
                () -> origin.getChannel(SeekableByteChannel.class, StandardOpenOption.READ, StandardOpenOption.WRITE));
    }

    @ParameterizedTest
    @MethodSource("readOnlyOrigins")
    void testReadOnlyChannelThroughWritableByteChannel(final AbstractOrigin<?, ?> origin) throws IOException {
        try (WritableByteChannel channel = origin.getChannel(WritableByteChannel.class)) {
            assertThrows(NonWritableChannelException.class, () -> channel.write(ByteBuffer.allocate(1)));
        }
    }
}
