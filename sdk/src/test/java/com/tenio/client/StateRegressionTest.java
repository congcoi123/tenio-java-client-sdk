/*
The MIT License

Copyright (c) 2016-2027 kong <congcoi123@gmail.com>

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
*/

package com.tenio.client;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tenio.client.data.DataMap;
import com.tenio.client.state.RecoveryState;
import com.tenio.client.state.ReplicatedStateView;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

/**
 * Regression tests for state revision boundaries and application-owned recovery callbacks.
 *
 * @since 1.0.1
 */
public class StateRegressionTest {

    /**
     * Creates an independent JUnit regression fixture.
     */
    public StateRegressionTest() {
    }

    /**
     * Upper time bound for the deterministic two-thread callback witness.
     */
    private static final long WAIT_SECONDS = 3;

    /**
     * Application callback executes outside the state lock with one consistent credential/cursor pair.
     *
     * @throws Exception if the deterministic thread coordination is interrupted
     */
    @Test
    public void recoveryCallbackDoesNotHoldLock() throws Exception {
        final RecoveryState recovery = new RecoveryState("identity", "first");
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch rotated = new CountDownLatch(1);
        final AtomicReference<DataMap> result = new AtomicReference<DataMap>();
        Thread creator = new Thread(new Runnable() {
            @Override
            public void run() {
                result.set(recovery.createRequest(new RecoveryState.Protocol() {
                    @Override
                    public DataMap createRequest(String identity, String token, long acknowledged) {
                        entered.countDown();
                        await(release);
                        return new DataMap().putString("token", token).putLong("cursor", acknowledged);
                    }
                }));
            }
        });
        Thread rotator = new Thread(new Runnable() {
            @Override
            public void run() {
                recovery.rotate("second", 7);
                rotated.countDown();
            }
        });
        creator.setDaemon(true);
        rotator.setDaemon(true);
        try {
            creator.start();
            assertTrue(entered.await(WAIT_SECONDS, TimeUnit.SECONDS));
            rotator.start();
            assertTrue("Callback held recovery state lock", rotated.await(WAIT_SECONDS, TimeUnit.SECONDS));
        } finally {
            release.countDown();
            creator.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
            rotator.join(TimeUnit.SECONDS.toMillis(WAIT_SECONDS));
        }
        assertEquals("first", result.get().getString("token"));
        assertEquals(0L, result.get().getLong("cursor"));
        assertEquals(7L, recovery.getAcknowledgedSequence());
    }

    /**
     * A terminal positive revision must never wrap into a negative delta revision.
     */
    @Test
    public void revisionCannotOverflow() {
        ReplicatedStateView view = new ReplicatedStateView();
        view.applySnapshot(Long.MAX_VALUE, new DataMap().putInteger("value", 1));
        try {
            view.applyDelta(Long.MIN_VALUE, new DataMap().putInteger("value", 2), new String[0], false);
            fail("Accepted negative wrapped revision");
        } catch (IllegalArgumentException expected) {
            assertEquals(Long.MAX_VALUE, view.getRevision());
            assertEquals(1, view.getValues().getInteger("value"));
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(WAIT_SECONDS, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting for fixture");
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new AssertionError(failure);
        }
    }
}
