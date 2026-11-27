# Verification

The current SDK update targets TenIO Core 1.1.0 and TenIO Examples 1.1.0, including example 14.
No Core production changes are needed.

## Checks performed

| Check | Result |
| --- | --- |
| SDK and console/Swing production sources compiled with actual Java 7 | Passed; no runtime dependencies required |
| Current Core and all updated example production sources compiled with Java 21 | Passed |
| Production JavaDocs with full doclint and warnings as errors | Passed |
| Binary/source/JavaDoc artifacts | Rebuilt; all SDK/tool class files target Java 7 (version 51) |
| Real example-14 server with actual Java 7 SDK clients | TCP/Zero, TCP/MessagePack, WS/Zero and WS/MessagePack passed |
| Large WebSocket request in both wire formats | Passed through the real server; 70,000-byte padding forces continuation frames |
| Zero and MessagePack round trips through actual Core serializers | Passed |
| Packaged tools console launched and exited on Java 7 | Passed |
| Six WebSocket regression methods executed with standalone assertions on Java 7 | Passed: masks, lengths, continuation/FIN flags, frame/message boundaries, control handling and malformed input |

The WebSocket regression methods remain JUnit tests in the SDK repository. Their assertions were
also executed by a temporary standalone runner because Maven dependency resolution was blocked.
This does not represent a completed Maven test run. The real-server walkthroughs use the current
Core and examples classes and actual sockets, not mocked transports.

The walkthrough exercises login, rooms, room/channel chat, rate limiting, directory queries,
replicated-state revisions/conflicts, delivery modes, HTTP, scheduler sampling and rotating-token
recovery. TCP cases also exercise UDP registration and re-registration after recovery.

## Reproduce the full build

1. With Java 21, install Core 1.1.0 using `mvn clean install -Dgpg.skip=true`.
2. Merge example 14 into Examples 1.1.0 and run `mvn clean install` with Java 21.
3. With Java 17, run `mvn clean install` in the SDK repository.
4. Run unit tests on Java 7 with `python3 scripts/test-java7.py /path/to/java7/bin/java`.
5. With Java 21, run `mvn -f compatibility-tests/pom.xml test -Dsdk.test.java=/path/to/java7/bin/java`.

The compatibility module's server dependencies are 1.1.0; SDK/tool artifacts remain 1.0.0.
There are no SDK tests or test dependencies in the examples repository.

## Limits

Maven was attempted but could not resolve plugins through the environment's dependency proxy.
The full Maven/JUnit suite was not rerun, and no success count from an earlier package is carried
forward. Production compilation and the direct checks above were completed separately.

The Swing window was not visually retested in this update. The real showcase uses local plain
TCP and WebSocket; this update does not claim a deployed TLS/WSS environment. Queue congestion,
packet loss and performance under production load were not benchmarked. Server-side delivery
modes are not end-to-end acknowledgements.
