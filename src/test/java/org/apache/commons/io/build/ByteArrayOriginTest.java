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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

import org.apache.commons.io.build.AbstractOrigin.ByteArrayOrigin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests {@link ByteArrayOrigin}.
 */
class ByteArrayOriginTest extends AbstractOriginTest<byte[], ByteArrayOrigin> {

    @Override
    protected ByteArrayOrigin newOriginRo() throws IOException {
        return new ByteArrayOrigin(Files.readAllBytes(Paths.get(FILE_NAME_RO)));
    }

    @Override
    protected ByteArrayOrigin newOriginRw() {
        return new ByteArrayOrigin(new byte[] { 1 });
    }

    @Override
    protected ByteArrayOrigin newReaderOrigin(final String text, final Charset charset) {
        return new ByteArrayOrigin(text.getBytes(charset));
    }

    @Test
    void testGetByteArrayAtEnd() throws IOException {
        final int length = getOriginRo().get().length;
        assertArrayEquals(new byte[0], getOriginRo().getByteArray(length, 0));
        assertThrows(IllegalArgumentException.class, () -> getOriginRo().getByteArray(length, 1));
    }

    @Test
    void testGetByteArrayInvalidRange() {
        assertThrows(IllegalArgumentException.class, () -> getOriginRo().getByteArray(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> getOriginRo().getByteArray(1, -1));
        assertThrows(IllegalArgumentException.class, () -> getOriginRo().getByteArray(Integer.MAX_VALUE, 1));
        assertThrows(ArithmeticException.class, () -> getOriginRo().getByteArray(Integer.MAX_VALUE + 1L, 0));
    }

    @Override
    @Test
    void testGetFile() {
        assertThrows(UnsupportedOperationException.class, super::testGetFile);
    }

    @Override
    @Test
    void testGetOutputStream() {
        assertThrows(UnsupportedOperationException.class, super::testGetOutputStream);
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

    @Override
    @Test
    void testGetWritableByteChannel() throws IOException {
        assertThrows(UnsupportedOperationException.class, super::testGetWritableByteChannel);
    }

    @Override
    @Test
    void testGetWriter() {
        assertThrows(UnsupportedOperationException.class, super::testGetWriter);
    }
}
