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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import org.apache.commons.io.IORandomAccessFile;
import org.apache.commons.io.build.AbstractOrigin.AbstractRandomAccessFileOrigin;
import org.apache.commons.io.build.AbstractOrigin.IORandomAccessFileOrigin;
import org.apache.commons.io.build.AbstractOrigin.RandomAccessFileOrigin;
import org.apache.commons.lang3.ArrayUtils;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link RandomAccessFileOrigin} and {@link IORandomAccessFileOrigin}.
 *
 * @param <T> The type of instances to build.
 * @param <B> The type of builder subclass.
 * @see RandomAccessFile
 * @see IORandomAccessFile
 */
public abstract class AbstractRandomAccessFileOriginTest<T extends RandomAccessFile, B extends AbstractRandomAccessFileOrigin<T, B>>
        extends AbstractOriginTest<T, B> {

    @Override
    protected void resetOriginRw() throws IOException {
        // Reset the file
        final Path rwPath = tempPath.resolve(FILE_NAME_RW);
        Files.write(rwPath, ArrayUtils.EMPTY_BYTE_ARRAY, StandardOpenOption.CREATE);
    }

    @Test
    void testGetByteArrayInvalidRangePreservesFilePointer() throws IOException {
        final T file = getOriginRo().get();
        file.seek(1);
        assertThrows(IOException.class, () -> getOriginRo().getByteArray(-1, 1));
        assertEquals(1, file.getFilePointer());
        assertThrows(IllegalArgumentException.class, () -> getOriginRo().getByteArray(2, -1));
        assertEquals(1, file.getFilePointer());
        assertThrows(EOFException.class, () -> getOriginRo().getByteArray(Long.MAX_VALUE, 1));
        assertEquals(1, file.getFilePointer());
    }

    @Test
    void testGetByteArrayLongPosition() throws IOException {
        final long position = Integer.MAX_VALUE + 1L;
        assertEquals(0, getOriginRo().getByteArray(position, 0).length);
        assertEquals(position, getOriginRo().get().getFilePointer());
    }
}
