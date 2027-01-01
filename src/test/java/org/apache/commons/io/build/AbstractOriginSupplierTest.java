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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URI;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.function.Function;

import org.apache.commons.io.IORandomAccessFile;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link AbstractOriginSupplier}.
 */
class AbstractOriginSupplierTest {

    /**
     * Supplies the configured origin.
     */
    private static final class Builder extends AbstractOriginSupplier<AbstractOrigin<?, ?>, Builder> {

        @Override
        public AbstractOrigin<?, ?> get() {
            return checkOrigin();
        }
    }

    private final Builder builder = new Builder();

    private void assertNoOrigin() {
        assertFalse(builder.hasOrigin());
        assertNull(builder.getOrigin());
        assertThrows(IllegalStateException.class, builder::checkOrigin);
    }

    /**
     * Checks that a setter wraps its input and that a rejected null leaves the origin unchanged.
     *
     * @param <T>    The input type.
     * @param value  The input to wrap.
     * @param setter The setter to test.
     * @param type   The expected origin type.
     * @return The value wrapped by the origin.
     */
    private <T> Object checkSetter(final T value, final Function<T, Builder> setter, final Class<? extends AbstractOrigin<?, ?>> type) {
        assertSame(builder, setter.apply(value));
        assertTrue(builder.hasOrigin());
        final AbstractOrigin<?, ?> origin = assertInstanceOf(type, builder.getOrigin());
        assertSame(origin, builder.get());
        assertThrows(NullPointerException.class, () -> setter.apply(null));
        assertSame(origin, builder.getOrigin());
        return origin.get();
    }

    @Test
    void testSetByteArray() {
        final byte[] bytes = { 1, 2 };
        assertSame(bytes, checkSetter(bytes, builder::setByteArray, AbstractOrigin.ByteArrayOrigin.class));
    }

    @Test
    void testSetChannel() throws IOException {
        try (SeekableByteChannel channel = Files.newByteChannel(Paths.get(AbstractOriginTest.FILE_NAME_RO))) {
            assertSame(channel, checkSetter(channel, builder::setChannel, AbstractOrigin.ChannelOrigin.class));
        }
    }

    @Test
    void testSetCharSequence() {
        final StringBuilder chars = new StringBuilder("abc");
        assertSame(chars, checkSetter(chars, builder::setCharSequence, AbstractOrigin.CharSequenceOrigin.class));
    }

    @Test
    void testSetFile() {
        final File file = new File(AbstractOriginTest.FILE_NAME_RO);
        assertSame(file, checkSetter(file, builder::setFile, AbstractOrigin.FileOrigin.class));
    }

    @Test
    void testSetFileString() {
        final String name = AbstractOriginTest.FILE_NAME_RO;
        assertEquals(new File(name), checkSetter(name, builder::setFile, AbstractOrigin.FileOrigin.class));
    }

    @Test
    void testSetInputStream() throws IOException {
        try (ByteArrayInputStream input = new ByteArrayInputStream(new byte[0])) {
            assertSame(input, checkSetter(input, builder::setInputStream, AbstractOrigin.InputStreamOrigin.class));
        }
    }

    @Test
    void testSetIORandomAccessFile() throws IOException {
        final File file = new File(AbstractOriginTest.FILE_NAME_RO);
        try (IORandomAccessFile raf = new IORandomAccessFile(file, "r")) {
            assertSame(raf, checkSetter(raf, builder::setRandomAccessFile, AbstractOrigin.IORandomAccessFileOrigin.class));
            assertEquals(file, builder.get().getFile());
            assertEquals(file.toPath(), builder.get().getPath());
        }
    }

    @Test
    void testSetOrigin() {
        assertNoOrigin();
        final AbstractOrigin.FileOrigin origin = new AbstractOrigin.FileOrigin(new File(AbstractOriginTest.FILE_NAME_RO));
        assertSame(builder, builder.setOrigin(origin));
        assertTrue(builder.hasOrigin());
        assertSame(origin, builder.getOrigin());
        assertSame(origin, builder.checkOrigin());
        builder.setCharSequence("replacement");
        assertEquals("replacement", builder.get().get());
        assertSame(builder, builder.setOrigin(null));
        assertNoOrigin();
    }

    @Test
    void testSetOutputStream() throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            assertSame(output, checkSetter(output, builder::setOutputStream, AbstractOrigin.OutputStreamOrigin.class));
        }
    }

    @Test
    void testSetPath() {
        final Path path = Paths.get(AbstractOriginTest.FILE_NAME_RO);
        assertSame(path, checkSetter(path, builder::setPath, AbstractOrigin.PathOrigin.class));
    }

    @Test
    void testSetPathString() {
        final String name = AbstractOriginTest.FILE_NAME_RO;
        assertEquals(Paths.get(name), checkSetter(name, builder::setPath, AbstractOrigin.PathOrigin.class));
    }

    @Test
    void testSetRandomAccessFile() throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(AbstractOriginTest.FILE_NAME_RO, "r")) {
            assertSame(raf, checkSetter(raf, builder::setRandomAccessFile, AbstractOrigin.RandomAccessFileOrigin.class));
            assertThrows(UnsupportedOperationException.class, builder.get()::getFile);
            assertThrows(UnsupportedOperationException.class, builder.get()::getPath);
        }
    }

    @Test
    void testSetReader() {
        try (StringReader reader = new StringReader("abc")) {
            assertSame(reader, checkSetter(reader, builder::setReader, AbstractOrigin.ReaderOrigin.class));
        }
    }

    @Test
    void testSetURI() {
        final URI uri = new File(AbstractOriginTest.FILE_NAME_RO).toURI();
        assertSame(uri, checkSetter(uri, builder::setURI, AbstractOrigin.URIOrigin.class));
    }

    @Test
    void testSetWriter() throws IOException {
        try (StringWriter writer = new StringWriter()) {
            assertSame(writer, checkSetter(writer, builder::setWriter, AbstractOrigin.WriterOrigin.class));
        }
    }
}
