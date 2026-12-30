/*
 *  Licensed to the Apache Software Foundation (ASF) under one or more
 *  contributor license agreements.  See the NOTICE file distributed with
 *  this work for additional information regarding copyright ownership.
 *  The ASF licenses this file to You under the Apache License, Version 2.0
 *  (the "License"); you may not use this file except in compliance with
 *  the License.  You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */

package org.apache.commons.io.input;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Tests {@link Input}.
 */
class InputTest {

    private static final int OVERFLOW_THRESHOLD = 1 << 30;

    @Test
    void testNextBufferLength() {
        assertEquals(2, Input.nextBufferLength(1, 3));
        assertEquals(16, Input.nextBufferLength(8, 16));
        assertEquals(16, Input.nextBufferLength(8, Integer.MAX_VALUE));
        assertEquals(9, Input.nextBufferLength(8, 9));
        assertEquals(15, Input.nextBufferLength(8, 15));
    }

    /**
     * Tests IO-899: {@code length * 2} must not overflow.
     */
    @Test
    void testNextBufferLengthOverflow() {
        assertEquals(Integer.MAX_VALUE - 1, Input.nextBufferLength(OVERFLOW_THRESHOLD - 1, Integer.MAX_VALUE));
        assertEquals(Integer.MAX_VALUE, Input.nextBufferLength(OVERFLOW_THRESHOLD, Integer.MAX_VALUE));
        assertEquals(OVERFLOW_THRESHOLD + 1, Input.nextBufferLength(OVERFLOW_THRESHOLD, OVERFLOW_THRESHOLD + 1));
        assertEquals(Integer.MAX_VALUE, Input.nextBufferLength(Integer.MAX_VALUE - 1, Integer.MAX_VALUE));
    }
}
