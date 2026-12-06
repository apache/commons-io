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

package org.apache.commons.io.function;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Objects;

import org.apache.commons.io.IOUtils;

/**
 * Like {@link Runnable} but throws {@link IOException}.
 *
 * @since 2.12.0
 */
@FunctionalInterface
public interface IORunnable {

    /**
     * Returns the constant no-op runnable.
     *
     * @return A constant no-op runnable.
     * @since 2.16.0
     */
    static IORunnable noop() {
        return Constants.IO_RUNNABLE;
    }

    /**
     * Runs an operation, invoking a failure handler before rethrowing any failure.
     *
     * <p>
     * If the operation throws an {@link IOException}, {@link RuntimeException}, or {@link Error}, the handler receives that same throwable exactly once.
     * Any failure from the handler, including an {@link Error}, is suppressed on the original throwable unless it is the same instance or suppression is
     * disabled. The original throwable is then rethrown without wrapping it. The handler is not called when the operation succeeds.
     * </p>
     *
     * @param runnable  the operation to run.
     * @param onFailure the failure handler.
     * @throws NullPointerException if either argument is null, before running the operation.
     * @throws IOException if the operation throws an IOException.
     * @throws RuntimeException if the operation throws a RuntimeException.
     * @throws Error if the operation throws an Error.
     * @since 2.23.0
     */
    static void run(final IORunnable runnable, final IOConsumer<? super Throwable> onFailure) throws IOException {
        Objects.requireNonNull(runnable, "runnable");
        Objects.requireNonNull(onFailure, "onFailure");
        try {
            runnable.run();
        } catch (final IOException | RuntimeException | Error failure) {
            IOUtils.closeQuietlySuppress(() -> onFailure.accept(failure), failure);
            throw failure;
        }
    }

    /**
     * Creates a {@link Runnable} for this instance that throws {@link UncheckedIOException} instead of {@link IOException}.
     *
     * @return An UncheckedIOException Predicate.
     */
    default Runnable asRunnable() {
        return () -> Uncheck.run(this);
    }

    /**
     * Like {@link Runnable#run()} but throws {@link IOException}.
     *
     * @throws IOException Thrown if an I/O error occurs.
     */
    void run() throws IOException;
}
