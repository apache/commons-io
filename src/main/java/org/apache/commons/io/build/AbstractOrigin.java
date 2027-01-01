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

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.io.Writer;
import java.net.URI;
import java.net.URLConnection;
import java.nio.channels.Channel;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.file.Files;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.stream.Stream;

import org.apache.commons.io.Charsets;
import org.apache.commons.io.IORandomAccessFile;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.RandomAccessFileMode;
import org.apache.commons.io.RandomAccessFiles;
import org.apache.commons.io.channels.ByteArraySeekableByteChannel;
import org.apache.commons.io.input.BufferedFileChannelInputStream;
import org.apache.commons.io.input.CharSequenceInputStream;
import org.apache.commons.io.input.CharSequenceReader;
import org.apache.commons.io.input.ReaderInputStream;
import org.apache.commons.io.output.RandomAccessFileOutputStream;
import org.apache.commons.io.output.WriterOutputStream;

/**
 * Wraps a source or destination of bytes or characters for use by builders.
 * <p>
 * {@link #get()} returns the original object. Other methods provide the views and conversions supported by that object.
 * For example, a {@link ReaderOrigin} can provide an input stream, but calling {@link #getFile()} throws {@link UnsupportedOperationException}.
 * </p>
 * <p>
 * The caller remains responsible for closing any {@link Closeable} resource supplied to a builder, even if construction fails.
 * The caller must also close any resources opened by a conversion. Closing a returned stream, reader, writer, or channel may close the underlying resource.
 * </p>
 * <p>
 * Each row shows the conversions available for one origin type. Access also depends on the file system provider, the open options, and the access mode of
 * any open resource. For a channel that implements both {@link ReadableByteChannel} and {@link WritableByteChannel}, both rows apply.
 * </p>
 *
 * <table>
 *   <caption>Supported Conversions</caption>
 *   <thead>
 *     <tr>
 *       <th>Origin Type</th>
 *       <th>byte[]</th>
 *       <th>CS</th>
 *       <th>File</th>
 *       <th>Path</th>
 *       <th>RAF</th>
 *       <th>IS</th>
 *       <th>Reader</th>
 *       <th>RBC</th>
 *       <th>OS</th>
 *       <th>Writer</th>
 *       <th>WBC</th>
 *       <th>Channel type<sup>2</sup></th>
 *     </tr>
 *   </thead>
 *   <tbody>
 *     <tr>
 *       <td>byte[]</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>SBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link CharSequence} (CS)</td>
 *       <td>✔<sup>1</sup></td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔<sup>1</sup></td>
 *       <td>✔</td>
 *       <td>✔<sup>1</sup></td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>SBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link File}</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>FC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link Path}</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>SBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link IORandomAccessFile}</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>FC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link RandomAccessFile} (RAF)</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>FC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link InputStream} (IS)</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>RBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link Reader}</td>
 *       <td>✔<sup>1</sup></td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔<sup>1</sup></td>
 *       <td>✔</td>
 *       <td>✔<sup>1</sup></td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>RBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link ReadableByteChannel} (RBC)</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>RBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link OutputStream} (OS)</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>WBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link Writer}</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔<sup>1</sup></td>
 *       <td>✔</td>
 *       <td>✔<sup>1</sup></td>
 *       <td>WBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link WritableByteChannel} (WBC)</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>WBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link URI} (file system)</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>SBC</td>
 *     </tr>
 *     <tr>
 *       <td>{@link URI} (HTTP/HTTPS)</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✔</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>✖</td>
 *       <td>RBC</td>
 *     </tr>
 *   </tbody>
 * </table>
 *
 * <p><strong>Legend</strong></p>
 * <ul>
 *   <li>✔ = Supported</li>
 *   <li>✖ = Unsupported</li>
 *   <li><sup>1</sup> Conversions between bytes and characters use the {@linkplain Charset#defaultCharset() default charset}.</li>
 *   <li><sup>2</sup> Minimum channel type provided by the origin
 *     <ul>
 *         <li>RBC = {@linkplain ReadableByteChannel}</li>
 *         <li>WBC = {@linkplain WritableByteChannel}</li>
 *         <li>SBC = {@linkplain SeekableByteChannel}</li>
 *         <li>FC = {@linkplain FileChannel}</li>
 *     </ul>
 *     For paths and file system URIs, the default provider returns a {@link FileChannel}.
 *     The RBC and WBC columns indicate whether the channel supports reading and writing, respectively.
 *     For example, the seekable channels returned for byte arrays and character sequences are read-only.
 *   </li>
 * </ul>
 *
 * @param <T> The type of the wrapped object.
 * @param <B> The concrete origin subclass.
 * @since 2.12.0
 */
public abstract class AbstractOrigin<T, B extends AbstractOrigin<T, B>> extends AbstractSupplier<T, B> {

    /**
     * Base class for origins that wrap an open {@link RandomAccessFile}.
     * <p>
     * The file and its channel share a file position. Reading a byte array seeks to the start of the file or the requested position and advances the
     * file pointer by the number of bytes read.
     * </p>
     *
     * @param <T> The type of the wrapped random access file.
     * @param <B> The concrete origin subclass.
     * @since 2.18.0
     */
    public abstract static class AbstractRandomAccessFileOrigin<T extends RandomAccessFile, B extends AbstractRandomAccessFileOrigin<T, B>>
            extends AbstractOrigin<T, B> {

        /**
         * Constructs an origin for the given random access file.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public AbstractRandomAccessFileOrigin(final T origin) {
            super(origin);
        }

        /**
         * Gets the contents of the entire file as a byte array.
         *
         * @throws IllegalStateException if the file length exceeds {@link Integer#MAX_VALUE} bytes.
         */
        @Override
        public byte[] getByteArray() throws IOException {
            final long longLen = origin.length();
            if (longLen > Integer.MAX_VALUE) {
                throw new IllegalStateException("Origin too large.");
            }
            return RandomAccessFiles.read(origin, 0, (int) longLen);
        }

        @Override
        public byte[] getByteArray(final long position, final int length) throws IOException {
            checkFileRange(position, length);
            return RandomAccessFiles.read(origin, position, length);
        }

        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return getRandomAccessFile(options).getChannel();
        }

        @SuppressWarnings("resource")
        @Override
        public InputStream getInputStream(final OpenOption... options) throws IOException {
            return BufferedFileChannelInputStream.builder().setFileChannel(origin.getChannel()).get();
        }

        @Override
        public OutputStream getOutputStream(final OpenOption... options) throws IOException {
            return RandomAccessFileOutputStream.builder().setRandomAccessFile(origin).get();
        }

        /**
         * Gets the wrapped random access file.
         *
         * @param openOption Ignored because the file is already open.
         * @return The wrapped random access file.
         */
        @Override
        public T getRandomAccessFile(final OpenOption... openOption) {
            // No conversion
            return get();
        }

        @Override
        public Reader getReader(final Charset charset) throws IOException {
            return new InputStreamReader(getInputStream(), Charsets.toCharset(charset));
        }

        @Override
        public Writer getWriter(final Charset charset, final OpenOption... options) throws IOException {
            return new OutputStreamWriter(getOutputStream(options), Charsets.toCharset(charset));
        }

        @Override
        public long size() throws IOException {
            return origin.length();
        }
    }

    /**
     * A {@code byte[]} origin.
     * <p>
     * Channels are read-only.
     * </p>
     */
    public static class ByteArrayOrigin extends AbstractOrigin<byte[], ByteArrayOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public ByteArrayOrigin(final byte[] origin) {
            super(origin);
        }

        /**
         * Gets the original byte array without copying it.
         *
         * @return The original byte array.
         */
        @Override
        public byte[] getByteArray() {
            // No conversion
            return get();
        }

        /**
         * Gets a read-only seekable byte channel over the byte array.
         *
         * @throws UnsupportedOperationException if {@link StandardOpenOption#WRITE} or {@link StandardOpenOption#APPEND} is requested.
         */
        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return newReadOnlyChannel(this, "byte[]", options);
        }

        /**
         * Gets an input stream over the original byte array.
         *
         * @param options Ignored.
         */
        @Override
        public InputStream getInputStream(final OpenOption... options) throws IOException {
            return new ByteArrayInputStream(origin);
        }

        @Override
        public Reader getReader(final Charset charset) throws IOException {
            return new InputStreamReader(getInputStream(), Charsets.toCharset(charset));
        }

        @Override
        public long size() throws IOException {
            return origin.length;
        }

    }

    /**
     * A {@link Channel} origin.
     * <p>
     * Input conversions require a {@link ReadableByteChannel} and output conversions require a {@link WritableByteChannel}.
     * {@link #size()} requires a {@link SeekableByteChannel}.
     * </p>
     *
     * @since 2.21.0
     */
    public static class ChannelOrigin extends AbstractOrigin<Channel, ChannelOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public ChannelOrigin(final Channel origin) {
            super(origin);
        }

        @Override
        public byte[] getByteArray() throws IOException {
            return IOUtils.toByteArray(getInputStream());
        }

        /**
         * Gets the wrapped channel.
         *
         * @param options Ignored.
         * @return The wrapped channel.
         */
        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            // No conversion
            return get();
        }

        @Override
        public InputStream getInputStream(final OpenOption... options) throws IOException {
            return Channels.newInputStream(getChannel(ReadableByteChannel.class, options));
        }

        @Override
        public OutputStream getOutputStream(final OpenOption... options) throws IOException {
            return Channels.newOutputStream(getChannel(WritableByteChannel.class, options));
        }

        @Override
        public Reader getReader(final Charset charset) throws IOException {
            return Channels.newReader(
                    getChannel(ReadableByteChannel.class),
                    Charsets.toCharset(charset).newDecoder(),
                    -1);
        }

        @Override
        public Writer getWriter(final Charset charset, final OpenOption... options) throws IOException {
            // Channels.newWriter() can discard unwritten bytes after a partial channel write.
            return new OutputStreamWriter(getOutputStream(options), Charsets.toCharset(charset).newEncoder());
        }

        /**
         * Gets the size of the channel in bytes.
         *
         * @throws UnsupportedOperationException if the channel is not a {@link SeekableByteChannel}.
         */
        @Override
        public long size() throws IOException {
            if (origin instanceof SeekableByteChannel) {
                return ((SeekableByteChannel) origin).size();
            }
            throw unsupportedOperation("size");
        }
    }

    /**
     * A {@link CharSequence} origin.
     * <p>
     * Conversions to bytes use the {@linkplain Charset#defaultCharset() default charset}.
     * Channels are read-only.
     * </p>
     *
     * @since 2.13.0
     */
    public static class CharSequenceOrigin extends AbstractOrigin<CharSequence, CharSequenceOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public CharSequenceOrigin(final CharSequence origin) {
            super(origin);
        }

        @Override
        public byte[] getByteArray() {
            // TODO Pass in a Charset? Consider if call sites actually need this.
            return origin.toString().getBytes(Charset.defaultCharset());
        }

        /**
         * Gets a read-only seekable byte channel over the encoded character sequence.
         *
         * @throws UnsupportedOperationException if {@link StandardOpenOption#WRITE} or {@link StandardOpenOption#APPEND} is requested.
         */
        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return newReadOnlyChannel(this, "CharSequence", options);
        }

        /**
         * Gets the original character sequence.
         *
         * @param charset Ignored.
         * @return The original character sequence.
         */
        @Override
        public CharSequence getCharSequence(final Charset charset) {
            // No conversion
            return get();
        }

        /**
         * Gets an input stream that encodes the character sequence using the {@linkplain Charset#defaultCharset() default charset}.
         *
         * @param options Ignored.
         */
        @Override
        public InputStream getInputStream(final OpenOption... options) throws IOException {
            // TODO Pass in a Charset? Consider if call sites actually need this.
            return CharSequenceInputStream.builder().setCharSequence(getCharSequence(Charset.defaultCharset())).get();
        }

        /**
         * Gets a reader over the character sequence.
         *
         * @param charset Ignored.
         */
        @Override
        public Reader getReader(final Charset charset) throws IOException {
            return new CharSequenceReader(get());
        }

        @Override
        public long size() throws IOException {
            return origin.length();
        }

    }

    /**
     * A {@link File} origin.
     */
    public static class FileOrigin extends AbstractOrigin<File, FileOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public FileOrigin(final File origin) {
            super(origin);
        }

        @Override
        public byte[] getByteArray(final long position, final int length) throws IOException {
            checkFileRange(position, length);
            try (RandomAccessFile raf = RandomAccessFileMode.READ_ONLY.create(origin)) {
                return RandomAccessFiles.read(raf, position, length);
            }
        }

        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return Files.newByteChannel(getPath(), options);
        }

        /**
         * Gets the original file.
         *
         * @return The original file.
         */
        @Override
        public File getFile() {
            // No conversion
            return get();
        }

        @Override
        public Path getPath() {
            return get().toPath();
        }
    }

    /**
     * An {@link InputStream} origin.
     * <p>
     * Conversions read from the stream's current position. {@link #size()} reports the file size for a {@link FileInputStream} and is unsupported otherwise.
     * </p>
     */
    public static class InputStreamOrigin extends AbstractOrigin<InputStream, InputStreamOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public InputStreamOrigin(final InputStream origin) {
            super(origin);
        }

        @Override
        public byte[] getByteArray() throws IOException {
            return IOUtils.toByteArray(origin);
        }

        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return Channels.newChannel(getInputStream(options));
        }

        /**
         * Gets the original input stream.
         *
         * @param options Ignored.
         * @return The original input stream.
         */
        @Override
        public InputStream getInputStream(final OpenOption... options) {
            // No conversion
            return get();
        }

        @Override
        public Reader getReader(final Charset charset) throws IOException {
            return new InputStreamReader(getInputStream(), Charsets.toCharset(charset));
        }

        /**
         * Gets the size of the entire file in bytes.
         *
         * @throws UnsupportedOperationException if the stream is not a {@link FileInputStream}.
         */
        @Override
        public long size() throws IOException {
            if (origin instanceof FileInputStream) {
                return ((FileInputStream) origin).getChannel().size();
            }
            throw unsupportedOperation("size");
        }
    }

    /**
     * An {@link IORandomAccessFile} origin.
     * <p>
     * This origin can also provide the {@link File} and {@link Path} of the open file.
     * </p>
     *
     * @since 2.18.0
     */
    public static class IORandomAccessFileOrigin extends AbstractRandomAccessFileOrigin<IORandomAccessFile, IORandomAccessFileOrigin> {

        /**
         * Constructs an origin for the given {@link IORandomAccessFile}.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public IORandomAccessFileOrigin(final IORandomAccessFile origin) {
            super(origin);
        }

        @SuppressWarnings("resource")
        @Override
        public File getFile() {
            return get().getFile();
        }

        @Override
        public Path getPath() {
            return getFile().toPath();
        }

    }

    /**
     * An {@link OutputStream} origin.
     * <p>
     * The stream can also be used as a {@link Writer} or a {@link WritableByteChannel}.
     * </p>
     */
    public static class OutputStreamOrigin extends AbstractOrigin<OutputStream, OutputStreamOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public OutputStreamOrigin(final OutputStream origin) {
            super(origin);
        }

        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return Channels.newChannel(getOutputStream(options));
        }

        /**
         * Gets the original output stream.
         *
         * @param options Ignored.
         * @return The original output stream.
         */
        @Override
        public OutputStream getOutputStream(final OpenOption... options) {
            // No conversion
            return get();
        }

        /**
         * Gets a writer that encodes characters to the output stream.
         *
         * @param options Ignored.
         */
        @Override
        public Writer getWriter(final Charset charset, final OpenOption... options) throws IOException {
            return new OutputStreamWriter(origin, Charsets.toCharset(charset));
        }
    }

    /**
     * A {@link Path} origin.
     * <p>
     * Conversions to a file or random access file and reads using {@link #getByteArray(long, int)} require support for {@link Path#toFile()}.
     * </p>
     */
    public static class PathOrigin extends AbstractOrigin<Path, PathOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public PathOrigin(final Path origin) {
            super(origin);
        }

        @Override
        public byte[] getByteArray(final long position, final int length) throws IOException {
            checkFileRange(position, length);
            return RandomAccessFileMode.READ_ONLY.apply(origin, raf -> RandomAccessFiles.read(raf, position, length));
        }

        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return Files.newByteChannel(getPath(), options);
        }

        @Override
        public File getFile() {
            return get().toFile();
        }

        /**
         * Gets the original path.
         *
         * @return The original path.
         */
        @Override
        public Path getPath() {
            // No conversion
            return get();
        }
    }

    /**
     * A {@link RandomAccessFile} origin.
     * <p>
     * A {@link RandomAccessFile} does not expose its file name. Use {@link IORandomAccessFileOrigin} if you need a {@link File} or {@link Path}.
     * </p>
     *
     * @since 2.18.0
     */
    public static class RandomAccessFileOrigin extends AbstractRandomAccessFileOrigin<RandomAccessFile, RandomAccessFileOrigin> {

        /**
         * Constructs an origin for the given random access file.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public RandomAccessFileOrigin(final RandomAccessFile origin) {
            super(origin);
        }

    }

    /**
     * A {@link Reader} origin.
     * <p>
     * The remaining characters can be read as a {@link CharSequence}. Conversions to a byte array, an input stream, or a readable byte channel
     * encode the characters using the {@linkplain Charset#defaultCharset() default charset}.
     * </p>
     */
    public static class ReaderOrigin extends AbstractOrigin<Reader, ReaderOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public ReaderOrigin(final Reader origin) {
            super(origin);
        }

        @Override
        public byte[] getByteArray() throws IOException {
            // TODO Pass in a Charset? Consider if call sites actually need this.
            return IOUtils.toByteArray(origin, Charset.defaultCharset());
        }

        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return Channels.newChannel(getInputStream());
        }

        /**
         * Gets the remaining characters from the reader.
         *
         * @param charset Ignored.
         */
        @Override
        public CharSequence getCharSequence(final Charset charset) throws IOException {
            return IOUtils.toString(origin);
        }

        /**
         * Gets an input stream that encodes the reader's characters using the {@linkplain Charset#defaultCharset() default charset}.
         *
         * @param options Ignored.
         */
        @Override
        public InputStream getInputStream(final OpenOption... options) throws IOException {
            // TODO Pass in a Charset? Consider if call sites actually need this.
            return ReaderInputStream.builder().setReader(origin).setCharset(Charset.defaultCharset()).get();
        }

        /**
         * Gets the original reader.
         *
         * @param charset Ignored.
         * @return The original reader.
         */
        @Override
        public Reader getReader(final Charset charset) throws IOException {
            // No conversion
            return get();
        }
    }

    /**
     * A {@link URI} origin.
     * <p>
     * HTTP and HTTPS URIs provide read access through a {@link URLConnection}. For these URIs, {@link #getInputStream(OpenOption...)} and
     * {@link #getChannel(Class, OpenOption...)} accept {@link URIOpenOption} and ignore other open options.
     * </p>
     * <p>
     * Other URIs and operations that require a path rely on {@link Paths#get(URI)} and a file system provider for the URI scheme.
     * </p>
     */
    public static class URIOrigin extends AbstractOrigin<URI, URIOrigin> {

        /**
         * Connection and read timeouts for HTTP and HTTPS URIs.
         * <p>
         * Each non-null timeout is converted to milliseconds when opening the connection. The result must fit in a non-negative {@code int}.
         * A timeout of zero milliseconds means no timeout.
         * </p>
         *
         * @since 2.22.0
         * @see URLConnection#setConnectTimeout(int)
         * @see URLConnection#setReadTimeout(int)
         */
        public static final class URIOpenOption implements OpenOption {

            /**
             * Builds a {@link URIOpenOption}.
             */
            public static class Builder extends AbstractSupplier<URIOpenOption, Builder> {

                private Duration connectTimeout;
                private Duration readTimeout;

                /**
                 * Constructs a new instance.
                 */
                public Builder() {
                    // empty
                }

                /**
                 * Gets a new option with the configured timeouts.
                 *
                 * @return A new URI open option.
                 */
                @Override
                public URIOpenOption get() {
                    return new URIOpenOption(this);
                }

                /**
                 * Sets the connection timeout.
                 *
                 * @param connectTimeout The connection timeout, or {@code null} to omit this setting when opening the connection.
                 * @return {@code this} instance.
                 */
                public Builder setConnectTimeout(final Duration connectTimeout) {
                    this.connectTimeout = connectTimeout;
                    return asThis();
                }

                /**
                 * Sets the read timeout.
                 *
                 * @param readTimeout The read timeout, or {@code null} to omit this setting when opening the connection.
                 * @return {@code this} instance.
                 */
                public Builder setReadTimeout(final Duration readTimeout) {
                    this.readTimeout = readTimeout;
                    return asThis();
                }
            }

            /**
             * Creates a new builder.
             *
             * @return A new builder.
             */
            public static Builder builder() {
                return new Builder();
            }

            private final Duration connectTimeout;

            private final Duration readTimeout;

            private URIOpenOption(final Builder builder) {
                connectTimeout = builder.connectTimeout;
                readTimeout = builder.readTimeout;
            }

            @Override
            public String toString() {
                return "URIOpenOption [connectTimeout=" + connectTimeout + ", readTimeout=" + readTimeout + "]";
            }
        }

        private static final String SCHEME_HTTPS = "https";
        private static final String SCHEME_HTTP = "http";

        /**
         * Tests whether the URI uses HTTP or HTTPS.
         *
         * @param uri The URI to test.
         * @return {@code true} for HTTP and HTTPS URIs.
         */
        private static boolean isHttp(final URI uri) {
            final String scheme = uri.getScheme();
            return SCHEME_HTTP.equalsIgnoreCase(scheme) || SCHEME_HTTPS.equalsIgnoreCase(scheme);
        }

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public URIOrigin(final URI origin) {
            super(origin);
        }

        @Override
        public byte[] getByteArray() throws IOException {
            if (!isHttp(get())) {
                return super.getByteArray();
            }
            try (InputStream input = getInputStream()) {
                return IOUtils.toByteArray(input);
            }
        }

        /**
         * Gets a readable byte channel for an HTTP or HTTPS URI, or a seekable byte channel for a file system URI.
         *
         * @param options Timeout options for HTTP and HTTPS, or file open options for a file system URI.
         * @see URIOpenOption
         */
        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            final URI uri = get();
            if (isHttp(uri)) {
                return Channels.newChannel(getInputStream(uri, options));
            }
            return Files.newByteChannel(getPath(), options);
        }

        @Override
        public File getFile() {
            return getPath().toFile();
        }

        /**
         * Gets an input stream from an HTTP or HTTPS connection or from the file system.
         *
         * @param options Timeout options for HTTP and HTTPS, or file open options for a file system URI.
         * @see URIOpenOption
         * @see URLConnection#setConnectTimeout(int)
         * @see URLConnection#setReadTimeout(int)
         */
        @Override
        public InputStream getInputStream(final OpenOption... options) throws IOException {
            final URI uri = get();
            if (isHttp(uri)) {
                return getInputStream(uri, options);
            }
            return Files.newInputStream(getPath(), options);
        }

        private InputStream getInputStream(final URI uri, final OpenOption... options) throws IOException {
            final URLConnection connection = uri.toURL().openConnection();
            if (options != null) {
                Stream.of(options).forEach(option -> {
                    if (option instanceof URIOpenOption) {
                        final URIOpenOption connOption = (URIOpenOption) option;
                        if (connOption.connectTimeout != null) {
                            connection.setConnectTimeout(toMillis(connOption.connectTimeout));
                        }
                        if (connOption.readTimeout != null) {
                            connection.setReadTimeout(toMillis(connOption.readTimeout));
                        }
                    }
                });
            }
            return connection.getInputStream();
        }

        /**
         * Gets the path for this URI from its file system provider.
         *
         * @throws java.nio.file.FileSystemNotFoundException if the file system does not exist and cannot be created automatically, or no provider is installed.
         * @see Paths#get(URI)
         */
        @Override
        public Path getPath() {
            return Paths.get(get());
        }

        @Override
        public Reader getReader(final Charset charset) throws IOException {
            if (!isHttp(get())) {
                return super.getReader(charset);
            }
            final CharsetDecoder decoder = Charsets.toCharset(charset).newDecoder();
            return new BufferedReader(new InputStreamReader(getInputStream(), decoder));
        }

        private int toMillis(final Duration duration) {
            return Math.toIntExact(duration.toMillis());
        }
    }

    /**
     * A {@link Writer} origin.
     * <p>
     * The output stream and writable byte channel decode bytes using the {@linkplain Charset#defaultCharset() default charset} and write the
     * resulting characters to the writer.
     * </p>
     */
    public static class WriterOrigin extends AbstractOrigin<Writer, WriterOrigin> {

        /**
         * Constructs a new instance for the given origin.
         *
         * @param origin The origin, not null.
         * @throws NullPointerException if {@code origin} is {@code null}.
         */
        public WriterOrigin(final Writer origin) {
            super(origin);
        }

        @Override
        protected Channel getChannel(final OpenOption... options) throws IOException {
            return Channels.newChannel(getOutputStream());
        }

        /**
         * Gets an output stream that decodes bytes using the {@linkplain Charset#defaultCharset() default charset}.
         *
         * @param options Ignored.
         */
        @Override
        public OutputStream getOutputStream(final OpenOption... options) throws IOException {
            // TODO Pass in a Charset? Consider if call sites actually need this.
            return WriterOutputStream.builder().setWriter(origin).setCharset(Charset.defaultCharset()).get();
        }

        /**
         * Gets the original writer.
         *
         * @param charset Ignored.
         * @param options Ignored.
         * @return The original writer.
         */
        @Override
        public Writer getWriter(final Charset charset, final OpenOption... options) throws IOException {
            // No conversion
            return get();
        }
    }

    /**
     * Checks a byte range before opening or seeking in a random access file.
     *
     * @param position The zero-based file offset.
     * @param length   The number of bytes to read.
     * @throws IllegalArgumentException if the length is negative.
     * @throws IOException              if the position is negative or the range exceeds the largest possible file size.
     */
    private static void checkFileRange(final long position, final int length) throws IOException {
        if (position < 0) {
            throw new IOException("Negative seek offset: " + position);
        }
        if (length < 0) {
            throw new IllegalArgumentException("Negative length: " + length);
        }
        if (position > Long.MAX_VALUE - length) {
            throw new EOFException("Byte range exceeds the maximum file size.");
        }
    }

    /**
     * Creates a read-only channel over the origin's bytes.
     *
     * @param origin     The origin to read.
     * @param originType The origin type for error messages.
     * @param options    The requested open options.
     * @return A read-only channel.
     * @throws IOException                   if the origin cannot be read.
     * @throws UnsupportedOperationException if writing or appending is requested.
     */
    private static Channel newReadOnlyChannel(final AbstractOrigin<?, ?> origin, final String originType, final OpenOption... options) throws IOException {
        for (final OpenOption option : options) {
            if (option == StandardOpenOption.WRITE || option == StandardOpenOption.APPEND) {
                throw new UnsupportedOperationException("Only READ is supported for " + originType + " origins: " + Arrays.toString(options));
            }
        }
        return ByteArraySeekableByteChannel.builder().setByteArray(origin.getByteArray()).setOpenOptions(StandardOpenOption.READ).get();
    }

    /**
     * The non-null origin.
     */
    final T origin;

    /**
     * Constructs a new instance for subclasses.
     *
     * @param origin The origin, not null.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected AbstractOrigin(final T origin) {
        this.origin = Objects.requireNonNull(origin, "origin");
    }

    /**
     * Gets the origin, never null.
     *
     * @return The origin, never null.
     */
    @Override
    public T get() {
        return origin;
    }

    /**
     * Gets a byte array from the origin.
     *
     * @return The bytes from the origin.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide a byte array.
     */
    public byte[] getByteArray() throws IOException {
        return Files.readAllBytes(getPath());
    }

    /**
     * Gets a range of bytes from the origin.
     *
     * <p>
     * The default implementation rejects negative or overflowing array ranges before calling {@link #getByteArray()}.
     * It then checks the range against the actual array length. File, path, and random access file origins accept {@code long} offsets
     * and validate the range before opening or seeking in the file.
     * </p>
     *
     * @param position The zero-based byte offset of the first byte to read.
     * @param length   The number of bytes to read.
     * @return A byte array containing the requested range.
     * @throws ArithmeticException           if the default implementation cannot represent {@code position} as an {@code int}.
     * @throws EOFException                  if a random access file cannot supply all {@code length} bytes before the end of the file.
     * @throws IllegalArgumentException      if {@code length} is negative or the default implementation receives a range outside the byte array.
     * @throws IOException                   if the file position is negative or an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide the requested byte range.
     * @since 2.13.0
     */
    public byte[] getByteArray(final long position, final int length) throws IOException {
        final int start = Math.toIntExact(position);
        if (start < 0 || length < 0 || start > Integer.MAX_VALUE - length) {
            throw new IllegalArgumentException("Invalid byte range (start: " + start + ", length: " + length + ").");
        }
        final int end = start + length;
        final byte[] bytes = getByteArray();
        if (end > bytes.length) {
            throw new IllegalArgumentException("Couldn't read array (start: " + start + ", length: " + length + ", data length: " + bytes.length + ").");
        }
        return Arrays.copyOfRange(bytes, start, end);
    }

    /**
     * Gets a channel of the requested type from the origin.
     * <p>
     * The requested type is checked against the channel returned by {@link #getChannel(OpenOption...)}.
     * For example, a read-only {@link SeekableByteChannel} implements {@link WritableByteChannel}, but a write to it throws
     * {@link java.nio.channels.NonWritableChannelException}.
     * </p>
     * <p>
     * If the channel type does not match, this method closes channels opened for file, path, and URI origins.
     * It leaves caller-supplied resources open.
     * </p>
     * <p>
     * <strong>Open options can take effect before this method checks the channel type.</strong>
     * Even if the type check fails, {@link StandardOpenOption#TRUNCATE_EXISTING} can truncate a file opened for writing and
     * {@link StandardOpenOption#DELETE_ON_CLOSE} can cause the file to be deleted.
     * </p>
     *
     * @param <C>         The channel type.
     * @param channelType The requested channel type, such as {@link ReadableByteChannel}.
     * @param options     Open options interpreted by the origin.
     * @return A channel of the requested type, which may be an existing channel.
     * @throws NullPointerException          if {@code channelType} is {@code null}.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide the requested channel type or does not support a requested option.
     * @since 2.21.0
     * @see #getChannel(OpenOption...)
     */
    public final <C extends Channel> C getChannel(final Class<C> channelType, final OpenOption... options) throws IOException {
        Objects.requireNonNull(channelType, "channelType");
        final Channel channel = getChannel(options);
        if (channelType.isInstance(channel)) {
            return channelType.cast(channel);
        }
        final UnsupportedOperationException exception = unsupportedChannelType(channelType);
        // Closing a channel that wraps a caller-supplied resource could also close that resource.
        if (this instanceof FileOrigin || this instanceof PathOrigin || this instanceof URIOrigin) {
            IOUtils.closeQuietlySuppress(channel, exception);
        }
        throw exception;
    }

    /**
     * Gets a channel from the origin.
     *
     * @param options Open options interpreted by the origin.
     * @return A channel, which may be an existing channel.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide a channel or does not support a requested option.
     * @since 2.21.0
     * @see #getChannel(Class, OpenOption...)
     */
    protected Channel getChannel(final OpenOption... options) throws IOException {
        throw unsupportedOperation("getChannel");
    }

    /**
     * Gets a character sequence from the origin, decoding bytes if needed.
     *
     * @param charset The charset to use for decoding, or {@code null} to use the {@linkplain Charset#defaultCharset() default charset}.
     *                {@link CharSequenceOrigin} and {@link ReaderOrigin} ignore this parameter.
     * @return A character sequence.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide a character sequence.
     * @since 2.13.0
     */
    public CharSequence getCharSequence(final Charset charset) throws IOException {
        return new String(getByteArray(), Charsets.toCharset(charset));
    }

    /**
     * Gets a file from the origin.
     *
     * @return A file.
     * @throws UnsupportedOperationException if the origin cannot provide a file.
     */
    public File getFile() {
        throw unsupportedOperation("getFile");
    }

    /**
     * Gets an input stream from the origin.
     *
     * @param options Open options interpreted by the origin.
     * @return An input stream.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide an input stream or does not support a requested option.
     */
    public InputStream getInputStream(final OpenOption... options) throws IOException {
        return Files.newInputStream(getPath(), options);
    }

    /**
     * Gets an output stream from the origin.
     *
     * @param options Open options interpreted by the origin.
     * @return An output stream.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide an output stream or does not support a requested option.
     */
    public OutputStream getOutputStream(final OpenOption... options) throws IOException {
        return Files.newOutputStream(getPath(), options);
    }

    /**
     * Gets a path from the origin.
     *
     * @return A path.
     * @throws UnsupportedOperationException if the origin cannot provide a path.
     */
    public Path getPath() {
        throw unsupportedOperation("getPath");
    }

    /**
     * Gets a random access file from the origin.
     * <p>
     * The default implementation opens {@link #getFile()} in the mode selected by {@link RandomAccessFileMode#valueOf(OpenOption...)}.
     * With no options, the file is opened for reading.
     * </p>
     *
     * @param openOption Options used to select the access mode when opening a file.
     * @return A random access file, which may already be open.
     * @throws FileNotFoundException         if the file cannot be opened in the requested mode.
     * @throws UnsupportedOperationException if the origin cannot provide a random access file.
     * @since 2.18.0
     */
    public RandomAccessFile getRandomAccessFile(final OpenOption... openOption) throws FileNotFoundException {
        return RandomAccessFileMode.valueOf(openOption).create(getFile());
    }

    /**
     * Gets a reader from the origin, decoding bytes if needed.
     *
     * @param charset The charset to use for decoding, or {@code null} to use the {@linkplain Charset#defaultCharset() default charset}.
     * @return A reader.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide a reader.
     */
    public Reader getReader(final Charset charset) throws IOException {
        return Files.newBufferedReader(getPath(), Charsets.toCharset(charset));
    }

    /**
     * Gets the simple name of this origin's class.
     *
     * @return The simple class name.
     */
    private String getSimpleClassName() {
        return getClass().getSimpleName();
    }

    /**
     * Gets a writer for the origin, encoding characters if needed.
     *
     * @param charset The charset to use for encoding, or {@code null} to use the {@linkplain Charset#defaultCharset() default charset}.
     * @param options Open options interpreted by the origin.
     * @return A writer.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide a writer or does not support a requested option.
     */
    public Writer getWriter(final Charset charset, final OpenOption... options) throws IOException {
        return Files.newBufferedWriter(getPath(), Charsets.toCharset(charset), options);
    }

    /**
     * Gets the size of the origin.
     *
     * @return The length in UTF-16 code units for a {@link CharSequence} origin, or the size in bytes for other supported origins.
     * @throws IOException                   if an I/O error occurs.
     * @throws UnsupportedOperationException if the origin cannot provide its size.
     * @since 2.13.0
     */
    public long size() throws IOException {
        return Files.size(getPath());
    }

    @Override
    public String toString() {
        return getSimpleClassName() + "[" + origin.toString() + "]";
    }

    UnsupportedOperationException unsupportedChannelType(final Class<? extends Channel> channelType) {
        return new UnsupportedOperationException(String.format(
                "%s#getChannel(%s) for %s origin %s",
                getSimpleClassName(),
                channelType.getSimpleName(),
                origin.getClass().getSimpleName(),
                origin));
    }

    UnsupportedOperationException unsupportedOperation(final String method) {
        return new UnsupportedOperationException(String.format(
                "%s#%s() for %s origin %s",
                getSimpleClassName(), method, origin.getClass().getSimpleName(), origin));
    }
}
