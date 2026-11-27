/*
The MIT License

Copyright (c) 2016-2026 kong <congcoi123@gmail.com>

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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tenio.client.data.DataMap;
import java.net.DatagramSocket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class KeepAliveTest {
  @Test
  public void heartbeatStartsAfterAuthenticationAndStopCancelsLatePayload() throws Exception {
    final TenioClient client = new TenioClient();
    ClientTest.Echo server = new ClientTest.Echo();
    final CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
    try {
      client.connect(ClientOptions.Builder.newInstance(server.address()).build());
      ClientTest.until(
          client,
          new ClientTest.Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      assertEquals(0, client.getStatistics().getSentPackets());
      client.startHeartbeat(
          10,
          new KeepAlivePayload() {
            public Object create() {
              started.countDown();
              while (release.getCount() > 0) {
                try {
                  release.await();
                } catch (InterruptedException ignored) {
                }
              }
              return new DataMap().putString("heartbeat", "old");
            }
          });
      assertTrue(started.await(2, TimeUnit.SECONDS));
      client.stopHeartbeat();
      release.countDown();
      waitForTimerExit("tenio-client-heartbeat-" + client.getConnectionId());
      assertTrue(client.isConnected());
      assertEquals(0, client.getStatistics().getSentPackets());
    } finally {
      release.countDown();
      client.close();
      server.close();
    }
  }

  @Test
  public void staleHeartbeatCannotSendIntoReplacementConnection() throws Exception {
    final TenioClient client = new TenioClient();
    ClientTest.Echo first = new ClientTest.Echo(), second = new ClientTest.Echo();
    final CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
    try {
      client.connect(ClientOptions.Builder.newInstance(first.address()).build());
      ClientTest.until(
          client,
          new ClientTest.Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      final long old = client.getConnectionId();
      client.startHeartbeat(
          10,
          new KeepAlivePayload() {
            public Object create() {
              started.countDown();
              while (release.getCount() > 0) {
                try {
                  release.await();
                } catch (InterruptedException ignored) {
                }
              }
              return new DataMap().putString("heartbeat", "old");
            }
          });
      assertTrue(started.await(2, TimeUnit.SECONDS));
      client.disconnect();
      client.connect(ClientOptions.Builder.newInstance(second.address()).build());
      ClientTest.until(
          client,
          new ClientTest.Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      release.countDown();
      waitForTimerExit("tenio-client-heartbeat-" + old);
      assertEquals(0, client.getStatistics().getSentPackets());
      assertTrue(client.isConnected());
    } finally {
      release.countDown();
      client.close();
      first.close();
      second.close();
    }
  }

  @Test
  public void udpFactoryFailureRetriesWithoutDisconnectingStream() throws Exception {
    final TenioClient client = new TenioClient();
    ClientTest.Echo server = new ClientTest.Echo();
    DatagramSocket udp = new DatagramSocket(0);
    final AtomicInteger attempts = new AtomicInteger();
    try {
      client.connect(ClientOptions.Builder.newInstance(server.address()).build());
      ClientTest.until(
          client,
          new ClientTest.Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      client.openUdp("localhost", udp.getLocalPort());
      client.setUdpConvey(1);
      client.startUdpKeepAlive(
          10,
          new KeepAlivePayload() {
            public Object create() {
              if (attempts.incrementAndGet() == 1) {
                throw new IllegalStateException("factory");
              }
              return null;
            }
          });
      ClientTest.until(
          client,
          new ClientTest.Check() {
            public boolean ready() {
              return attempts.get() >= 3;
            }
          });
      assertTrue(client.isConnected());
      assertNotNull(client.getLastError());
      client.closeUdp();
      waitForTimerExit("tenio-client-udp-keepalive-" + client.getConnectionId());
      assertTrue(client.isConnected());
    } finally {
      client.close();
      server.close();
      udp.close();
    }
  }

  @Test
  public void streamHeartbeatFactoryFailureClosesOnlyThatConnection() throws Exception {
    final TenioClient client = new TenioClient();
    ClientTest.Echo server = new ClientTest.Echo();
    try {
      client.connect(ClientOptions.Builder.newInstance(server.address()).build());
      ClientTest.until(
          client,
          new ClientTest.Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      client.startHeartbeat(
          10,
          new KeepAlivePayload() {
            public Object create() {
              throw new IllegalStateException("factory");
            }
          });
      ClientTest.until(
          client,
          new ClientTest.Check() {
            public boolean ready() {
              return !client.isConnected();
            }
          });
      assertNotNull(client.getLastError());
    } finally {
      client.close();
      server.close();
    }
  }

  private static void waitForTimerExit(String name) throws Exception {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
    while (System.nanoTime() < deadline) {
      boolean found = false;
      for (Thread t : Thread.getAllStackTraces().keySet()) {
        if (name.equals(t.getName()) && t.isAlive()) {
          found = true;
        }
      }
      if (!found) {
        return;
      }
      Thread.sleep(2);
    }
    fail("Keepalive worker did not stop");
  }
}
