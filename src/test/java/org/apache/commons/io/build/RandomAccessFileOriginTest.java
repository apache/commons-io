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

import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.RandomAccessFile;

import org.apache.commons.io.RandomAccessFileMode;
import org.apache.commons.io.build.AbstractOrigin.RandomAccessFileOrigin;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link RandomAccessFileOrigin}.
 *
 * @see RandomAccessFile
 */
class RandomAccessFileOriginTest extends AbstractRandomAccessFileOriginTest<RandomAccessFile, RandomAccessFileOrigin> {

    @SuppressWarnings("resource")
    @Override
    protected RandomAccessFileOrigin newOriginRo() throws FileNotFoundException {
        return new RandomAccessFileOrigin(RandomAccessFileMode.READ_ONLY.create(FILE_NAME_RO));
    }

    @SuppressWarnings("resource")
    @Override
    protected RandomAccessFileOrigin newOriginRw() throws IOException {
        return new RandomAccessFileOrigin(RandomAccessFileMode.READ_WRITE.create(tempPath.resolve(FILE_NAME_RW)));
    }

    @Test
    void testGetByteArrayFileTooLarge() throws IOException {
        try (RandomAccessFile file = new RandomAccessFile(FILE_NAME_RO, "r") {
            @Override
            public long length() {
                return Integer.MAX_VALUE + 1L;
            }
        }) {
            final RandomAccessFileOrigin origin = new RandomAccessFileOrigin(file);
            assertThrows(IllegalStateException.class, origin::getByteArray);
        }
    }

    @Override
    @Test
    void testGetFile() {
        // Cannot convert a Writer to a File.
        assertThrows(UnsupportedOperationException.class, super::testGetFile);
    }

    @Override
    @Test
    void testGetPath() {
        // Cannot convert a Writer to a Path.
        assertThrows(UnsupportedOperationException.class, super::testGetPath);
    }

}
