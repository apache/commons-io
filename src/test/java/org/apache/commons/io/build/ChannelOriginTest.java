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

import static java.nio.file.StandardOpenOption.READ;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.channels.Channel;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnmappableCharacterException;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import org.apache.commons.io.build.AbstractOrigin.ChannelOrigin;
import org.apache.commons.io.channels.FilterWritableByteChannel;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class ChannelOriginTest extends AbstractOriginTest<Channel, ChannelOrigin> {
    @Override
    protected ChannelOrigin newOriginRo() throws IOException {
        return new ChannelOrigin(Files.newByteChannel(Paths.get(FILE_NAME_RO), Collections.singleton(READ)));
    }

    @Override
    protected ChannelOrigin newOriginRw() throws IOException {
        return new ChannelOrigin(Files.newByteChannel(
                tempPath.resolve(FILE_NAME_RW),
                new HashSet<>(Arrays.asList(StandardOpenOption.READ, StandardOpenOption.WRITE))));
    }

    @Override
    protected void resetOriginRw() throws IOException {
        final Path rwPath = tempPath.resolve(FILE_NAME_RW);
        Files.write(rwPath, ArrayUtils.EMPTY_BYTE_ARRAY, StandardOpenOption.CREATE);
    }

    @Override
    @Test
    void testGetFile() {
        assertThrows(UnsupportedOperationException.class, super::testGetFile);
    }

    @Override
    @Test
    void testGetPath() {
        assertThrows(UnsupportedOperationException.class, super::testGetPath);
    }

    @Override
    @Test
    void testGetRandomAccessFile() {
        assertThrows(UnsupportedOperationException.class, super::testGetRandomAccessFile);
    }

    @Override
    @ParameterizedTest
    @EnumSource(StandardOpenOption.class)
    void testGetRandomAccessFile(final OpenOption openOption) {
        assertThrows(UnsupportedOperationException.class, () -> super.testGetRandomAccessFile(openOption));
    }

    @ParameterizedTest
    @ValueSource(ints = { 1, 4 })
    void testGetWriterPartialWrites(final int maxBytesPerWrite) throws IOException {
        final WritableByteChannel channel = new FilterWritableByteChannel<WritableByteChannel>(getOriginRw().getChannel(WritableByteChannel.class)) {
            @Override
            public int write(final ByteBuffer src) throws IOException {
                final ByteBuffer chunk = src.slice();
                chunk.limit(Math.min(chunk.remaining(), maxBytesPerWrite));
                final int count = super.write(chunk);
                src.position(src.position() + count);
                return count;
            }
        };
        final String text = "caf\u00e9";
        final Path path = tempPath.resolve(FILE_NAME_RW);
        try (Writer writer = new ChannelOrigin(channel).getWriter(StandardCharsets.UTF_8)) {
            writer.write(text);
            writer.flush();
            assertArrayEquals(text.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(path));
            writer.write(text);
        }
        assertFalse(channel.isOpen());
        assertArrayEquals((text + text).getBytes(StandardCharsets.UTF_8), Files.readAllBytes(path));
    }

    @Test
    void testGetWriterUnmappableCharacter() throws IOException {
        try (Writer writer = getOriginRw().getWriter(StandardCharsets.US_ASCII)) {
            assertThrows(UnmappableCharacterException.class, () -> writer.write("\u00e9"));
        }
    }

    @Test
    void testUnsupportedOperations_ReadableByteChannel() {
        final ReadableByteChannel channel = mock(ReadableByteChannel.class);
        final ChannelOrigin origin = new ChannelOrigin(channel);
        assertThrows(UnsupportedOperationException.class, origin::getOutputStream);
        assertThrows(UnsupportedOperationException.class, () -> origin.getWriter(null));
        assertThrows(UnsupportedOperationException.class, () -> origin.getChannel(WritableByteChannel.class));
        assertThrows(UnsupportedOperationException.class, origin::size);
    }

    @Test
    void testUnsupportedOperations_WritableByteChannel() {
        final Channel channel = mock(WritableByteChannel.class);
        final ChannelOrigin origin = new ChannelOrigin(channel);
        assertThrows(UnsupportedOperationException.class, origin::getInputStream);
        assertThrows(UnsupportedOperationException.class, () -> origin.getReader(null));
        assertThrows(UnsupportedOperationException.class, () -> origin.getChannel(ReadableByteChannel.class));
        assertThrows(UnsupportedOperationException.class, origin::size);
    }
}
