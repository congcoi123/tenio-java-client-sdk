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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tenio.client.codec.PacketCodec;
import com.tenio.client.codec.PayloadTransform;
import com.tenio.client.codec.WireFormat;
import com.tenio.client.data.DataMap;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;

/**
 * Real local transport regressions independent of a running TenIO server.
 *
 * @since 1.0.1
 */
public class ConnectionLifecycleRegressionTest {

    /**
     * Creates an independent JUnit regression fixture.
     */
    public ConnectionLifecycleRegressionTest() {
    }

    /**
     * Maximum time for any socket or latch fixture, in milliseconds.
     */
    private static final int WAIT_MILLIS = 3000;
    /**
     * Bounded test payload size for control and registration fixtures.
     */
    private static final int TEST_PAYLOAD_BYTES = 1024;
    /**
     * Short read deadline for absence-of-message checks.
     */
    private static final int NO_MESSAGE_MILLIS = 200;
    /**
     * Test heartbeat interval, small so the fixture enters encoding promptly.
     */
    private static final int HEARTBEAT_INTERVAL_MILLIS = 5;
    /**
     * WebSocket application payload bound greater than the actual provider cap.
     */
    private static final int LARGE_PAYLOAD_BYTES = 2 * 1024 * 1024;
    /**
     * WebSocket provider's inclusive binary message size.
     */
    private static final int WEB_MESSAGE_LIMIT = 1024 * 1024;
    /**
     * RFC 6455 handshake GUID.
     */
    private static final String WEB_SOCKET_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    /**
     * RFC 4648 alphabet for the dependency-free Java 7 handshake fixture.
     */
    private static final String BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

    /**
     * Queued datagrams/registration results cannot be applied to a replacement UDP generation.
     *
     * @throws Exception if the local network fixture or bounded synchronization fails
     */
    @Test
    public void udpRegistrationBelongsToExactSocket() throws Exception {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        try (ServerSocket server = new ServerSocket(0, 1, loopback);
             DatagramSocket datagram = new DatagramSocket(0, loopback);
             TenioClient client = new TenioClient()) {
            server.setSoTimeout(WAIT_MILLIS);
            datagram.setSoTimeout(WAIT_MILLIS);
            client.connect(ClientOptions.Builder.newInstance(address("tcp", server)).build());
            try (Socket peer = server.accept()) {
                awaitConnected(client);
                final List<ClientEvent> messages = new ArrayList<ClientEvent>();
                client.addEventListener(ClientEvent.Type.MESSAGE, new ClientListener() {
                    @Override
                    public void onEvent(ClientEvent event) {
                        messages.add(event);
                    }
                });
                client.openUdp(loopback.getHostAddress(), datagram.getLocalPort());
                long connection = client.getConnectionId();
                long first = client.getUdpId();
                assertTrue(client.sendUdpRegistration(new DataMap().putString("token", "fixture")));
                DatagramPacket request = new DatagramPacket(new byte[TEST_PAYLOAD_BYTES], TEST_PAYLOAD_BYTES);
                datagram.receive(request);
                byte[] response = new PacketCodec(TEST_PAYLOAD_BYTES).encode(
                        new Message(new DataMap().putInteger("routing", 13), WireFormat.ZERO), false);
                datagram.send(new DatagramPacket(response, response.length, request.getSocketAddress()));
                awaitPackets(client, 1);
                client.closeUdp();
                client.openUdp(loopback.getHostAddress(), datagram.getLocalPort());
                long replacement = client.getUdpId();
                assertTrue(replacement != first);
                client.pollEvents(100);
                assertTrue("Stale datagram reached replacement callback", messages.isEmpty());
                try {
                    client.setUdpRoutingId(connection, first, 13);
                    fail("Stale UDP registration accepted");
                } catch (IllegalStateException expected) {
                    assertEquals(replacement, client.getUdpId());
                }
                try {
                    client.sendUdp(new DataMap());
                    fail("Replacement inherited UDP registration");
                } catch (IllegalStateException expected) {
                    assertTrue(client.isConnected());
                }
                client.setUdpRoutingId(connection, replacement, 14);
                assertTrue(client.sendUdp(new DataMap().putInteger("value", 1)));
                assertTrue(client.isConnected());
            }
        }
    }

    /**
     * An old reader blocked in a transform cannot close or deliver to a newer socket.
     *
     * @throws Exception if the local network fixture or bounded synchronization fails
     */
    @Test
    public void lateUdpDecodeFailureDoesNotCloseNewSocket() throws Exception {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final CountDownLatch failed = new CountDownLatch(1);
        PayloadTransform blocking = new PayloadTransform() {
            @Override
            public byte[] encode(byte[] bytes, int limit) {
                return bytes;
            }

            @Override
            public byte[] decode(byte[] bytes, int limit) throws IOException {
                entered.countDown();
                awaitUninterruptibly(release);
                failed.countDown();
                throw new IOException("Fixture decode failure");
            }
        };
        try (ServerSocket server = new ServerSocket(0, 1, loopback);
             DatagramSocket datagram = new DatagramSocket(0, loopback);
             TenioClient client = new TenioClient()) {
            server.setSoTimeout(WAIT_MILLIS);
            datagram.setSoTimeout(WAIT_MILLIS);
            client.connect(ClientOptions.Builder.newInstance(address("tcp", server)).setEncryption(blocking).build());
            try (Socket peer = server.accept()) {
                awaitConnected(client);
                client.openUdp(loopback.getHostAddress(), datagram.getLocalPort());
                assertTrue(client.sendUdpRegistration(new DataMap().putInteger("value", 1)));
                DatagramPacket request = new DatagramPacket(new byte[TEST_PAYLOAD_BYTES], TEST_PAYLOAD_BYTES);
                datagram.receive(request);
                // The encoded datagram uses identity encryption; the receiving fixture blocks its reverse transform.
                datagram.send(new DatagramPacket(request.getData(), request.getLength(), request.getSocketAddress()));
                assertTrue(entered.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
                client.closeUdp();
                client.openUdp(loopback.getHostAddress(), datagram.getLocalPort());
                long newId = client.getUdpId();
                release.countDown();
                assertTrue(failed.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
                client.pollEvents(100);
                assertEquals(newId, client.getUdpId());
                assertTrue(client.isConnected());
            } finally {
                release.countDown();
            }
        }
    }

    /**
     * Canceling a heartbeat while serialization is blocked prevents its late queue admission.
     *
     * @throws Exception if the local network fixture or bounded synchronization fails
     */
    @Test
    public void canceledHeartbeatCannotSendLatePayload() throws Exception {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final AtomicBoolean first = new AtomicBoolean(true);
        PayloadTransform blocking = new PayloadTransform() {
            @Override
            public byte[] encode(byte[] bytes, int limit) {
                if (first.compareAndSet(true, false)) {
                    entered.countDown();
                    awaitUninterruptibly(release);
                }
                return bytes;
            }

            @Override
            public byte[] decode(byte[] bytes, int limit) {
                return bytes;
            }
        };
        try (ServerSocket server = new ServerSocket(0, 1, loopback);
             TenioClient client = new TenioClient()) {
            server.setSoTimeout(WAIT_MILLIS);
            client.connect(ClientOptions.Builder.newInstance(address("tcp", server)).setEncryption(blocking).build());
            try (Socket peer = server.accept()) {
                awaitConnected(client);
                client.startHeartbeat(HEARTBEAT_INTERVAL_MILLIS, new KeepAlivePayload() {
                    @Override
                    public Object create() {
                        return new DataMap().putInteger("heartbeat", 1);
                    }
                });
                assertTrue(entered.await(WAIT_MILLIS, TimeUnit.MILLISECONDS));
                client.stopHeartbeat();
                release.countDown();
                peer.setSoTimeout(NO_MESSAGE_MILLIS);
                try {
                    peer.getInputStream().read();
                    fail("Canceled heartbeat reached socket");
                } catch (SocketTimeoutException expected) {
                    assertTrue(client.isConnected());
                }
            } finally {
                release.countDown();
            }
        }
    }

    /**
     * Rejects oversized outbound WebSocket packets synchronously and keeps the socket usable.
     *
     * @throws Exception if the local network fixture or bounded synchronization fails
     */
    @Test
    public void oversizedWebSocketRequestDoesNotCloseConnection() throws Exception {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        try (ServerSocket server = new ServerSocket(0, 1, loopback);
             TenioClient client = new TenioClient()) {
            server.setSoTimeout(WAIT_MILLIS);
            client.connect(ClientOptions.Builder.newInstance(address("ws", server))
                    .setMaximumPacketBytes(LARGE_PAYLOAD_BYTES).build());
            try (Socket peer = server.accept()) {
                peer.setSoTimeout(WAIT_MILLIS);
                handshake(peer);
                awaitConnected(client);
                try {
                    client.send(new DataMap().putByteArray("bytes", new byte[WEB_MESSAGE_LIMIT]));
                    fail("Oversized WebSocket message queued");
                } catch (IOException expected) {
                    assertTrue(expected.getMessage().contains("WebSocket message exceeds"));
                }
                assertTrue(client.isConnected());
                assertTrue(client.send(new DataMap().putInteger("value", 1)));
            }
        }
    }

    /**
     * A throwing callback for a retired connection cannot overflow and abort its replacement.
     *
     * @throws Exception if the local network fixture or bounded synchronization fails
     */
    @Test
    public void staleCallbackFailureCannotAbortReplacement() throws Exception {
        final InetAddress loopback = InetAddress.getLoopbackAddress();
        try (ServerSocket server = new ServerSocket(0, 1, loopback);
             final DatagramSocket datagram = new DatagramSocket(0, loopback);
             final TenioClient client = new TenioClient(2)) {
            server.setSoTimeout(WAIT_MILLIS);
            client.connect(ClientOptions.Builder.newInstance(address("tcp", server)).build());
            try (Socket first = server.accept()) {
                awaitConnected(client);
                final long retiredId = client.getConnectionId();
                client.addEventListener(ClientEvent.Type.DISCONNECTED, new ClientListener() {
                    @Override
                    public void onEvent(ClientEvent event) {
                        if (event.getConnectionId() == retiredId) {
                            try {
                                // Fill the queue with a new UDP-open event, then throw for the old owner.
                                client.openUdp(loopback.getHostAddress(), datagram.getLocalPort());
                            } catch (IOException failure) {
                                throw new AssertionError(failure);
                            }
                            throw new IllegalStateException("Retired listener fixture");
                        }
                    }
                });
                client.disconnect();
                client.connect(ClientOptions.Builder.newInstance(address("tcp", server)).build());
                try (Socket second = server.accept()) {
                    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
                    while (!client.isConnected() && System.nanoTime() < deadline) {
                        Thread.sleep(1);
                    }
                    assertTrue(client.isConnected());
                    long replacementId = client.getConnectionId();
                    client.pollEvents(1);
                    assertTrue(client.isConnected());
                    assertEquals(replacementId, client.getConnectionId());
                    assertTrue(client.getUdpId() > 0);
                    client.pollEvents(100);
                }
            }
        }
    }

    /**
     * A decoded byte admission overflow is bounded and reported even if count capacity remains.
     *
     * @throws Exception if the local network fixture or bounded synchronization fails
     */
    @Test
    public void decodedByteBudgetIsEnforced() throws Exception {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        try (ServerSocket server = new ServerSocket(0, 1, loopback);
             TenioClient client = new TenioClient(16, 8)) {
            server.setSoTimeout(WAIT_MILLIS);
            client.connect(ClientOptions.Builder.newInstance(address("tcp", server)).build());
            try (Socket peer = server.accept()) {
                awaitConnected(client);
                final List<ClientEvent> received = new ArrayList<ClientEvent>();
                client.addEventListener(ClientEvent.Type.ERROR, new ClientListener() {
                    @Override
                    public void onEvent(ClientEvent event) {
                        received.add(event);
                    }
                });
                byte[] bytes = new PacketCodec(TEST_PAYLOAD_BYTES).encode(
                        new Message(new DataMap().putByteArray("bytes", new byte[32]), WireFormat.ZERO), true);
                peer.getOutputStream().write(bytes);
                peer.getOutputStream().flush();
                long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
                while (client.isConnected() && System.nanoTime() < deadline) {
                    Thread.sleep(1);
                }
                assertFalse(client.isConnected());
                client.pollEvents(100);
                assertEquals(1, received.size());
                assertEquals("EVENT_OVERFLOW", received.get(0).getReason());
            }
        }
    }

    private static String address(String scheme, ServerSocket server) {
        String host = server.getInetAddress().getHostAddress();
        if (host.indexOf(':') >= 0) {
            host = "[" + host + "]";
        }
        return scheme + "://" + host + ":" + server.getLocalPort();
    }

    private static void awaitConnected(TenioClient client) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
        while (!client.isConnected() && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        assertTrue("Reliable fixture did not connect", client.isConnected());
        client.pollEvents(100);
    }

    private static void awaitPackets(TenioClient client, long count) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
        while (client.getStatistics().getReceivedPackets() < count && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        assertTrue("Fixture datagram not received", client.getStatistics().getReceivedPackets() >= count);
    }

    private static void awaitUninterruptibly(CountDownLatch latch) {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
        while (System.nanoTime() < deadline) {
            try {
                if (latch.await(WAIT_MILLIS, TimeUnit.MILLISECONDS)) {
                    return;
                }
            } catch (InterruptedException ignored) {
                // Deliberately model a user transform that completes despite cancellation.
            }
        }
        throw new AssertionError("Fixture latch timed out");
    }

    private static void handshake(Socket socket) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(
                socket.getInputStream(), StandardCharsets.US_ASCII));
        String key = null;
        for (String line = reader.readLine(); line != null && !line.isEmpty(); line = reader.readLine()) {
            if (line.startsWith("Sec-WebSocket-Key: ")) {
                key = line.substring("Sec-WebSocket-Key: ".length());
            }
        }
        assertTrue(key != null);
        byte[] digest = MessageDigest.getInstance("SHA-1").digest(
                (key + WEB_SOCKET_GUID).getBytes(StandardCharsets.US_ASCII));
        String response = "HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Accept: " + base64(digest) + "\r\n\r\n";
        socket.getOutputStream().write(response.getBytes(StandardCharsets.US_ASCII));
        socket.getOutputStream().flush();
    }

    private static String base64(byte[] bytes) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < bytes.length; i += 3) {
            int a = bytes[i] & 255;
            int b = i + 1 < bytes.length ? bytes[i + 1] & 255 : 0;
            int c = i + 2 < bytes.length ? bytes[i + 2] & 255 : 0;
            text.append(BASE64.charAt(a >>> 2));
            text.append(BASE64.charAt(((a & 3) << 4) | (b >>> 4)));
            text.append(i + 1 < bytes.length ? BASE64.charAt(((b & 15) << 2) | (c >>> 6)) : '=');
            text.append(i + 2 < bytes.length ? BASE64.charAt(c & 63) : '=');
        }
        return text.toString();
    }
}
