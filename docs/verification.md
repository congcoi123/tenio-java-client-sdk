# Verification

The SDK now reuses the supplied TenIO Common 1.0.0 data sources through the Java 7 port documented
in [Common data reuse](common-data-port.md). Core and example-server compatibility remains 1.1.0.

## Completed checks

| Check | Result |
| --- | --- |
| SDK reactor: `mvn clean install`, Java 17 | Passed: 39 SDK tests and 5 tool tests, no failures/errors/skips |
| Same 44 JUnit tests on actual Java 7 | Passed |
| Same tests using packaged SDK/tool JARs on Java 7, without an external MessagePack JAR | Passed |
| Strict JavaDocs, source JARs, shaded SDK and tools assembly | Passed |
| Native Common-derived Zero/MessagePack containers and readonly snapshots | Passed |
| Bounds for cycles, deep MessagePack trees, oversized declared collections and output | Passed |
| Zero/MessagePack round trips against the supplied Common serializers | Passed |
| Real Core 1.1.0 example-14 server with Java 7 SDK subprocesses | TCP/Zero, TCP/MessagePack, WS/Zero and WS/MessagePack passed |
| Packaged artifacts | All production classes are Java 7 version 51; MessagePack is relocated; license included |

The real-server runs used the supplied Common data sources compiled under Java 21 on the server,
and the standalone shaded Java 7 SDK on the client. The walkthrough exercises rooms, channel chat,
command limits, room discovery, state revisions/conflicts, delivery modes, HTTP, scheduler samples,
rotating-token recovery and TCP-associated UDP registration/re-registration. WebSocket cases also
send a request larger than 64 KiB.

## Reproduce

1. Build/install Core 1.1.0 and the updated examples with Java 21.
2. In the SDK repository, use Java 17 and run `mvn clean install`.
3. Run `python3 scripts/test-java7.py /path/to/java7/bin/java` for the same unit tests on Java 7.
4. With Java 21 and the server artifacts installed, run
   `mvn -f compatibility-tests/pom.xml test -Dsdk.test.java=/path/to/java7/bin/java`.

The compatibility module itself was not rerun through Maven in this environment; its serializer
checks and all four real-server scenarios were run directly. No Common/Core test-suite pass is
claimed by the SDK build. There are no tests added to the examples repository.

## Scope

The native Swing window was not visually retested for this data-layer change. Existing TLS/WSS,
keepalive, HTTP and lifecycle unit tests passed. The real server matrix uses local plain TCP and
WebSocket. Production load, hostile-traffic throughput and packet-loss performance were not
benchmarked. Server delivery modes do not provide end-to-end acknowledgements.
