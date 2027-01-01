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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.Reader;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLStreamHandler;
import java.nio.ByteBuffer;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.build.AbstractOrigin.URIOrigin;
import org.apache.commons.io.build.AbstractOrigin.URIOrigin.URIOpenOption;
import org.apache.commons.io.function.IOBiConsumer;
import org.apache.commons.io.input.BrokenInputStream;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.sun.net.httpserver.HttpServer;

/**
 * Tests {@link URIOrigin} with file, HTTP, and HTTPS URIs.
 *
 * @see URI
 */
class URIOriginTest extends AbstractOriginTest<URI, URIOrigin> {

    /**
     * Checks the connect timeout when connecting and the read timeout when opening the input stream.
     * Runs in a child JVM because the URL stream handler factory is global and can only be set once.
     */
    public static class TimeoutHandler extends URLStreamHandler {

        /**
         * Exercises both HTTP entry points without making network requests.
         *
         * @param args Unused.
         * @throws IOException if a stream or channel cannot be read.
         */
        public static void main(final String[] args) throws IOException {
            URL.setURLStreamHandlerFactory(protocol -> "http".equals(protocol) || "https".equals(protocol) ? new TimeoutHandler() : null);
            for (final URI uri : httpUris()) {
                final URIOrigin origin = new URIOrigin(uri);
                try (InputStream input = origin.getInputStream(URI_OPEN_OPTION)) {
                    assertEquals(42, input.read());
                }
                try (ReadableByteChannel channel = origin.getChannel(ReadableByteChannel.class, URI_OPEN_OPTION)) {
                    assertChannelContent(new byte[] { 42 }, channel);
                }
            }
        }

        @Override
        protected URLConnection openConnection(final URL url) {
            return new URLConnection(url) {
                @Override
                public void connect() {
                    assertEquals(CONNECT_TIMEOUT_MILLIS, getConnectTimeout(), "Connect timeout");
                    connected = true;
                }

                @Override
                public InputStream getInputStream() {
                    if (!connected) {
                        connect();
                    }
                    assertEquals(READ_TIMEOUT_MILLIS, getReadTimeout(), "Read timeout");
                    return new ByteArrayInputStream(new byte[] { 42 });
                }
            };
        }
    }

    private static final int CONNECT_TIMEOUT_MILLIS = 60_123;
    private static final int READ_TIMEOUT_MILLIS = 60_456;

    // @formatter:off
    private static final URIOpenOption URI_OPEN_OPTION = URIOpenOption.builder()
            .setConnectTimeout(Duration.ofMillis(CONNECT_TIMEOUT_MILLIS))
            .setReadTimeout(Duration.ofMillis(READ_TIMEOUT_MILLIS))
            .get();
    // @formatter:on

    private static void assertChannelContent(final byte[] expected, final ReadableByteChannel channel) throws IOException {
        final ByteBuffer buffer = ByteBuffer.allocate(expected.length);
        IOUtils.readFully(channel, buffer);
        assertArrayEquals(expected, buffer.array());
        buffer.clear();
        assertEquals(-1, channel.read(buffer));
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
    void testGetByteArrayHttpInvalidRange(final URI uri) {
        final URIOrigin origin = new URIOrigin(uri) {
            @Override
            public InputStream getInputStream(final OpenOption... options) {
                return fail("An invalid range must not open a connection.");
            }
        };
        assertThrows(IllegalArgumentException.class, () -> origin.getByteArray(0, -1));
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
    void testGetChannelFileURI() throws IOException {
        try (ReadableByteChannel channel = getOriginRo().getChannel(ReadableByteChannel.class)) {
            assertChannelContent(getFixtureByteArray(), channel);
        }
    }

    @Test
    void testGetChannelHttp() throws IOException {
        withHttpOrigin((origin, bytes) -> {
            try (ReadableByteChannel channel = origin.getChannel(ReadableByteChannel.class, URI_OPEN_OPTION)) {
                assertChannelContent(bytes, channel);
            }
        });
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
    @MethodSource("httpUris")
    void testGetCharSequenceHttpNullCharset(final URI uri) throws IOException {
        final byte[] bytes = "caf\u00e9".getBytes(StandardCharsets.UTF_8);
        try (InputStream input = new ByteArrayInputStream(bytes)) {
            assertEquals(new String(bytes, Charset.defaultCharset()), newHttpOrigin(uri, input).getCharSequence(null).toString());
        }
    }

    @Test
    void testGetInputStreamFileURI() throws IOException {
        try (InputStream input = getOriginRo().getInputStream(StandardOpenOption.READ)) {
            assertArrayEquals(getFixtureByteArray(), IOUtils.toByteArray(input));
        }
    }

    @Test
    void testGetInputStreamHttp() throws IOException {
        withHttpOrigin((origin, bytes) -> {
            try (InputStream input = origin.getInputStream(URI_OPEN_OPTION)) {
                assertArrayEquals(bytes, IOUtils.toByteArray(input));
            }
        });
    }

    @Test
    void testGetInputStreamHttpWithoutTimeouts() throws IOException {
        withHttpOrigin((origin, bytes) -> {
            try (InputStream input = origin.getInputStream((OpenOption[]) null)) {
                assertArrayEquals(bytes, IOUtils.toByteArray(input));
            }
            try (InputStream input = origin.getInputStream(StandardOpenOption.READ, URIOpenOption.builder().get())) {
                assertArrayEquals(bytes, IOUtils.toByteArray(input));
            }
        });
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
    void testHttpTimeouts() throws IOException, InterruptedException {
        final String executable = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        final String classPath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        final Path log = tempPath.resolve("timeouts.log");
        final Process process = new ProcessBuilder(executable, "-cp", classPath, TimeoutHandler.class.getName())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertTrue(process.waitFor(30, TimeUnit.SECONDS), "Timeout handler JVM did not exit");
            assertEquals(0, process.exitValue(), new String(Files.readAllBytes(log), StandardCharsets.UTF_8));
        } finally {
            process.destroyForcibly();
        }
    }

    @Test
    void testURIOpenOptionToString() {
        final URIOpenOption option = URIOpenOption.builder().setConnectTimeout(Duration.ofSeconds(1)).setReadTimeout(Duration.ofSeconds(2)).get();
        assertEquals("URIOpenOption [connectTimeout=PT1S, readTimeout=PT2S]", option.toString());
    }

    /**
     * Runs a test with a local HTTP origin and its expected response body.
     *
     * @param test The test to run.
     * @throws IOException if an I/O error occurs.
     */
    private void withHttpOrigin(final IOBiConsumer<URIOrigin, byte[]> test) throws IOException {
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
            test.accept(new URIOrigin(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/")), bytes);
        } finally {
            server.stop(0);
        }
    }
}
