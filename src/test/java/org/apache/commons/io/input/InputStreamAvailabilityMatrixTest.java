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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Covers empty, partial, and full buffers at the availability cap, and all three-operation circular-stream sequences
 * over single/bulk reads, positive/nonpositive skips, empty reads, availability, and close.
 */
class InputStreamAvailabilityMatrixTest {

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 7})
    void testBufferedAvailabilityThresholds(final int buffered) throws IOException {
        for (final int available : new int[] {0, 1, Integer.MAX_VALUE - buffered - 1, Integer.MAX_VALUE - buffered,
                Integer.MAX_VALUE - Math.max(0, buffered - 1), Integer.MAX_VALUE}) {
            for (int consumed = 0; consumed <= buffered; consumed++) {
                try (InputStream source = new InputStream() {
                    @Override
                    public int available() {
                        return available;
                    }

                    @Override
                    public int read() {
                        return 7;
                    }
                }; UnsynchronizedBufferedInputStream input = new UnsynchronizedBufferedInputStream.Builder().setInputStream(source)
                        .setBufferSize(buffered + 1).get()) {
                    assertEquals(7, input.read());
                    input.mark(buffered + 1);
                    assertEquals(consumed, input.skip(consumed));
                    final int expected = (int) Math.min(Integer.MAX_VALUE, (long) available + buffered - consumed);
                    assertEquals(expected, input.available());
                    assertEquals(expected, input.available());
                    input.reset();
                    assertEquals((int) Math.min(Integer.MAX_VALUE, (long) available + buffered), input.available());
                    assertEquals(buffered, input.skip(buffered));
                    assertEquals(available, input.available());
                    input.close();
                    assertThrows(IOException.class, input::available);
                }
            }
        }
    }

    @ParameterizedTest
    @ValueSource(longs = {Long.MIN_VALUE, -1, 0, 1, 2, 3, 4, Integer.MAX_VALUE - 1L, Integer.MAX_VALUE,
        Integer.MAX_VALUE + 1L, Integer.MAX_VALUE + 2L, Long.MAX_VALUE})
    void testCircularOperationSequences(final long target) throws IOException {
        for (int encoded = 0; encoded < 512; encoded++) {
            long consumed = 0;
            boolean closed = false;
            int sequence = encoded;
            try (InputStream input = new CircularInputStream(new byte[] {1, 2, 3}, target)) {
                for (int step = 0; step < 3; step++) {
                    final int operation = sequence % 8;
                    sequence /= 8;
                    final long remaining = closed ? 0 : target < 0 ? Long.MAX_VALUE : target - consumed;
                    switch (operation) {
                    case 0:
                        assertEquals(remaining == 0 ? -1 : (int) (consumed % 3 + 1), input.read());
                        consumed += remaining > 0 ? 1 : 0;
                        break;
                    case 1:
                        final byte[] bytes = new byte[5];
                        Arrays.fill(bytes, (byte) -1);
                        final int read = remaining == 0 ? -1 : (int) Math.min(3, remaining);
                        assertEquals(read, input.read(bytes, 1, 3));
                        for (int i = 0; i < bytes.length; i++) {
                            assertEquals(i >= 1 && i <= read ? (int) ((consumed + i - 1) % 3 + 1) : -1, bytes[i]);
                        }
                        consumed += Math.max(0, read);
                        break;
                    case 2:
                        final long skipped = Math.min(2, remaining);
                        assertEquals(skipped, input.skip(2));
                        consumed += skipped;
                        break;
                    case 3:
                        assertEquals(0, input.skip(Long.MIN_VALUE));
                        break;
                    case 4:
                        assertEquals(0, input.skip(0));
                        break;
                    case 5:
                        input.close();
                        closed = true;
                        break;
                    case 6:
                        assertEquals(0, input.read(new byte[0]));
                        break;
                    default:
                        assertEquals((int) Math.min(Integer.MAX_VALUE, remaining), input.available());
                        break;
                    }
                    final int expected = closed ? 0 : target < 0 ? Integer.MAX_VALUE : (int) Math.min(Integer.MAX_VALUE, target - consumed);
                    assertEquals(expected, input.available());
                    assertEquals(expected, input.available());
                }
            }
        }
    }
}
