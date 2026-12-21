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

package org.apache.commons.io.file;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFileAttributes;
import java.util.GregorianCalendar;
import java.util.Iterator;

import org.apache.commons.io.file.attribute.FileTimes;
import org.apache.commons.io.filefilter.NameFileFilter;
import org.apache.commons.io.function.IOConsumer;
import org.apache.commons.io.test.TestUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.SystemProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;

/**
 * Tests {@link PathUtils}.
 */
class PathUtilsTest extends AbstractTempDirTest {

    private static final String STRING_FIXTURE = "Hello World";

    static final byte[] BYTE_ARRAY_FIXTURE = STRING_FIXTURE.getBytes(StandardCharsets.UTF_8);

    private static final String PATH_FIXTURE = "NOTICE.txt";

    /**
     * Checks that a colon in a provider's file name retains its meaning when the parent path is removed.
     *
     * @param fileSystem A file system that allows colons in file names.
     */
    private static void assertExtensionAndBaseNameWithColon(final FileSystem fileSystem) {
        final Path nested = fileSystem.getPath("dir/a:meta.txt");
        final Path relative = fileSystem.getPath("./a:meta.txt");
        for (final Path path : new Path[] { nested, nested.getFileName(), fileSystem.getPath("a:meta.txt"), relative, relative.normalize() }) {
            if (File.separatorChar == '\\') {
                assertThrows(IllegalArgumentException.class, () -> PathUtils.getExtension(path), path::toString);
                assertThrows(IllegalArgumentException.class, () -> PathUtils.getBaseName(path), path::toString);
            } else {
                assertEquals("txt", PathUtils.getExtension(path), path::toString);
                assertEquals("a:meta", PathUtils.getBaseName(path), path::toString);
            }
        }
    }

    private Path current() {
        return PathUtils.current();
    }

    private Long getLastModifiedMillis(final Path file) throws IOException {
        return Files.getLastModifiedTime(file).toMillis();
    }

    private Path getNonExistentPath() {
        return Paths.get("/does not exist/for/certain");
    }

    private void setLastModifiedMillis(final Path file, final long millis) throws IOException {
        Files.setLastModifiedTime(file, FileTime.fromMillis(millis));
    }

    /**
     * Tests {@link PathUtils#clear(Path)} by writing known non-zero bytes to a temporary file, calling {@code clear()}, and verifying that every byte in the
     * file is {@code 0} and that the file length is unchanged. Also verifies the returned {@link Path} is the same instance.
     *
     * @throws IOException Thrown on a test failure.
     */
    @Test
    void testClear() throws IOException {
        final Path file = tempDirPath.resolve("testClear.bin");
        final byte[] originalData = { 1, 2, 3, 4, 5, 6, 7, 8 };
        Files.write(file, originalData);
        assertEquals(originalData.length, Files.size(file)); // Sanity check
        // clear() should zero all bytes and return the same Path
        final Path echoRaf = PathUtils.clear(file);
        assertSame(file, echoRaf);
        final byte[] result = Files.readAllBytes(file);
        assertEquals(originalData.length, result.length, "File length must be unchanged after clear()");
        assertArrayEquals(new byte[originalData.length], result, "All bytes should be 0 after clear()");
    }

    /**
     * Tests {@link PathUtils#clearIfExists(Path)} when the path exists: verifies that all bytes are zeroed, the file length is unchanged, and the returned
     * {@link Path} is the same instance.
     *
     * @throws IOException Thrown on a test failure.
     */
    @Test
    void testClearIfExistsExistingFile() throws IOException {
        final Path file = tempDirPath.resolve("testClearIfExists.bin");
        final byte[] originalData = { 1, 2, 3, 4, 5, 6, 7, 8 };
        Files.write(file, originalData);
        assertEquals(originalData.length, Files.size(file)); // Sanity check
        // clearIfExists() should zero all bytes and return the same Path
        final Path returned = PathUtils.clearIfExists(file);
        assertSame(file, returned, "clearIfExists() should return the given path when it exists");
        final byte[] result = Files.readAllBytes(file);
        assertEquals(originalData.length, result.length, "File length must be unchanged after clearIfExists()");
        assertArrayEquals(new byte[originalData.length], result, "All bytes should be 0 after clearIfExists()");
    }

    /**
     * Tests {@link PathUtils#clearIfExists(Path)} when the path does not exist: verifies the method is a no-op and returns the given (non-existing) path.
     *
     * @throws IOException Thrown on a test failure.
     */
    @Test
    void testClearIfExistsNonExistentFile() throws IOException {
        final Path nonExistent = tempDirPath.resolve("does-not-exist.bin");
        assertFalse(Files.exists(nonExistent)); // Sanity check
        final Path returned = PathUtils.clearIfExists(nonExistent);
        assertSame(nonExistent, returned, "clearIfExists() should return the given path when it does not exist");
        assertFalse(Files.exists(nonExistent), "clearIfExists() must not create the file when it does not exist");
    }

    /**
     * Tests {@link PathUtils#clearIfExists(Path)} with a {@code null} path: verifies the method returns {@code null} without throwing an exception.
     *
     * @throws IOException Thrown on a test failure.
     */
    @Test
    void testClearIfExistsNull() throws IOException {
        assertNull(PathUtils.clearIfExists(null));
    }

    @Test
    void testCreateDirectoriesAlreadyExists() throws IOException {
        assertEquals(tempDirPath.getParent(), PathUtils.createParentDirectories(tempDirPath));
    }

    @SuppressWarnings("resource") // FileSystems.getDefault() is a singleton
    @Test
    void testCreateDirectoriesForRoots() throws IOException {
        for (final Path path : FileSystems.getDefault().getRootDirectories()) {
            final Path parent = path.getParent();
            assertNull(parent);
            assertEquals(parent, PathUtils.createParentDirectories(path));
        }
    }

    @Test
    void testCreateDirectoriesForRootsLinkOptionNull() throws IOException {
        for (final File f : File.listRoots()) {
            final Path path = f.toPath();
            assertEquals(path.getParent(), PathUtils.createParentDirectories(path, (LinkOption) null));
        }
    }

    @Test
    void testCreateDirectoriesNew() throws IOException {
        assertEquals(tempDirPath, PathUtils.createParentDirectories(tempDirPath.resolve("child")));
    }

    @Test
    void testCreateDirectoriesSymlink() throws IOException {
        final Path symlinkedDir = createTempSymbolicLinkedRelativeDir(tempDirPath);
        final String leafDirName = "child";
        final Path newDirFollowed = PathUtils.createParentDirectories(symlinkedDir.resolve(leafDirName), PathUtils.NULL_LINK_OPTION);
        assertEquals(Files.readSymbolicLink(symlinkedDir), newDirFollowed);
    }

    @Test
    void testCreateDirectoriesSymlinkClashing() throws IOException {
        final Path symlinkedDir = createTempSymbolicLinkedRelativeDir(tempDirPath);
        assertEquals(symlinkedDir, PathUtils.createParentDirectories(symlinkedDir.resolve("child")));
    }

    @Test
    void testCreateDirectoriesSymlinkInCurrentDirectory() throws IOException {
        final Path fixture = Files.createTempDirectory(current().toAbsolutePath().normalize(), "path-utils-");
        final Path link = fixture.resolveSibling(fixture.getFileName() + "-link");
        try {
            final Path target = fixture.getFileName().resolve("target");
            Files.createSymbolicLink(link, target);
            assertEquals(target, PathUtils.createParentDirectories(link.getFileName().resolve("file.txt"), PathUtils.NULL_LINK_OPTION));
            assertTrue(Files.isDirectory(fixture.resolve("target")));
        } finally {
            Files.deleteIfExists(link);
            PathUtils.deleteDirectory(fixture);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "Windows resolves parent traversal differently from POSIX systems")
    void testCreateDirectoriesSymlinkParentTraversal(final boolean absoluteTarget) throws IOException {
        final Path fixture = Files.createTempDirectory(current().toAbsolutePath().normalize(), "path-utils-");
        try {
            final Path linkDir = Files.createDirectories(fixture.resolve("linkDir"));
            final Path nested = Files.createDirectories(linkDir.resolve("other/nested"));
            final Path targetDir = Files.createDirectories(linkDir.resolve(fixture.getFileName()));
            Files.createSymbolicLink(targetDir.resolve("hop"), nested);
            final Path relativeTarget = fixture.getFileName().resolve("hop/../target");
            final Path target = absoluteTarget ? linkDir.resolve(relativeTarget) : relativeTarget;
            final Path link = Files.createSymbolicLink(linkDir.resolve("link"), target);
            assertEquals(linkDir.resolve(relativeTarget), PathUtils.createParentDirectories(link.resolve("file.txt"), PathUtils.NULL_LINK_OPTION));
            assertTrue(Files.isDirectory(linkDir.resolve("other/target")));
            assertFalse(Files.exists(targetDir.resolve("target")));
            assertFalse(Files.exists(fixture.resolve("target")));
        } finally {
            PathUtils.deleteDirectory(fixture);
        }
    }

    @ParameterizedTest
    @CsvSource({ "false,false", "false,true", "true,false", "true,true" })
    void testCreateDirectoriesSymlinkRelativeTarget(final boolean existingTarget, final boolean relativeInput) throws IOException {
        // Keep both the intended target and any incorrectly CWD-relative target inside a unique, owned fixture.
        final Path fixture = Files.createTempDirectory(current().toAbsolutePath().normalize(), "path-utils-");
        try {
            final Path linkDir = Files.createDirectories(fixture.resolve("linkDir"));
            final Path target = fixture.getFileName().resolve("target");
            final Path expected = linkDir.resolve(target);
            if (existingTarget) {
                Files.createDirectories(expected);
            }
            final Path link = Files.createSymbolicLink(linkDir.resolve("link"), target);
            final Path input = relativeInput ? current().toAbsolutePath().normalize().relativize(link) : link;
            final Path parent = PathUtils.createParentDirectories(input.resolve("file.txt"), PathUtils.NULL_LINK_OPTION);
            // Files.createDirectories() may return an absolute path when it creates missing ancestors.
            assertEquals(expected.toAbsolutePath(), parent.toAbsolutePath());
            assertTrue(Files.isDirectory(expected));
            assertFalse(Files.exists(fixture.resolve("target")));
        } finally {
            PathUtils.deleteDirectory(fixture);
        }
    }

    @Test
    void testCreateDirectoriesSymlinkRelativeTargetNoFollow() throws IOException {
        final Path link = Files.createSymbolicLink(tempDirPath.resolve("link"), Paths.get("target"));
        assertEquals(link, PathUtils.createParentDirectories(link.resolve("file.txt")));
        assertEquals(link, PathUtils.createParentDirectories(link.resolve("file.txt"), LinkOption.NOFOLLOW_LINKS));
        assertFalse(Files.exists(tempDirPath.resolve("target")));
    }

    @Test
    void testGetBaseNamePathBaseCases() {
        assertEquals("bar", PathUtils.getBaseName(Paths.get("a/b/c/bar.foo")));
        assertEquals("foo", PathUtils.getBaseName(Paths.get("foo")));
        assertEquals("", PathUtils.getBaseName(Paths.get("")));
        assertEquals("", PathUtils.getBaseName(Paths.get(".")));
        for (final File f : File.listRoots()) {
            assertNull(PathUtils.getBaseName(f.toPath()));
        }
    }

    @Test
    void testGetBaseNamePathCornerCases() {
        assertNull(PathUtils.getBaseName((Path) null));
        assertEquals("foo", PathUtils.getBaseName(Paths.get("foo.")));
        assertEquals("", PathUtils.getBaseName(Paths.get("bar/.foo")));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void testGetBaseNamePathWindowsRoot() {
        assertNull(PathUtils.getBaseName(Paths.get("C:\\")));
    }

    @Test
    @DisabledOnOs(OS.MAC)
    void testGetDosFileAttributeView() {
        // dir
        final DosFileAttributeView dosFileAttributeView = PathUtils.getDosFileAttributeView(current());
        final Path path = Paths.get("this-file-does-not-exist-at.all");
        assertFalse(Files.exists(path));
        assertNotNull(dosFileAttributeView);
        // missing file
        assertNotNull(PathUtils.getDosFileAttributeView(path));
    }

    @Test
    @EnabledOnOs(OS.MAC)
    void testGetDosFileAttributeViewMac() {
        assertNull(PathUtils.getDosFileAttributeView(current()));
        final Path path = Paths.get("this-file-does-not-exist-at.all");
        assertFalse(Files.exists(path));
        assertNull(PathUtils.getDosFileAttributeView(path));
    }

    @Test
    void testGetDosFileAttributeViewNull() {
        assertThrows(NullPointerException.class, () -> PathUtils.getDosFileAttributeView(null));
    }

    @Test
    void testGetExtension() {
        assertNull(PathUtils.getExtension(null));
        assertEquals("ext", PathUtils.getExtension(Paths.get("file.ext")));
        assertEquals("", PathUtils.getExtension(Paths.get("README")));
        assertEquals("com", PathUtils.getExtension(Paths.get("domain.dot.com")));
        assertEquals("jpeg", PathUtils.getExtension(Paths.get("image.jpeg")));
        assertEquals("", PathUtils.getExtension(Paths.get("a.b/c")));
        assertEquals("txt", PathUtils.getExtension(Paths.get("a.b/c.txt")));
        assertEquals("", PathUtils.getExtension(Paths.get("a/b/c")));
        assertEquals("", PathUtils.getExtension(Paths.get("a.b\\c")));
        assertEquals("txt", PathUtils.getExtension(Paths.get("a.b\\c.txt")));
        assertEquals("", PathUtils.getExtension(Paths.get("a\\b\\c")));
        assertEquals("", PathUtils.getExtension(Paths.get("C:\\temp\\foo.bar\\README")));
        assertEquals("ext", PathUtils.getExtension(Paths.get("../filename.ext")));
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void testGetExtensionAndBaseNameDriveRelative() {
        final Path path = Paths.get("C:file.txt");
        assertEquals("txt", PathUtils.getExtension(path));
        assertEquals("file", PathUtils.getBaseName(path));
    }

    @Test
    void testGetExtensionAndBaseNameWithJimfs() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.unix())) {
            assertExtensionAndBaseNameWithColon(fileSystem);
            final Path file = fileSystem.getPath("dir:meta/file.txt");
            assertEquals("txt", PathUtils.getExtension(file));
            assertEquals("file", PathUtils.getBaseName(file));
            final Path beforeBackslash = fileSystem.getPath("dir/a.b\\c");
            assertEquals("", PathUtils.getExtension(beforeBackslash));
            assertEquals("a.b\\c", PathUtils.getBaseName(beforeBackslash));
            final Path afterBackslash = fileSystem.getPath("dir/a\\b.txt");
            assertEquals("txt", PathUtils.getExtension(afterBackslash));
            assertEquals("a\\b", PathUtils.getBaseName(afterBackslash));
            assertNull(PathUtils.getExtension(fileSystem.getPath("/")));
            assertNull(PathUtils.getBaseName(fileSystem.getPath("/")));
        }
    }

    @Test
    void testGetExtensionAndBaseNameWithJimfsColonAndBackslash() throws IOException {
        try (FileSystem fileSystem = Jimfs.newFileSystem(Configuration.unix())) {
            final Path colonBeforeBackslash = fileSystem.getPath("dir/a:meta\\leaf.txt");
            assertEquals("txt", PathUtils.getExtension(colonBeforeBackslash));
            assertEquals("a:meta\\leaf", PathUtils.getBaseName(colonBeforeBackslash));
            final Path colonAfterBackslash = fileSystem.getPath("dir/a:meta\\a:leaf.txt");
            if (File.separatorChar == '\\') {
                assertThrows(IllegalArgumentException.class, () -> PathUtils.getExtension(colonAfterBackslash));
                assertThrows(IllegalArgumentException.class, () -> PathUtils.getBaseName(colonAfterBackslash));
            } else {
                assertEquals("txt", PathUtils.getExtension(colonAfterBackslash));
                assertEquals("a:meta\\a:leaf", PathUtils.getBaseName(colonAfterBackslash));
            }
        }
    }

    @Test
    void testGetExtensionAndBaseNameWithZipFileSystem() throws IOException {
        try (FileSystem fileSystem = FileSystems.newFileSystem(Paths.get("src/test/resources/org/apache/commons/io/empty.zip"), (ClassLoader) null)) {
            assertExtensionAndBaseNameWithColon(fileSystem);
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void testGetExtensionWithColon() {
        assertEquals("txt", PathUtils.getExtension(Paths.get("foo.exe:bar.txt")));
    }

    @Test
    void testGetFileName() {
        assertNull(PathUtils.getFileName(null, null));
        assertNull(PathUtils.getFileName(null, Path::toString));
        assertNull(PathUtils.getFileName(Paths.get("/"), Path::toString));
        assertNull(PathUtils.getFileName(Paths.get("/"), Path::toString));
        assertEquals("", PathUtils.getFileName(Paths.get(""), Path::toString));
        assertEquals("a", PathUtils.getFileName(Paths.get("a"), Path::toString));
        assertEquals("a", PathUtils.getFileName(Paths.get("p", "a"), Path::toString));
    }

    @Test
    void testGetFileNameString() {
        assertNull(PathUtils.getFileNameString(Paths.get("/")));
        assertEquals("", PathUtils.getFileNameString(Paths.get("")));
        assertEquals("a", PathUtils.getFileNameString(Paths.get("a")));
        assertEquals("a", PathUtils.getFileNameString(Paths.get("p", "a")));
    }

    @Test
    void testGetLastModifiedFileTime_File_Present() throws IOException {
        assertNotNull(PathUtils.getLastModifiedFileTime(current().toFile()));
    }

    @Test
    void testGetLastModifiedFileTime_Path_Absent() throws IOException {
        assertNull(PathUtils.getLastModifiedFileTime(getNonExistentPath()));
    }

    @Test
    void testGetLastModifiedFileTime_Path_FileTime_Absent() throws IOException {
        final FileTime fromMillis = FileTime.fromMillis(0);
        assertEquals(fromMillis, PathUtils.getLastModifiedFileTime(getNonExistentPath(), fromMillis));
    }

    @Test
    void testGetLastModifiedFileTime_Path_Present() throws IOException {
        assertNotNull(PathUtils.getLastModifiedFileTime(current()));
    }

    @Test
    void testGetLastModifiedFileTime_URI_Present() throws IOException {
        assertNotNull(PathUtils.getLastModifiedFileTime(current().toUri()));
    }

    @Test
    void testGetLastModifiedFileTime_URL_Present() throws IOException, URISyntaxException {
        assertNotNull(PathUtils.getLastModifiedFileTime(current().toUri().toURL()));
    }

    @Test
    void testGetPath() {
        final String validKey = "user.dir";
        final Path value = Paths.get(System.getProperty(validKey));
        assertEquals(value, PathUtils.getPath(validKey, null));
        assertEquals(value, PathUtils.getPath(validKey, validKey));
        final String invalidKey = "this property key does not exist";
        assertEquals(value, PathUtils.getPath(invalidKey, value.toString()));
        assertNull(PathUtils.getPath(invalidKey, null));
        assertEquals(value, PathUtils.getPath(null, value.toString()));
        assertEquals(value, PathUtils.getPath("", value.toString()));
    }

    @Test
    void testGetTempDirectory() {
        final Path tempDirectory = Paths.get(SystemProperties.getJavaIoTmpdir());
        assertEquals(tempDirectory, PathUtils.getTempDirectory());
    }

    @Test
    void testIsDirectory(@TempDir final Path tempDir) throws IOException {
        assertFalse(PathUtils.isDirectory(null));

        assertTrue(PathUtils.isDirectory(tempDirPath));
        final Path testFile1 = Files.createTempFile(tempDirPath, "prefix", null);
        assertFalse(PathUtils.isDirectory(testFile1));

        final Path directory = Files.createDirectory(tempDir.resolve("directory"));
        assertTrue(PathUtils.isDirectory(directory));
        Files.delete(directory);
        assertFalse(PathUtils.isDirectory(directory));
    }

    @Test
    void testIsPosix() throws IOException {
        boolean isPosix;
        try {
            Files.getPosixFilePermissions(current());
            isPosix = true;
        } catch (final UnsupportedOperationException e) {
            isPosix = false;
        }
        assertEquals(isPosix, PathUtils.isPosix(current()));
    }

    @Test
    void testIsPosixAbsentFile() {
        assertFalse(PathUtils.isPosix(Paths.get("ImNotHereAtAllEver.never")));
        assertFalse(PathUtils.isPosix(null));
    }

    @Test
    void testIsRegularFile() throws IOException {
        assertFalse(PathUtils.isRegularFile(null));

        assertFalse(PathUtils.isRegularFile(tempDirPath));
        final Path testFile1 = Files.createTempFile(tempDirPath, "prefix", null);
        assertTrue(PathUtils.isRegularFile(testFile1));

        Files.delete(testFile1);
        assertFalse(PathUtils.isRegularFile(testFile1));
    }

    @Test
    void testNewDirectoryStream() throws Exception {
        final PathFilter pathFilter = new NameFileFilter(PATH_FIXTURE);
        try (DirectoryStream<Path> stream = PathUtils.newDirectoryStream(current(), pathFilter)) {
            final Iterator<Path> iterator = stream.iterator();
            final Path path = iterator.next();
            assertEquals(PATH_FIXTURE, PathUtils.getFileNameString(path));
            assertFalse(iterator.hasNext());
        }
    }

    @Test
    void testNewOutputStreamExistingFileAppendFalse() throws IOException {
        testNewOutputStreamNewFile(false);
        testNewOutputStreamNewFile(false);
    }

    @Test
    void testNewOutputStreamExistingFileAppendTrue() throws IOException {
        testNewOutputStreamNewFile(true);
        final Path file = writeToNewOutputStream(true);
        assertArrayEquals(ArrayUtils.addAll(BYTE_ARRAY_FIXTURE, BYTE_ARRAY_FIXTURE), Files.readAllBytes(file));
    }

    void testNewOutputStreamNewFile(final boolean append) throws IOException {
        final Path file = writeToNewOutputStream(append);
        assertArrayEquals(BYTE_ARRAY_FIXTURE, Files.readAllBytes(file));
    }

    @Test
    void testNewOutputStreamNewFileAppendFalse() throws IOException {
        testNewOutputStreamNewFile(false);
    }

    @Test
    void testNewOutputStreamNewFileAppendTrue() throws IOException {
        testNewOutputStreamNewFile(true);
    }

    @Test
    void testNewOutputStreamNewFileInsideExistingSymlinkedDir() throws IOException {
        final Path symlinkDir = createTempSymbolicLinkedRelativeDir(tempDirPath);
        final Path file = symlinkDir.resolve("test.txt");
        try (OutputStream outputStream = PathUtils.newOutputStream(file, new LinkOption[] {})) {
            // empty
        }
        try (OutputStream outputStream = PathUtils.newOutputStream(file, null)) {
            // empty
        }
        try (OutputStream outputStream = PathUtils.newOutputStream(file, true)) {
            // empty
        }
        try (OutputStream outputStream = PathUtils.newOutputStream(file, false)) {
            // empty
        }
    }

    @Test
    void testNewOutputStreamSymlinkRelativeTarget() throws IOException {
        final Path fixture = Files.createTempDirectory(current().toAbsolutePath().normalize(), "path-utils-");
        try {
            final Path linkDir = Files.createDirectories(fixture.resolve("linkDir"));
            final Path target = fixture.getFileName().resolve("target");
            final Path link = Files.createSymbolicLink(linkDir.resolve("link"), target);
            try (OutputStream output = PathUtils.newOutputStream(link.resolve("file.txt"), false)) {
                output.write(BYTE_ARRAY_FIXTURE);
            }
            assertArrayEquals(BYTE_ARRAY_FIXTURE, Files.readAllBytes(linkDir.resolve(target).resolve("file.txt")));
            assertFalse(Files.exists(fixture.resolve("target")));
        } finally {
            PathUtils.deleteDirectory(fixture);
        }
    }

    @Test
    void testReadAttributesPosix() throws IOException {
        boolean isPosix;
        try {
            Files.getPosixFilePermissions(current());
            isPosix = true;
        } catch (final UnsupportedOperationException e) {
            isPosix = false;
        }
        assertEquals(isPosix, PathUtils.readAttributes(current(), PosixFileAttributes.class) != null);
    }

    @Test
    void testReadStringEmptyFile() throws IOException {
        final Path path = Paths.get("src/test/resources/org/apache/commons/io/test-file-empty.bin");
        assertEquals(StringUtils.EMPTY, PathUtils.readString(path, StandardCharsets.UTF_8));
        assertEquals(StringUtils.EMPTY, PathUtils.readString(path, null));
    }

    @Test
    void testReadStringSimpleUtf8() throws IOException {
        final Path path = Paths.get("src/test/resources/org/apache/commons/io/test-file-simple-utf8.bin");
        final String expected = "ABC\r\n";
        assertEquals(expected, PathUtils.readString(path, StandardCharsets.UTF_8));
        assertEquals(expected, PathUtils.readString(path, null));
    }

    @Test
    @DisabledOnOs(OS.LINUX)
    void testSetReadOnlyFile() throws IOException {
        final Path resolved = tempDirPath.resolve("testSetReadOnlyFile.txt");
        // Ask now, as we are allowed before editing parent permissions.
        final boolean isPosix = PathUtils.isPosix(tempDirPath);

        PathUtils.writeString(resolved, "test", StandardCharsets.UTF_8);
        final boolean readable = Files.isReadable(resolved);
        final boolean writable = Files.isWritable(resolved);
        final boolean regularFile = Files.isRegularFile(resolved);
        final boolean executable = Files.isExecutable(resolved);
        final boolean hidden = Files.isHidden(resolved);
        final boolean directory = Files.isDirectory(resolved);
        final boolean symbolicLink = Files.isSymbolicLink(resolved);
        // Sanity checks
        assertTrue(readable);
        assertTrue(writable);
        // Test A
        PathUtils.setReadOnly(resolved, false);
        assertTrue(Files.isReadable(resolved), "isReadable");
        assertTrue(Files.isWritable(resolved), "isWritable");
        // Again, shouldn't blow up.
        PathUtils.setReadOnly(resolved, false);
        assertTrue(Files.isReadable(resolved), "isReadable");
        assertTrue(Files.isWritable(resolved), "isWritable");
        //
        assertEquals(regularFile, Files.isReadable(resolved));
        assertEquals(executable, Files.isExecutable(resolved));
        assertEquals(hidden, Files.isHidden(resolved));
        assertEquals(directory, Files.isDirectory(resolved));
        assertEquals(symbolicLink, Files.isSymbolicLink(resolved));
        // Test B
        PathUtils.setReadOnly(resolved, true);
        if (isPosix) {
            // On POSIX, now that the parent is not WX, the file is not readable.
            assertFalse(Files.isReadable(resolved), "isReadable");
        } else {
            assertTrue(Files.isReadable(resolved), "isReadable");
        }
        assertFalse(Files.isWritable(resolved), "isWritable");
        final DosFileAttributeView dosFileAttributeView = PathUtils.getDosFileAttributeView(resolved);
        if (dosFileAttributeView != null) {
            assertTrue(dosFileAttributeView.readAttributes().isReadOnly());
        }
        if (isPosix) {
            assertFalse(Files.isReadable(resolved));
        } else {
            assertEquals(regularFile, Files.isReadable(resolved));
        }
        assertEquals(executable, Files.isExecutable(resolved));
        assertEquals(hidden, Files.isHidden(resolved));
        assertEquals(directory, Files.isDirectory(resolved));
        assertEquals(symbolicLink, Files.isSymbolicLink(resolved));
        //
        PathUtils.setReadOnly(resolved, false);
        PathUtils.deleteFile(resolved);
    }

    @Test
    void testSetReadOnlyFileAbsent() {
        assertThrows(IOException.class, () -> PathUtils.setReadOnly(Paths.get("does-not-exist-at-all-ever-never"), true));
    }

    @Test
    void testTouch() throws IOException {
        testTouch(PathUtils::touch);
    }

    private void testTouch(IOConsumer<Path> toucher) throws IOException {
        assertThrows(NullPointerException.class, () -> PathUtils.touch(null));
        final Path file = managedTempDirPath.resolve("touch.txt");
        Files.deleteIfExists(file);
        assertFalse(Files.exists(file), "Bad test: test file still exists");
        toucher.accept(file);
        assertTrue(Files.exists(file), "touch() created file");
        try (OutputStream out = Files.newOutputStream(file)) {
            assertEquals(0, Files.size(file), "Created empty file.");
            out.write(0);
        }
        assertEquals(1, Files.size(file), "Wrote one byte to file");
        final long y2k = new GregorianCalendar(2000, 0, 1).getTime().getTime();
        setLastModifiedMillis(file, y2k); // 0L fails on Win98
        assertEquals(y2k, getLastModifiedMillis(file), "Bad test: set lastModified set incorrect value");
        final long nowMillis = System.currentTimeMillis();
        toucher.accept(file);
        assertEquals(1, Files.size(file), "FileUtils.touch() didn't empty the file.");
        assertNotEquals(y2k, getLastModifiedMillis(file), "FileUtils.touch() changed lastModified");
        final int delta = 3000;
        assertTrue(getLastModifiedMillis(file) >= nowMillis - delta, "FileUtils.touch() changed lastModified to more than now-3s");
        assertTrue(getLastModifiedMillis(file) <= nowMillis + delta, "FileUtils.touch() changed lastModified to less than now+3s");
    }

    @Test
    void testTouchFileTime() throws IOException {
        testTouch(p -> PathUtils.touch(p, FileTimes.now()));

    }

    @Test
    void testWriteStringToFile1() throws Exception {
        final Path file = tempDirPath.resolve("write.txt");
        PathUtils.writeString(file, "Hello \u1234", StandardCharsets.UTF_8);
        final byte[] text = "Hello \u1234".getBytes(StandardCharsets.UTF_8);
        TestUtils.assertEqualContent(text, file);
    }

    /**
     * Tests newOutputStream() here and don't use Files.write obviously.
     */
    private Path writeToNewOutputStream(final boolean append) throws IOException {
        final Path file = tempDirPath.resolve("test1.txt");
        try (OutputStream os = PathUtils.newOutputStream(file, append)) {
            os.write(BYTE_ARRAY_FIXTURE);
        }
        return file;
    }

}
