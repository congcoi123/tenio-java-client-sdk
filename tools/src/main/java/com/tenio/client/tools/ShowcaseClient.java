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

package com.tenio.client.tools;

import com.tenio.client.ClientEvent;
import com.tenio.client.ClientListener;
import com.tenio.client.ClientOptions;
import com.tenio.client.KeepAlivePayload;
import com.tenio.client.TenioClient;
import com.tenio.client.codec.WireFormat;
import com.tenio.client.data.DataMap;
import com.tenio.client.http.HttpClient;
import com.tenio.client.state.RecoveryState;
import com.tenio.client.state.ReplicatedStateView;
import java.io.Closeable;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Finite Java 7 client exercising example 14 through the public SDK API, without annotations.
 */
public final class ShowcaseClient {

    /**
     * Index of the address argument.
     */
    private static final int ADDRESS_ARGUMENT_INDEX = 0;
    /**
     * Index of the http argument.
     */
    private static final int HTTP_ARGUMENT_INDEX = 1;
    /**
     * Index of the format argument.
     */
    private static final int FORMAT_ARGUMENT_INDEX = 2;
    /**
     * Optional reliable endpoint for the recovery phase.
     */
    private static final int RECOVERY_ARGUMENT_INDEX = 3;
    /**
     * Example 14 operation code for echo.
     */
    private static final short COMMAND_ECHO = 1;
    /**
     * Example 14 operation code for create room.
     */
    private static final short COMMAND_CREATE_ROOM = 2;
    /**
     * Example 14 operation code for join room.
     */
    private static final short COMMAND_JOIN_ROOM = 3;
    /**
     * Example 14 operation code for room chat.
     */
    private static final short COMMAND_ROOM_CHAT = 4;
    /**
     * Example 14 operation code for ready.
     */
    private static final short COMMAND_READY = 5;
    /**
     * Example 14 operation code for list rooms.
     */
    private static final short COMMAND_LIST_ROOMS = 6;
    /**
     * Example 14 operation code for state.
     */
    private static final short COMMAND_STATE = 7;
    /**
     * Example 14 operation code for delivery.
     */
    private static final short COMMAND_DELIVERY = 8;
    /**
     * Example 14 operation code for leave room.
     */
    private static final short COMMAND_LEAVE_ROOM = 9;
    /**
     * Example 14 operation code for channel chat.
     */
    private static final short COMMAND_CHANNEL_CHAT = 10;
    /**
     * Example 14 operation code for limits.
     */
    private static final short COMMAND_LIMITS = 11;
    /**
     * Example 14 operation code for keepalive.
     */
    private static final short COMMAND_KEEPALIVE = 12;
    /**
     * Unregistered Example 14 operation used to verify rejection.
     */
    private static final short INVALID_COMMAND_CODE = 999;
    /**
     * Number of requests used by the Example 14 rate-limit probe.
     */
    private static final int RATE_LIMIT_PROBE_REQUESTS = 12;
    /**
     * Minimum public room count expected in the showcase fixture.
     */
    private static final int MIN_EXPECTED_PUBLIC_ROOMS = 2;
    /**
     * Payload length forcing a fragmented WebSocket message in the showcase.
     */
    private static final int FRAGMENTED_WS_PAYLOAD_BYTES = 70000;
    /**
     * Scheduled tick timeout, in seconds.
     */
    private static final int SCHEDULED_TICK_TIMEOUT_SECONDS = 5;
    /**
     * Scheduled tick retry, in milliseconds.
     */
    private static final int SCHEDULED_TICK_RETRY_MILLIS = 50;
    /**
     * Connect timeout, in seconds.
     */
    private static final int CONNECT_TIMEOUT_SECONDS = 8;
    /**
     * Response timeout, in seconds.
     */
    private static final int RESPONSE_TIMEOUT_SECONDS = 8;
    /**
     * Event poll interval, in milliseconds.
     */
    private static final int EVENT_POLL_INTERVAL_MILLIS = 2;
    /**
     * Stream heartbeat interval, in milliseconds.
     */
    private static final int STREAM_HEARTBEAT_INTERVAL_MILLIS = 5000;
    /**
     * Udp keepalive interval, in milliseconds.
     */
    private static final int UDP_KEEPALIVE_INTERVAL_MILLIS = 10000;

    private ShowcaseClient() {
    }

    /**
     * Starts the documented console, desktop or finite showcase entry point. Network event listeners
     * are registered explicitly and no annotation scanning is performed.
     *
     * @param args command-line arguments described in the README; use an empty array for defaults
     * @throws Exception if command arguments, protocol checks or the walkthrough fail
     */
    public static void main(String[] args) throws Exception {
        String address = args.length > ADDRESS_ARGUMENT_INDEX ? args[ADDRESS_ARGUMENT_INDEX]
                : ToolDefaults.SERVER_ADDRESS;
        String http = args.length > HTTP_ARGUMENT_INDEX ? args[HTTP_ARGUMENT_INDEX] : ToolDefaults.HTTP_ADDRESS;
        WireFormat format =
                args.length > FORMAT_ARGUMENT_INDEX && "msgpack".equals(args[FORMAT_ARGUMENT_INDEX])
                        ? WireFormat.MESSAGE_PACK
                        : WireFormat.ZERO;
        String recoveryAddress = args.length > RECOVERY_ARGUMENT_INDEX ? args[RECOVERY_ARGUMENT_INDEX] : address;
        run(address, http, format, true, recoveryAddress);
        System.out.println(
                "PASS: "
                        + format
                        + " "
                        + URI.create(address).getScheme()
                        + " -> " + URI.create(recoveryAddress).getScheme()
                        + " SDK showcase (no credentials printed)"
        );
    }

    /**
     * Runs the finite example-14 walkthrough using public SDK methods and manually registered
     * listeners. It checks rooms, chat, limits, state revisions, delivery, recovery, HTTP and
     * Datagram association alongside either reliable listener, and fresh registration after recovery.
     *
     * @param address endpoint URI using tcp, tls, ws or wss; credentials in the URI are rejected
     * @param http    complete HTTP ping endpoint for the example-14 server
     * @param format  wire serialization format used for this message
     * @param udp     whether to require and exercise UDP on the primary reliable connection
     * @throws Exception if command arguments, protocol checks or the walkthrough fail
     */
    public static void run(String address, String http, WireFormat format, boolean udp) throws Exception {
        run(address, http, format, udp, address);
    }

    /**
     * Runs the showcase with recovery through the supplied reliable endpoint. The old UDP
     * association must disappear, and a fresh authenticated association must work on recovery.
     *
     * @param address initial reliable endpoint URI
     * @param http HTTP ping endpoint for the example server
     * @param format wire serialization format
     * @param udp whether to require a Datagram companion
     * @param recoveryAddress reliable endpoint for the recovered connection
     * @throws Exception if the walkthrough fails
     */
    public static void run(String address, String http, WireFormat format, boolean udp,
                           String recoveryAddress) throws Exception {
        boolean webSocket = URI.create(address).getScheme().startsWith("ws");
        String name = "sdk-" + Long.toHexString(System.nanoTime());
        Peer first = new Peer(address, format), second = new Peer(address, format);
        try {
            DataMap welcome = first.login(name);
            second.login(name + "-peer");
            RecoveryState recovery = new RecoveryState(name, welcome.getString("resume-token"));
            String previousToken = welcome.getString("resume-token");
            first.command(COMMAND_CREATE_ROOM, new DataMap().putString("name", name + " room"));
            long room = first.await("created").getLong("room");
            first.command(COMMAND_JOIN_ROOM, new DataMap().putLong("room", room));
            require(first.await("joined").getLong("room") == room, "Room join failed");
            second.command(COMMAND_JOIN_ROOM, new DataMap().putLong("room", room));
            second.await("joined");
            first.command(COMMAND_ROOM_CHAT, new DataMap().putString("text", "Room chat"));
            require("Room chat".equals(first.await("chat").getString("text")), "Room chat failed");
            second.await("chat");
            first.command(COMMAND_CHANNEL_CHAT, new DataMap().putString("text", "Channel chat"));
            first.await("channel");
            second.await("channel");
            for (int i = 0; i < RATE_LIMIT_PROBE_REQUESTS; i++) {
                first.command(COMMAND_ROOM_CHAT, new DataMap().putString("text", "Rate probe"));
            }
            first.command(COMMAND_LIMITS, new DataMap());
            DataMap limits = first.await("limits");
            require(limits.getLong("rejected") > 0, "Rate limit did not reject the burst");
            first.command(COMMAND_LIST_ROOMS, new DataMap());
            DataMap rooms = first.await("rooms");
            require(rooms.getInteger("total") >= MIN_EXPECTED_PUBLIC_ROOMS, "Public directory missing room");
            long revision = welcome.getLong("revision");
            first.command(COMMAND_READY, new DataMap().putBoolean("ready", true).putLong("revision", revision));
            DataMap ready = first.await("ready");
            require(ready.getBoolean("ready") && ready.getBoolean("changed"), "State delta missing");
            ReplicatedStateView view = new ReplicatedStateView();
            view.applySnapshot(revision, new DataMap().putBoolean("ready", false));
            require(view.applyDelta(
                            ready.getLong("revision"),
                            new DataMap().putBoolean("ready", true),
                            new String[0],
                            false)
                            == ReplicatedStateView.Result.APPLIED,
                    "Client state mirror failed"
            );
            first.command(COMMAND_READY, new DataMap().putBoolean("ready", false).putLong("revision", revision));
            require(first.await("conflict").getBoolean("ready"), "Revision conflict corrupted state");
            first.command(COMMAND_DELIVERY, new DataMap());
            first.await("important");
            first.await("position");
            first.await("effect");
            first.command(COMMAND_ECHO, new DataMap().putString("text", "TCP/WS echo"));
            require("TCP/WS echo".equals(first.await("echo").getString("text")), "Stream echo failed");
            if (webSocket) {
                first.command(COMMAND_ECHO, new DataMap().putString("text", "Fragmented WS echo")
                        .putByteArray("padding", new byte[FRAGMENTED_WS_PAYLOAD_BYTES]));
                require("Fragmented WS echo".equals(first.await("echo").getString("text")),
                        "Fragmented WebSocket request failed");
            }
            if (udp) {
                first.openUdp(welcome, name);
            }
            if (http != null && http.length() > 0) {
                HttpClient.Response response = HttpClient.request("GET", URI.create(http), null, null,
                        ToolDefaults.HTTP_TIMEOUT_MILLIS, ToolDefaults.MAX_HTTP_RESPONSE_BYTES);
                require(
                        response.getStatus() == HttpURLConnection.HTTP_OK
                                && response.getBodyAsUtf8().contains("PING PONG"),
                        "HTTP endpoint failed"
                );
            }
            first.command(INVALID_COMMAND_CODE, new DataMap());
            first.client.send(new DataMap().putString("op", "wrong type"));
            first.command(COMMAND_STATE, new DataMap());
            require(first.await("state").getBoolean("ready"), "Invalid command affected state");
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(SCHEDULED_TICK_TIMEOUT_SECONDS);
            long tick = 0;
            while (tick == 0 && System.nanoTime() < end) {
                first.command(COMMAND_ECHO, new DataMap().putString("text", "Scheduled tick"));
                tick = first.await("echo").getLong("tick");
                if (tick == 0) {
                    Thread.sleep(SCHEDULED_TICK_RETRY_MILLIS);
                }
            }
            require(tick > 0, "Scheduled job did not run");
            long previousUdpId = first.client.getUdpId();
            first.client.disconnect();
            first.awaitDisconnected();
            require(first.client.getUdpId() == 0, "Disconnected connection retained its UDP association");
            first.connect(recoveryAddress);
            require(first.client.getUdpId() == 0, "Replacement inherited the old UDP association");
            first.client.send(recovery.createRequest(
                    new RecoveryState.Protocol() {
                        public DataMap createRequest(String identity, String token, long acknowledged) {
                            return new DataMap()
                                    .putString("identity", identity)
                                    .putString("resume-token", token)
                                    .putLong("sequence", acknowledged);
                        }
                    })
            );
            DataMap resumed = first.await("resumed");
            first.beginHeartbeat();
            require(
                    !previousToken.equals(resumed.getString("resume-token")),
                    "Recovery token was not rotated"
            );
            recovery.rotate(resumed.getString("resume-token"), resumed.getLong("sequence"));
            DataMap snapshot = resumed.getMap("snapshot");
            require(
                    snapshot.getBoolean("ready") && snapshot.getLong("room") == room,
                    "Snapshot recovery lost state"
            );
            first.command(COMMAND_STATE, new DataMap());
            require(
                    first.await("state").getLong("revision") == view.getRevision(),
                    "Commands did not resume"
            );
            if (udp) {
                require(!welcome.getString("udp-token").equals(resumed.getString("udp-token")),
                        "Datagram authentication token was not rotated");
                first.openUdp(resumed, name);
                require(first.client.getUdpId() != previousUdpId, "UDP socket generation was reused");
            }
            second.command(COMMAND_LEAVE_ROOM, new DataMap());
            second.await("left");
            first.command(COMMAND_LEAVE_ROOM, new DataMap());
            first.await("left");
            require(
                    first.client.getStatistics().getSentPackets() > 0
                            && first.client.getStatistics().getReceivedPackets() > 0,
                    "Statistics not updated"
            );
        } finally {
            first.close();
            second.close();
        }
    }

    private static void require(boolean value, String why) {
        if (!value) {
            throw new IllegalStateException(why);
        }
    }

    /**
     * One showcase participant, retaining decoded events for bounded protocol assertions.
     */
    private static final class Peer implements Closeable {

        final TenioClient client;
        String address;
        final WireFormat format;
        final List<ClientEvent> inbox;
        final List<Throwable> errors;
        boolean connected;

        Peer(String address, WireFormat format) {
            this.client = new TenioClient();
            this.inbox = new ArrayList<>();
            this.errors = new ArrayList<>();
            this.address = address;
            this.format = format;
            client.addEventListener(
                    ClientEvent.Type.CONNECTED,
                    new ClientListener() {
                        public void onEvent(ClientEvent e) {
                            connected = true;
                        }
                    }
            );
            client.addEventListener(
                    ClientEvent.Type.MESSAGE,
                    new ClientListener() {
                        public void onEvent(ClientEvent e) {
                            inbox.add(e);
                        }
                    }
            );
            client.addEventListener(
                    ClientEvent.Type.ERROR,
                    new ClientListener() {
                        public void onEvent(ClientEvent e) {
                            errors.add(e.getError());
                        }
                    }
            );
            client.addEventListener(
                    ClientEvent.Type.CONNECT_FAILED,
                    new ClientListener() {
                        public void onEvent(ClientEvent e) {
                            errors.add(e.getError());
                        }
                    }
            );
        }

        void connect() throws Exception {
            connect(address);
        }

        void connect(String endpoint) throws Exception {
            address = endpoint;
            connected = false;
            client.connect(ClientOptions.Builder.newInstance(address).setWireFormat(format).build());
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(CONNECT_TIMEOUT_SECONDS);
            while (!connected && System.nanoTime() < end) {
                pump();
                Thread.sleep(EVENT_POLL_INTERVAL_MILLIS);
            }
            require(connected, "Connection timed out");
        }

        DataMap login(String name) throws Exception {
            connect();
            require(client.send(new DataMap().putString("name", name)), "Login queue full");
            DataMap welcome = await("welcome");
            beginHeartbeat();
            return welcome;
        }

        void beginHeartbeat() {
            client.startHeartbeat(
                    STREAM_HEARTBEAT_INTERVAL_MILLIS,
                    new KeepAlivePayload() {
                        public Object create() {
                            return new DataMap().putShort("op", COMMAND_KEEPALIVE);
                        }
                    }
            );
        }

        void command(int code, DataMap data) throws IOException {
            require(client.sendCommand((short) code, data), "Command queue full");
        }

        void pump() {
            client.pollEvents(ToolDefaults.EVENT_POLL_BATCH_SIZE);
            if (!errors.isEmpty()) {
                throw new IllegalStateException("SDK network/listener failure", errors.get(0));
            }
        }

        DataMap await(String kind) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(RESPONSE_TIMEOUT_SECONDS);
            while (System.nanoTime() < end) {
                pump();
                for (Iterator<ClientEvent> i = inbox.iterator(); i.hasNext(); ) {
                    ClientEvent e = i.next();
                    if (e.getConnectionId() != client.getConnectionId()
                            || (e.getTransport() == ClientEvent.Transport.UDP
                            && e.getUdpId() != client.getUdpId())) {
                        i.remove();
                        continue;
                    }
                    DataMap map = e.getMessage().getMap();
                    if (kind.equals(map.get("kind"))) {
                        i.remove();
                        if ("udp-echo".equals(kind)) {
                            require(e.getTransport() == ClientEvent.Transport.UDP, "Reply did not use UDP");
                        }
                        return map;
                    }
                }
                Thread.sleep(EVENT_POLL_INTERVAL_MILLIS);
            }
            throw new IOException("No server response: " + kind);
        }

        void openUdp(DataMap welcome, String identity) throws Exception {
            int port = welcome.getInteger("udp-port");
            require(port > 0, "Current reliable listener did not offer a UDP companion");
            client.openUdp(URI.create(address).getHost(), port);
            boolean rejected = false;
            try {
                client.sendUdp(new DataMap().putShort("op", COMMAND_ECHO));
            } catch (IllegalStateException expected) {
                rejected = true;
            }
            require(rejected, "Datagram send was not rejected before authenticated registration");
            long registrationConnection = client.getConnectionId();
            long registrationSocket = client.getUdpId();
            require(client.sendUdpRegistration(new DataMap()
                    .putString("identity", identity)
                    .putString("udp-token", welcome.getString("udp-token"))), "UDP registration queue full");
            client.setUdpRoutingId(registrationConnection, registrationSocket,
                    await("udp-ready").getInteger("routing"));
            client.startUdpKeepAlive(
                    UDP_KEEPALIVE_INTERVAL_MILLIS,
                    new KeepAlivePayload() {
                        public Object create() {
                            return new DataMap().putShort("op", COMMAND_KEEPALIVE).putBoolean("udp", true);
                        }
                    });
            require(client.sendUdp(new DataMap()
                            .putShort("op", COMMAND_ECHO)
                            .putString("text", "UDP echo")
                            .putBoolean("udp", true)),
                    "UDP queue full");
            require("UDP echo".equals(await("udp-echo").getString("text")), "UDP echo failed");
        }

        void awaitDisconnected() throws Exception {
            client.pollEvents(ToolDefaults.EVENT_POLL_BATCH_SIZE);
            inbox.clear();
            errors.clear();
        }

        public void close() {
            client.close();
        }
    }
}
