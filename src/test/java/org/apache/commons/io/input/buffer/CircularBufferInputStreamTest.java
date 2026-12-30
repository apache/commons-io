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
package org.apache.commons.io.input.buffer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Random;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link CircularBufferInputStream}.
 */
class CircularBufferInputStreamTest {

    /**
     * System.currentTimeMillis(), when this test was written. Always using the same seed should ensure a reproducible test.
     */
    private final Random random = new Random(1530960934483L);

    void asssertNotEof(final int offset, final int res) {
        assertNotEquals(-1, res, () -> "Unexpected EOF at offset " + offset);
    }

    /**
     * Create a large, but random input buffer.
     */
    private byte[] newInputBuffer() {
        final byte[] buffer = new byte[16 * 512 + random.nextInt(512)];
        random.nextBytes(buffer);
        return buffer;
    }

    @Test
    void testAvailableIncludesBuffer() throws IOException {
        try (CircularBufferInputStream cbis = new CircularBufferInputStream(new ByteArrayInputStream(new byte[] { 1, 2, 3, 4, 5, 6 }), 4)) {
            assertEquals(6, cbis.available());
            for (int remaining = 5; remaining >= 0; remaining--) {
                assertNotEquals(IOUtils.EOF, cbis.read());
                assertEquals(remaining, cbis.available());
            }
        }
    }

    @Test
    void testIO683() throws IOException {
        final byte[] buffer = {0, 1, -2, -2, -1, 4};
        try (ByteArrayInputStream bais = new ByteArrayInputStream(buffer); CircularBufferInputStream cbis = new CircularBufferInputStream(bais)) {
            int b;
            int i = 0;
            while ((b = cbis.read()) != -1) {
                assertEquals(buffer[i] & 0xFF, b, "byte at index " + i + " should be equal");
                i++;
            }
            assertEquals(buffer.length, i, "Should have read all the bytes");
        }
    }

    @Test
    void testMarkNotSupported() throws IOException {
        try (CircularBufferInputStream cbis = new CircularBufferInputStream(new ByteArrayInputStream(new byte[] { 1, 2, 3, 4, 5, 6 }), 4)) {
            assertFalse(cbis.markSupported());
            cbis.mark(6);
            assertEquals(1, cbis.read());
            assertThrows(IOException.class, cbis::reset);
            assertArrayEquals(new byte[] { 2, 3, 4, 5, 6 }, IOUtils.toByteArray(cbis));
        }
    }

    @Test
    void testRandomRead() throws Exception {
        final byte[] inputBuffer = newInputBuffer();
        final byte[] bufferCopy = new byte[inputBuffer.length];
        final ByteArrayInputStream bais = new ByteArrayInputStream(inputBuffer);
        @SuppressWarnings("resource")
        final CircularBufferInputStream cbis = new CircularBufferInputStream(bais, 253);
        int offset = 0;
        final byte[] readBuffer = new byte[256];
        while (offset < bufferCopy.length) {
            switch (random.nextInt(2)) {
            case 0: {
                final int res = cbis.read();
                asssertNotEof(offset, res);
                // MUST compare bytes
                assertEquals(inputBuffer[offset], (byte) res, "Expected " + inputBuffer[offset] + " at offset " + offset + ", got " + res);
                ++offset;
                break;
            }
            case 1: {
                final int res = cbis.read(readBuffer, 0, random.nextInt(readBuffer.length + 1));
                asssertNotEof(offset, res);
                assertNotEquals(0, res, "Unexpected zero-byte-result at offset " + offset);
                for (int i = 0; i < res; i++) {
                    assertEquals(inputBuffer[offset], readBuffer[i], "Expected " + inputBuffer[offset] + " at offset " + offset + ", got " + readBuffer[i]);
                    ++offset;
                }
                break;
            }
            default:
                fail("Unexpected random choice value");
            }
        }
        assertTrue(true, "Test finished OK");
    }

    @Test
    void testSkip() throws IOException {
        try (CircularBufferInputStream cbis = new CircularBufferInputStream(new ByteArrayInputStream(new byte[] { 1, 2, 3, 4, 5, 6, 7, 8 }), 4)) {
            assertEquals(0, cbis.skip(-1));
            assertEquals(0, cbis.skip(0));
            // Nothing is buffered yet
            assertEquals(1, cbis.skip(1));
            // Buffers 2, 3, 4, 5
            assertEquals(2, cbis.read());
            assertEquals(2, cbis.skip(2));
            assertEquals(5, cbis.read());
            assertEquals(6, cbis.read());
            // Only 7 and 8 are left
            assertEquals(2, cbis.skip(10));
            assertEquals(0, cbis.skip(10));
            assertEquals(IOUtils.EOF, cbis.read());
        }
    }
}
