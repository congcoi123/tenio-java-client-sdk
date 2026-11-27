#!/usr/bin/env python3
"""Run the built SDK/tool unit tests directly on a selected Java 7 runtime."""
import os
from pathlib import Path
import subprocess
import sys

if len(sys.argv) != 2:
    raise SystemExit("Usage: python3 scripts/test-java7.py /path/to/java7/bin/java")
root = Path(__file__).resolve().parent.parent
java = Path(sys.argv[1]).resolve()
repository = Path(os.environ.get("TENIO_MAVEN_REPOSITORY", str(Path.home() / ".m2/repository")))
paths = [root / "sdk/target/classes", root / "sdk/target/test-classes",
         root / "tools/target/classes", root / "tools/target/test-classes",
         repository / "junit/junit/4.13.2/junit-4.13.2.jar",
         repository / "org/msgpack/msgpack-core/0.8.24/msgpack-core-0.8.24.jar",
         repository / "org/hamcrest/hamcrest-core/1.3/hamcrest-core-1.3.jar"]
for path in [java] + paths:
    if not path.exists():
        raise SystemExit("Missing " + str(path) + "; run mvn clean install first.")
tests = ["com.tenio.client." + name for name in
         ["CodecTest", "CommonReuseTest", "ClientTest", "WebSocketTest", "TlsTest", "KeepAliveTest", "HttpClientTest"]]
tests.append("com.tenio.client.tools.ToolCommandsTest")
raise SystemExit(subprocess.call([str(java), "-cp", os.pathsep.join(map(str, paths)),
                                 "org.junit.runner.JUnitCore"] + tests, cwd=str(root)))
