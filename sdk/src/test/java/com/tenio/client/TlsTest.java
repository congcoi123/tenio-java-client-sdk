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
import static org.junit.Assert.assertNull;

import com.tenio.client.codec.PacketCodec;
import com.tenio.client.data.DataMap;
import java.io.IOException;
import java.io.InputStream;
import java.security.KeyStore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManagerFactory;
import org.junit.Test;

public class TlsTest {
  private SSLContext context() throws Exception {
    KeyStore store = KeyStore.getInstance("JKS");
    InputStream in = getClass().getResourceAsStream("/localhost-test.jks");
    try {
      store.load(in, "changeit".toCharArray());
    } finally {
      in.close();
    }
    KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
    keys.init(store, "changeit".toCharArray());
    TrustManagerFactory trusts =
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
    trusts.init(store);
    SSLContext context = SSLContext.getInstance("TLS");
    context.init(keys.getKeyManagers(), trusts.getTrustManagers(), null);
    return context;
  }

  @Test
  public void tls12WorksWithHostnameVerification() throws Exception {
    exercise("localhost", true);
  }

  @Test
  public void trustedCertificateStillRejectsWrongHostname() throws Exception {
    exercise("127.0.0.1", false);
  }

  private void exercise(String host, final boolean success) throws Exception {
    SSLContext context = context();
    final SSLServerSocket server =
        (SSLServerSocket) context.getServerSocketFactory().createServerSocket(0);
    final AtomicReference<Throwable> error = new AtomicReference<Throwable>();
    Thread worker =
        new Thread(
            new Runnable() {
              public void run() {
                try {
                  SSLSocket socket = (SSLSocket) server.accept();
                  try {
                    socket.setSoTimeout(5000);
                    PacketCodec codec = new PacketCodec(1024);
                    Message request = codec.read(socket.getInputStream());
                    socket.getOutputStream().write(codec.encode(request, true));
                    socket.getOutputStream().flush();
                    Thread.sleep(50);
                  } finally {
                    socket.close();
                  }
                } catch (Exception failure) {
                  if (success) {
                    error.set(failure);
                  }
                }
              }
            });
    worker.setDaemon(true);
    worker.start();
    final TenioClient client = new TenioClient();
    final AtomicBoolean got = new AtomicBoolean(), failed = new AtomicBoolean();
    client.addEventListener(
        ClientEvent.Type.CONNECTED,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            try {
              client.send(new DataMap().putString("test", "tls"));
            } catch (IOException failure) {
              error.set(failure);
            }
          }
        });
    client.addEventListener(
        ClientEvent.Type.MESSAGE,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            got.set(true);
          }
        });
    client.addEventListener(
        ClientEvent.Type.CONNECT_FAILED,
        new ClientListener() {
          public void onEvent(ClientEvent e) {
            failed.set(true);
          }
        });
    try {
      client.connect(
          ClientOptions.Builder.newInstance("tls://" + host + ":" + server.getLocalPort())
              .setSslSocketFactory(context.getSocketFactory())
              .build());
      long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
      while (!got.get() && !failed.get() && System.nanoTime() < end) {
        client.pollEvents(100);
        Thread.sleep(2);
      }
      assertEquals(success, got.get());
      assertEquals(!success, failed.get());
      if (success) {
        assertNull(error.get());
      }
    } finally {
      client.close();
      server.close();
    }
  }
}
