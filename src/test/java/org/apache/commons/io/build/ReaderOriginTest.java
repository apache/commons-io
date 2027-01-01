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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.Charset;
import java.nio.file.OpenOption;
import java.nio.file.StandardOpenOption;

import org.apache.commons.io.build.AbstractOrigin.ReaderOrigin;
import org.apache.commons.io.input.CharSequenceReader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests {@link ReaderOrigin}.
 *
 * A ReaderOrigin can convert into some of the other aspects.
 *
 * @see Reader
 */
class ReaderOriginTest extends AbstractOriginTest<Reader, ReaderOrigin> {

    @Override
    protected ReaderOrigin newOriginRo() throws FileNotFoundException {
        return new ReaderOrigin(new FileReader(FILE_NAME_RO));
    }

    @Override
    protected ReaderOrigin newOriginRw() {
        return new ReaderOrigin(new CharSequenceReader("World"));
    }

    /**
     * Tests that {@link ReaderOrigin#getByteArray()} preserves the default charset's replacement bytes for a trailing unpaired high surrogate.
     * <p>
     * The origin delegates to {@link org.apache.commons.io.IOUtils#toByteArray(Reader, Charset)}, which closes its internal writer before collecting the bytes.
     * Previously, flushing the writer alone silently dropped the final high surrogate.
     * </p>
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void testGetByteArrayTrailingHighSurrogate() throws IOException {
        final String text = "A\uD800";
        try (Reader reader = new StringReader(text)) {
            assertArrayEquals(text.getBytes(Charset.defaultCharset()), new ReaderOrigin(reader).getByteArray());
        }
    }

    @Override
    @Test
    void testGetCharSequenceNullCharset() throws IOException {
        final String text = "caf\u00e9";
        try (Reader reader = new StringReader(text)) {
            assertEquals(text, new ReaderOrigin(reader).getCharSequence(null).toString());
        }
    }

    @Override
    @Test
    void testGetFile() {
        // Cannot convert a Reader to a File.
        assertThrows(UnsupportedOperationException.class, super::testGetFile);
    }

    @Override
    @Test
    void testGetOutputStream() {
        // Cannot convert a Reader to an OutputStream.
        assertThrows(UnsupportedOperationException.class, super::testGetOutputStream);
    }

    @Override
    @Test
    void testGetPath() {
        // Cannot convert a Reader to a Path.
        assertThrows(UnsupportedOperationException.class, super::testGetPath);
    }

    @Override
    @Test
    void testGetRandomAccessFile() {
        // Cannot convert a RandomAccessFile to a File.
        assertThrows(UnsupportedOperationException.class, super::testGetRandomAccessFile);
    }

    @Override
    @ParameterizedTest
    @EnumSource(StandardOpenOption.class)
    void testGetRandomAccessFile(final OpenOption openOption) {
        // Cannot convert a RandomAccessFile to a File.
        assertThrows(UnsupportedOperationException.class, () -> super.testGetRandomAccessFile(openOption));
    }

    @Override
    @Test
    void testGetWritableByteChannel() throws IOException {
        // Cannot convert a InputStream to a WritableByteChannel.
        assertThrows(UnsupportedOperationException.class, super::testGetWritableByteChannel);
    }

    @Override
    @Test
    void testGetWriter() {
        // Cannot convert a Reader to a Writer.
        assertThrows(UnsupportedOperationException.class, super::testGetWriter);
    }

    @Override
    @Test
    void testSize() {
        assertThrows(UnsupportedOperationException.class, getOriginRo()::size);
    }
}
