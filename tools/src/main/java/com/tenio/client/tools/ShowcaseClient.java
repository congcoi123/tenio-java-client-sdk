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
import java.net.URI;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Finite Java 7 client exercising example 14 through the public SDK API, without annotations.
 */
public final class ShowcaseClient {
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
        String address = args.length > 0 ? args[0] : "tcp://localhost:8032";
        String http = args.length > 1 ? args[1] : "http://localhost:9999/ping";
        WireFormat format =
                args.length > 2 && "msgpack".equals(args[2]) ? WireFormat.MESSAGE_PACK : WireFormat.ZERO;
        run(address, http, format, true);
        System.out.println(
                "PASS: "
                        + format
                        + " "
                        + URI.create(address).getScheme()
                        + " SDK showcase (no credentials printed)");
    }

    /**
     * Runs the finite example-14 walkthrough using public SDK methods and manually registered
     * listeners. It checks rooms, chat, limits, state revisions, delivery, recovery, HTTP and
     * TCP-associated UDP.
     *
     * @param address endpoint URI using tcp, tls, ws or wss; credentials in the URI are rejected
     * @param http    complete HTTP ping endpoint for the example-14 server
     * @param format  wire serialization format used for this message
     * @param udp     whether to exercise UDP for a TCP main connection
     * @throws Exception if command arguments, protocol checks or the walkthrough fail
     */
    public static void run(String address, String http, WireFormat format, boolean udp)
            throws Exception {
        udp = udp && !URI.create(address).getScheme().startsWith("ws");
        String name = "sdk-" + Long.toHexString(System.nanoTime());
        Peer first = new Peer(address, format), second = new Peer(address, format);
        try {
            DataMap welcome = first.login(name);
            DataMap other = second.login(name + "-peer");
            RecoveryState recovery = new RecoveryState(name, welcome.getString("resume-token"));
            String previousToken = welcome.getString("resume-token");
            first.command(2, new DataMap().putString("name", name + " room"));
            long room = first.await("created").getLong("room");
            first.command(3, new DataMap().putLong("room", room));
            require(first.await("joined").getLong("room") == room, "Room join failed");
            second.command(3, new DataMap().putLong("room", room));
            second.await("joined");
            first.command(4, new DataMap().putString("text", "Room chat"));
            require("Room chat".equals(first.await("chat").getString("text")), "Room chat failed");
            second.await("chat");
            first.command(10, new DataMap().putString("text", "Channel chat"));
            first.await("channel");
            second.await("channel");
            for (int i = 0; i < 12; i++) {
                first.command(4, new DataMap().putString("text", "Rate probe"));
            }
            first.command(11, new DataMap());
            DataMap limits = first.await("limits");
            require(limits.getLong("rejected") > 0, "Rate limit did not reject the burst");
            first.command(6, new DataMap());
            DataMap rooms = first.await("rooms");
            require(rooms.getInteger("total") >= 2, "Public directory missing room");
            long revision = welcome.getLong("revision");
            first.command(5, new DataMap().putBoolean("ready", true).putLong("revision", revision));
            DataMap ready = first.await("ready");
            require(ready.getBoolean("ready") && ready.getBoolean("changed"), "State delta missing");
            ReplicatedStateView view = new ReplicatedStateView();
            view.applySnapshot(revision, new DataMap().putBoolean("ready", false));
            require(
                    view.applyDelta(
                            ready.getLong("revision"),
                            new DataMap().putBoolean("ready", true),
                            new String[0],
                            false)
                            == ReplicatedStateView.Result.APPLIED,
                    "Client state mirror failed");
            first.command(5, new DataMap().putBoolean("ready", false).putLong("revision", revision));
            require(first.await("conflict").getBoolean("ready"), "Revision conflict corrupted state");
            first.command(8, new DataMap());
            first.await("important");
            first.await("position");
            first.await("effect");
            first.command(1, new DataMap().putString("text", "TCP/WS echo"));
            require("TCP/WS echo".equals(first.await("echo").getString("text")), "Stream echo failed");
            if (URI.create(address).getScheme().startsWith("ws")) {
                first.command(1, new DataMap().putString("text", "Fragmented WS echo")
                        .putByteArray("padding", new byte[70000]));
                require("Fragmented WS echo".equals(first.await("echo").getString("text")),
                        "Fragmented WebSocket request failed");
            }
            if (udp) {
                first.openUdp(welcome, name);
            }
            if (http != null && http.length() > 0) {
                HttpClient.Response response =
                        HttpClient.request("GET", URI.create(http), null, null, 5000, 65536);
                require(
                        response.getStatus() == 200 && response.getBodyAsUtf8().contains("PING PONG"),
                        "HTTP endpoint failed");
            }
            first.command((short) 999, new DataMap());
            first.client.send(new DataMap().putString("op", "wrong type"));
            first.command(7, new DataMap());
            require(first.await("state").getBoolean("ready"), "Invalid command affected state");
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            long tick = 0;
            while (tick == 0 && System.nanoTime() < end) {
                first.command(1, new DataMap().putString("text", "Scheduled tick"));
                tick = first.await("echo").getLong("tick");
                if (tick == 0) {
                    Thread.sleep(50);
                }
            }
            require(tick > 0, "Scheduled job did not run");
            first.client.disconnect();
            first.awaitDisconnected();
            first.connect();
            first.client.send(
                    recovery.createRequest(
                            new RecoveryState.Protocol() {
                                public DataMap createRequest(String identity, String token, long acknowledged) {
                                    return new DataMap()
                                            .putString("identity", identity)
                                            .putString("resume-token", token)
                                            .putLong("sequence", acknowledged);
                                }
                            }));
            DataMap resumed = first.await("resumed");
            first.beginHeartbeat();
            require(
                    !previousToken.equals(resumed.getString("resume-token")),
                    "Recovery token was not rotated");
            recovery.rotate(resumed.getString("resume-token"), resumed.getLong("sequence"));
            DataMap snapshot = resumed.getMap("snapshot");
            require(
                    snapshot.getBoolean("ready") && snapshot.getLong("room") == room,
                    "Snapshot recovery lost state");
            first.command(7, new DataMap());
            require(
                    first.await("state").getLong("revision") == view.getRevision(),
                    "Commands did not resume");
            if (udp) {
                first.openUdp(resumed, name);
            }
            second.command(9, new DataMap());
            second.await("left");
            first.command(9, new DataMap());
            first.await("left");
            require(
                    first.client.getStatistics().getSentPackets() > 0
                            && first.client.getStatistics().getReceivedPackets() > 0,
                    "Statistics not updated");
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

    private static final class Peer implements Closeable {
        final TenioClient client = new TenioClient();
        final String address;
        final WireFormat format;
        final List<ClientEvent> inbox = new ArrayList<ClientEvent>();
        final List<Throwable> errors = new ArrayList<Throwable>();
        boolean connected;

        Peer(String address, WireFormat format) {
            this.address = address;
            this.format = format;
            client.addEventListener(
                    ClientEvent.Type.CONNECTED,
                    new ClientListener() {
                        public void onEvent(ClientEvent e) {
                            connected = true;
                        }
                    });
            client.addEventListener(
                    ClientEvent.Type.MESSAGE,
                    new ClientListener() {
                        public void onEvent(ClientEvent e) {
                            inbox.add(e);
                        }
                    });
            client.addEventListener(
                    ClientEvent.Type.ERROR,
                    new ClientListener() {
                        public void onEvent(ClientEvent e) {
                            errors.add(e.getError());
                        }
                    });
            client.addEventListener(
                    ClientEvent.Type.CONNECT_FAILED,
                    new ClientListener() {
                        public void onEvent(ClientEvent e) {
                            errors.add(e.getError());
                        }
                    });
        }

        void connect() throws Exception {
            connected = false;
            client.connect(ClientOptions.Builder.newInstance(address).setWireFormat(format).build());
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (!connected && System.nanoTime() < end) {
                pump();
                Thread.sleep(2);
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
                    5000,
                    new KeepAlivePayload() {
                        public Object create() {
                            return new DataMap().putShort("op", (short) 12);
                        }
                    });
        }

        void command(int code, DataMap data) throws IOException {
            require(client.sendCommand((short) code, data), "Command queue full");
        }

        void pump() {
            client.pollEvents(100);
            if (!errors.isEmpty()) {
                throw new IllegalStateException("SDK network/listener failure", errors.get(0));
            }
        }

        DataMap await(String kind) throws Exception {
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            while (System.nanoTime() < end) {
                pump();
                for (Iterator<ClientEvent> i = inbox.iterator(); i.hasNext(); ) {
                    ClientEvent e = i.next();
                    DataMap map = e.getMessage().getMap();
                    if (kind.equals(map.get("kind"))) {
                        i.remove();
                        if ("udp-echo".equals(kind)) {
                            require(e.getTransport() == ClientEvent.Transport.UDP, "Reply did not use UDP");
                        }
                        return map;
                    }
                }
                Thread.sleep(2);
            }
            throw new IOException("No server response: " + kind);
        }

        void openUdp(DataMap welcome, String identity) throws Exception {
            client.openUdp(URI.create(address).getHost(), welcome.getInteger("udp-port"));
            client.sendUdpRegistration(
                    new DataMap()
                            .putString("identity", identity)
                            .putString("udp-token", welcome.getString("udp-token")));
            client.setUdpConvey(await("udp-ready").getInteger("convey"));
            client.startUdpKeepAlive(
                    10000,
                    new KeepAlivePayload() {
                        public Object create() {
                            return new DataMap().putShort("op", (short) 12).putBoolean("udp", true);
                        }
                    });
            require(
                    client.sendUdp(
                            new DataMap()
                                    .putShort("op", (short) 1)
                                    .putString("text", "UDP echo")
                                    .putBoolean("udp", true)),
                    "UDP queue full");
            require("UDP echo".equals(await("udp-echo").getString("text")), "UDP echo failed");
        }

        void awaitDisconnected() throws Exception {
            client.pollEvents(100);
            inbox.clear();
            errors.clear();
        }

        public void close() {
            client.close();
        }
    }
}
