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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tenio.client.codec.PacketCodec;
import com.tenio.client.codec.WireFormat;
import com.tenio.client.data.DataMap;
import java.io.Closeable;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class ClientTest {
  interface Check {
    boolean ready();
  }

  static void until(TenioClient client, Check check) throws Exception {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
    while (System.nanoTime() < end) {
      client.pollEvents(100);
      if (check.ready()) {
        return;
      }
      Thread.sleep(2);
    }
    fail("Timed out");
  }

  static class Echo implements Closeable {
    final ServerSocket listener = new ServerSocket(0);
    final AtomicReference<Throwable> error = new AtomicReference<Throwable>();
    volatile Socket socket;
    final Thread worker;

    Echo() throws IOException {
      this(new CountDownLatch(0));
    }

    Echo(final CountDownLatch repliesReady) throws IOException {
      worker =
          new Thread(
              new Runnable() {
                public void run() {
                  try {
                    socket = listener.accept();
                    PacketCodec codec = new PacketCodec(200000);
                    Message message;
                    while ((message = codec.read(socket.getInputStream())) != null) {
                      if (!repliesReady.await(5, TimeUnit.SECONDS)) {
                        throw new IOException("Test reply gate timed out");
                      }
                      socket.getOutputStream().write(codec.encode(message, true));
                      socket.getOutputStream().flush();
                    }
                  } catch (SocketException expected) {
                  } catch (Throwable failure) {
                    error.set(failure);
                  }
                }
              });
      worker.setDaemon(true);
      worker.start();
    }

    String address() {
      return "tcp://localhost:" + listener.getLocalPort();
    }

    public void close() throws IOException {
      listener.close();
      if (socket != null) {
        socket.close();
      }
    }
  }

  @Test
  public void manualListenersRunOnThePumpThreadAndCanBeRemoved() throws Exception {
    final TenioClient client = new TenioClient();
    final AtomicInteger connected = new AtomicInteger(), messages = new AtomicInteger();
    final Thread caller = Thread.currentThread();
    final List<Throwable> errors = new ArrayList<Throwable>();
    Subscription subscription =
        client.addEventListener(
            ClientEvent.Type.CONNECTED,
            new ClientListener() {
              public void onEvent(ClientEvent e) {
                assertSame(caller, Thread.currentThread());
                connected.incrementAndGet();
              }
            });
    client.addEventListener(
        ClientEvent.Type.MESSAGE,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            assertSame(caller, Thread.currentThread());
            messages.incrementAndGet();
            assertEquals(42, e.getMessage().getMap().getShort("op"));
          }
        });
    client.addEventListener(
        ClientEvent.Type.ERROR,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            errors.add(e.getError());
          }
        });
    Echo server = new Echo();
    try {
      client.connect(ClientOptions.Builder.newInstance(server.address()).build());
      until(
          client,
          new Check() {
            public boolean ready() {
              return connected.get() == 1;
            }
          });
      assertTrue(client.sendCommand((short) 42, new DataMap().putString("text", "hello")));
      until(
          client,
          new Check() {
            public boolean ready() {
              return messages.get() == 1;
            }
          });
      subscription.remove();
      assertEquals(1, client.getStatistics().getSentPackets());
      assertTrue(errors.isEmpty());
    } finally {
      client.close();
      server.close();
    }
  }

  @Test
  public void refusingConnectionAndClosingWhileConnectingAreReported() throws Exception {
    ServerSocket reserve = new ServerSocket(0);
    int port = reserve.getLocalPort();
    reserve.close();
    final TenioClient client = new TenioClient();
    final AtomicBoolean failed = new AtomicBoolean();
    client.addEventListener(
        ClientEvent.Type.CONNECT_FAILED,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            failed.set(true);
          }
        });
    client.connect(ClientOptions.Builder.newInstance("tcp://localhost:" + port).build());
    until(
        client,
        new Check() {
          public boolean ready() {
            return failed.get();
          }
        });
    assertFalse(client.isConnected());
    client.close();
    try {
      client.connect(ClientOptions.Builder.newInstance("tcp://localhost:1").build());
      fail();
    } catch (IllegalStateException expected) {
    }
  }

  @Test
  public void eventOverflowAbortsInsteadOfSilentlyDroppingGameMessages() throws Exception {
    final TenioClient client = new TenioClient(2);
    CountDownLatch repliesReady = new CountDownLatch(1);
    Echo server = new Echo(repliesReady);
    try {
      client.connect(ClientOptions.Builder.newInstance(server.address()).build());
      until(
          client,
          new Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      for (int i = 0; i < 8; i++) {
        assertTrue(client.send(new DataMap().putInteger("n", i)));
      }
      // Admit the complete burst before any reply can trigger the expected disconnect.
      repliesReady.countDown();
      long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      while (client.isConnected() && System.nanoTime() < end) {
        Thread.sleep(2);
      }
      assertFalse(client.isConnected());
      assertTrue(client.getStatistics().getEventOverflows() > 0);
      final AtomicBoolean overflow = new AtomicBoolean();
      client.addEventListener(
          ClientEvent.Type.ERROR,
          new ClientListener() {
            public void onEvent(ClientEvent e) {
              if ("EVENT_OVERFLOW".equals(e.getReason())) {
                overflow.set(true);
              }
            }
          });
      client.pollEvents(10);
      assertTrue(overflow.get());
    } finally {
      client.close();
      server.close();
    }
  }

  @Test
  public void udpHasIndependentWritersPeerFilteringAndRawRegistration() throws Exception {
    final TenioClient client = new TenioClient();
    Echo server = new Echo();
    final DatagramSocket udp = new DatagramSocket(0);
    udp.setSoTimeout(5000);
    Thread echo =
        new Thread(
            new Runnable() {
              public void run() {
                try {
                  byte[] buffer = new byte[1024];
                  for (int i = 0; i < 2; i++) {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    udp.receive(packet);
                    udp.send(
                        new DatagramPacket(
                            packet.getData(), packet.getLength(), packet.getSocketAddress()));
                  }
                } catch (IOException ignored) {
                }
              }
            });
    echo.setDaemon(true);
    echo.start();
    final AtomicInteger messages = new AtomicInteger();
    client.addEventListener(
        ClientEvent.Type.MESSAGE,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            if (e.getTransport() == ClientEvent.Transport.UDP) {
              messages.incrementAndGet();
            }
          }
        });
    try {
      client.connect(ClientOptions.Builder.newInstance(server.address()).build());
      until(
          client,
          new Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      client.openUdp("localhost", udp.getLocalPort());
      client.sendUdpRegistration(new DataMap().putString("identity", "demo"));
      until(
          client,
          new Check() {
            public boolean ready() {
              return messages.get() == 1;
            }
          });
      client.setUdpConvey(3);
      client.sendUdp(new DataMap().putInteger("x", 2));
      until(
          client,
          new Check() {
            public boolean ready() {
              return messages.get() == 2;
            }
          });
    } finally {
      client.close();
      server.close();
      udp.close();
    }
  }

  @Test
  public void disconnectAllowsReconnectAndSuppressesStaleMessages() throws Exception {
    final TenioClient client = new TenioClient();
    Echo first = new Echo(), second = new Echo();
    try {
      client.connect(ClientOptions.Builder.newInstance(first.address()).build());
      until(
          client,
          new Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      long id = client.getConnectionId();
      client.disconnect();
      client.connect(ClientOptions.Builder.newInstance(second.address()).build());
      until(
          client,
          new Check() {
            public boolean ready() {
              return client.isConnected();
            }
          });
      assertTrue(client.getConnectionId() > id);
      final AtomicBoolean got = new AtomicBoolean();
      client.addEventListener(
          ClientEvent.Type.MESSAGE,
          new ClientListener() {
            public void onEvent(ClientEvent e) {
              got.set(true);
            }
          });
      client.send(new DataMap().putBoolean("ok", true));
      until(
          client,
          new Check() {
            public boolean ready() {
              return got.get();
            }
          });
    } finally {
      client.close();
      first.close();
      second.close();
    }
  }

  @Test
  public void listenerExceptionsDoNotBreakOtherListeners() throws Exception {
    final TenioClient client = new TenioClient();
    final AtomicBoolean delivered = new AtomicBoolean();
    Echo server = new Echo();
    client.addEventListener(
        ClientEvent.Type.CONNECTED,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            throw new IllegalStateException("listener failed");
          }
        });
    client.addEventListener(
        ClientEvent.Type.CONNECTED,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            delivered.set(true);
          }
        });
    try {
      client.connect(ClientOptions.Builder.newInstance(server.address()).build());
      until(
          client,
          new Check() {
            public boolean ready() {
              return delivered.get();
            }
          });
      assertNotNull(client.getLastError());
    } finally {
      client.close();
      server.close();
    }
  }

  @Test
  public void queuedFinalReplySurvivesRemoteEof() throws Exception {
    final ServerSocket server = new ServerSocket(0);
    final java.util.concurrent.CountDownLatch written = new java.util.concurrent.CountDownLatch(1);
    final java.util.List<ClientEvent.Type> order = new java.util.ArrayList<ClientEvent.Type>();
    Thread worker =
        new Thread(
            new Runnable() {
              public void run() {
                try {
                  Socket socket = server.accept();
                  socket
                      .getOutputStream()
                      .write(
                          new PacketCodec(1024)
                              .encode(
                                  new Message(
                                      new DataMap().putString("last", "reply"), WireFormat.ZERO),
                                  true));
                  socket.close();
                } catch (Exception failure) {
                  throw new RuntimeException(failure);
                } finally {
                  written.countDown();
                }
              }
            });
    worker.setDaemon(true);
    worker.start();
    final TenioClient client = new TenioClient();
    try {
      for (ClientEvent.Type type : ClientEvent.Type.values()) {
        client.addEventListener(
            type,
            new ClientListener() {
              public void onEvent(ClientEvent event) {
                order.add(event.getType());
              }
            });
      }
      client.connect(
          ClientOptions.Builder.newInstance("tcp://localhost:" + server.getLocalPort()).build());
      assertTrue(written.await(5, java.util.concurrent.TimeUnit.SECONDS));
      long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
      while (client.getStatistics().getReceivedPackets() == 0 && System.nanoTime() < deadline) {
        Thread.sleep(2);
      }
      // The reader must finish EOF handling before any callback is dispatched.
      while (client.isConnected() && System.nanoTime() < deadline) {
        Thread.sleep(2);
      }
      client.pollEvents(100);
      assertTrue(order.toString(), order.contains(ClientEvent.Type.MESSAGE));
      assertTrue(
          order.toString(),
          order.indexOf(ClientEvent.Type.MESSAGE) < order.indexOf(ClientEvent.Type.DISCONNECTED));
    } finally {
      client.close();
      server.close();
    }
  }
}
