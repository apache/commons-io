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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.channels.Channel;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.function.Supplier;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.build.AbstractOrigin.URIOrigin;
import org.apache.commons.io.build.AbstractOrigin.URIOrigin.URIOpenOption;
import org.apache.commons.io.input.BrokenInputStream;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.sun.net.httpserver.HttpServer;

/**
 * Tests {@link URIOrigin}.
 *
 * A URIOrigin can convert into all other aspects.
 *
 * @see URI
 */
class URIOriginTest extends AbstractOriginTest<URI, URIOrigin> {

    // @formatter:off
    private static final URIOpenOption URI_OPEN_OPTION = URIOpenOption.builder()
            .setConnectTimeout(Duration.ofSeconds(60))
            .setReadTimeout(Duration.ofSeconds(60))
            .get();
    // @formatter:on

    static String[] fixtures() {
        return new String[] { "http://1.1.1.1", // IP
                "http://google.com", // HTTP
                "https://apache.org" // HTTPS
        };
    }

    static URI[] httpUris() {
        return new URI[] { URI.create("http://example.invalid/"), URI.create("https://example.invalid/"), URI.create("HtTpS://example.invalid/") };
    }

    private static URIOrigin newHttpOrigin(final URI uri, final InputStream input) {
        return new URIOrigin(uri) {
            @Override
            public InputStream getInputStream(final OpenOption... options) {
                return input;
            }
        };
    }

    private void checkRead(final Channel in, final Supplier<String> message) throws IOException {
        if (in instanceof ReadableByteChannel) {
            final ReadableByteChannel rbc = (ReadableByteChannel) in;
            assertNotEquals(-1, rbc.read(ByteBuffer.allocate(1)), message);
        }
    }

    private void checkRead(final InputStream in) throws IOException {
        assertNotEquals(-1, in.read());
    }

    @Override
    protected URIOrigin newOriginRo() {
        return new URIOrigin(Paths.get(FILE_NAME_RO).toUri());
    }

    @Override
    protected URIOrigin newOriginRw() {
        return new URIOrigin(tempPath.resolve(FILE_NAME_RW).toUri());
    }

    @Override
    protected void resetOriginRw() throws IOException {
        // Reset the file
        final Path rwPath = tempPath.resolve(FILE_NAME_RW);
        Files.write(rwPath, ArrayUtils.EMPTY_BYTE_ARRAY, StandardOpenOption.CREATE);
    }

    @ParameterizedTest
    @MethodSource("httpUris")
    void testGetByteArrayHttp(final URI uri) throws IOException {
        final byte[] bytes = { 0, 1, -1, 2 };
        try (InputStream input = new BufferedInputStream(new ByteArrayInputStream(bytes))) {
            assertArrayEquals(bytes, newHttpOrigin(uri, input).getByteArray());
            assertThrows(IOException.class, input::read);
        }
    }

    @ParameterizedTest
    @MethodSource("httpUris")
    void testGetByteArrayHttpRange(final URI uri) throws IOException {
        try (InputStream input = new ByteArrayInputStream(new byte[] { 0, 1, -1, 2 })) {
            assertArrayEquals(new byte[] { 1, -1 }, newHttpOrigin(uri, input).getByteArray(1, 2));
        }
    }

    @ParameterizedTest
    @MethodSource("httpUris")
    void testGetByteArrayHttpReadFailure(final URI uri) {
        final URIOrigin origin = newHttpOrigin(uri, new BrokenInputStream());
        final IOException exception = assertThrows(IOException.class, origin::getByteArray);
        assertEquals(1, exception.getSuppressed().length);
    }

    @Test
    void testGetChannelFileURI() throws Exception {
        final AbstractOrigin.URIOrigin origin = getOriginRo().asThis();
        try (Channel in = origin.getChannel()) {
            checkRead(in, origin::toString);
        }
    }

    @ParameterizedTest
    @MethodSource("httpUris")
    void testGetCharSequenceHttp(final URI uri) throws IOException {
        final String text = "caf\u00e9";
        try (InputStream input = new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_16LE))) {
            assertEquals(text, newHttpOrigin(uri, input).getCharSequence(StandardCharsets.UTF_16LE));
        }
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void testGetInputStrea(final String uri) throws Exception {
        final AbstractOrigin.URIOrigin origin = new AbstractOrigin.URIOrigin(new URI(uri));
        try (Channel in = origin.getChannel(URI_OPEN_OPTION)) {
            checkRead(in, uri::toString);
        }
    }

    @ParameterizedTest
    @MethodSource("fixtures")
    void testGetInputStream(final String uri) throws Exception {
        final AbstractOrigin.URIOrigin origin = new AbstractOrigin.URIOrigin(new URI(uri));
        try (InputStream in = origin.getInputStream(URI_OPEN_OPTION)) {
            checkRead(in);
        }
    }
    @Test
    void testGetInputStreamFileURI() throws Exception {
        final AbstractOrigin.URIOrigin origin = getOriginRo().asThis();
        try (InputStream in = origin.getInputStream()) {
            checkRead(in);
        }
    }

    @Test
    void testGetInputStreamHttpWithoutTimeouts() throws IOException {
        final byte[] bytes = getFixtureByteArray();
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.sendResponseHeaders(200, bytes.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        try {
            final URIOrigin origin = new URIOrigin(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"));
            try (InputStream input = origin.getInputStream((OpenOption[]) null)) {
                assertArrayEquals(bytes, IOUtils.toByteArray(input));
            }
            try (InputStream input = origin.getInputStream(StandardOpenOption.READ, URIOpenOption.builder().get())) {
                assertArrayEquals(bytes, IOUtils.toByteArray(input));
            }
        } finally {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @MethodSource("httpUris")
    void testGetReaderHttp(final URI uri) throws IOException {
        final String text = "caf\u00e9";
        try (InputStream input = new BufferedInputStream(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_16LE)))) {
            try (Reader reader = newHttpOrigin(uri, input).getReader(StandardCharsets.UTF_16LE)) {
                assertEquals(text, IOUtils.toString(reader));
            }
            assertThrows(IOException.class, input::read);
        }
    }

    @ParameterizedTest
    @MethodSource("httpUris")
    void testGetReaderHttpDefaultCharset(final URI uri) throws IOException {
        final String text = "content";
        try (InputStream input = new ByteArrayInputStream(text.getBytes(Charset.defaultCharset()));
                Reader reader = newHttpOrigin(uri, input).getReader(null)) {
            assertEquals(text, IOUtils.toString(reader));
        }
    }

    @Test
    void testURIOpenOptionToString() {
        final URIOpenOption option = URIOpenOption.builder().setConnectTimeout(Duration.ofSeconds(1)).setReadTimeout(Duration.ofSeconds(2)).get();
        assertEquals("URIOpenOption [connectTimeout=PT1S, readTimeout=PT2S]", option.toString());
    }
}
