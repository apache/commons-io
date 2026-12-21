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
package org.apache.commons.io.comparator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

import java.io.File;
import java.util.Comparator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link ExtensionFileComparator}.
 */
class ExtensionFileComparatorTest extends ComparatorAbstractTest {

    @BeforeEach
    public void setUp() {
        comparator = (AbstractFileComparator) ExtensionFileComparator.EXTENSION_COMPARATOR;
        reverse = ExtensionFileComparator.EXTENSION_REVERSE;
        equalFile1 = new File("abc.foo");
        equalFile2 = new File("def.foo");
        lessFile   = new File("abc.abc");
        moreFile   = new File("abc.xyz");
    }

    /** Test case sensitivity */
    @Test
    void testCaseSensitivity() {
        final File file3 = new File("abc.FOO");
        final Comparator<File> sensitive = new ExtensionFileComparator(null); /* test null as well */
        assertEquals(0, sensitive.compare(equalFile1, equalFile2), "sensitive file1 & file2 = 0");
        assertTrue(sensitive.compare(equalFile1, file3) > 0, "sensitive file1 & file3 > 0");
        assertTrue(sensitive.compare(equalFile1, lessFile) > 0, "sensitive file1 & less  > 0");

        final Comparator<File> insensitive = ExtensionFileComparator.EXTENSION_INSENSITIVE_COMPARATOR;
        assertEquals(0, insensitive.compare(equalFile1, equalFile2), "insensitive file1 & file2 = 0");
        assertEquals(0, insensitive.compare(equalFile1, file3), "insensitive file1 & file3 = 0");
        assertTrue(insensitive.compare(equalFile1, lessFile) > 0, "insensitive file1 & file4 > 0");
        assertTrue(insensitive.compare(file3, lessFile) > 0, "insensitive file3 & less  > 0");
    }

    @ParameterizedTest
    @ValueSource(strings = { "C:file.txt", "a:meta.txt" })
    void testCompareDriveRelativeNames(final String path) {
        final File driveRelative = new File(path);
        final File file = new File("file.txt");
        assertEquals(0, comparator.compare(driveRelative, file));
        assertEquals(0, comparator.compare(file, driveRelative));
    }

    @Test
    void testCompareOrdinaryNamesWithoutReadingPath() {
        final File file = spy(new File("dir.ext/file.foo"));
        assertEquals(0, comparator.compare(file, equalFile1));
        assertEquals(0, comparator.compare(equalFile1, file));
        verify(file, never()).getPath();
    }

    @ParameterizedTest
    @ValueSource(strings = { "dir/a:meta.txt", "C:a:meta.txt", "C:foo.exe:bar.txt" })
    void testCompareStreamNames(final String path) {
        final File file = new File("file.txt");
        final File stream = new File(path);
        if (File.separatorChar == '\\') {
            assertThrows(IllegalArgumentException.class, () -> comparator.compare(stream, file));
            assertThrows(IllegalArgumentException.class, () -> comparator.compare(file, stream));
        } else {
            assertEquals(0, comparator.compare(stream, file));
            assertEquals(0, comparator.compare(file, stream));
        }
    }
}
