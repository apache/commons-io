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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.build.AbstractOrigin.AbstractRandomAccessFileOrigin;
import org.apache.commons.io.function.IOFunction;
import org.apache.commons.io.output.ByteArrayOutputStream;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests {@link AbstractOrigin} and subclasses.
 *
 * @param <T> The type of the wrapped object.
 * @param <B> The concrete origin subclass.
 */
public abstract class AbstractOriginTest<T, B extends AbstractOrigin<T, B>> {

    protected static final String FILE_RES_RO = "/org/apache/commons/io/test-file-20byteslength.bin";
    protected static final String FILE_NAME_RO = "src/test/resources" + FILE_RES_RO;
    protected static final String FILE_NAME_RW = AbstractOriginTest.class.getSimpleName() + ".txt";
    private static final int RO_LENGTH = 20;

    protected AbstractOrigin<T, B> originRo;
    protected AbstractOrigin<T, B> originRw;

    @TempDir
    protected Path tempPath;

    @BeforeEach
    void beforeEach() throws IOException {
        setOriginRo(newOriginRo());
        resetOriginRw();
        setOriginRw(newOriginRw());
    }

    private void checkRandomAccessFileAfterClose(final AbstractOrigin<T, B> origin, final OpenOption... options) throws IOException {
        try (RandomAccessFile file = origin.getRandomAccessFile(options)) {
            if (origin instanceof AbstractRandomAccessFileOrigin<?, ?>) {
                assertSame(origin.get(), file);
                assertFalse(file.getFD().valid());
            } else {
                assertTrue(file.getFD().valid());
            }
        }
    }

    private void checkRead(final ReadableByteChannel channel, final byte[] expected) throws IOException {
        final ByteBuffer buffer = ByteBuffer.allocate(expected.length);
        checkTransfer(buffer, channel::read);
        assertArrayEquals(expected, buffer.array());
        buffer.clear();
        assertEquals(IOUtils.EOF, channel.read(buffer));
    }

    private void checkReader(final Charset charset) throws IOException {
        final Charset encoding = charset != null ? charset : Charset.defaultCharset();
        final String text = encoding.newEncoder().canEncode('\u00e9') ? "caf\u00e9" : "cafe";
        final B origin = newReaderOrigin(text, encoding);
        try (Reader reader = origin.getReader(charset)) {
            assertNotNull(reader);
            assertEquals(text, IOUtils.toString(reader), () -> "charset = " + charset);
        } finally {
            closeOrigin(origin);
        }
    }

    private void checkTransfer(final ByteBuffer buffer, final IOFunction<ByteBuffer, Integer> transfer) throws IOException {
        while (buffer.hasRemaining()) {
            final int position = buffer.position();
            final int count = transfer.apply(buffer);
            assertTrue(count > 0, () -> "Expected a positive byte count, got " + count);
            assertEquals(buffer.position() - position, count);
        }
        assertEquals(buffer.capacity(), buffer.position());
    }

    private void checkWriter(final Charset charset) throws IOException {
        final Charset expectedCharset = charset != null ? charset : Charset.defaultCharset();
        final String text = expectedCharset.newEncoder().canEncode('\u00e9') ? "caf\u00e9" : "cafe";
        try (Writer writer = getOriginRw().getWriter(charset)) {
            writer.write(text);
        }
        final byte[] expected = text.getBytes(expectedCharset);
        final T target = getOriginRw().get();
        if (target instanceof ByteArrayOutputStream) {
            assertArrayEquals(expected, ((ByteArrayOutputStream) target).toByteArray());
        } else {
            final Path path = tempPath.resolve(FILE_NAME_RW);
            assertArrayEquals(expected, Files.readAllBytes(path));
            Files.write(path, ArrayUtils.EMPTY_BYTE_ARRAY);
        }
    }

    @AfterEach
    void cleanup() {
        closeOrigin(getOriginRo());
        closeOrigin(getOriginRw());
    }

    private void closeOrigin(final AbstractOrigin<T, B> origin) {
        final T source = origin.get();
        if (source instanceof Closeable) {
            IOUtils.closeQuietly((Closeable) source);
        }
    }

    byte[] getFixtureByteArray() throws IOException {
        final T source = getOriginRo().get();
        if (source instanceof CharSequence || source instanceof Reader) {
            return getFixtureString().getBytes(Charset.defaultCharset());
        }
        return IOUtils.resourceToByteArray(FILE_RES_RO);
    }

    String getFixtureString() throws IOException {
        return IOUtils.resourceToString(FILE_RES_RO, StandardCharsets.UTF_8);
    }

    protected AbstractOrigin<T, B> getOriginRo() {
        return Objects.requireNonNull(originRo, "originRo");
    }

    protected AbstractOrigin<T, B> getOriginRw() {
        return Objects.requireNonNull(originRw, "originRw");
    }

    protected abstract B newOriginRo() throws IOException;

    protected abstract B newOriginRw() throws IOException;

    /**
     * Creates a fresh origin for testing {@link AbstractOrigin#getReader(Charset)}.
     *
     * @param text The expected reader content.
     * @param charset The charset to use for byte-based origins.
     * @return The origin containing the test text.
     * @throws IOException if an I/O error occurs.
     */
    protected B newReaderOrigin(final String text, final Charset charset) throws IOException {
        Files.write(tempPath.resolve(FILE_NAME_RW), text.getBytes(charset));
        return newOriginRw();
    }

    protected void resetOriginRw() throws IOException {
        // No-op
    }

    protected void setOriginRo(final AbstractOrigin<T, B> origin) {
        this.originRo = origin;
    }

    protected void setOriginRw(final AbstractOrigin<T, B> origin) {
        this.originRw = origin;
    }

    @Test
    void testGetByteArray() throws IOException {
        assertArrayEquals(getFixtureByteArray(), getOriginRo().getByteArray());
    }

    @Test
    void testGetByteArrayAt_0_0() throws IOException {
        assertArrayEquals(new byte[] {}, getOriginRo().getByteArray(0, 0));
    }

    @Test
    void testGetByteArrayAt_0_1() throws IOException {
        assertArrayEquals(new byte[] { getFixtureByteArray()[0] }, getOriginRo().getByteArray(0, 1));
    }

    @Test
    void testGetByteArrayAt_1_1() throws IOException {
        assertArrayEquals(new byte[] { getFixtureByteArray()[1] }, getOriginRo().getByteArray(1, 1));
    }

    @Test
    void testGetCharSequence() throws IOException {
        final CharSequence charSequence = getOriginRo().getCharSequence(StandardCharsets.UTF_8);
        assertNotNull(charSequence);
        assertEquals(getFixtureString(), charSequence.toString());
    }

    @Test
    void testGetCharSequenceNullCharset() throws IOException {
        assertEquals(new String(getFixtureByteArray(), Charset.defaultCharset()), getOriginRo().getCharSequence(null).toString());
    }

    @Test
    void testGetFile() throws IOException {
        testGetFile(getOriginRo().getFile(), RO_LENGTH);
        FileUtils.touch(getOriginRw().getFile());
        testGetFile(getOriginRw().getFile(), 0);
    }

    private void testGetFile(final File file, final long expectedLen) {
        assertNotNull(file);
        assertTrue(file.isFile(), file::toString);
        assertEquals(expectedLen, file.length(), file::toString);
    }

    @Test
    void testGetInputStream() throws IOException {
        try (InputStream inputStream = getOriginRo().getInputStream()) {
            assertNotNull(inputStream);
            assertArrayEquals(getFixtureByteArray(), IOUtils.toByteArray(inputStream));
        }
    }

    @Test
    void testGetOutputStream() throws IOException {
        try (OutputStream output = getOriginRw().getOutputStream()) {
            output.write(1);
            output.write(new byte[] { 0, -1 });
            output.write(2);
        }
        assertArrayEquals(new byte[] { 1, 0, -1, 2 }, Files.readAllBytes(tempPath.resolve(FILE_NAME_RW)));
    }

    @Test
    void testGetPath() throws IOException {
        testGetPath(getOriginRo().getPath(), RO_LENGTH);
        FileUtils.touch(getOriginRw().getPath().toFile());
        testGetPath(getOriginRw().getPath(), 0);
    }

    private void testGetPath(final Path path, final long expectedLen) throws IOException {
        assertNotNull(path);
        assertTrue(Files.isRegularFile(path), path::toString);
        assertEquals(expectedLen, Files.size(path), path::toString);
    }

    @Test
    void testGetRandomAccessFile() throws IOException {
        try (RandomAccessFile raf = getOriginRo().getRandomAccessFile()) {
            assertTrue(raf.getFD().valid());
        }
        checkRandomAccessFileAfterClose(getOriginRo());
        checkRandomAccessFileAfterClose(getOriginRo(), StandardOpenOption.READ);

        try (RandomAccessFile raf = getOriginRw().getRandomAccessFile(StandardOpenOption.WRITE)) {
            assertTrue(raf.getFD().valid());
            raf.write(1);
        }
        checkRandomAccessFileAfterClose(getOriginRw(), StandardOpenOption.READ, StandardOpenOption.WRITE);
    }

    @ParameterizedTest
    @EnumSource(StandardOpenOption.class)
    void testGetRandomAccessFile(final OpenOption openOption) throws IOException {
        try (RandomAccessFile raf = getOriginRw().getRandomAccessFile(openOption)) {
            assertTrue(raf.getFD().valid());
        }
        checkRandomAccessFileAfterClose(getOriginRw(), openOption);
    }

    @Test
    void testGetReadableByteChannel() throws IOException {
        final byte[] expected = getFixtureByteArray();
        try (ReadableByteChannel channel = getOriginRo().getChannel(ReadableByteChannel.class, StandardOpenOption.READ)) {
            final SeekableByteChannel seekable = channel instanceof SeekableByteChannel ? (SeekableByteChannel) channel : null;
            assertNotNull(channel);
            assertTrue(channel.isOpen());
            if (seekable != null) {
                assertEquals(0, seekable.position());
                assertEquals(expected.length, seekable.size());
            }
            checkRead(channel, expected);
            if (seekable != null) {
                assertEquals(expected.length, seekable.position());
            }
        }
    }

    @Test
    void testGetReader() throws IOException {
        final Charset defaultCharset = Charset.defaultCharset();
        checkReader(defaultCharset);
        checkReader(null);
        checkReader(defaultCharset.equals(StandardCharsets.UTF_16LE) ? StandardCharsets.UTF_8 : StandardCharsets.UTF_16LE);
    }

    @Test
    void testGetWritableByteChannel() throws IOException {
        final boolean supportsRead;
        try (WritableByteChannel channel = getOriginRw().getChannel(WritableByteChannel.class, StandardOpenOption.WRITE)) {
            supportsRead = channel instanceof ReadableByteChannel;
            final SeekableByteChannel seekable = channel instanceof SeekableByteChannel ? (SeekableByteChannel) channel : null;
            assertNotNull(channel);
            assertTrue(channel.isOpen());
            if (seekable != null) {
                assertEquals(0, seekable.position());
                assertEquals(0, seekable.size());
            }
            checkTransfer(ByteBuffer.wrap(getFixtureByteArray()), channel::write);
            if (seekable != null) {
                assertEquals(RO_LENGTH, seekable.position());
                assertEquals(RO_LENGTH, seekable.size());
            }
        }
        if (supportsRead) {
            setOriginRw(newOriginRw());
            try (ReadableByteChannel channel = getOriginRw().getChannel(ReadableByteChannel.class, StandardOpenOption.READ)) {
                assertNotNull(channel);
                assertTrue(channel.isOpen());
                checkRead(channel, getFixtureByteArray());
            }
        }
        setOriginRw(newOriginRw());
        try (WritableByteChannel channel = getOriginRw().getChannel(WritableByteChannel.class, StandardOpenOption.WRITE)) {
            final SeekableByteChannel seekable = channel instanceof SeekableByteChannel ? (SeekableByteChannel) channel : null;
            assertNotNull(channel);
            assertTrue(channel.isOpen());
            if (seekable != null) {
                seekable.position(RO_LENGTH);
                assertEquals(RO_LENGTH, seekable.position());
                assertEquals(RO_LENGTH, seekable.size());
                // Truncate
                final int newSize = RO_LENGTH / 2;
                seekable.truncate(newSize);
                assertEquals(newSize, seekable.position());
                assertEquals(newSize, seekable.size());
                // Rewind
                seekable.position(0);
                assertEquals(0, seekable.position());
            }
        }
    }

    @Test
    void testGetWriter() throws IOException {
        final Charset defaultCharset = Charset.defaultCharset();
        checkWriter(defaultCharset);
        setOriginRw(newOriginRw());
        checkWriter(null);
        setOriginRw(newOriginRw());
        checkWriter(defaultCharset.equals(StandardCharsets.UTF_16LE) ? StandardCharsets.UTF_8 : StandardCharsets.UTF_16LE);
    }

    @Test
    void testSize() throws IOException {
        assertEquals(RO_LENGTH, getOriginRo().size());
    }
}
