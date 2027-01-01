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

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.io.Writer;
import java.nio.channels.Channel;
import java.nio.channels.ReadableByteChannel;
import java.nio.charset.Charset;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.function.IntUnaryOperator;

import org.apache.commons.io.Charsets;
import org.apache.commons.io.IOUtils;
import org.apache.commons.io.file.PathUtils;

/**
 * Provides common settings for building instances of type {@code T}.
 * <p>
 * Subclasses can use any combination of the origin, buffer size, charset, and open options when building an instance of {@code T}.
 * </p>
 *
 * @param <T> The type of instances to build.
 * @param <B> The type of builder subclass.
 * @since 2.12.0
 */
public abstract class AbstractStreamBuilder<T, B extends AbstractStreamBuilder<T, B>> extends AbstractOriginSupplier<T, B> {

    private static final int DEFAULT_MAX_VALUE = Integer.MAX_VALUE;

    private static final OpenOption[] DEFAULT_OPEN_OPTIONS = PathUtils.EMPTY_OPEN_OPTION_ARRAY;

    /**
     * The buffer size, initially {@link IOUtils#DEFAULT_BUFFER_SIZE} ({@value org.apache.commons.io.IOUtils#DEFAULT_BUFFER_SIZE}).
     */
    private int bufferSize = IOUtils.DEFAULT_BUFFER_SIZE;

    /**
     * The default buffer size, initially {@link IOUtils#DEFAULT_BUFFER_SIZE} ({@value org.apache.commons.io.IOUtils#DEFAULT_BUFFER_SIZE}).
     */
    private int bufferSizeDefault = IOUtils.DEFAULT_BUFFER_SIZE;

    /**
     * The maximum buffer size.
     */
    private int bufferSizeMax = DEFAULT_MAX_VALUE;

    /**
     * The current charset, initially {@link Charset#defaultCharset()}.
     */
    private Charset charset = Charset.defaultCharset();

    /**
     * The builder's default charset, initially {@link Charset#defaultCharset()}.
     */
    private Charset charsetDefault = Charset.defaultCharset();

    private OpenOption[] openOptions = DEFAULT_OPEN_OPTIONS;

    /**
     * The default checker rejects buffer sizes greater than the configured maximum.
     */
    private final IntUnaryOperator defaultSizeChecker = size -> {
        if (size > bufferSizeMax) {
            throw new IllegalArgumentException(String.format("Request %,d exceeds maximum %,d", size, bufferSizeMax));
        }
        return size;
    };

    /**
     * The function that checks and may adjust a requested buffer size.
     */
    private IntUnaryOperator bufferSizeChecker = defaultSizeChecker;

    /**
     * Constructs a new instance for subclasses.
     */
    public AbstractStreamBuilder() {
        // empty
    }

    /**
     * Applies the configured checker to the requested buffer size.
     *
     * @param size The requested buffer size.
     * @return The size returned by the checker.
     * @throws IllegalArgumentException if the default checker is in use and the size exceeds the configured maximum.
     */
    private int checkBufferSize(final int size) {
        return bufferSizeChecker.applyAsInt(size);
    }

    /**
     * Gets the buffer size, initially {@link IOUtils#DEFAULT_BUFFER_SIZE} ({@value org.apache.commons.io.IOUtils#DEFAULT_BUFFER_SIZE}).
     *
     * @return The buffer size, initially {@link IOUtils#DEFAULT_BUFFER_SIZE} ({@value org.apache.commons.io.IOUtils#DEFAULT_BUFFER_SIZE}).
     */
    public int getBufferSize() {
        return bufferSize;
    }

    /**
     * Gets the default buffer size, initially {@link IOUtils#DEFAULT_BUFFER_SIZE} ({@value org.apache.commons.io.IOUtils#DEFAULT_BUFFER_SIZE}).
     *
     * @return The default buffer size, initially {@link IOUtils#DEFAULT_BUFFER_SIZE} ({@value org.apache.commons.io.IOUtils#DEFAULT_BUFFER_SIZE}).
     */
    public int getBufferSizeDefault() {
        return bufferSizeDefault;
    }

    /**
     * Gets a byte array from the origin.
     *
     * @return A byte array.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to a byte array.
     * @throws IOException                   if an I/O error occurs.
     * @since 2.22.0
     * @see AbstractOrigin#getByteArray()
     */
    public byte[] getByteArray() throws IOException {
        return checkOrigin().getByteArray();
    }

    /**
     * Gets a channel of the requested type from the origin using the configured open options.
     *
     * @param <C>         The channel type.
     * @param channelType The requested channel type, such as {@link ReadableByteChannel}.
     * @return A channel of the specified type.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws NullPointerException          if {@code channelType} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot provide a channel of the requested type.
     * @throws IOException                   if an I/O error occurs.
     * @since 2.21.0
     * @see AbstractOrigin#getChannel(Class, OpenOption...)
     * @see #getOpenOptions()
     */
    public <C extends Channel> C getChannel(final Class<C> channelType) throws IOException {
        return checkOrigin().getChannel(channelType, getOpenOptions());
    }

    /**
     * Gets a character sequence from the origin, using the configured charset to decode bytes if needed.
     *
     * @return A character sequence.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to a {@link CharSequence}.
     * @throws IOException                   if an I/O error occurs.
     * @since 2.13.0
     * @see AbstractOrigin#getCharSequence(Charset)
     * @see #getCharset()
     */
    public CharSequence getCharSequence() throws IOException {
        return checkOrigin().getCharSequence(getCharset());
    }

    /**
     * Gets the current charset, initially {@link Charset#defaultCharset()}.
     *
     * @return The current charset.
     */
    public Charset getCharset() {
        return charset;
    }

    /**
     * Gets the builder's default charset, initially {@link Charset#defaultCharset()}.
     *
     * @return The charset used when either {@code setCharset} overload receives {@code null}.
     */
    public Charset getCharsetDefault() {
        return charsetDefault;
    }

    /**
     * Gets a file from the origin.
     *
     * @return A file.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to a {@link File}.
     * @since 2.18.0
     * @see AbstractOrigin#getFile()
     */
    public File getFile() {
        return checkOrigin().getFile();
    }

    /**
     * Gets an input stream from the origin using the configured open options.
     *
     * @return An input stream.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to an {@link InputStream}.
     * @throws IOException                   if an I/O error occurs.
     * @since 2.13.0
     * @see AbstractOrigin#getInputStream(OpenOption...)
     * @see #getOpenOptions()
     */
    public InputStream getInputStream() throws IOException {
        return checkOrigin().getInputStream(getOpenOptions());
    }

    /**
     * Gets the configured open options, initially an empty array.
     * <p>
     * Changes to the returned array affect this builder.
     * </p>
     *
     * @return The builder's open options array.
     * @since 2.13.0
     * @see #setOpenOptions(OpenOption...)
     */
    public OpenOption[] getOpenOptions() {
        return openOptions;
    }

    /**
     * Gets an output stream from the origin using the configured open options.
     *
     * @return An output stream.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to an {@link OutputStream}.
     * @throws IOException                   if an I/O error occurs.
     * @since 2.13.0
     * @see AbstractOrigin#getOutputStream(OpenOption...)
     * @see #getOpenOptions()
     */
    public OutputStream getOutputStream() throws IOException {
        return checkOrigin().getOutputStream(getOpenOptions());
    }

    /**
     * Gets a path from the origin.
     *
     * @return A path.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to a {@link Path}.
     * @since 2.13.0
     * @see AbstractOrigin#getPath()
     */
    public Path getPath() {
        return checkOrigin().getPath();
    }

    /**
     * Gets a random access file from the origin using the configured open options.
     *
     * @return A random access file.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to a {@link RandomAccessFile}.
     * @throws IOException                   if an I/O error occurs.
     * @since 2.18.0
     * @see AbstractOrigin#getRandomAccessFile(OpenOption...)
     * @see #getOpenOptions()
     */
    public RandomAccessFile getRandomAccessFile() throws IOException {
        return checkOrigin().getRandomAccessFile(getOpenOptions());
    }

    /**
     * Gets a reader from the origin, using the configured charset to decode bytes if needed.
     *
     * @return A reader.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to a {@link Reader}.
     * @throws IOException                   if an I/O error occurs.
     * @since 2.16.0
     * @see AbstractOrigin#getReader(Charset)
     * @see #getCharset()
     */
    public Reader getReader() throws IOException {
        return checkOrigin().getReader(getCharset());
    }

    /**
     * Gets a writer from the origin using the configured charset and open options.
     *
     * @return A writer.
     * @throws IllegalStateException         if the {@code origin} is {@code null}.
     * @throws UnsupportedOperationException if the origin cannot be converted to a {@link Writer}.
     * @throws IOException                   if an I/O error occurs.
     * @since 2.13.0
     * @see AbstractOrigin#getWriter(Charset, OpenOption...)
     * @see #getCharset()
     * @see #getOpenOptions()
     */
    public Writer getWriter() throws IOException {
        return checkOrigin().getWriter(getCharset(), getOpenOptions());
    }

    /**
     * Sets the buffer size.
     * <p>
     * The builder applies the configured checker after resolving the default size. Subclasses may ignore this setting.
     * </p>
     *
     * @param bufferSize The requested size. A value of zero or less selects the {@link #getBufferSizeDefault() default size}.
     * @return {@code this} instance.
     * @throws IllegalArgumentException if the default checker is in use and the size exceeds the configured maximum.
     * @see #setBufferSizeChecker(IntUnaryOperator)
     * @see #setBufferSizeMax(int)
     */
    public B setBufferSize(final int bufferSize) {
        this.bufferSize = checkBufferSize(bufferSize > 0 ? bufferSize : bufferSizeDefault);
        return asThis();
    }

    /**
     * Sets the buffer size.
     * <p>
     * Subclasses may ignore this setting.
     * </p>
     *
     * @param bufferSize The requested size. If it is {@code null} or nonpositive, the builder uses the {@link #getBufferSizeDefault() default size}.
     * @return {@code this} instance.
     * @throws IllegalArgumentException if the default checker is in use and the size exceeds the configured maximum.
     * @see #setBufferSize(int)
     */
    public B setBufferSize(final Integer bufferSize) {
        setBufferSize(bufferSize != null ? bufferSize : bufferSizeDefault);
        return asThis();
    }

    /**
     * Sets the function that checks and may adjust the buffer size.
     * <p>
     * When setting either the current or default buffer size, the builder stores the value returned by the checker.
     * The default checker throws an {@link IllegalArgumentException} if the size exceeds the configured maximum and otherwise returns the size unchanged.
     * A custom checker replaces the default checker and can apply its own limits.
     * </p>
     *
     * @param bufferSizeChecker The checker, or {@code null} to restore the default checker.
     * @return {@code this} instance.
     * @since 2.14.0
     * @see #setBufferSizeMax(int)
     */
    public B setBufferSizeChecker(final IntUnaryOperator bufferSizeChecker) {
        this.bufferSizeChecker = bufferSizeChecker != null ? bufferSizeChecker : defaultSizeChecker;
        return asThis();
    }

    /**
     * Sets the default buffer size.
     * <p>
     * The builder applies the configured checker to the new default and leaves the current buffer size unchanged.
     * </p>
     *
     * @param bufferSizeDefault The default size. A value of zero or less selects {@link IOUtils#DEFAULT_BUFFER_SIZE}.
     * @return {@code this} instance.
     * @throws IllegalArgumentException if the default checker is in use and the size exceeds the configured maximum.
     * @see #setBufferSize(int)
     * @see #setBufferSizeChecker(IntUnaryOperator)
     */
    protected B setBufferSizeDefault(final int bufferSizeDefault) {
        this.bufferSizeDefault = checkBufferSize(bufferSizeDefault > 0 ? bufferSizeDefault : IOUtils.DEFAULT_BUFFER_SIZE);
        return asThis();
    }

    /**
     * Sets the maximum buffer size enforced by the default checker.
     * <p>
     * Changing the maximum leaves the current and default buffer sizes unchanged. The default checker applies the new limit the next time either size is set.
     * </p>
     *
     * @param bufferSizeMax The maximum buffer size. A value of zero or less restores the initial maximum of {@link Integer#MAX_VALUE}.
     * @return {@code this} instance.
     * @since 2.14.0
     * @see #setBufferSizeChecker(IntUnaryOperator)
     */
    public B setBufferSizeMax(final int bufferSizeMax) {
        this.bufferSizeMax = bufferSizeMax > 0 ? bufferSizeMax : DEFAULT_MAX_VALUE;
        return asThis();
    }

    /**
     * Sets the current charset.
     * <p>
     * Subclasses may ignore this setting.
     * </p>
     *
     * @param charset The charset, or {@code null} to use the builder's {@link #getCharsetDefault() default charset}.
     * @return {@code this} instance.
     */
    public B setCharset(final Charset charset) {
        this.charset = Charsets.toCharset(charset, charsetDefault);
        return asThis();
    }

    /**
     * Sets the current charset by name.
     * <p>
     * Subclasses may ignore this setting.
     * </p>
     *
     * @param charset The charset name, or {@code null} to use the builder's {@link #getCharsetDefault() default charset}.
     * @return {@code this} instance.
     * @throws java.nio.charset.IllegalCharsetNameException if the charset name is invalid.
     * @throws java.nio.charset.UnsupportedCharsetException if the named charset is unavailable.
     * @see Charset#forName(String)
     */
    public B setCharset(final String charset) {
        return setCharset(Charsets.toCharset(charset, charsetDefault));
    }

    /**
     * Sets the builder's default charset.
     * <p>
     * Changing the default leaves the current charset unchanged. Both {@code setCharset} overloads use this default when passed {@code null}.
     * </p>
     *
     * @param defaultCharset The default charset, or {@code null} to restore {@link Charset#defaultCharset()}.
     * @return {@code this} instance.
     * @see #setCharset(Charset)
     * @see #setCharset(String)
     */
    protected B setCharsetDefault(final Charset defaultCharset) {
        this.charsetDefault = Charsets.toCharset(defaultCharset);
        return asThis();
    }

    /**
     * Sets the open options passed to the origin.
     * <p>
     * The builder copies the supplied array into an {@code OpenOption[]} so that any {@link OpenOption} can replace an entry.
     * Subclasses and origins may ignore these options.
     * </p>
     *
     * @param openOptions The open options, or a {@code null} array to clear the options.
     * @return {@code this} instance.
     * @since 2.13.0
     * @see #getOpenOptions()
     * @see #getChannel(Class)
     * @see #getInputStream()
     * @see #getOutputStream()
     * @see #getRandomAccessFile()
     * @see #getWriter()
     */
    public B setOpenOptions(final OpenOption... openOptions) {
        this.openOptions = openOptions != null ? Arrays.copyOf(openOptions, openOptions.length, OpenOption[].class) : DEFAULT_OPEN_OPTIONS;
        return asThis();
    }
}
