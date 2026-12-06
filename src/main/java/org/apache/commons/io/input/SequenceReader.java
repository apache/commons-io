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

import static org.apache.commons.io.IOUtils.EOF;

import java.io.IOException;
import java.io.Reader;
import java.io.SequenceInputStream;
import java.util.Arrays;
import java.util.Iterator;
import java.util.Objects;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.function.Uncheck;

/**
 * Provides the contents of multiple {@link Reader}s in sequence.
 * <p>
 * Like {@link SequenceInputStream} but for {@link Reader} arguments.
 * </p>
 *
 * @since 2.7
 */
public class SequenceReader extends Reader {

    private boolean closed;
    private Reader reader;
    private final Iterator<? extends Reader> readers;

    /**
     * Constructs a new instance with readers
     *
     * @param readers The readers to read.
     */
    public SequenceReader(final Iterable<? extends Reader> readers) {
        this.readers = Objects.requireNonNull(readers, "readers").iterator();
        this.reader = Uncheck.get(this::nextReader);
    }

    /**
     * Constructs a new instance with readers
     *
     * @param readers The readers to read.
     */
    public SequenceReader(final Reader... readers) {
        this(Arrays.asList(readers));
    }

    /**
     * Closes the current reader and all remaining readers, even if closing a reader fails.
     * <p>
     * The first failure is propagated, with subsequent failures suppressed in encounter order unless they are the same instance as the first failure.
     * A failure traversing the reader iterator may prevent closing some readers. This sequence is exhausted after this method is called, including when
     * it throws, and subsequent calls do nothing.
     * </p>
     *
     * @throws IOException if closing a reader fails.
     */
    @Override
    public void close() throws IOException {
        if (closed) {
            return;
        }
        closed = true;
        final Reader current = reader;
        reader = null;
        try {
            IOUtils.close(current);
            while (readers.hasNext()) {
                IOUtils.close(readers.next());
            }
        } catch (final IOException | RuntimeException | Error failure) {
            IOUtils.closeQuietlySuppress(() -> {
                while (readers.hasNext()) {
                    IOUtils.closeQuietlySuppress(readers.next(), failure);
                }
            }, failure);
            throw failure;
        }
    }

    /**
     * Returns the next available reader or null if done.
     *
     * @return The next available reader or null.
     * @throws IOException IOException  If an I/O error occurs.
     */
    private Reader nextReader() throws IOException {
        if (reader != null) {
            reader.close();
        }
        if (readers.hasNext()) {
            reader = readers.next();
        } else {
            reader = null;
        }
        return reader;
    }

    /*
     * (non-Javadoc)
     *
     * @see Reader#read(char[], int, int)
     */
    @Override
    public int read() throws IOException {
        int c = EOF;
        while (reader != null) {
            c = reader.read();
            if (c != EOF) {
                break;
            }
            nextReader();
        }
        return c;
    }

    @Override
    public int read(final char[] cbuf, int off, int len) throws IOException {
        IOUtils.checkFromIndexSize(cbuf, off, len);
        if (len == 0) {
            return 0;
        }
        int count = 0;
        while (reader != null) {
            final int readLen = reader.read(cbuf, off, len);
            if (readLen == EOF) {
                nextReader();
            } else {
                count += readLen;
                off += readLen;
                len -= readLen;
                if (len <= 0) {
                    break;
                }
            }
        }
        if (count > 0) {
            return count;
        }
        return EOF;
    }
}
