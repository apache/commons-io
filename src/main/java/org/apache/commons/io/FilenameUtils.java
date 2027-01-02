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

package org.apache.commons.io;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * General file name and file path manipulation utilities. The methods in this class operate on strings that represent relative or absolute paths. Nothing in
 * this class ever accesses the file system, or depends on whether a path points to a file that exists.
 * <p>
 * When dealing with file names, you can hit problems when moving from a Windows based development machine to a Unix based production machine. This class aims
 * to help avoid those problems.
 * </p>
 * <p>
 * <strong>NOTE</strong>: You may be able to avoid using this class entirely simply by using JDK {@link File File} objects and the two argument constructor
 * {@link File#File(java.io.File, String) File(File,String)}.
 * </p>
 * <p>
 * Most methods in this class are designed to work the same on both Unix and Windows. Some methods depend on the host operating system. For example,
 * the extension methods reject NTFS alternate data stream names on Windows. See {@link #getExtension(String)}.
 * </p>
 * <p>
 * Most methods recognize both separators (forward and backslashes), and both sets of prefixes. See the Javadoc of each method for details.
 * </p>
 * <p>
 * This class defines six components within a path (sometimes called a file name or a full file name). Given an absolute Windows path such as
 * C:\dev\project\file.txt they are:
 * </p>
 * <ul>
 * <li>the full file name, or just file name - C:\dev\project\file.txt</li>
 * <li>the prefix - C:\</li>
 * <li>the path - dev\project\</li>
 * <li>the full path - C:\dev\project\</li>
 * <li>the name - file.txt</li>
 * <li>the base name - file</li>
 * <li>the extension - txt</li>
 * </ul>
 * <p>
 * Given an absolute Unix path such as /dev/project/file.txt they are:
 * </p>
 * <ul>
 * <li>the full file name, or just file name - /dev/project/file.txt</li>
 * <li>the prefix - /</li>
 * <li>the path - dev/project</li>
 * <li>the full path - /dev/project</li>
 * <li>the name - file.txt</li>
 * <li>the base name - file</li>
 * <li>the extension - txt</li>
 * </ul>
 * <p>
 * Given a relative Windows path such as dev\project\file.txt they are:
 * </p>
 * <ul>
 * <li>the full file name, or just file name - dev\project\file.txt</li>
 * <li>the prefix - null</li>
 * <li>the path - dev\project\</li>
 * <li>the full path - dev\project\</li>
 * <li>the name - file.txt</li>
 * <li>the base name - file</li>
 * <li>the extension - txt</li>
 * </ul>
 * <p>
 * Given an absolute Unix path such as /dev/project/file.txt they are:
 * </p>
 * <ul>
 * <li>the full path, full file name, or just file name - /dev/project/file.txt</li>
 * <li>the prefix - /</li>
 * <li>the path - dev/project</li>
 * <li>the full path - /dev/project</li>
 * <li>the name - file.txt</li>
 * <li>the base name - file</li>
 * <li>the extension - txt</li>
 * </ul>
 * <p>
 * This class works best if directory names end with a separator. If you omit the last separator, it is impossible to determine if the last component
 * corresponds to a file or a directory. This class treats final components that do not end with a separator as files, not directories.
 * </p>
 * <p>
 * This class only supports Unix and Windows style names. Prefixes are matched as follows:
 * </p>
 *
 * <pre>
 * Windows:
 * a\b\c.txt           --&gt; ""          --&gt; relative
 * \a\b\c.txt          --&gt; "\"         --&gt; current drive absolute
 * C:a\b\c.txt         --&gt; "C:"        --&gt; drive relative
 * C:\a\b\c.txt        --&gt; "C:\"       --&gt; absolute
 * \\server\a\b\c.txt  --&gt; "\\server\" --&gt; UNC
 *
 * Unix:
 * a/b/c.txt           --&gt; ""          --&gt; relative
 * /a/b/c.txt          --&gt; "/"         --&gt; absolute
 * ~/a/b/c.txt         --&gt; "~/"        --&gt; current user
 * ~                   --&gt; "~/"        --&gt; current user (slash added)
 * ~user/a/b/c.txt     --&gt; "~user/"    --&gt; named user
 * ~user               --&gt; "~user/"    --&gt; named user (slash added)
 * </pre>
 * <p>
 * Both prefix styles are matched, irrespective of the machine that you are currently running on.
 * </p>
 *
 * @since 1.1
 */
public class FilenameUtils {

    private static final String[] EMPTY_STRING_ARRAY = {};

    private static final String EMPTY_STRING = "";

    private static final int NOT_FOUND = -1;

    /**
     * The extension separator character.
     *
     * @since 1.4
     */
    public static final char EXTENSION_SEPARATOR = '.';

    /**
     * The extension separator String.
     *
     * @since 1.4
     */
    public static final String EXTENSION_SEPARATOR_STR = Character.toString(EXTENSION_SEPARATOR);

    /**
     * The Unix separator character.
     */
    private static final char UNIX_NAME_SEPARATOR = '/';

    /**
     * The Windows separator character.
     */
    private static final char WINDOWS_NAME_SEPARATOR = '\\';

    /**
     * The system separator character.
     */
    private static final char SYSTEM_NAME_SEPARATOR = File.separatorChar;

    private static final Pattern IPV4_PATTERN = Pattern.compile("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$");

    private static final int IPV4_MAX_OCTET_VALUE = 255;

    private static final int IPV6_MAX_HEX_GROUPS = 8;

    private static final int IPV6_MAX_HEX_DIGITS_PER_GROUP = 4;

    private static final int MAX_UNSIGNED_SHORT = 0xffff;

    private static final int BASE_16 = 16;

    // Possessive repetition avoids recursive backtracking for long registered names.
    private static final Pattern REG_NAME_PATTERN = Pattern.compile("(?:[a-zA-Z0-9._~!$&'()*+,;=-]|%[a-fA-F0-9]{2})*+");

    /**
     * Concatenates a fileName to a base path using normal command line style rules.
     * <p>
     * The effect is equivalent to resultant directory after changing directory to the first argument, followed by changing directory to the second argument.
     * </p>
     * <p>
     * The first argument is the base path, the second is the path to concatenate. The returned path is always normalized via {@link #normalize(String)}, thus
     * {@code ..} is handled.
     * </p>
     * <p>
     * If {@code fullFileNameToAdd} has a prefix for which {@link #getPrefixLength(String)} returns a positive length, then {@code basePath} is ignored and
     * {@code fullFileNameToAdd} is normalized and returned. Otherwise, the paths will be joined, normalized and returned. Both Unix and Windows prefixes are
     * recognized on every platform, including tilde prefixes such as {@code ~/} and {@code ~user/}, drive-relative prefixes such as {@code C:}, and UNC
     * prefixes. UNC prefixes may begin with any combination of two forward or backward slashes, including {@code \/} and {@code /\}.
     * </p>
     * <p>
     * The output will be the same on both Unix and Windows except for the separator character.
     * </p>
     *
     * <pre>
     * /foo/      + bar        --&gt;  /foo/bar
     * /foo       + bar        --&gt;  /foo/bar
     * /foo       + /bar       --&gt;  /bar
     * /foo       + C:/bar     --&gt;  C:/bar
     * /foo       + C:bar      --&gt;  C:bar [1]
     * /foo/a/    + ../bar     --&gt;  /foo/bar
     * /foo/      + ../../bar  --&gt;  null
     * /foo/      + /bar       --&gt;  /bar
     * /foo/..    + /bar       --&gt;  /bar
     * /foo       + bar/c.txt  --&gt;  /foo/bar/c.txt
     * /foo/c.txt + bar        --&gt;  /foo/c.txt/bar [2]
     * </pre>
     * <p>
     * [1] Note that the Windows relative drive prefix is unreliable when used with this method.
     * </p>
     * <p>
     * [2] Note that the first parameter must be a path. If it ends with a name, then the name will be built into the concatenated path. If this might be a
     * problem, use {@link #getFullPath(String)} on the base path argument.
     * </p>
     *
     * <p>
     * <strong>Security note:</strong> This method does not ensure that the result stays within {@code basePath}. Callers handling untrusted paths must validate
     * the result against the intended base directory. Rejecting names for which {@code getPrefixLength(name) != 0} prevents prefix-based replacement of the
     * base, but is not sufficient to ensure containment: for example, {@code concat("/base", "../outside")} returns a path to {@code /outside}. Normalization
     * only manipulates the path string; it does not resolve symbolic links or establish containment in the file system.
     * </p>
     *
     * @param basePath          The base path to attach to, always treated as a path.
     * @param fullFileNameToAdd The file name (or path) to attach to the base.
     * @return The concatenated path, or null if invalid.
     * @throws IllegalArgumentException if the result path contains the null character ({@code U+0000}).
     */
    public static String concat(final String basePath, final String fullFileNameToAdd) {
        final int prefix = getPrefixLength(fullFileNameToAdd);
        if (prefix < 0) {
            return null;
        }
        if (prefix > 0) {
            return normalize(fullFileNameToAdd);
        }
        if (basePath == null) {
            return null;
        }
        final int len = basePath.length();
        if (len == 0) {
            return normalize(fullFileNameToAdd);
        }
        final char ch = basePath.charAt(len - 1);
        if (isSeparator(ch)) {
            return normalize(basePath + fullFileNameToAdd);
        }
        return normalize(basePath + '/' + fullFileNameToAdd);
    }

    /**
     * Determines whether the {@code parent} directory contains the {@code child} (a file or directory).
     *
     * <p>
     * The file names are expected to be normalized. This method does not read from the file system, and there is no guarantee or expectation that these paths
     * actually exist. It does not resolve symbolic links or establish containment in the file system.
     * </p>
     *
     * <p>
     * Comparisons use {@link IOCase#SYSTEM}, whose case sensitivity follows the operating system of the running JVM. This method does not detect the case
     * sensitivity of the target file system, which may differ from these conventions, for example for a remote file system.
     * </p>
     *
     * Edge cases:
     * <ul>
     * <li>A null or empty parent or child path: return false</li>
     * <li>A directory does not contain itself: return false</li>
     * </ul>
     *
     * @param canonicalParent The path string to consider as the parent.
     * @param canonicalChild  The path string to consider as the child.
     * @return true if the candidate leaf is under the specified composite. False otherwise.
     * @since 2.2
     * @see FileUtils#directoryContains(File, File)
     */
    public static boolean directoryContains(final String canonicalParent, final String canonicalChild) {
        if (isEmpty(canonicalParent) || isEmpty(canonicalChild) || IOCase.SYSTEM.checkEquals(canonicalParent, canonicalChild)) {
            return false;
        }
        final char separator = toSeparator(canonicalParent.charAt(0) == UNIX_NAME_SEPARATOR);
        final String parentWithEndSeparator = canonicalParent.charAt(canonicalParent.length() - 1) == separator ? canonicalParent : canonicalParent + separator;
        return IOCase.SYSTEM.checkStartsWith(canonicalChild, parentWithEndSeparator);
    }

    /**
     * Does the work of getting the path.
     *
     * @param fileName            The file name.
     * @param includeEndSeparator true to include the end separator.
     * @return The path.
     * @throws IllegalArgumentException if the result path contains the null character ({@code U+0000}).
     */
    private static String doGetFullPath(final String fileName, final boolean includeEndSeparator) {
        if (fileName == null) {
            return null;
        }
        final int prefix = getPrefixLength(fileName);
        if (prefix < 0) {
            return null;
        }
        if (prefix >= fileName.length()) {
            if (includeEndSeparator) {
                return getPrefix(fileName); // add end slash if necessary
            }
            return fileName;
        }
        final int index = indexOfLastSeparator(fileName);
        if (index < 0) {
            return fileName.substring(0, prefix);
        }
        int end = index + (includeEndSeparator ? 1 : 0);
        if (end == 0) {
            end++;
        }
        return fileName.substring(0, end);
    }

    /**
     * Does the work of getting the path.
     *
     * @param fileName     The file name.
     * @param separatorAdd 0 to omit the end separator, 1 to return it.
     * @return The path.
     * @throws IllegalArgumentException if the result path contains the null character ({@code U+0000}).
     */
    private static String doGetPath(final String fileName, final int separatorAdd) {
        if (fileName == null) {
            return null;
        }
        final int prefix = getPrefixLength(fileName);
        if (prefix < 0) {
            return null;
        }
        final int index = indexOfLastSeparator(fileName);
        final int endIndex = index + separatorAdd;
        if (prefix >= fileName.length() || index < 0 || prefix >= endIndex) {
            return EMPTY_STRING;
        }
        return requireNonNullChars(fileName.substring(prefix, endIndex));
    }

    /**
     * Internal method to perform the normalization.
     *
     * @param fileName      The file name.
     * @param separator     The separator character to use.
     * @param keepSeparator true to keep the final separator.
     * @return The normalized fileName.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}).
     */
    private static String doNormalize(final String fileName, final char separator, final boolean keepSeparator) {
        if (fileName == null) {
            return null;
        }
        requireNonNullChars(fileName);
        int size = fileName.length();
        if (size == 0) {
            return fileName;
        }
        final int prefix = getPrefixLength(fileName);
        if (prefix < 0) {
            return null;
        }
        final char[] array = new char[size + 2]; // +1 for possible extra slash, +2 for arraycopy
        fileName.getChars(0, fileName.length(), array, 0);
        // fix separators throughout
        final char otherSeparator = flipSeparator(separator);
        for (int i = 0; i < array.length; i++) {
            if (array[i] == otherSeparator) {
                array[i] = separator;
            }
        }
        // add extra separator on the end to simplify code below
        boolean lastIsDirectory = true;
        if (array[size - 1] != separator) {
            array[size++] = separator;
            lastIsDirectory = false;
        }
        // adjoining slashes
        // If we get here, prefix can only be 0 or greater, size 1 or greater
        // If prefix is 0, set loop start to 1 to prevent index errors
        for (int i = prefix != 0 ? prefix : 1; i < size; i++) {
            if (array[i] == separator && array[i - 1] == separator) {
                System.arraycopy(array, i, array, i - 1, size - i);
                size--;
                i--;
            }
        }
        // period slash
        for (int i = prefix + 1; i < size; i++) {
            if (array[i] == separator && array[i - 1] == '.' && (i == prefix + 1 || array[i - 2] == separator)) {
                if (i == size - 1) {
                    lastIsDirectory = true;
                }
                System.arraycopy(array, i + 1, array, i - 1, size - i);
                size -= 2;
                i--;
            }
        }
        // double period slash
        outer: for (int i = prefix + 2; i < size; i++) {
            if (array[i] == separator && array[i - 1] == '.' && array[i - 2] == '.' && (i == prefix + 2 || array[i - 3] == separator)) {
                if (i == prefix + 2) {
                    return null;
                }
                if (i == size - 1) {
                    lastIsDirectory = true;
                }
                int j;
                for (j = i - 4; j >= prefix; j--) {
                    if (array[j] == separator) {
                        // remove b/../ from a/b/../c
                        System.arraycopy(array, i + 1, array, j + 1, size - i);
                        size -= i - j;
                        i = j + 1;
                        continue outer;
                    }
                }
                // remove a/../ from a/../c
                System.arraycopy(array, i + 1, array, prefix, size - i);
                size -= i + 1 - prefix;
                i = prefix + 1;
            }
        }
        if (size <= 0) { // should never be less than 0
            return EMPTY_STRING;
        }
        if (size <= prefix || lastIsDirectory && keepSeparator) {
            return new String(array, 0, size); // keep trailing separator
        }
        return new String(array, 0, size - 1); // lose trailing separator
    }

    /**
     * Checks whether two file names are exactly equal.
     * <p>
     * No processing is performed on the file names other than comparison. This is merely a null-safe case-sensitive string equality.
     * </p>
     *
     * @param fileName1 The first file name, may be null.
     * @param fileName2 The second file name, may be null.
     * @return true if the file names are equal, null equals null.
     * @see IOCase#SENSITIVE
     */
    public static boolean equals(final String fileName1, final String fileName2) {
        return equals(fileName1, fileName2, false, IOCase.SENSITIVE);
    }

    /**
     * Checks whether two file names are equal, optionally normalizing and providing control over the case-sensitivity.
     *
     * @param fileName1 The first file name, may be null.
     * @param fileName2 The second file name, may be null.
     * @param normalize whether to normalize the file names.
     * @param ioCase    what case sensitivity rule to use, null means case-sensitive.
     * @return true if the file names are equal, null equals null.
     * @since 1.3
     */
    public static boolean equals(String fileName1, String fileName2, final boolean normalize, final IOCase ioCase) {
        if (fileName1 == null || fileName2 == null) {
            return fileName1 == null && fileName2 == null;
        }
        if (normalize) {
            fileName1 = normalize(fileName1);
            if (fileName1 == null) {
                return false;
            }
            fileName2 = normalize(fileName2);
            if (fileName2 == null) {
                return false;
            }
        }
        return IOCase.value(ioCase, IOCase.SENSITIVE).checkEquals(fileName1, fileName2);
    }

    /**
     * Checks whether two file names are equal after both have been normalized.
     * <p>
     * Both file names are first passed to {@link #normalize(String)}. The check is then performed in a case-sensitive manner.
     * </p>
     *
     * @param fileName1 The first file name, may be null.
     * @param fileName2 The second file name, may be null.
     * @return true if the file names are equal, null equals null.
     * @see IOCase#SENSITIVE
     */
    public static boolean equalsNormalized(final String fileName1, final String fileName2) {
        return equals(fileName1, fileName2, true, IOCase.SENSITIVE);
    }

    /**
     * Checks whether two file names are equal using the case rules of the system after both have been normalized.
     * <p>
     * Both file names are first passed to {@link #normalize(String)}. The check is then performed case-sensitively on Unix and case-insensitively on Windows.
     * </p>
     *
     * @param fileName1 The first file name, may be null.
     * @param fileName2 The second file name, may be null.
     * @return true if the file names are equal, null equals null.
     * @see IOCase#SYSTEM
     */
    public static boolean equalsNormalizedOnSystem(final String fileName1, final String fileName2) {
        return equals(fileName1, fileName2, true, IOCase.SYSTEM);
    }

    /**
     * Checks whether two file names are equal using the case rules of the system.
     * <p>
     * No processing is performed on the file names other than comparison. The check is case-sensitive on Unix and case-insensitive on Windows.
     * </p>
     *
     * @param fileName1 The first file name, may be null.
     * @param fileName2 The second file name, may be null.
     * @return true if the file names are equal, null equals null.
     * @see IOCase#SYSTEM
     */
    public static boolean equalsOnSystem(final String fileName1, final String fileName2) {
        return equals(fileName1, fileName2, false, IOCase.SYSTEM);
    }

    /**
     * Flips the Windows name separator to Linux and vice-versa.
     *
     * @param ch The Windows or Linux name separator.
     * @return The Windows or Linux name separator.
     */
    static char flipSeparator(final char ch) {
        if (ch == UNIX_NAME_SEPARATOR) {
            return WINDOWS_NAME_SEPARATOR;
        }
        if (ch == WINDOWS_NAME_SEPARATOR) {
            return UNIX_NAME_SEPARATOR;
        }
        throw new IllegalArgumentException(String.valueOf(ch));
    }

    /**
     * Gets the last path component without its extension.
     *
     * <p>
     * The last component starts after the last slash or backslash. If there is no separator, the result retains any leading drive designator.
     * The last period in this component and the text after it are removed.
     * </p>
     *
     * <pre>
     * a/b/c.txt     --&gt; c
     * a\b\c.txt     --&gt; c
     * a/b/c.foo.txt --&gt; c.foo
     * a.txt         --&gt; a
     * C:file.txt    --&gt; C:file
     * a/b/c         --&gt; c
     * a/b/c/        --&gt; ""
     * </pre>
     * <p>
     * On Windows, a drive designator must start the path. For example, {@code "a:meta.txt"} returns {@code "a:meta"}, while {@code ".\a:meta.txt"}
     * identifies an alternate data stream and causes an {@link IllegalArgumentException}.
     * </p>
     *
     * @param fileName The file name, null returns null.
     * @return The base name, an empty string if none exists, or {@code null} if the file name is {@code null}.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}) or, on Windows, if the last path component contains a
     *                                  colon other than the one in a leading drive designator.
     * @see #getExtension(String)
     */
    public static String getBaseName(final String fileName) {
        if (fileName == null) {
            return null;
        }
        requireNonNullChars(fileName);
        final int lastSeparator = indexOfLastSeparator(fileName);
        final int extension = indexOfExtension(fileName, lastSeparator);
        return fileName.substring(lastSeparator + 1, extension == NOT_FOUND ? fileName.length() : extension);
    }

    /**
     * Gets the extension of a file name.
     * <p>
     * This method returns the text after the last period if no slash or backslash follows it.
     * </p>
     *
     * <pre>
     * foo.txt      --&gt; "txt"
     * a/b/c.jpg    --&gt; "jpg"
     * a/b.txt/c    --&gt; ""
     * a/b/c        --&gt; ""
     * </pre>
     * <p>
     * On Windows, names like {@code "foo.exe:bar.txt"} identify an alternate data stream ({@code bar.txt}) on the file {@code foo.exe}. Before Commons IO 2.7,
     * this method returned {@code "txt"} for that name on Windows. Commons IO 2.7 and later throw an {@link IllegalArgumentException} on Windows instead.
     * On other operating systems, this method continues to treat the name as text and returns {@code "txt"}.
     * </p>
     *
     * <p>
     * Since 2.23.0, this method accepts drive-relative paths without a directory separator on Windows. A drive designator consists of an ASCII letter
     * followed by a colon at the start of the path. For example, {@code "C:file.txt"} and {@code "a:meta.txt"} return {@code "txt"}.
     * The names {@code ".\a:meta.txt"} and {@code "C:foo.exe:bar.txt"} still cause an {@link IllegalArgumentException} because the last path component
     * contains a stream separator.
     * </p>
     *
     * <p>
     * Pass the original path when checking for stream separators on Windows. For example, {@code getExtension("dir/a:meta.txt")} throws
     * {@link IllegalArgumentException}, but {@code getExtension(getName("dir/a:meta.txt"))} returns {@code "txt"}. Removing the directory leaves
     * {@code "a:meta.txt"}, which starts with a drive designator.
     * </p>
     *
     * <p>
     * Extension extraction does not validate whether a file name is safe or legal for a destination file system. Callers transferring files between systems
     * must validate names against the destination's rules separately.
     * </p>
     *
     * @param fileName The file name to retrieve the extension of.
     * @return The extension of the file or an empty string if none exists or {@code null} if the file name is {@code null}.
     * @throws IllegalArgumentException on Windows if the last path component contains a colon other than the one in a leading drive designator.
     */
    public static String getExtension(final String fileName) throws IllegalArgumentException {
        if (fileName == null) {
            return null;
        }
        final int index = indexOfExtension(fileName);
        if (index == NOT_FOUND) {
            return EMPTY_STRING;
        }
        return fileName.substring(index + 1);
    }

    /**
     * Gets the full path (prefix + path) from a full file name.
     * <p>
     * This method will handle a file in either Unix or Windows format. The method is entirely text based, and returns the text before and including the last
     * forward or backslash.
     * </p>
     *
     * <pre>
     * C:\a\b\c.txt --&gt; C:\a\b\
     * ~/a/b/c.txt  --&gt; ~/a/b/
     * a.txt        --&gt; ""
     * a/b/c        --&gt; a/b/
     * a/b/c/       --&gt; a/b/c/
     * C:           --&gt; C:
     * C:\          --&gt; C:\
     * ~            --&gt; ~/
     * ~/           --&gt; ~/
     * ~user        --&gt; ~user/
     * ~user/       --&gt; ~user/
     * </pre>
     * <p>
     * The output will be the same irrespective of the machine that the code is running on.
     * </p>
     *
     * @param fileName The file name, null returns null.
     * @return The path of the file, an empty string if none exists, null if invalid.
     * @throws IllegalArgumentException if the result path contains the null character ({@code U+0000}).
     */
    public static String getFullPath(final String fileName) {
        return doGetFullPath(fileName, true);
    }

    /**
     * Gets the full path (prefix + path) from a full file name, excluding the final directory separator.
     * <p>
     * This method will handle a file in either Unix or Windows format. The method is entirely text based, and returns the text before the last forward or
     * backslash.
     * </p>
     *
     * <pre>
     * C:\a\b\c.txt --&gt; C:\a\b
     * ~/a/b/c.txt  --&gt; ~/a/b
     * a.txt        --&gt; ""
     * a/b/c        --&gt; a/b
     * a/b/c/       --&gt; a/b/c
     * C:           --&gt; C:
     * C:\          --&gt; C:\
     * ~            --&gt; ~
     * ~/           --&gt; ~
     * ~user        --&gt; ~user
     * ~user/       --&gt; ~user
     * </pre>
     * <p>
     * The output will be the same irrespective of the machine that the code is running on.
     * </p>
     *
     * @param fileName The file name, null returns null.
     * @return The path of the file, an empty string if none exists, null if invalid.
     * @throws IllegalArgumentException if the result path contains the null character ({@code U+0000}).
     */
    public static String getFullPathNoEndSeparator(final String fileName) {
        return doGetFullPath(fileName, false);
    }

    /**
     * Gets the name minus the path from a full file name.
     * <p>
     * This method will handle a file in either Unix or Windows format. The text after the last forward or backslash is returned.
     * </p>
     *
     * <pre>
     * a/b/c.txt --&gt; c.txt
     * a\b\c.txt --&gt; c.txt
     * a.txt     --&gt; a.txt
     * a/b/c     --&gt; c
     * a/b/c/    --&gt; ""
     * </pre>
     * <p>
     * The result is the same on all platforms. On Windows, passing the result to {@link #getExtension(String)} can change how a colon is interpreted.
     * For example, this method turns {@code "dir/a:meta.txt"} into the drive-relative path {@code "a:meta.txt"}.
     * </p>
     *
     * @param fileName The file name, null returns null.
     * @return The name of the file without the path, or an empty string if none exists.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}).
     */
    public static String getName(final String fileName) {
        if (fileName == null) {
            return null;
        }
        return requireNonNullChars(fileName).substring(indexOfLastSeparator(fileName) + 1);
    }

    /**
     * Gets the path from a full file name, which excludes the prefix and the name.
     * <p>
     * This method will handle a file in either Unix or Windows format. The method is entirely text based, and returns the text before and including the last
     * forward or backslash.
     * </p>
     *
     * <pre>
     * C:\a\b\c.txt --&gt; a\b\
     * ~/a/b/c.txt  --&gt; a/b/
     * a.txt        --&gt; ""
     * a/b/c        --&gt; a/b/
     * a/b/c/       --&gt; a/b/c/
     * </pre>
     * <p>
     * The output will be the same irrespective of the machine that the code is running on.
     * </p>
     * <p>
     * This method drops the prefix from the result. See {@link #getFullPath(String)} for the method that retains the prefix.
     * </p>
     *
     * @param fileName The file name, null returns null.
     * @return The path of the file, an empty string if none exists, null if invalid.
     * @throws IllegalArgumentException if the result path contains the null character ({@code U+0000}).
     */
    public static String getPath(final String fileName) {
        return doGetPath(fileName, 1);
    }

    /**
     * Gets the path (which excludes the prefix) from a full file name, and also excluding the final directory separator.
     * <p>
     * This method will handle a file in either Unix or Windows format. The method is entirely text based, and returns the text before the last forward or
     * backslash.
     * </p>
     *
     * <pre>
     * C:\a\b\c.txt --&gt; a\b
     * ~/a/b/c.txt  --&gt; a/b
     * a.txt        --&gt; ""
     * a/b/c        --&gt; a/b
     * a/b/c/       --&gt; a/b/c
     * </pre>
     * <p>
     * The output will be the same irrespective of the machine that the code is running on.
     * </p>
     * <p>
     * This method drops the prefix from the result. See {@link #getFullPathNoEndSeparator(String)} for the method that retains the prefix.
     * </p>
     *
     * @param fileName The file name, null returns null.
     * @return The path of the file, an empty string if none exists, null if invalid.
     * @throws IllegalArgumentException if the result path contains the null character ({@code U+0000}).
     */
    public static String getPathNoEndSeparator(final String fileName) {
        return doGetPath(fileName, 0);
    }

    /**
     * Gets the prefix such as {@code C:/} or {@code ~/} from a full file name,
     * <p>
     * This method will handle a file in either Unix or Windows format. The prefix includes the first slash in the full file name where applicable.
     * </p>
     *
     * <pre>
     * Windows:
     * a\b\c.txt           --&gt; ""          --&gt; relative
     * \a\b\c.txt          --&gt; "\"         --&gt; current drive absolute
     * C:a\b\c.txt         --&gt; "C:"        --&gt; drive relative
     * C:\a\b\c.txt        --&gt; "C:\"       --&gt; absolute
     * \\server\a\b\c.txt  --&gt; "\\server\" --&gt; UNC
     *
     * Unix:
     * a/b/c.txt           --&gt; ""          --&gt; relative
     * /a/b/c.txt          --&gt; "/"         --&gt; absolute
     * ~/a/b/c.txt         --&gt; "~/"        --&gt; current user
     * ~                   --&gt; "~/"        --&gt; current user (slash added)
     * ~user/a/b/c.txt     --&gt; "~user/"    --&gt; named user
     * ~user               --&gt; "~user/"    --&gt; named user (slash added)
     * </pre>
     * <p>
     * The output will be the same irrespective of the machine that the code is running on. ie. both Unix and Windows prefixes are matched regardless.
     * </p>
     *
     * @param fileName The file name, null returns null.
     * @return The prefix of the file, null if invalid.
     * @throws IllegalArgumentException if the result contains the null character ({@code U+0000}).
     */
    public static String getPrefix(final String fileName) {
        if (fileName == null) {
            return null;
        }
        final int len = getPrefixLength(fileName);
        if (len < 0) {
            return null;
        }
        if (len > fileName.length()) {
            requireNonNullChars(fileName);
            return fileName + UNIX_NAME_SEPARATOR;
        }
        return requireNonNullChars(fileName.substring(0, len));
    }

    /**
     * Returns the length of the file name prefix, such as {@code C:/} or {@code ~/}.
     * <p>
     * This method will handle a file in either Unix or Windows format.
     * </p>
     * <p>
     * The prefix length includes the first slash in the full file name if applicable. Thus, it is possible that the length returned is greater than the length
     * of the input string.
     * </p>
     *
     * <pre>
     * Windows:
     * a\b\c.txt           --&gt; 0           --&gt; relative
     * \a\b\c.txt          --&gt; 1           --&gt; current drive absolute
     * C:a\b\c.txt         --&gt; 2           --&gt; drive relative
     * C:\a\b\c.txt        --&gt; 3           --&gt; absolute
     * \\server\a\b\c.txt  --&gt; 9           --&gt; UNC
     * \\\a\b\c.txt        --&gt; -1          --&gt; error
     *
     * Unix:
     * a/b/c.txt           --&gt; 0           --&gt; relative
     * /a/b/c.txt          --&gt; 1           --&gt; absolute
     * ~/a/b/c.txt         --&gt; 2           --&gt; current user
     * ~                   --&gt; 2           --&gt; current user (slash added)
     * ~user/a/b/c.txt     --&gt; 6           --&gt; named user
     * ~user               --&gt; 6           --&gt; named user (slash added)
     * //server/a/b/c.txt  --&gt; 9
     * ///a/b/c.txt        --&gt; -1          --&gt; error
     * C:                  --&gt; 0           --&gt; valid file name as only null character and / are reserved characters
     * </pre>
     * <p>
     * The output will be the same irrespective of the machine that the code is running on. ie. both Unix and Windows prefixes are matched regardless.
     * </p>
     * <p>
     * Note that a leading // (or \\) is used to indicate a UNC name on Windows. Mixed leading separators ({@code \/} or {@code /\}) are also recognized.
     * These must be followed by a server name and a separator, so double-slashes are not collapsed to a single slash at the start of the file name.
     * Server names accept IPv6 addresses or RFC 3986 registered-name syntax, except for empty names and the path segments {@code .} and {@code ..}.
     * Percent-encoded octets are preserved without decoding or UTF-8 validation. For example, {@code %FF} matches the grammar but is not valid UTF-8.
     * Acceptance does not imply compliance with all URI host requirements, DNS validity, or operating-system support.
     * The path segments {@code .} and {@code ..} are rejected so that normalization cannot preserve them as an opaque UNC server prefix.
     * </p>
     *
     * @param fileName The file name to find the prefix in, null returns -1.
     * @return The length of the prefix, -1 if invalid or null.
     */
    public static int getPrefixLength(final String fileName) {
        if (fileName == null) {
            return NOT_FOUND;
        }
        final int len = fileName.length();
        if (len == 0) {
            return 0;
        }
        char ch0 = fileName.charAt(0);
        if (ch0 == ':') {
            return NOT_FOUND;
        }
        if (len == 1) {
            if (ch0 == '~') {
                return 2; // return a length greater than the input
            }
            return isSeparator(ch0) ? 1 : 0;
        }
        if (ch0 == '~') {
            int posUnix = fileName.indexOf(UNIX_NAME_SEPARATOR, 1);
            int posWin = fileName.indexOf(WINDOWS_NAME_SEPARATOR, 1);
            if (posUnix == NOT_FOUND && posWin == NOT_FOUND) {
                return len + 1; // return a length greater than the input
            }
            posUnix = posUnix == NOT_FOUND ? posWin : posUnix;
            posWin = posWin == NOT_FOUND ? posUnix : posWin;
            return Math.min(posUnix, posWin) + 1;
        }
        final char ch1 = fileName.charAt(1);
        if (ch1 == ':') {
            ch0 = Character.toUpperCase(ch0);
            if (ch0 >= 'A' && ch0 <= 'Z') {
                if (len == 2 && !FileSystem.getCurrent().supportsDriveLetter()) {
                    return 0;
                }
                if (len == 2 || !isSeparator(fileName.charAt(2))) {
                    return 2;
                }
                return 3;
            }
            if (ch0 == UNIX_NAME_SEPARATOR) {
                return 1;
            }
            return NOT_FOUND;
        }
        if (!isSeparator(ch0) || !isSeparator(ch1)) {
            return isSeparator(ch0) ? 1 : 0;
        }
        // UNC path: //hostname or //hostname/...
        int posUnix = fileName.indexOf(UNIX_NAME_SEPARATOR, 2);
        int posWin = fileName.indexOf(WINDOWS_NAME_SEPARATOR, 2);

        if (posUnix == 2 || posWin == 2) {
            return NOT_FOUND;
        }
        final int pos;
        final String hostnamePart;
        if (posUnix == NOT_FOUND && posWin == NOT_FOUND) {
            pos = fileName.length();
            hostnamePart = fileName.substring(2);
        } else {
            posUnix = posUnix == NOT_FOUND ? posWin : posUnix;
            posWin = posWin == NOT_FOUND ? posUnix : posWin;
            pos = Math.min(posUnix, posWin) + 1;
            hostnamePart = fileName.substring(2, pos - 1);
        }

        return isValidHostName(hostnamePart) ? pos : NOT_FOUND;
    }

    /**
     * Tests whether a path starts with an ASCII drive letter followed by a colon.
     *
     * @param fileName The file name to check.
     * @return Whether the path starts with a drive designator.
     */
    private static boolean hasDrivePrefix(final String fileName) {
        if (fileName.length() < 2 || fileName.charAt(1) != ':') {
            return false;
        }
        final char letter = fileName.charAt(0);
        return letter >= 'A' && letter <= 'Z' || letter >= 'a' && letter <= 'z';
    }

    /**
     * Returns the index of the last period in the final path component.
     *
     * <p>
     * Both slashes and backslashes separate path components. The index is relative to the start of the supplied string.
     * </p>
     * <p>
     * On Windows, names like {@code "foo.exe:bar.txt"} identify an alternate data stream ({@code bar.txt}) on the file {@code foo.exe}. Before Commons IO 2.7,
     * this method returned {@code 11} for that name on Windows. Commons IO 2.7 and later throw an {@link IllegalArgumentException} on Windows instead.
     * On other operating systems, this method continues to treat the name as text and returns {@code 11}.
     * </p>
     *
     * <p>
     * Since 2.23.0, this method accepts drive-relative paths without a directory separator on Windows. For example, {@code "C:file.txt"} returns {@code 6}.
     * The colon check applies only to the last path component. It ignores the colon in a leading drive designator, but {@code ".\a:meta.txt"}
     * still causes an {@link IllegalArgumentException}. Pass the original path to preserve this distinction, as described in {@link #getExtension(String)}.
     * </p>
     *
     * @param fileName The file name to query.
     * @return The index of the last period in the final component, or {@code -1} if absent or the file name is {@code null}.
     * @throws IllegalArgumentException on Windows if the last path component contains a colon other than the one in a leading drive designator.
     * @see #getExtension(String)
     */
    public static int indexOfExtension(final String fileName) throws IllegalArgumentException {
        return fileName == null ? NOT_FOUND : indexOfExtension(fileName, indexOfLastSeparator(fileName));
    }

    /**
     * Searches only the last component for an extension separator. The original path distinguishes a drive designator from a stream separator.
     *
     * @param fileName The non-null file name.
     * @param lastSeparator The index of the last directory separator, or -1 if absent.
     * @return The extension separator index, or -1 if absent.
     * @throws IllegalArgumentException on Windows if the last path component contains a colon other than the one in a leading drive designator.
     */
    private static int indexOfExtension(final String fileName, final int lastSeparator) {
        if (isSystemWindows()) {
            final int start = lastSeparator == NOT_FOUND && hasDrivePrefix(fileName) ? 2 : lastSeparator + 1;
            if (fileName.indexOf(':', start) != NOT_FOUND) {
                throw new IllegalArgumentException("NTFS ADS separator (':') in file name is forbidden.");
            }
        }
        for (int i = fileName.length() - 1; i > lastSeparator; i--) {
            if (fileName.charAt(i) == EXTENSION_SEPARATOR) {
                return i;
            }
        }
        return NOT_FOUND;
    }

    /**
     * Returns the index of the last directory separator character.
     * <p>
     * This method will handle a file in either Unix or Windows format. The position of the last forward or backslash is returned.
     * </p>
     * <p>
     * The output will be the same irrespective of the machine that the code is running on.
     * </p>
     *
     * @param fileName The file name to find the last path separator in, null returns -1.
     * @return The index of the last separator character, or -1 if there is no such character.
     */
    public static int indexOfLastSeparator(final String fileName) {
        if (fileName == null) {
            return NOT_FOUND;
        }
        final int lastUnixPos = fileName.lastIndexOf(UNIX_NAME_SEPARATOR);
        final int lastWindowsPos = fileName.lastIndexOf(WINDOWS_NAME_SEPARATOR);
        return Math.max(lastUnixPos, lastWindowsPos);
    }

    private static boolean isEmpty(final String string) {
        return string == null || string.isEmpty();
    }

    /**
     * Checks whether the extension of the file name is one of those specified.
     * <p>
     * This method obtains the extension as the textual part of the file name after the last period. There must be no directory separator after the period. The
     * extension check is case-sensitive on all platforms.
     * </p>
     *
     * @param fileName   The file name, null returns false.
     * @param extensions The extensions to check for, null checks for no extension.
     * @return true if the file name is one of the extensions.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}) or, on Windows, if the last path component contains a
     *                                  colon other than the one in a leading drive designator.
     * @see #getExtension(String)
     */
    public static boolean isExtension(final String fileName, final Collection<String> extensions) {
        if (fileName == null) {
            return false;
        }
        requireNonNullChars(fileName);
        if (extensions == null || extensions.isEmpty()) {
            return indexOfExtension(fileName) == NOT_FOUND;
        }
        return extensions.contains(getExtension(fileName));
    }

    /**
     * Checks whether the extension of the file name is that specified.
     * <p>
     * This method obtains the extension as the textual part of the file name after the last period. There must be no directory separator after the period. The
     * extension check is case-sensitive on all platforms.
     * </p>
     *
     * @param fileName  The file name, null returns false.
     * @param extension The extension to check for, null or empty checks for no extension.
     * @return true if the file name has the specified extension.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}) or, on Windows, if the last path component contains a
     *                                  colon other than the one in a leading drive designator.
     * @see #getExtension(String)
     */
    public static boolean isExtension(final String fileName, final String extension) {
        if (fileName == null) {
            return false;
        }
        requireNonNullChars(fileName);
        if (isEmpty(extension)) {
            return indexOfExtension(fileName) == NOT_FOUND;
        }
        return getExtension(fileName).equals(extension);
    }

    /**
     * Checks whether the extension of the file name is one of those specified.
     * <p>
     * This method obtains the extension as the textual part of the file name after the last period. There must be no directory separator after the period. The
     * extension check is case-sensitive on all platforms.
     * </p>
     *
     * @param fileName   The file name, null returns false.
     * @param extensions The extensions to check for, null checks for no extension.
     * @return true if the file name is one of the extensions.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}) or, on Windows, if the last path component contains a
     *                                  colon other than the one in a leading drive designator.
     * @see #getExtension(String)
     */
    public static boolean isExtension(final String fileName, final String... extensions) {
        if (fileName == null) {
            return false;
        }
        requireNonNullChars(fileName);
        if (extensions == null || extensions.length == 0) {
            return indexOfExtension(fileName) == NOT_FOUND;
        }
        final String fileExt = getExtension(fileName);
        return Stream.of(extensions).anyMatch(fileExt::equals);
    }

    /**
     * Checks whether a given string represents a valid IPv4 address.
     *
     * @param name The name to validate.
     * @return true if the given name is a valid IPv4 address.
     */
    // mostly copied from org.apache.commons.validator.routines.InetAddressValidator#isValidInet4Address
    private static boolean isIPv4Address(final String name) {
        final Matcher m = IPV4_PATTERN.matcher(name);
        if (!m.matches() || m.groupCount() != 4) {
            return false;
        }
        // verify that address subgroups are legal
        for (int i = 1; i <= 4; i++) {
            final String ipSegment = m.group(i);
            final int iIpSegment = Integer.parseInt(ipSegment);
            if (iIpSegment > IPV4_MAX_OCTET_VALUE || ipSegment.length() > 1 && ipSegment.startsWith("0")) {
                return false;
            }
        }
        return true;
    }

    // copied from org.apache.commons.validator.routines.InetAddressValidator#isValidInet6Address
    /**
     * Checks whether a given string represents a valid IPv6 address.
     *
     * @param inet6Address The name to validate.
     * @return true if the given name is a valid IPv6 address.
     */
    private static boolean isIPv6Address(final String inet6Address) {
        final boolean containsCompressedZeroes = inet6Address.contains("::");
        if (containsCompressedZeroes && inet6Address.indexOf("::") != inet6Address.lastIndexOf("::")) {
            return false;
        }
        if (inet6Address.startsWith(":") && !inet6Address.startsWith("::") || inet6Address.endsWith(":") && !inet6Address.endsWith("::")) {
            return false;
        }
        String[] octets = inet6Address.split(":");
        if (containsCompressedZeroes) {
            final List<String> octetList = new ArrayList<>(Arrays.asList(octets));
            if (inet6Address.endsWith("::")) {
                // String.split() drops ending empty segments
                octetList.add("");
            } else if (inet6Address.startsWith("::") && !octetList.isEmpty()) {
                octetList.remove(0);
            }
            octets = octetList.toArray(EMPTY_STRING_ARRAY);
        }
        if (octets.length > IPV6_MAX_HEX_GROUPS) {
            return false;
        }
        int validOctets = 0;
        int emptyOctets = 0; // consecutive empty chunks
        for (int index = 0; index < octets.length; index++) {
            final String octet = octets[index];
            if (octet.isEmpty()) {
                emptyOctets++;
                if (emptyOctets > 1) {
                    return false;
                }
            } else {
                emptyOctets = 0;
                // Is last chunk an IPv4 address?
                if (index == octets.length - 1 && octet.contains(".")) {
                    if (!isIPv4Address(octet)) {
                        return false;
                    }
                    validOctets += 2;
                    continue;
                }
                if (octet.length() > IPV6_MAX_HEX_DIGITS_PER_GROUP) {
                    return false;
                }
                final int octetInt;
                try {
                    octetInt = Integer.parseInt(octet, BASE_16);
                } catch (final NumberFormatException e) {
                    return false;
                }
                if (octetInt < 0 || octetInt > MAX_UNSIGNED_SHORT) {
                    return false;
                }
            }
            validOctets++;
        }
        return validOctets <= IPV6_MAX_HEX_GROUPS && (validOctets >= IPV6_MAX_HEX_GROUPS || containsCompressedZeroes);
    }

    /**
     * Checks whether a string matches the registered-name grammar in RFC 3986, section 3.2.2.
     *
     * <p>
     * Accepts zero or more unreserved characters, percent-encoded octets, or sub-delimiters. This is a syntax check, not DNS or UNC name validation.
     * Empty names, period-only names, and dotted numeric names match this grammar. Percent-encoded octets are neither decoded nor checked for valid UTF-8.
     * For example, {@code %FF} matches the ABNF grammar but is not a valid UTF-8 sequence. Matching the grammar does not establish compliance with the
     * additional requirements in RFC 3986 for applications producing URI hosts.
     * </p>
     *
     * <p>
     * UNC-specific restrictions belong to {@link #isValidHostName(String)}, which rejects empty names and the path segments {@code .} and {@code ..}.
     * </p>
     *
     * @param name The non-null registered name to validate.
     * @return true if the name matches the registered-name grammar.
     * @see <a href="https://www.rfc-editor.org/rfc/rfc3986#section-3.2.2">RFC 3986, section 3.2.2</a>
     */
    static boolean isRFC3986HostName(final String name) {
        return REG_NAME_PATTERN.matcher(name).matches();
    }

    /**
     * Checks if the character is a separator.
     *
     * @param ch The character to check.
     * @return true if it is a separator character.
     */
    private static boolean isSeparator(final char ch) {
        return ch == UNIX_NAME_SEPARATOR || ch == WINDOWS_NAME_SEPARATOR;
    }

    /**
     * Determines if Windows file system is in use.
     *
     * @return true if the system is Windows.
     */
    static boolean isSystemWindows() {
        return SYSTEM_NAME_SEPARATOR == WINDOWS_NAME_SEPARATOR;
    }

    /**
     * Checks whether a string is an accepted UNC server name.
     *
     * <p>
     * Accepts IPv6 addresses and RFC 3986 registered names, including dotted IPv4 addresses. Empty names and the path segments {@code .} and {@code ..}
     * are rejected even though they match the registered-name grammar. Percent-encoded octets are preserved literally, without decoding.
     * This syntax check does not guarantee that the name can be resolved or used by the operating system.
     * </p>
     *
     * <p>
     * Normalization treats a UNC server prefix as opaque. Rejecting {@code .} and {@code ..} prevents those path segments from bypassing normalization,
     * preserving the protection for paths such as {@code //../foo} described in IO-556.
     * </p>
     *
     * @param name The non-null server name to validate.
     * @return true if the name is accepted as a UNC server name.
     * @see <a href="https://www.rfc-editor.org/rfc/rfc3986#section-3.2.2">RFC 3986, section 3.2.2</a>
     */
    private static boolean isValidHostName(final String name) {
        return !name.isEmpty() && !".".equals(name) && !"..".equals(name) && (isIPv6Address(name) || isRFC3986HostName(name));
    }

    /**
     * Normalizes a path, removing double and single period path steps.
     * <p>
     * This method normalizes a path to a standard format. The input may contain separators in either Unix or Windows format. The output will contain separators
     * in the format of the system.
     * </p>
     * <ul>
     * <li>A trailing slash will be retained.</li>
     * <li>A double slash will be merged to a single slash (but UNC names are handled).</li>
     * <li>A single period path segment will be removed.</li>
     * <li>A double period will cause that path segment and the one before to be removed.</li>
     * <li>If the double period has no parent path segment, {@code null} is returned.</li>
     * </ul>
     * <p>
     * The output will be the same on both Unix and Windows except for the separator character.
     * </p>
     *
     * <pre>
     * /foo//               --&gt;   /foo/
     * /foo/./              --&gt;   /foo/
     * /foo/../bar          --&gt;   /bar
     * /foo/../bar/         --&gt;   /bar/
     * /foo/../bar/../baz   --&gt;   /baz
     * //foo//./bar         --&gt;   //foo/bar
     * /../                 --&gt;   null
     * ../foo               --&gt;   null
     * foo/bar/..           --&gt;   foo/
     * foo/../../bar        --&gt;   null
     * foo/../bar           --&gt;   bar
     * //server/foo/../bar  --&gt;   //server/bar
     * //server/../bar      --&gt;   null
     * C:\foo\..\bar        --&gt;   C:\bar
     * C:\..\bar            --&gt;   null
     * ~/foo/../bar/        --&gt;   ~/bar/
     * ~/../bar             --&gt;   null
     * </pre>
     * <p>
     * (Note the file separator will be correct for Windows/Unix.)
     * </p>
     *
     * @param fileName The file name to normalize, null returns null.
     * @return The normalized fileName, or null if invalid.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}).
     */
    public static String normalize(final String fileName) {
        return doNormalize(fileName, SYSTEM_NAME_SEPARATOR, true);
    }

    /**
     * Normalizes a path, removing double and single period path steps.
     * <p>
     * This method normalizes a path to a standard format. The input may contain separators in either Unix or Windows format. The output will contain separators
     * in the format specified.
     * </p>
     * <ul>
     * <li>A trailing slash will be retained.</li>
     * <li>A double slash will be merged to a single slash (but UNC names are handled).</li>
     * <li>A single period path segment will be removed.</li>
     * <li>A double period will cause that path segment and the one before to be removed.</li>
     * <li>If the double period has no parent path segment to work with, {@code null} is returned.</li>
     * </ul>
     * <p>
     * The output will be the same on both Unix and Windows except for the separator character.
     * </p>
     *
     * <pre>
     * /foo//               --&gt;   /foo/
     * /foo/./              --&gt;   /foo/
     * /foo/../bar          --&gt;   /bar
     * /foo/../bar/         --&gt;   /bar/
     * /foo/../bar/../baz   --&gt;   /baz
     * //foo//./bar         --&gt;   /foo/bar
     * /../                 --&gt;   null
     * ../foo               --&gt;   null
     * foo/bar/..           --&gt;   foo/
     * foo/../../bar        --&gt;   null
     * foo/../bar           --&gt;   bar
     * //server/foo/../bar  --&gt;   //server/bar
     * //server/../bar      --&gt;   null
     * C:\foo\..\bar        --&gt;   C:\bar
     * C:\..\bar            --&gt;   null
     * ~/foo/../bar/        --&gt;   ~/bar/
     * ~/../bar             --&gt;   null
     * </pre>
     * <p>
     * The output will be the same on both Unix and Windows including the separator character.
     * </p>
     *
     * @param fileName      The file name to normalize, null returns null.
     * @param unixSeparator {@code true} if a Unix separator should be used or {@code false} if a Windows separator should be used.
     * @return The normalized fileName, or null if invalid.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}).
     * @since 2.0
     */
    public static String normalize(final String fileName, final boolean unixSeparator) {
        return doNormalize(fileName, toSeparator(unixSeparator), true);
    }

    /**
     * Normalizes a path, removing double and single period path steps, and removing any final directory separator.
     * <p>
     * This method normalizes a path to a standard format. The input may contain separators in either Unix or Windows format. The output will contain separators
     * in the format of the system.
     * </p>
     * <ul>
     * <li>A trailing slash will be removed.</li>
     * <li>A double slash will be merged to a single slash (but UNC names are handled).</li>
     * <li>A single period path segment will be removed.</li>
     * <li>A double period will cause that path segment and the one before to be removed.</li>
     * <li>If the double period has no parent path segment to work with, {@code null} is returned.</li>
     * </ul>
     * <p>
     * The output will be the same on both Unix and Windows except for the separator character.
     * </p>
     *
     * <pre>
     * /foo//               --&gt;   /foo
     * /foo/./              --&gt;   /foo
     * /foo/../bar          --&gt;   /bar
     * /foo/../bar/         --&gt;   /bar
     * /foo/../bar/../baz   --&gt;   /baz
     * //foo//./bar         --&gt;   /foo/bar
     * /../                 --&gt;   null
     * ../foo               --&gt;   null
     * foo/bar/..           --&gt;   foo
     * foo/../../bar        --&gt;   null
     * foo/../bar           --&gt;   bar
     * //server/foo/../bar  --&gt;   //server/bar
     * //server/../bar      --&gt;   null
     * C:\foo\..\bar        --&gt;   C:\bar
     * C:\..\bar            --&gt;   null
     * ~/foo/../bar/        --&gt;   ~/bar
     * ~/../bar             --&gt;   null
     * </pre>
     *
     * (Note the file separator returned will be correct for Windows/Unix)
     *
     * @param fileName The file name to normalize, null returns null.
     * @return The normalized fileName, or null if invalid.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}).
     */
    public static String normalizeNoEndSeparator(final String fileName) {
        return doNormalize(fileName, SYSTEM_NAME_SEPARATOR, false);
    }

    /**
     * Normalizes a path, removing double and single period path steps, and removing any final directory separator.
     * <p>
     * This method normalizes a path to a standard format. The input may contain separators in either Unix or Windows format. The output will contain separators
     * in the format specified.
     * </p>
     * <ul>
     * <li>A trailing slash will be removed.</li>
     * <li>A double slash will be merged to a single slash (but UNC names are handled).</li>
     * <li>A single period path segment will be removed.</li>
     * <li>A double period will cause that path segment and the one before to be removed.</li>
     * <li>If the double period has no parent path segment to work with, {@code null} is returned.</li>
     * </ul>
     * <p>
     * The output will be the same on both Unix and Windows including the separator character.
     *
     * <pre>
     * /foo//               --&gt;   /foo
     * /foo/./              --&gt;   /foo
     * /foo/../bar          --&gt;   /bar
     * /foo/../bar/         --&gt;   /bar
     * /foo/../bar/../baz   --&gt;   /baz
     * //foo//./bar         --&gt;   /foo/bar
     * /../                 --&gt;   null
     * ../foo               --&gt;   null
     * foo/bar/..           --&gt;   foo
     * foo/../../bar        --&gt;   null
     * foo/../bar           --&gt;   bar
     * //server/foo/../bar  --&gt;   //server/bar
     * //server/../bar      --&gt;   null
     * C:\foo\..\bar        --&gt;   C:\bar
     * C:\..\bar            --&gt;   null
     * ~/foo/../bar/        --&gt;   ~/bar
     * ~/../bar             --&gt;   null
     * </pre>
     *
     * @param fileName      The file name to normalize, null returns null.
     * @param unixSeparator {@code true} if a Unix separator should be used or {@code false} if a Windows separator should be used.
     * @return The normalized fileName, or null if invalid.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}).
     * @since 2.0
     */
    public static String normalizeNoEndSeparator(final String fileName, final boolean unixSeparator) {
        return doNormalize(fileName, toSeparator(unixSeparator), false);
    }

    /**
     * Removes the extension from a file name.
     * <p>
     * This method removes the last period and the text after it if no slash or backslash follows the period. It preserves the directory path and
     * any leading drive designator.
     * </p>
     *
     * <pre>
     * foo.txt    --&gt; foo
     * .txt       --&gt; "" (empty string)
     * a\b\c.jpg  --&gt; a\b\c
     * /a/b/c.jpg --&gt; /a/b/c
     * C:file.txt --&gt; C:file
     * a\b\c      --&gt; a\b\c
     * a.b\c      --&gt; a.b\c
     * </pre>
     * <p>
     * The output will be the same irrespective of the machine that the code is running on, with the exception of a possible {@link IllegalArgumentException} on
     * Windows (see below).
     * </p>
     *
     * @param fileName The file name, null returns null.
     * @return The file name minus the extension.
     * @throws IllegalArgumentException if the file name contains the null character ({@code U+0000}) or, on Windows, if the last path component contains a
     *                                  colon other than the one in a leading drive designator.
     * @see #getExtension(String)
     */
    public static String removeExtension(final String fileName) {
        if (fileName == null) {
            return null;
        }
        requireNonNullChars(fileName);
        final int index = indexOfExtension(fileName);
        if (index == NOT_FOUND) {
            return fileName;
        }
        return fileName.substring(0, index);
    }

    /**
     * Checks the input for null characters ({@code U+0000}), a sign of unsanitized data being passed to file level functions. This may be used to defend
     * against poison byte attacks.
     *
     * @param path The path to check.
     * @return The input.
     * @throws IllegalArgumentException if path contains the null character ({@code U+0000}).
     */
    static String requireNonNullChars(final String path) {
        if (path.indexOf(0) >= 0) {
            throw new IllegalArgumentException("Null character present in file path");
        }
        return path;
    }

    /**
     * Converts all separators to the system separator.
     *
     * @param path The path to be changed, null ignored.
     * @return The updated path.
     */
    public static String separatorsToSystem(final String path) {
        return FileSystem.getCurrent().normalizeSeparators(path);
    }

    /**
     * Converts all separators to the Unix separator of forward slash.
     *
     * @param path The path to be changed, null ignored.
     * @return The new path.
     */
    public static String separatorsToUnix(final String path) {
        return FileSystem.LINUX.normalizeSeparators(path);
    }

    /**
     * Converts all separators to the Windows separator of backslash.
     *
     * @param path The path to be changed, null ignored.
     * @return The updated path.
     */
    public static String separatorsToWindows(final String path) {
        return FileSystem.WINDOWS.normalizeSeparators(path);
    }

    /**
     * Splits a string into a number of tokens. The text is split by '?' and '*'. Where multiple '*' occur consecutively they are collapsed into a single '*'.
     *
     * @param text The text to split.
     * @return The array of tokens, never null.
     */
    static String[] splitOnTokens(final String text) {
        // used by wildcardMatch
        // package level so a unit test may run on this
        if (text.indexOf('?') == NOT_FOUND && text.indexOf('*') == NOT_FOUND) {
            return new String[] { text };
        }
        final char[] array = text.toCharArray();
        final ArrayList<String> list = new ArrayList<>();
        final StringBuilder buffer = new StringBuilder();
        char prevChar = 0;
        for (final char ch : array) {
            if (ch == '?' || ch == '*') {
                if (buffer.length() != 0) {
                    list.add(buffer.toString());
                    buffer.setLength(0);
                }
                if (ch == '?') {
                    list.add("?");
                } else if (prevChar != '*') { // ch == '*' here; check if previous char was '*'
                    list.add("*");
                }
            } else {
                buffer.append(ch);
            }
            prevChar = ch;
        }
        if (buffer.length() != 0) {
            list.add(buffer.toString());
        }
        return list.toArray(EMPTY_STRING_ARRAY);
    }

    /**
     * Returns '/' if given true, '\\' otherwise.
     *
     * @param unixSeparator which separator to return.
     * @return '/' if given true, '\\' otherwise.
     */
    private static char toSeparator(final boolean unixSeparator) {
        return unixSeparator ? UNIX_NAME_SEPARATOR : WINDOWS_NAME_SEPARATOR;
    }

    /**
     * Checks a fileName to see if it matches the specified wildcard matcher, always testing case-sensitive.
     * <p>
     * The wildcard matcher uses the characters '?' and '*' to represent a single or multiple (zero or more) wildcard characters. This is the same as often
     * found on DOS/Unix command lines. The check is case-sensitive always.
     * </p>
     *
     * <pre>
     * wildcardMatch("c.txt", "*.txt")      --&gt; true
     * wildcardMatch("c.txt", "*.jpg")      --&gt; false
     * wildcardMatch("a/b/c.txt", "a/b/*")  --&gt; true
     * wildcardMatch("c.txt", "*.???")      --&gt; true
     * wildcardMatch("c.txt", "*.????")     --&gt; false
     * </pre>
     * <p>
     * The sequence {@code *?} matches one or more characters.
     * </p>
     *
     * @param fileName        The file name to match on, may be null.
     * @param wildcardMatcher The wildcard string to match against, may be null.
     * @return true if the file name matches the wildcard string.
     * @see IOCase#SENSITIVE
     */
    public static boolean wildcardMatch(final String fileName, final String wildcardMatcher) {
        return wildcardMatch(fileName, wildcardMatcher, IOCase.SENSITIVE);
    }

    /**
     * Checks a fileName to see if it matches the specified wildcard matcher allowing control over case-sensitivity.
     * <p>
     * The wildcard matcher uses the characters '?' and '*' to represent a single or multiple (zero or more) wildcard characters. The sequence {@code *?}
     * matches one or more characters.
     * </p>
     *
     * <p>
     * Matching uses O(nm) time in the worst case and O(m) temporary space, where n is the file name length and m is the wildcard matcher length.
     * </p>
     *
     * @param fileName        The file name to match on, may be null.
     * @param wildcardMatcher The wildcard string to match against, may be null.
     * @param ioCase          what case sensitivity rule to use, null means case-sensitive.
     * @return true if the file name matches the wildcard string.
     * @since 1.3
     */
    public static boolean wildcardMatch(final String fileName, final String wildcardMatcher, IOCase ioCase) {
        if (fileName == null && wildcardMatcher == null) {
            return true;
        }
        if (fileName == null || wildcardMatcher == null) {
            return false;
        }
        ioCase = IOCase.value(ioCase, IOCase.SENSITIVE);
        if (wildcardMatcher.indexOf('*') == NOT_FOUND && wildcardMatcher.indexOf('?') == NOT_FOUND) {
            return ioCase.checkEquals(fileName, wildcardMatcher);
        }
        final String[] tokens = splitOnTokens(wildcardMatcher);
        int textIndex = 0;
        int tokenIndex = 0;
        // Once a later star is reached, it can absorb every later starting position for the
        // remaining suffix. Retrying earlier stars would only repeat work already covered by this star.
        int starTokenIndex = NOT_FOUND;
        int starTextIndex = NOT_FOUND;
        while (tokenIndex < tokens.length || textIndex < fileName.length()) {
            if (tokenIndex < tokens.length) {
                final String token = tokens[tokenIndex];
                if ("*".equals(token)) {
                    if (tokenIndex == tokens.length - 1) {
                        return true;
                    }
                    starTokenIndex = tokenIndex + 1;
                    starTextIndex = textIndex;
                    tokenIndex++;
                    continue;
                }
                if ("?".equals(token)) {
                    if (textIndex < fileName.length()) {
                        textIndex++;
                        tokenIndex++;
                        continue;
                    }
                } else if (tokenIndex == starTokenIndex) {
                    // Search directly after the most recent star, rather than retrying each character in the outer loop.
                    textIndex = ioCase.checkIndexOf(fileName, textIndex, token);
                    if (textIndex == NOT_FOUND) {
                        return false;
                    }
                    starTextIndex = textIndex;
                    textIndex += token.length();
                    tokenIndex++;
                    continue;
                } else if (ioCase.checkRegionMatches(fileName, textIndex, token)) {
                    textIndex += token.length();
                    tokenIndex++;
                    continue;
                }
            }
            if (starTokenIndex == NOT_FOUND || starTextIndex == fileName.length()) {
                return false;
            }
            textIndex = ++starTextIndex;
            tokenIndex = starTokenIndex;
        }
        return true;
    }

    /**
     * Checks a fileName to see if it matches the specified wildcard matcher using the case rules of the system.
     * <p>
     * The wildcard matcher uses the characters '?' and '*' to represent a single or multiple (zero or more) wildcard characters. This is the same as often
     * found on DOS/Unix command lines. The check is case-sensitive on Unix and case-insensitive on Windows.
     * </p>
     *
     * <pre>
     * wildcardMatch("c.txt", "*.txt")      --&gt; true
     * wildcardMatch("c.txt", "*.jpg")      --&gt; false
     * wildcardMatch("a/b/c.txt", "a/b/*")  --&gt; true
     * wildcardMatch("c.txt", "*.???")      --&gt; true
     * wildcardMatch("c.txt", "*.????")     --&gt; false
     * </pre>
     * <p>
     * The sequence {@code *?} matches one or more characters.
     * </p>
     *
     * @param fileName        The file name to match on.
     * @param wildcardMatcher The wildcard string to match against.
     * @return true if the file name matches the wildcard string.
     * @see IOCase#SYSTEM
     */
    public static boolean wildcardMatchOnSystem(final String fileName, final String wildcardMatcher) {
        return wildcardMatch(fileName, wildcardMatcher, IOCase.SYSTEM);
    }

    /**
     * Instances should NOT be constructed in standard programming.
     *
     * @deprecated TODO Make private in 3.0.
     */
    @Deprecated
    public FilenameUtils() {
        // empty
    }
}

