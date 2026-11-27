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

package com.tenio.client.compatibility;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Real SDK subprocess against the uploaded TenIO core and example 14, never a mock transport. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ShowcaseIntegrationTest {
  private Process server;
  private Path work, log;
  private int tcp, ws, http, udp;
  private String classpath;

  @BeforeAll
  void startServer() throws Exception {
    tcp = freePort();
    ws = freePort();
    http = freePort();
    try (var datagram = new DatagramSocket(0)) {
      udp = datagram.getLocalPort();
    }
    work = Files.createTempDirectory("tenio-sdk-showcase-");
    log = work.resolve("server.log");
    String xml;
    try (var in = getClass().getResourceAsStream("/configuration.sdk-showcase.xml")) {
      xml = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
    }
    xml =
        xml.replace(">8032<", ">" + tcp + "<")
            .replace(">8033<", ">" + ws + "<")
            .replace(">9999<", ">" + http + "<")
            .replace(">20004<", ">" + udp + "<");
    var config = work.resolve("configuration.xml");
    Files.writeString(config, xml);
    classpath =
        System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
    server =
        new ProcessBuilder(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Djava.awt.headless=true",
                "-Dlog4j.configurationFile=log4j2.sdk-showcase.xml",
                "-cp",
                classpath,
                "com.tenio.examples.example14.TestServerSdkShowcase",
                config.toString())
            .directory(work.toFile())
            .redirectErrorStream(true)
            .redirectOutput(log.toFile())
            .start();
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
    while (System.nanoTime() < deadline) {
      assertTrue(server.isAlive(), () -> read(log));
      if (read(log).contains("[SDK SHOWCASE] READY")) {
        return;
      }
      Thread.sleep(50);
    }
    fail("Showcase server did not start: " + read(log));
  }

  @ParameterizedTest
  @CsvSource({"tcp,zero", "tcp,msgpack", "ws,zero", "ws,msgpack"})
  void clientSdkExercisesCoreFeatures(String transport, String format) throws Exception {
    String java =
        System.getProperty(
            "sdk.test.java", Path.of(System.getProperty("java.home"), "bin", "java").toString());
    var clientLog = work.resolve(transport + "-" + format + ".log");
    String address =
        transport
            + "://localhost:"
            + (transport.equals("tcp") ? tcp : ws)
            + (transport.equals("ws") ? "/websocket" : "");
    var client =
        new ProcessBuilder(
                java,
                "-cp",
                classpath,
                "com.tenio.client.tools.ShowcaseClient",
                address,
                "http://localhost:" + http + "/ping",
                format)
            .directory(work.toFile())
            .redirectErrorStream(true)
            .redirectOutput(clientLog.toFile())
            .start();
    try {
      assertTrue(client.waitFor(40, TimeUnit.SECONDS), "Client walkthrough hung");
      assertEquals(0, client.exitValue(), () -> read(clientLog) + "\nSERVER:\n" + read(log));
      assertTrue(read(clientLog).contains("PASS:"));
    } finally {
      client.destroyForcibly();
    }
  }

  @AfterAll
  void stopServer() throws Exception {
    if (server != null) {
      server.destroy();
      if (!server.waitFor(15, TimeUnit.SECONDS)) {
        server.destroyForcibly();
        server.waitFor(5, TimeUnit.SECONDS);
      }
    }
  }

  private static int freePort() throws Exception {
    try (var socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    }
  }

  private static String read(Path file) {
    try {
      return Files.exists(file) ? Files.readString(file) : "";
    } catch (Exception e) {
      return e.toString();
    }
  }
}
