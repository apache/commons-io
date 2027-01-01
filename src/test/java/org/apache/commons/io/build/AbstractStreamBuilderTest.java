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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.build.AbstractOrigin.ByteArrayOrigin;
import org.apache.commons.io.function.IOBiConsumer;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.RandomUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link AbstractStreamBuilder}.
 */
class AbstractStreamBuilderTest {

    public static class Builder extends AbstractStreamBuilder<char[], Builder> {

        @Override
        public char[] get() {
            final char[] arr = new char[getBufferSize()];
            Arrays.fill(arr, 'a');
            return arr;
        }

    }

    /**
     * Supplies the configured builder and expected bytes while the origin is open.
     */
    @FunctionalInterface
    private interface BuilderFixture {

        void run(Builder builder, IOBiConsumer<Builder, byte[]> test) throws IOException;
    }

    private static final Charset OTHER_CHARSET = Charset.defaultCharset().equals(StandardCharsets.UTF_8) ? StandardCharsets.ISO_8859_1 : StandardCharsets.UTF_8;

    private static Stream<BuilderFixture> fileBasedFixtures() throws IOException {
        final Path path = Paths.get(AbstractOriginTest.FILE_NAME_RO);
        final byte[] expected = Files.readAllBytes(path);
        // @formatter:off
        return Stream.of(
                (b, test) -> test.accept(b.setByteArray(ArrayUtils.EMPTY_BYTE_ARRAY), ArrayUtils.EMPTY_BYTE_ARRAY),
                (b, test) -> test.accept(b.setByteArray(expected.clone()), expected),
                (b, test) -> test.accept(b.setFile(AbstractOriginTest.FILE_NAME_RO), expected),
                (b, test) -> test.accept(b.setFile(path.toFile()), expected),
                (b, test) -> test.accept(b.setPath(AbstractOriginTest.FILE_NAME_RO), expected),
                (b, test) -> test.accept(b.setPath(path), expected),
                (b, test) -> {
                    try (RandomAccessFile file = new RandomAccessFile(AbstractOriginTest.FILE_NAME_RO, "r")) {
                        test.accept(b.setRandomAccessFile(file), expected);
                    }
                },
                // We can convert FileInputStream to ReadableByteChannel, but not the reverse.
                // Therefore, we don't use Files.newInputStream.
                (b, test) -> {
                    try (FileInputStream input = new FileInputStream(AbstractOriginTest.FILE_NAME_RO)) {
                        test.accept(b.setInputStream(input), expected);
                    }
                },
                (b, test) -> {
                    try (SeekableByteChannel channel = Files.newByteChannel(path)) {
                        test.accept(b.setChannel(channel), expected);
                    }
                },
                (b, test) -> test.accept(b.setURI(path.toUri()), expected));
        // @formatter:on
    }

    private static Stream<Arguments> openOptionArrays() {
        return Stream.of(
                Arguments.of(new StandardOpenOption[] { StandardOpenOption.READ }, LinkOption.NOFOLLOW_LINKS),
                Arguments.of(new LinkOption[] { LinkOption.NOFOLLOW_LINKS }, StandardOpenOption.READ));
    }

    private void assertResult(final char[] arr, final int size) {
        assertNotNull(arr);
        assertEquals(size, arr.length);
        for (final char c : arr) {
            assertEquals('a', c);
        }
    }

    protected Builder builder() {
        return new Builder();
    }

    @Test
    void testBufferSizeChecker() {
        // sanity
        final Builder builder = builder();
        assertResult(builder.get(), builder.getBufferSize());
        // basic failure
        assertThrows(IllegalArgumentException.class, () -> builder().setBufferSizeMax(2).setBufferSize(3));
        // reset
        assertResult(builder.setBufferSizeMax(2).setBufferSizeMax(0).setBufferSize(3).get(), 3);
        // resize
        assertResult(builder().setBufferSizeMax(2).setBufferSizeChecker(i -> 100).setBufferSize(3).get(), 100);
    }

    /**
     * Tests the byte array returned for each origin.
     *
     * @param fixture Configures the builder and closes any resources it opens.
     */
    @ParameterizedTest
    @MethodSource("fileBasedFixtures")
    void testGetByteArray(final BuilderFixture fixture) throws IOException {
        fixture.run(builder(), (builder, expected) -> assertArrayEquals(expected, builder.getByteArray()));
    }

    /**
     * Tests the bytes read from a {@link SeekableByteChannel} for each origin.
     *
     * @param fixture Configures the builder and closes any resources it opens.
     */
    @ParameterizedTest
    @MethodSource("fileBasedFixtures")
    void testGetChannel(final BuilderFixture fixture) throws IOException {
        fixture.run(builder(), (builder, expected) -> {
            try (SeekableByteChannel channel = builder.getChannel(SeekableByteChannel.class)) {
                assertTrue(channel.isOpen());
                final ByteBuffer buffer = ByteBuffer.allocate(expected.length);
                IOUtils.readFully(channel, buffer);
                assertArrayEquals(expected, buffer.array());
                assertEquals(IOUtils.EOF, channel.read(ByteBuffer.allocate(1)));
            }
        });
    }

    @Test
    void testGetChannelWithOpenOptions(@TempDir final Path tempDir) throws IOException {
        final Path path = Files.write(tempDir.resolve("output.bin"), new byte[] { 1 });
        final Builder builder = builder().setPath(path).setOpenOptions(StandardOpenOption.APPEND);
        try (SeekableByteChannel channel = builder.getChannel(SeekableByteChannel.class)) {
            channel.write(ByteBuffer.wrap(new byte[] { 2 }));
        }
        assertArrayEquals(new byte[] { 1, 2 }, Files.readAllBytes(path));
    }

    @Test
    void testGetCharSequenceAndReader() throws IOException {
        final String text = "caf\u00e9";
        final Builder builder = builder().setByteArray(text.getBytes(OTHER_CHARSET)).setCharset(OTHER_CHARSET.name());
        assertEquals(text, builder.getCharSequence().toString());
        try (Reader reader = builder.getReader()) {
            assertEquals(text, IOUtils.toString(reader));
        }
    }

    @Test
    void testGetFileAndPath() {
        final Path path = Paths.get(AbstractOriginTest.FILE_NAME_RO);
        assertEquals(path.toFile(), builder().setPath(path).getFile());
        assertEquals(path, builder().setFile(path.toFile()).getPath());
    }

    /**
     * Tests the bytes read from an {@link InputStream} for each origin.
     *
     * @param fixture Configures the builder and closes any resources it opens.
     */
    @ParameterizedTest
    @MethodSource("fileBasedFixtures")
    void testGetInputStream(final BuilderFixture fixture) throws IOException {
        fixture.run(builder(), (builder, expected) -> {
            try (InputStream inputStream = builder.getInputStream()) {
                assertArrayEquals(expected, IOUtils.toByteArray(inputStream));
            }
        });
    }

    @Test
    void testGetInputStreamWithOpenOptions() throws IOException {
        final OpenOption[] expected = { StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS };
        final AtomicReference<OpenOption[]> received = new AtomicReference<>();
        final ByteArrayOrigin origin = new ByteArrayOrigin(new byte[] { 42 }) {
            @Override
            public InputStream getInputStream(final OpenOption... options) throws IOException {
                received.set(options);
                return super.getInputStream(options);
            }
        };
        try (InputStream input = builder().setOrigin(origin).setOpenOptions(expected).getInputStream()) {
            assertArrayEquals(expected, received.get());
            assertEquals(42, input.read());
        }
    }

    @Test
    void testGetOutputStream(@TempDir final Path tempDir) throws IOException {
        final Path path = Files.write(tempDir.resolve("output.bin"), new byte[] { 1 });
        try (OutputStream output = builder().setPath(path).setOpenOptions(StandardOpenOption.APPEND).getOutputStream()) {
            output.write(2);
        }
        assertArrayEquals(new byte[] { 1, 2 }, Files.readAllBytes(path));
    }

    @Test
    void testGetRandomAccessFile(@TempDir final Path tempDir) throws IOException {
        final Path path = tempDir.resolve("output.bin");
        try (RandomAccessFile file = builder().setPath(path).setOpenOptions(StandardOpenOption.WRITE).getRandomAccessFile()) {
            file.write(1);
        }
        assertArrayEquals(new byte[] { 1 }, Files.readAllBytes(path));
    }

    @Test
    void testGetWriter(@TempDir final Path tempDir) throws IOException {
        final Path path = Files.write(tempDir.resolve("output.txt"), "caf".getBytes(OTHER_CHARSET));
        try (Writer writer = builder().setPath(path).setCharset(OTHER_CHARSET).setOpenOptions(StandardOpenOption.APPEND).getWriter()) {
            writer.write('\u00e9');
        }
        assertArrayEquals("caf\u00e9".getBytes(OTHER_CHARSET), Files.readAllBytes(path));
    }

    @Test
    void testSetBufferSizeCheckerNull() {
        final Builder builder = builder().setBufferSizeMax(2).setBufferSizeChecker(size -> 1);
        assertEquals(1, builder.setBufferSize(3).getBufferSize());
        builder.setBufferSizeChecker(null);
        assertEquals(2, builder.setBufferSize(2).getBufferSize());
        assertThrows(IllegalArgumentException.class, () -> builder.setBufferSize(3));
    }

    @ParameterizedTest
    @ValueSource(ints = { -1, 0 })
    void testSetBufferSizeDefault(final int reset) {
        final Builder builder = builder();
        assertEquals(IOUtils.DEFAULT_BUFFER_SIZE, builder.getBufferSizeDefault());
        assertEquals(4, builder.setBufferSizeDefault(4).getBufferSizeDefault());
        assertEquals(4, builder.setBufferSize(reset).getBufferSize());
        assertEquals(IOUtils.DEFAULT_BUFFER_SIZE, builder.setBufferSizeDefault(reset).getBufferSizeDefault());
    }

    @Test
    void testSetBufferSizeDefaultExceedsMax() {
        final Builder builder = builder().setBufferSizeMax(2).setBufferSizeDefault(2);
        assertThrows(IllegalArgumentException.class, () -> builder.setBufferSizeDefault(3));
        assertEquals(2, builder.getBufferSizeDefault());
    }

    @Test
    void testSetBufferSizeDefaultWithChecker() {
        final Builder builder = builder().setBufferSize(1).setBufferSizeChecker(size -> size + 1);
        assertEquals(4, builder.setBufferSizeDefault(3).getBufferSizeDefault());
        assertEquals(IOUtils.DEFAULT_BUFFER_SIZE + 1, builder.setBufferSizeDefault(0).getBufferSizeDefault());
        assertEquals(1, builder.getBufferSize());
    }

    @Test
    void testSetBufferSizeInteger() {
        final Builder builder = builder().setBufferSizeDefault(4);
        assertEquals(3, builder.setBufferSize(Integer.valueOf(3)).getBufferSize());
        assertEquals(4, builder.setBufferSize(null).getBufferSize());
    }

    @ParameterizedTest
    @ValueSource(ints = { 0, 1, 2, 4 })
    void testSetByteArrayGetByteArray(final int size) throws Exception {
        final Builder builder = builder();
        final byte[] randomBytes = RandomUtils.insecure().randomBytes(size);
        builder.setByteArray(randomBytes);
        assertArrayEquals(randomBytes, builder.getByteArray());
    }

    @Test
    void testSetCharsetDefaultNull() {
        final Builder builder = builder().setCharset(OTHER_CHARSET).setCharsetDefault(OTHER_CHARSET);
        assertEquals(OTHER_CHARSET, builder.getCharsetDefault());
        assertSame(builder, builder.setCharsetDefault(null));
        assertEquals(Charset.defaultCharset(), builder.getCharsetDefault());
        assertEquals(OTHER_CHARSET, builder.getCharset());
    }

    @Test
    void testSetCharsetNullAfterResettingDefault() {
        final Builder builder = builder().setCharsetDefault(null);
        assertEquals(Charset.defaultCharset(), builder.setCharset(OTHER_CHARSET).setCharset((Charset) null).getCharset());
        assertEquals(Charset.defaultCharset(), builder.setCharset(OTHER_CHARSET).setCharset((String) null).getCharset());
    }

    @Test
    void testSetCharsetNullWithCustomDefault() {
        final Builder builder = builder().setCharsetDefault(OTHER_CHARSET);
        assertEquals(OTHER_CHARSET, builder.setCharset(Charset.defaultCharset()).setCharset((Charset) null).getCharset());
        assertEquals(OTHER_CHARSET, builder.setCharset(Charset.defaultCharset()).setCharset((String) null).getCharset());
    }

    @Test
    void testSetFileGetByteArray() throws Exception {
        final Builder builder = builder();
        final Path path = Paths.get(AbstractOriginTest.FILE_NAME_RO);
        builder.setFile(path.toFile());
        assertArrayEquals(Files.readAllBytes(path), builder.getByteArray());
    }

    @Test
    void testSetOpenOptions() {
        final Builder builder = builder();
        assertEquals(0, builder.setOpenOptions().getOpenOptions().length);
        assertEquals(0, builder.setOpenOptions((OpenOption[]) null).getOpenOptions().length);
        assertEquals(1, builder.setOpenOptions(StandardOpenOption.READ).getOpenOptions().length);
        final OpenOption[] options = { StandardOpenOption.READ, StandardOpenOption.WRITE };
        assertArrayEquals(options, builder.setOpenOptions(options).getOpenOptions());
        // Check that setOpenOptions() copies the supplied array.
        options[0] = null;
        options[1] = null;
        assertEquals(StandardOpenOption.READ, builder.getOpenOptions()[0]);
        assertEquals(StandardOpenOption.WRITE, builder.getOpenOptions()[1]);
        // Check that changes to the array returned by getOpenOptions() affect the builder.
        builder.getOpenOptions()[0] = StandardOpenOption.CREATE;
        assertArrayEquals(new OpenOption[] { StandardOpenOption.CREATE, StandardOpenOption.WRITE }, builder.getOpenOptions());
    }

    @ParameterizedTest
    @MethodSource("openOptionArrays")
    void testSetOpenOptionsSubtypeArray(final OpenOption[] options, final OpenOption replacement) {
        final OpenOption original = options[0];
        final Builder builder = builder().setOpenOptions(options);
        assertArrayEquals(options, builder.getOpenOptions());
        builder.getOpenOptions()[0] = replacement;
        assertSame(replacement, builder.getOpenOptions()[0]);
        assertSame(original, options[0]);
    }

    @Test
    void testSetPathGetByteArray() throws Exception {
        final Builder builder = builder();
        final Path path = Paths.get(AbstractOriginTest.FILE_NAME_RO);
        builder.setPath(path);
        assertArrayEquals(Files.readAllBytes(path), builder.getByteArray());
    }
}
