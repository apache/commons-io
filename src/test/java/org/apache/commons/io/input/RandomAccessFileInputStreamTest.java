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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

import org.apache.commons.io.RandomAccessFileMode;
import org.apache.commons.io.output.ByteArrayOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link RandomAccessFileInputStream}.
 */
class RandomAccessFileInputStreamTest {

    private static final String DATA_FILE_NAME = "src/test/resources/org/apache/commons/io/test-file-iso8859-1.bin";
    private static final Path DATA_PATH = Paths.get(DATA_FILE_NAME);
    private static final int DATA_FILE_LEN = 1430;

    private RandomAccessFile createRandomAccessFile() throws FileNotFoundException {
        return RandomAccessFileMode.READ_ONLY.create(DATA_FILE_NAME);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testAvailableAfterClose(final boolean closeOnClose) throws IOException {
        try (RandomAccessFile file = createRandomAccessFile();
             RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                     .setRandomAccessFile(file)
                     .setCloseOnClose(closeOnClose)
                     .get()) {
            inputStream.close();
            assertEquals(0, inputStream.available());
            assertEquals(0, inputStream.availableLong());
            if (closeOnClose) {
                assertThrows(IOException.class, file::length);
            } else {
                assertEquals(DATA_FILE_LEN, file.length());
            }
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {0, 1, 2147483649L})
    void testAvailableAfterCopyBeyondEndOfFile(final long offset) throws IOException {
        try (RandomAccessFile file = createRandomAccessFile();
             RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setRandomAccessFile(file).get();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            final long position = file.length() + offset;
            assertEquals(0, inputStream.copy(position, 1, outputStream));
            assertEquals(0, outputStream.size());
            assertEquals(0, inputStream.availableLong());
            assertEquals(0, inputStream.available());
            assertEquals(position, file.getFilePointer());
            assertEquals(DATA_FILE_LEN, file.length());
            assertEquals(-1, inputStream.read());
        }
    }

    @Test
    void testAvailableAfterFileClose() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile();
             RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setRandomAccessFile(file).get()) {
            file.close();
            assertFalse(inputStream.isClosed());
            assertThrows(IOException.class, inputStream::availableLong);
            assertThrows(IOException.class, inputStream::available);
        }
    }

    @Test
    void testAvailableAfterFileLengthChange(@TempDir final Path tempDir) throws IOException {
        final Path path = tempDir.resolve("available.bin");
        try (RandomAccessFile writer = RandomAccessFileMode.READ_WRITE.create(path.toFile());
             RandomAccessFile file = RandomAccessFileMode.READ_ONLY.create(path.toFile());
             RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setRandomAccessFile(file).get()) {
            writer.setLength(5);
            file.seek(3);
            assertEquals(2, inputStream.availableLong());
            assertEquals(2, inputStream.available());
            writer.setLength(2);
            assertEquals(0, inputStream.availableLong());
            assertEquals(0, inputStream.available());
            assertEquals(3, file.getFilePointer());
            writer.setLength(5);
            assertEquals(2, inputStream.availableLong());
            assertEquals(2, inputStream.available());
            assertEquals(3, file.getFilePointer());
        }
    }

    @Test
    void testAvailableAfterOpen() throws IOException {
        try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                .setRandomAccessFile(createRandomAccessFile())
                .setCloseOnClose(true)
                .get()) {
            assertEquals(DATA_FILE_LEN, inputStream.available());
        }
    }

    @Test
    void testAvailableAfterSeekFromBeyondEndOfFile() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile();
             RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setRandomAccessFile(file).get()) {
            file.seek(DATA_FILE_LEN + 1);
            assertEquals(0, inputStream.availableLong());
            assertEquals(0, inputStream.available());
            file.seek(0);
            assertEquals(DATA_FILE_LEN, inputStream.availableLong());
            assertEquals(DATA_FILE_LEN, inputStream.available());
            assertEquals('A', inputStream.read());
            assertEquals(DATA_FILE_LEN - 1, inputStream.availableLong());
            assertEquals(DATA_FILE_LEN - 1, inputStream.available());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "0, 0, 0",
        "0, 1, 0",
        "0, 2147483647, 0",
        "0, 2147483648, 0",
        "0, 2147483649, 0",
        "1, 0, 1",
        "1, 1, 0",
        "1, 2, 0",
        "1430, 0, 1430",
        "1430, 1, 1429",
        "1430, 1429, 1",
        "1430, 1430, 0",
        "1430, 1431, 0"
    })
    void testAvailableAtFilePositions(final long length, final long position, final long expected, @TempDir final Path tempDir) throws IOException {
        try (RandomAccessFile file = RandomAccessFileMode.READ_WRITE.create(tempDir.resolve("available.bin").toFile());
             RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setRandomAccessFile(file).get()) {
            file.setLength(length);
            file.seek(position);
            assertEquals(expected, inputStream.availableLong());
            assertEquals(expected, inputStream.available());
            assertEquals(position, file.getFilePointer());
            assertEquals(length, file.length());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testAvailableIOException(final boolean failLength) throws IOException {
        final IOException exception = new IOException("File metadata unavailable");
        try (RandomAccessFile file = new RandomAccessFile(DATA_FILE_NAME, "r") {
            @Override
            public long getFilePointer() throws IOException {
                if (!failLength) {
                    throw exception;
                }
                return super.getFilePointer();
            }

            @Override
            public long length() throws IOException {
                if (failLength) {
                    throw exception;
                }
                return super.length();
            }
        }; RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setRandomAccessFile(file).get()) {
            assertSame(exception, assertThrows(IOException.class, inputStream::availableLong));
            assertSame(exception, assertThrows(IOException.class, inputStream::available));
            inputStream.close();
            assertEquals(0, inputStream.availableLong());
            assertEquals(0, inputStream.available());
        }
    }

    @Test
    void testAvailableLong() throws IOException {
        try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                .setRandomAccessFile(createRandomAccessFile())
                .setCloseOnClose(true)
                .get()) {
            assertEquals(DATA_FILE_LEN, inputStream.availableLong());
        }
    }

    @ParameterizedTest
    @CsvSource({
        "2147483646, 0, 2147483646, 2147483646",
        "2147483647, 0, 2147483647, 2147483647",
        "2147483648, 0, 2147483648, 2147483647",
        "2147483649, 1, 2147483648, 2147483647",
        "2147483649, 2, 2147483647, 2147483647",
        "0, 9223372036854775807, 0, 0",
        "1, 9223372036854775807, 0, 0",
        "9223372036854775807, 0, 9223372036854775807, 2147483647",
        "9223372036854775807, 1, 9223372036854775806, 2147483647",
        "9223372036854775807, 9223372036854775806, 1, 1",
        "9223372036854775807, 9223372036854775807, 0, 0",
        "9223372036854775806, 9223372036854775807, 0, 0"
    })
    void testAvailableLongBounds(final long length, final long position, final long expectedLong, final int expectedInt) throws IOException {
        // Supply boundary metadata without creating huge files or relying on filesystem-specific seek limits.
        try (RandomAccessFile file = new RandomAccessFile(DATA_FILE_NAME, "r") {
            @Override
            public long getFilePointer() {
                return position;
            }

            @Override
            public long length() {
                return length;
            }
        }; RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setRandomAccessFile(file).get()) {
            assertEquals(expectedLong, inputStream.availableLong());
            assertEquals(expectedInt, inputStream.available());
        }
    }

    @SuppressWarnings("resource") // instance variable access
    @Test
    void testBuilderFile() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setFile(new File(DATA_FILE_NAME)).get()) {
                assertFalse(inputStream.isCloseOnClose());
                assertNotEquals(-1, inputStream.getRandomAccessFile().read());
            }
            file.read();
        }
    }

    @Test
    void testBuilderGet() {
        // java.lang.IllegalStateException: origin == null
        assertThrows(IllegalStateException.class, () -> RandomAccessFileInputStream.builder().get());
    }

    @SuppressWarnings("resource") // instance variable access
    @Test
    void testBuilderPath() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setPath(DATA_PATH).get()) {
                assertFalse(inputStream.isCloseOnClose());
                assertNotEquals(-1, inputStream.getRandomAccessFile().read());
            }
            file.read();
        }
    }

    @SuppressWarnings("resource") // instance variable access
    @Test
    void testBuilderPathOpenOptions() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setPath(DATA_PATH).setOpenOptions(StandardOpenOption.READ)
                    .get()) {
                assertFalse(inputStream.isCloseOnClose());
                assertNotEquals(-1, inputStream.getRandomAccessFile().read());
            }
            file.read();
        }
    }

    @SuppressWarnings("resource") // instance variable access
    @Test
    void testBuilderRandomAccessFile() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder().setRandomAccessFile(file).get()) {
                assertFalse(inputStream.isCloseOnClose());
                assertNotEquals(-1, inputStream.getRandomAccessFile().read());
            }
            file.read();
        }
    }

    @SuppressWarnings("resource") // instance variable access
    @Test
    void testConstructorCloseOnCloseFalse() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                    .setRandomAccessFile(createRandomAccessFile())
                    .get()) {
                assertFalse(inputStream.isCloseOnClose());
                assertNotEquals(-1, inputStream.getRandomAccessFile().read());
            }
            file.read();
        }
    }

    @Test
    void testCopy() throws IOException {
        // @formatter:off
        try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                .setRandomAccessFile(createRandomAccessFile())
                .setCloseOnClose(true)
                .get()) {
            // @formatter:on
            // A Test Line.
            try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
                // 0 and 12
                assertEquals(12, inputStream.copy(0, 12, baos));
                assertArrayEquals("A Test Line.".getBytes(StandardCharsets.ISO_8859_1), baos.toByteArray());
                // 0 and 1
                baos.reset();
                assertEquals(1, inputStream.copy(0, 1, baos));
                assertArrayEquals("A".getBytes(StandardCharsets.ISO_8859_1), baos.toByteArray());
                // 11 and 1
                baos.reset();
                assertEquals(1, inputStream.copy(11, 1, baos));
                assertArrayEquals(".".getBytes(StandardCharsets.ISO_8859_1), baos.toByteArray());
                // 1 and 10
                baos.reset();
                assertEquals(10, inputStream.copy(1, 10, baos));
                assertArrayEquals(" Test Line".getBytes(StandardCharsets.ISO_8859_1), baos.toByteArray());
                // next
                assertEquals('.', inputStream.read());
            }
        }
    }

    @SuppressWarnings("resource") // instance variable access
    @Test
    void testDeprecatedConstructorCloseOnCloseTrue() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = new RandomAccessFileInputStream(file, true)) {
                assertTrue(inputStream.isCloseOnClose());
                assertNotEquals(-1, inputStream.getRandomAccessFile().read());
            }
            assertThrows(IOException.class, file::read);
        }
    }

    @SuppressWarnings("resource") // instance variable access
    @Test
    void testDeprecatedConstructorRandomAccessFile() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = new RandomAccessFileInputStream(file)) {
                assertFalse(inputStream.isCloseOnClose());
                assertNotEquals(-1, inputStream.getRandomAccessFile().read());
            }
            file.read();
        }
    }

    @SuppressWarnings("deprecation")
    @Test
    void testDeprecatedConstructors() throws IOException {
        try (RandomAccessFile randomAccessFile = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = new RandomAccessFileInputStream(randomAccessFile)) {
                assertFalse(inputStream.isCloseOnClose());
                assertEquals(randomAccessFile, inputStream.getRandomAccessFile());
            }
            try (RandomAccessFileInputStream inputStream = new RandomAccessFileInputStream(randomAccessFile, true)) {
                assertTrue(inputStream.isCloseOnClose());
                assertEquals(randomAccessFile, inputStream.getRandomAccessFile());
            }
            try (RandomAccessFileInputStream inputStream = new RandomAccessFileInputStream(randomAccessFile, false)) {
                assertFalse(inputStream.isCloseOnClose());
                assertEquals(randomAccessFile, inputStream.getRandomAccessFile());
            }
        }
    }

    @SuppressWarnings("deprecation")
    @Test
    void testDeprecatedConstructorsNull() {
        assertThrows(NullPointerException.class, () -> new RandomAccessFileInputStream(null));
        assertThrows(NullPointerException.class, () -> new RandomAccessFileInputStream(null, true));
        assertThrows(NullPointerException.class, () -> new RandomAccessFileInputStream(null, false));
    }

    @Test
    void testGetters() throws IOException {
        try (RandomAccessFile file = createRandomAccessFile()) {
            try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                    .setRandomAccessFile(file)
                    .setCloseOnClose(true)
                    .get()) {
                assertEquals(file, inputStream.getRandomAccessFile());
                assertTrue(inputStream.isCloseOnClose());
            }
        }
    }

    @Test
    void testRead() throws IOException {
        try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                .setRandomAccessFile(createRandomAccessFile())
                .setCloseOnClose(true)
                .get()) {
            // A Test Line.
            assertEquals('A', inputStream.read());
            assertEquals(' ', inputStream.read());
            assertEquals('T', inputStream.read());
            assertEquals('e', inputStream.read());
            assertEquals('s', inputStream.read());
            assertEquals('t', inputStream.read());
            assertEquals(' ', inputStream.read());
            assertEquals('L', inputStream.read());
            assertEquals('i', inputStream.read());
            assertEquals('n', inputStream.read());
            assertEquals('e', inputStream.read());
            assertEquals('.', inputStream.read());
            assertEquals(DATA_FILE_LEN - 12, inputStream.available());
            assertEquals(DATA_FILE_LEN - 12, inputStream.availableLong());
        }
    }

    @Test
    void testReadAfterClose() throws IOException {
        try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                .setRandomAccessFile(createRandomAccessFile())
                .setCloseOnClose(true)
                .get()) {
            inputStream.close();
            assertThrows(IOException.class, inputStream::read);
        }
    }

    @Test
    void testReadByteArray() throws IOException {
        try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                .setRandomAccessFile(createRandomAccessFile())
                .setCloseOnClose(true)
                .get()) {
            // A Test Line.
            final int dataLen = 12;
            final byte[] buffer = new byte[dataLen];
            assertEquals(dataLen, inputStream.read(buffer));
            assertArrayEquals("A Test Line.".getBytes(StandardCharsets.ISO_8859_1), buffer);
            //
            assertEquals(DATA_FILE_LEN - dataLen, inputStream.available());
            assertEquals(DATA_FILE_LEN - dataLen, inputStream.availableLong());
        }
    }

    @Test
    void testReadByteArrayBounds() throws IOException {
        try (RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                .setRandomAccessFile(createRandomAccessFile())
                .setCloseOnClose(true)
                .get()) {
            // A Test Line.
            final int dataLen = 12;
            final byte[] buffer = new byte[dataLen];
            assertEquals(dataLen, inputStream.read(buffer, 0, dataLen));
            assertArrayEquals("A Test Line.".getBytes(StandardCharsets.ISO_8859_1), buffer);
            //
            assertEquals(DATA_FILE_LEN - dataLen, inputStream.available());
            assertEquals(DATA_FILE_LEN - dataLen, inputStream.availableLong());
        }
    }

    @Test
    void testSkip() throws IOException {

        try (RandomAccessFile file = createRandomAccessFile();
             RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                    .setRandomAccessFile(file)
                    .get()) {
            assertEquals(0, inputStream.skip(-1));
            assertEquals(0, inputStream.skip(Integer.MIN_VALUE));
            assertEquals(0, inputStream.skip(0));
            // A Test Line.
            assertEquals('A', inputStream.read());
            assertEquals(1, inputStream.skip(1));
            assertEquals('T', inputStream.read());
            assertEquals(1, inputStream.skip(1));
            assertEquals('s', inputStream.read());
            assertEquals(1, inputStream.skip(1));
            assertEquals(' ', inputStream.read());
            assertEquals(1, inputStream.skip(1));
            assertEquals('i', inputStream.read());
            assertEquals(1, inputStream.skip(1));
            assertEquals('e', inputStream.read());
            assertEquals(1, inputStream.skip(1));
            //
            assertEquals(DATA_FILE_LEN - 12, inputStream.available());
            assertEquals(DATA_FILE_LEN - 12, inputStream.availableLong());
            assertEquals(10, inputStream.skip(10));
            assertEquals(DATA_FILE_LEN - 22, inputStream.availableLong());
            //
            final long avail = inputStream.availableLong();
            assertEquals(avail, inputStream.skip(inputStream.availableLong()));
            // At EOF
            assertEquals(DATA_FILE_LEN, file.length());
            assertEquals(DATA_FILE_LEN, file.getFilePointer());
            //
            assertEquals(0, inputStream.skip(1));
            assertEquals(0, inputStream.skip(1000000000000L));
        }
    }

    @ParameterizedTest
    @CsvSource({
        "1430, 0, 2430",
        "1430, 12, 2430",
        "1430, 1429, 2",
        "1, 0, 2",
        "0, 0, 2",
        "1430, 1430, 2",
        "1430, 0, 9223372036854775807",
        "1430, 1, 9223372036854775807"
    })
    void testSkipPastEof(final long length, final long position, final long skipCount, @TempDir final Path tempDir) throws IOException {
        try (RandomAccessFile file = RandomAccessFileMode.READ_WRITE.create(tempDir.resolve("skip.bin").toFile());
             RandomAccessFileInputStream inputStream = RandomAccessFileInputStream.builder()
                    .setRandomAccessFile(file)
                    .get()) {
            file.setLength(length);
            file.seek(position);
            assertEquals(length - position, inputStream.skip(skipCount));
            assertEquals(length, file.getFilePointer());
            assertEquals(0, inputStream.availableLong());
            assertEquals(-1, inputStream.read());
            assertEquals(0, inputStream.skip(1));
        }
    }
}
