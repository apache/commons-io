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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.apache.commons.io.file.PathUtils;
import org.apache.commons.io.output.BrokenOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests {@link IORunnable}.
 */
class IORunnableTest {

    /**
     * Checks exception identity, handler invocation order, and suppressed failures.
     */
    private static void assertRunFailure(final Throwable primary, final Throwable secondary, final boolean suppressionEnabled) {
        final List<String> calls = new ArrayList<>();
        final AtomicReference<Object> received = new AtomicReference<>();
        final IOConsumer<Object> handler = failure -> {
            calls.add("handler");
            received.set(failure);
            if (secondary != null) {
                new BrokenOutputStream(secondary).close();
            }
        };
        assertSame(primary, assertThrows(primary.getClass(), () -> IORunnable.run(() -> {
            calls.add("run");
            new BrokenOutputStream(primary).close();
        }, handler)));
        assertSame(primary, received.get());
        assertEquals(Arrays.asList("run", "handler"), calls);
        assertArrayEquals(suppressionEnabled && secondary != null && secondary != primary ? new Throwable[] {secondary} : new Throwable[0],
                primary.getSuppressed());
    }

    static Stream<Throwable> failures() {
        return Stream.of(new IOException("io"), new IllegalStateException("runtime"), new AssertionError("error"));
    }

    static Stream<Arguments> runFailures() {
        return Stream.<Supplier<Throwable>>of(() -> new IOException("io"), () -> new IllegalStateException("runtime"), () -> new AssertionError("error"))
                .flatMap(primary -> Stream.concat(Stream.of(Arguments.of(primary.get(), null)),
                        failures().map(secondary -> Arguments.of(primary.get(), secondary))));
    }

    /**
     * Tests {@link IORunnable#run()}.
     *
     * @throws IOException thrown on test failure.
     */
    @Test
    void testAccept() throws IOException {
        final AtomicReference<String> ref = new AtomicReference<>();
        final IORunnable runnable = () -> ref.set("A1");
        runnable.run();
        assertEquals("A1", ref.get());
    }

    @Test
    void testAsRunnable() throws Exception {
        assertThrows(UncheckedIOException.class, () -> Executors.callable(TestConstants.THROWING_IO_RUNNABLE.asRunnable()).call());
        final IORunnable runnable = () -> Files.size(PathUtils.current());
        assertNull(Executors.callable(runnable.asRunnable()).call());
    }

    @SuppressWarnings("cast")
    @Test
    void testNoop() throws IOException {
        assertTrue(IORunnable.noop() instanceof IORunnable);
        IORunnable.noop().run();
    }

    @ParameterizedTest
    @MethodSource("runFailures")
    void testRunFailure(final Throwable primary, final Throwable secondary) {
        assertRunFailure(primary, secondary, true);
    }

    @Test
    void testRunNullHandler() {
        final AtomicInteger calls = new AtomicInteger();
        assertThrows(NullPointerException.class, () -> IORunnable.run(calls::incrementAndGet, null));
        assertEquals(0, calls.get());
    }

    @Test
    void testRunNullRunnable() {
        final AtomicInteger calls = new AtomicInteger();
        assertThrows(NullPointerException.class, () -> IORunnable.run(null, failure -> calls.incrementAndGet()));
        assertEquals(0, calls.get());
    }

    @ParameterizedTest
    @MethodSource("failures")
    void testRunSameFailure(final Throwable failure) {
        assertRunFailure(failure, failure, true);
    }

    @Test
    void testRunSuccess() throws IOException {
        final List<String> calls = new ArrayList<>();
        IORunnable.run(() -> calls.add("run"), failure -> calls.add("handler"));
        assertEquals(Arrays.asList("run"), calls);
    }

    @Test
    void testRunSuppressionDisabled() {
        final RuntimeException primary = new RuntimeException("primary", null, false, false) {
            private static final long serialVersionUID = 1L;
        };
        assertRunFailure(primary, new AssertionError("cleanup"), false);
    }

}
