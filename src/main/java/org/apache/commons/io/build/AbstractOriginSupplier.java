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
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.io.Reader;
import java.io.Writer;
import java.net.URI;
import java.nio.channels.Channel;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.apache.commons.io.IORandomAccessFile;
import org.apache.commons.io.build.AbstractOrigin.ByteArrayOrigin;
import org.apache.commons.io.build.AbstractOrigin.ChannelOrigin;
import org.apache.commons.io.build.AbstractOrigin.CharSequenceOrigin;
import org.apache.commons.io.build.AbstractOrigin.FileOrigin;
import org.apache.commons.io.build.AbstractOrigin.IORandomAccessFileOrigin;
import org.apache.commons.io.build.AbstractOrigin.InputStreamOrigin;
import org.apache.commons.io.build.AbstractOrigin.OutputStreamOrigin;
import org.apache.commons.io.build.AbstractOrigin.PathOrigin;
import org.apache.commons.io.build.AbstractOrigin.RandomAccessFileOrigin;
import org.apache.commons.io.build.AbstractOrigin.ReaderOrigin;
import org.apache.commons.io.build.AbstractOrigin.URIOrigin;
import org.apache.commons.io.build.AbstractOrigin.WriterOrigin;

/**
 * Provides a configurable {@linkplain AbstractOrigin origin} for building instances of type {@code T}.
 * <p>
 * The origin can represent a source or a destination. The public setters in this class replace the current origin.
 * Passing {@code null} to a public setter throws a {@link NullPointerException} and leaves the current origin unchanged.
 * </p>
 *
 * @param <T> The type of instances to build.
 * @param <B> The type of the builder subclass.
 * @since 2.12.0
 */
public abstract class AbstractOriginSupplier<T, B extends AbstractOriginSupplier<T, B>> extends AbstractSupplier<T, B> {

    /**
     * Constructs an origin for a byte array.
     *
     * @param origin The byte array.
     * @return A new byte array origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static ByteArrayOrigin newByteArrayOrigin(final byte[] origin) {
        return new ByteArrayOrigin(origin);
    }

    /**
     * Constructs an origin for a channel.
     *
     * @param origin The channel.
     * @return A new channel origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     * @since 2.21.0
     */
    protected static ChannelOrigin newChannelOrigin(final Channel origin) {
        return new ChannelOrigin(origin);
    }

    /**
     * Constructs an origin for a character sequence.
     *
     * @param origin The character sequence.
     * @return A new character sequence origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     * @since 2.13.0
     */
    protected static CharSequenceOrigin newCharSequenceOrigin(final CharSequence origin) {
        return new CharSequenceOrigin(origin);
    }

    /**
     * Constructs an origin for a file.
     *
     * @param origin The file.
     * @return A new file origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static FileOrigin newFileOrigin(final File origin) {
        return new FileOrigin(origin);
    }

    /**
     * Constructs an origin for a {@link File} created from the given pathname.
     *
     * @param origin The file pathname.
     * @return A new file origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static FileOrigin newFileOrigin(final String origin) {
        return new FileOrigin(new File(origin));
    }

    /**
     * Constructs an origin for an input stream.
     *
     * @param origin The input stream.
     * @return A new input stream origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static InputStreamOrigin newInputStreamOrigin(final InputStream origin) {
        return new InputStreamOrigin(origin);
    }

    /**
     * Constructs an origin for an output stream.
     *
     * @param origin The output stream.
     * @return A new output stream origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static OutputStreamOrigin newOutputStreamOrigin(final OutputStream origin) {
        return new OutputStreamOrigin(origin);
    }

    /**
     * Constructs an origin for a path.
     *
     * @param origin The path.
     * @return A new path origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static PathOrigin newPathOrigin(final Path origin) {
        return new PathOrigin(origin);
    }

    /**
     * Constructs a path origin from a string using the default file system.
     *
     * @param origin The path string.
     * @return A new path origin.
     * @throws NullPointerException               if {@code origin} is {@code null}.
     * @throws java.nio.file.InvalidPathException if the string cannot be converted to a path.
     * @see Paths#get(String, String...)
     */
    protected static PathOrigin newPathOrigin(final String origin) {
        return new PathOrigin(Paths.get(origin));
    }

    /**
     * Constructs an origin for an {@link IORandomAccessFile}.
     *
     * @param origin The random access file.
     * @return A new {@link IORandomAccessFileOrigin}.
     * @throws NullPointerException if {@code origin} is {@code null}.
     * @since 2.18.0
     */
    protected static IORandomAccessFileOrigin newRandomAccessFileOrigin(final IORandomAccessFile origin) {
        return new IORandomAccessFileOrigin(origin);
    }

    /**
     * Constructs an origin for a {@link RandomAccessFile}.
     *
     * @param origin The random access file.
     * @return A new {@link RandomAccessFileOrigin}.
     * @throws NullPointerException if {@code origin} is {@code null}.
     * @since 2.18.0
     */
    protected static RandomAccessFileOrigin newRandomAccessFileOrigin(final RandomAccessFile origin) {
        return new RandomAccessFileOrigin(origin);
    }

    /**
     * Constructs an origin for a reader.
     *
     * @param origin The reader.
     * @return A new reader origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static ReaderOrigin newReaderOrigin(final Reader origin) {
        return new ReaderOrigin(origin);
    }

    /**
     * Constructs an origin for a URI.
     *
     * @param origin The URI.
     * @return A new URI origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static URIOrigin newURIOrigin(final URI origin) {
        return new URIOrigin(origin);
    }

    /**
     * Constructs an origin for a writer.
     *
     * @param origin The writer.
     * @return A new writer origin.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    protected static WriterOrigin newWriterOrigin(final Writer origin) {
        return new WriterOrigin(origin);
    }

    /**
     * The underlying origin.
     */
    private AbstractOrigin<?, ?> origin;

    /**
     * Constructs a new supplier with no origin.
     */
    public AbstractOriginSupplier() {
        // empty
    }

    /**
     * Checks that an origin is set and returns it.
     *
     * @return The current origin.
     * @throws IllegalStateException if no origin is set.
     * @see #getOrigin()
     */
    protected AbstractOrigin<?, ?> checkOrigin() {
        if (origin == null) {
            throw new IllegalStateException("origin == null");
        }
        return origin;
    }

    /**
     * Gets the current origin.
     *
     * @return The current origin, or {@code null} if no origin is set.
     * @see #checkOrigin()
     * @see #hasOrigin()
     */
    protected AbstractOrigin<?, ?> getOrigin() {
        return origin;
    }

    /**
     * Tests whether an origin is set.
     *
     * @return {@code true} if an origin is set, {@code false} otherwise.
     * @see #getOrigin()
     */
    protected boolean hasOrigin() {
        return origin != null;
    }

    /**
     * Sets the origin from a byte array.
     *
     * @param origin The byte array.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setByteArray(final byte[] origin) {
        return setOrigin(newByteArrayOrigin(origin));
    }

    /**
     * Sets the origin from a channel.
     *
     * @param origin The channel.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     * @since 2.21.0
     */
    public B setChannel(final Channel origin) {
        return setOrigin(newChannelOrigin(origin));
    }

    /**
     * Sets the origin from a character sequence.
     *
     * @param origin The character sequence.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     * @since 2.13.0
     */
    public B setCharSequence(final CharSequence origin) {
        return setOrigin(newCharSequenceOrigin(origin));
    }

    /**
     * Sets the origin from a file.
     *
     * @param origin The file.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setFile(final File origin) {
        return setOrigin(newFileOrigin(origin));
    }

    /**
     * Sets the origin from a {@link File} created from the given pathname.
     *
     * @param origin The file pathname.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setFile(final String origin) {
        return setOrigin(newFileOrigin(origin));
    }

    /**
     * Sets the origin from an input stream.
     *
     * @param origin The input stream.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setInputStream(final InputStream origin) {
        return setOrigin(newInputStreamOrigin(origin));
    }

    /**
     * Sets or clears the current origin.
     *
     * @param origin The new origin, or {@code null} to clear the current origin.
     * @return {@code this} instance.
     * @see #getOrigin()
     */
    protected B setOrigin(final AbstractOrigin<?, ?> origin) {
        this.origin = origin;
        return asThis();
    }

    /**
     * Sets the origin from an output stream.
     *
     * @param origin The output stream.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setOutputStream(final OutputStream origin) {
        return setOrigin(newOutputStreamOrigin(origin));
    }

    /**
     * Sets the origin from a path.
     *
     * @param origin The path.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setPath(final Path origin) {
        return setOrigin(newPathOrigin(origin));
    }

    /**
     * Sets the origin from a path string using the default file system.
     *
     * @param origin The path string.
     * @return {@code this} instance.
     * @throws NullPointerException               if {@code origin} is {@code null}.
     * @throws java.nio.file.InvalidPathException if the string cannot be converted to a path.
     * @see Paths#get(String, String...)
     */
    public B setPath(final String origin) {
        return setOrigin(newPathOrigin(origin));
    }

    /**
     * Sets the origin from an {@link IORandomAccessFile}.
     * <p>
     * The resulting {@link IORandomAccessFileOrigin} provides access to the underlying {@link File} and {@link Path}.
     * </p>
     *
     * @param origin The random access file.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     * @since 2.18.0
     */
    public B setRandomAccessFile(final IORandomAccessFile origin) {
        return setOrigin(newRandomAccessFileOrigin(origin));
    }

    /**
     * Sets the origin from a {@link RandomAccessFile}.
     * <p>
     * The resulting {@link RandomAccessFileOrigin} cannot provide a {@link File} or {@link Path}. Use {@link #setRandomAccessFile(IORandomAccessFile)}
     * if you need access to either.
     * </p>
     *
     * @param origin The random access file.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     * @since 2.18.0
     */
    public B setRandomAccessFile(final RandomAccessFile origin) {
        return setOrigin(newRandomAccessFileOrigin(origin));
    }

    /**
     * Sets the origin from a reader.
     *
     * @param origin The reader.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setReader(final Reader origin) {
        return setOrigin(newReaderOrigin(origin));
    }

    /**
     * Sets the origin from a URI.
     *
     * @param origin The URI.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setURI(final URI origin) {
        return setOrigin(newURIOrigin(origin));
    }

    /**
     * Sets the origin from a writer.
     *
     * @param origin The writer.
     * @return {@code this} instance.
     * @throws NullPointerException if {@code origin} is {@code null}.
     */
    public B setWriter(final Writer origin) {
        return setOrigin(newWriterOrigin(origin));
    }
}
