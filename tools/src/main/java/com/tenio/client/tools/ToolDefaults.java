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

/**
 * Shared connection defaults and resource bounds for the SDK's debugging tools.
 */
final class ToolDefaults {

    /**
     * Default local Example 14 reliable endpoint.
     */
    static final String SERVER_ADDRESS = "tcp://localhost:8032";
    /**
     * Default local Example 14 HTTP health endpoint.
     */
    static final String HTTP_ADDRESS = "http://localhost:9999/ping";
    /**
     * Http timeout, in milliseconds.
     */
    static final int HTTP_TIMEOUT_MILLIS = 5000;
    /**
     * Max http response, in bytes.
     */
    static final int MAX_HTTP_RESPONSE_BYTES = 64 * 1024;
    /**
     * Maximum number of events dispatched by one tools polling iteration.
     */
    static final int EVENT_POLL_BATCH_SIZE = 100;

    private ToolDefaults() {
    }
}
