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
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tenio.client.http.HttpClient;
import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class HttpClientTest {
  private static final class ResponseServer implements Closeable {
    private final ServerSocket server = new ServerSocket(0);
    private final AtomicReference<Throwable> failure = new AtomicReference<Throwable>();
    private final Thread worker;

    private ResponseServer(final String response) throws IOException {
      worker =
          new Thread(
              new Runnable() {
                public void run() {
                  try {
                    Socket socket = server.accept();
                    try {
                      socket.setSoTimeout(5000);
                      BufferedReader in =
                          new BufferedReader(
                              new InputStreamReader(socket.getInputStream(), "US-ASCII"));
                      String line;
                      while ((line = in.readLine()) != null && line.length() > 0) {
                        // Consume the complete GET header before sending the fixture response.
                      }
                      socket.getOutputStream().write(response.getBytes("UTF-8"));
                      socket.getOutputStream().flush();
                    } finally {
                      socket.close();
                    }
                  } catch (Throwable exception) {
                    failure.set(exception);
                  }
                }
              });
      worker.setDaemon(true);
      worker.start();
    }

    private URI address() {
      return URI.create("http://localhost:" + server.getLocalPort() + "/test");
    }

    public void close() throws IOException {
      server.close();
      try {
        worker.join(5000);
      } catch (InterruptedException exception) {
        Thread.currentThread().interrupt();
        throw new IOException(exception);
      }
      if (failure.get() != null) {
        throw new IOException(failure.get());
      }
    }
  }

  @Test
  public void responseCopiesProtectRetainedContent() throws Exception {
    ResponseServer server =
        new ResponseServer(
            "HTTP/1.1 200 OK\r\nContent-Length: 5\r\nConnection: close\r\n\r\nhello");
    try {
      HttpClient.Response response =
          HttpClient.request("GET", server.address(), null, null, 5000, 10);
      assertEquals(200, response.getStatus());
      byte[] copy = response.getBody();
      copy[0] = 0;
      assertEquals("hello", response.getBodyAsUtf8());
    } finally {
      server.close();
    }
  }

  @Test
  public void oversizedResponseFailsInsteadOfTruncating() throws Exception {
    ResponseServer server =
        new ResponseServer(
            "HTTP/1.1 200 OK\r\nContent-Length: 5\r\nConnection: close\r\n\r\nhello");
    try {
      try {
        HttpClient.request("GET", server.address(), null, null, 5000, 4);
        fail("Expected bounded response rejection");
      } catch (IOException expected) {
        assertTrue(expected.getMessage().contains("limit"));
      }
    } finally {
      server.close();
    }
  }

  @Test
  public void redirectIsReturnedWithoutContactingItsTarget() throws Exception {
    ResponseServer server =
        new ResponseServer(
            "HTTP/1.1 302 Found\r\n"
                + "Location: http://localhost:1/never\r\n"
                + "Content-Length: 0\r\n"
                + "Connection: close\r\n\r\n");
    try {
      assertEquals(
          302, HttpClient.request("GET", server.address(), null, null, 5000, 10).getStatus());
    } finally {
      server.close();
    }
  }

  @Test(expected = IllegalArgumentException.class)
  public void getBodyCannotSilentlyTurnIntoPost() throws Exception {
    HttpClient.request("GET", URI.create("http://localhost:1"), new byte[] {1}, null, 100, 10);
  }
}
