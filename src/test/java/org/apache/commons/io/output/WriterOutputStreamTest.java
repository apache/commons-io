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
package org.apache.commons.io.output;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.apache.commons.io.Charsets;
import org.apache.commons.io.charset.CharsetDecoders;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.SystemProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link WriterOutputStream}.
 */
class WriterOutputStreamTest {

    private static final String UTF_16LE = StandardCharsets.UTF_16LE.name();
    private static final String UTF_16BE = StandardCharsets.UTF_16BE.name();
    private static final String UTF_16 = StandardCharsets.UTF_16.name();
    private static final String UTF_8 = StandardCharsets.UTF_8.name();
    private static final String TEST_STRING = "\u00e0 peine arriv\u00e9s nous entr\u00e2mes dans sa chambre";
    private static final String LARGE_TEST_STRING = StringUtils.repeat(TEST_STRING, 100);

    private final Random random = new Random();

    static Stream<Arguments> closeFailures() {
        final IOException same = new IOException("same");
        return Stream.of(
                Arguments.of(new IOException("write"), null),
                Arguments.of(new IOException("write"), new IOException("close")),
                Arguments.of(new IOException("write"), new AssertionError("close")),
                Arguments.of(new IllegalStateException("write"), new IOException("close")),
                Arguments.of(new AssertionError("write"), new IllegalStateException("close")),
                Arguments.of(same, same));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testCloseDecodingFailure(final boolean failClose) throws IOException {
        final IOException closeFailure = new IOException("close");
        final AtomicInteger closes = new AtomicInteger();
        final StringWriter writer = new StringWriter() {
            @Override
            public void close() throws IOException {
                closes.incrementAndGet();
                if (failClose) {
                    throw closeFailure;
                }
            }
        };
        final WriterOutputStream out = WriterOutputStream.builder().setWriter(writer)
                .setCharsetDecoder(StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)).get();
        out.write(0xc3);
        final IOException failure = assertThrows(IOException.class, out::close);
        assertEquals(1, closes.get());
        assertEquals(failClose ? 1 : 0, failure.getSuppressed().length);
        if (failClose) {
            assertSame(closeFailure, failure.getSuppressed()[0]);
        }
    }

    @Test
    void testCloseFailureOnly() throws IOException {
        final IOException failure = new IOException("close");
        final AtomicInteger closes = new AtomicInteger();
        final StringWriter writer = new StringWriter() {
            @Override
            public void close() throws IOException {
                closes.incrementAndGet();
                throw failure;
            }
        };
        final WriterOutputStream out = WriterOutputStream.builder().setWriter(writer).setCharset(StandardCharsets.UTF_8).get();
        out.write("abc".getBytes(StandardCharsets.UTF_8));
        assertSame(failure, assertThrows(IOException.class, out::close));
        assertEquals("abc", writer.toString());
        assertEquals(1, closes.get());
        assertEquals(0, failure.getSuppressed().length);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testCloseFailureWithoutWriter(final boolean malformedInput) throws IOException {
        // Exercise the nullable writer accepted by the legacy construction path without using a deprecated constructor.
        final WriterOutputStream out = new WriterOutputStream.Builder() {
            @Override
            public Writer getWriter() {
                return null;
            }
        }.setCharsetDecoder(StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)).get();
        out.write(malformedInput ? new byte[] {(byte) 0xc3} : "abc".getBytes(StandardCharsets.UTF_8));
        final Class<? extends Exception> expectedType = malformedInput ? IOException.class : NullPointerException.class;
        final Exception failure = assertThrows(expectedType, out::close);
        assertEquals(0, failure.getSuppressed().length);
    }

    @ParameterizedTest
    @MethodSource("closeFailures")
    void testCloseWritingFailure(final Throwable failure, final Throwable closeFailure) throws IOException {
        final AtomicInteger closes = new AtomicInteger();
        final BrokenWriter writer = new BrokenWriter(failure) {
            @Override
            public void close() throws IOException {
                closes.incrementAndGet();
                if (closeFailure != null) {
                    new BrokenWriter(closeFailure).close();
                }
            }
        };
        final WriterOutputStream out = WriterOutputStream.builder().setWriter(writer).setCharset(StandardCharsets.UTF_8)
                .setWriteImmediately(false).get();
        out.write("abc".getBytes(StandardCharsets.UTF_8));
        assertSame(failure, assertThrows(failure.getClass(), out::close));
        assertEquals(1, closes.get());
        if (closeFailure == null || closeFailure == failure) {
            assertEquals(0, failure.getSuppressed().length);
        } else {
            assertEquals(1, failure.getSuppressed().length);
            assertSame(closeFailure, failure.getSuppressed()[0]);
        }
    }

    @Test
    void testFlush() throws IOException {
        final StringWriter writer = new StringWriter();
        try (WriterOutputStream out = new WriterOutputStream(writer, "us-ascii", 1024, false)) {
            out.write("abc".getBytes(StandardCharsets.US_ASCII));
            assertEquals(0, writer.getBuffer().length());
            out.flush();
            assertEquals("abc", writer.toString());
        }
    }

    @Test
    void testIO887() throws IOException {
        final StringWriter stringWriter1 = new StringWriter();
        final Charset charset = StandardCharsets.UTF_8;
        try (WriterOutputStream writerOutputStream = new WriterOutputStream(stringWriter1, charset)) {
            writerOutputStream.write("¿Cómo estás".getBytes("Cp850"));
        }
        final String expected = "?C?mo est?s";
        assertEquals(expected, stringWriter1.toString());
        final StringWriter stringWriter2 = new StringWriter();
        try (WriterOutputStream writerOutputStream = WriterOutputStream.builder().setWriter(stringWriter2).setCharset(charset).get()) {
            writerOutputStream.write("¿Cómo estás".getBytes("Cp850"));
        }
        assertEquals(expected, stringWriter2.toString());
    }

    @Test
    void testLargeUTF8CharsetWithBufferedWrite() throws IOException {
        testWithBufferedWrite(LARGE_TEST_STRING, UTF_8);
    }

    @Test
    void testLargeUTF8CharsetWithSingleByteWrite() throws IOException {
        testWithSingleByteWrite(LARGE_TEST_STRING, StandardCharsets.UTF_8);
    }

    @Test
    void testLargeUTF8WithBufferedWrite() throws IOException {
        testWithBufferedWrite(LARGE_TEST_STRING, UTF_8);
    }

    @Test
    void testLargeUTF8WithSingleByteWrite() throws IOException {
        testWithSingleByteWrite(LARGE_TEST_STRING, UTF_8);
    }

    @Test
    void testNullCharsetDecoderWithSingleByteWrite() throws IOException {
        testWithSingleByteWrite(TEST_STRING, (CharsetDecoder) null);
    }

    @Test
    void testNullCharsetNameWithSingleByteWrite() throws IOException {
        testWithSingleByteWrite(TEST_STRING, (String) null);
    }

    @Test
    void testNullCharsetWithSingleByteWrite() throws IOException {
        testWithSingleByteWrite(TEST_STRING, (Charset) null);
    }

    @Test
    void testUTF16BEWithBufferedWrite() throws IOException {
        testWithBufferedWrite(TEST_STRING, UTF_16BE);
    }

    @Test
    void testUTF16BEWithSingleByteWrite() throws IOException {
        testWithSingleByteWrite(TEST_STRING, UTF_16BE);
    }

    @Test
    void testUTF16LEWithBufferedWrite() throws IOException {
        testWithBufferedWrite(TEST_STRING, UTF_16LE);
    }

    @Test
    void testUTF16LEWithSingleByteWrite() throws IOException {
        testWithSingleByteWrite(TEST_STRING, UTF_16LE);
    }

    @Test
    void testUTF16WithBufferedWrite() throws IOException {
        try {
            testWithBufferedWrite(TEST_STRING, UTF_16);
        } catch (final UnsupportedOperationException e) {
            if (!SystemProperties.getJavaVendor().contains("IBM")) {
                fail("This test should only throw UOE on IBM JDKs with broken UTF-16");
            }
        }
    }

    @Test
    void testUTF16WithSingleByteWrite() throws IOException {
        try {
            testWithSingleByteWrite(TEST_STRING, UTF_16);
        } catch (final UnsupportedOperationException e) {
            if (!SystemProperties.getJavaVendor().contains("IBM")) {
                fail("This test should only throw UOE on IBM JDKs with broken UTF-16");
            }
        }
    }

    @Test
    void testUTF8WithBufferedWrite() throws IOException {
        testWithBufferedWrite(TEST_STRING, UTF_8);
    }

    @Test
    void testUTF8WithSingleByteWrite() throws IOException {
        testWithSingleByteWrite(TEST_STRING, UTF_8);
    }

    private void testWithBufferedWrite(final String testString, final String charsetName) throws IOException {
        final byte[] expected = testString.getBytes(charsetName);
        final StringWriter writer = new StringWriter();
        try (WriterOutputStream out = WriterOutputStream.builder().setWriter(writer).setCharset(charsetName).get()) {
            int offset = 0;
            while (offset < expected.length) {
                final int length = Math.min(random.nextInt(128), expected.length - offset);
                out.write(expected, offset, length);
                offset += length;
            }
        }
        assertEquals(testString, writer.toString());
    }

    private void testWithSingleByteWrite(final String testString, final Charset charset) throws IOException {
        final byte[] bytes = testString.getBytes(Charsets.toCharset(charset));
        StringWriter writer = new StringWriter();
        try (WriterOutputStream out = new WriterOutputStream(writer, charset)) {
            writeOneAtATime(bytes, out);
        }
        assertEquals(testString, writer.toString());
        //
        writer = new StringWriter();
        try (WriterOutputStream out = WriterOutputStream.builder().setWriter(writer).setCharset(charset).get()) {
            writeOneAtATime(bytes, out);
        }
        assertEquals(testString, writer.toString());
    }

    private void testWithSingleByteWrite(final String testString, final CharsetDecoder charsetDecoder) throws IOException {
        final byte[] bytes = testString.getBytes(CharsetDecoders.toCharsetDecoder(charsetDecoder).charset());
        StringWriter writer = new StringWriter();
        try (WriterOutputStream out = new WriterOutputStream(writer, charsetDecoder)) {
            writeOneAtATime(bytes, out);
        }
        assertEquals(testString, writer.toString());
        //
        writer = new StringWriter();
        try (WriterOutputStream out = WriterOutputStream.builder().setWriter(writer).setCharsetDecoder(charsetDecoder).get()) {
            writeOneAtATime(bytes, out);
        }
        assertEquals(testString, writer.toString());
    }

    private void testWithSingleByteWrite(final String testString, final String charsetName) throws IOException {
        final byte[] bytes = testString.getBytes(Charsets.toCharset(charsetName));
        StringWriter writer = new StringWriter();
        try (WriterOutputStream out = new WriterOutputStream(writer, charsetName)) {
            writeOneAtATime(bytes, out);
        }
        assertEquals(testString, writer.toString());
        //
        writer = new StringWriter();
        try (WriterOutputStream out = WriterOutputStream.builder().setWriter(writer).setCharset(charsetName).get()) {
            writeOneAtATime(bytes, out);
        }
        assertEquals(testString, writer.toString());
    }

    @Test
    void testWriteImmediately() throws IOException {
        final StringWriter writer = new StringWriter();
        try (WriterOutputStream out = new WriterOutputStream(writer, "us-ascii", 1024, true)) {
            out.write("abc".getBytes(StandardCharsets.US_ASCII));
            assertEquals("abc", writer.toString());
        }
        // @formatter:off
        try (WriterOutputStream out = WriterOutputStream.builder()
                .setWriter(writer)
                .setCharset("us-ascii")
                .setBufferSize(1024)
                .setWriteImmediately(true)
                .setOpenOptions(StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE)
                .get()) {
            // @formatter:on
            out.write("abc".getBytes(StandardCharsets.US_ASCII));
            assertEquals("abcabc", writer.toString());
        }
    }

    private void writeOneAtATime(final byte[] bytes, final WriterOutputStream out) throws IOException {
        for (final byte b : bytes) {
            out.write(b);
        }
    }
}
