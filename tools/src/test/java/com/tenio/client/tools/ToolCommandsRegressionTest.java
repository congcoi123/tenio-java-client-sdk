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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.tenio.client.TenioClient;
import com.tenio.client.data.DataMap;
import org.junit.Test;

/**
 * Regression coverage for the portable command interpreter.
 *
 * @since 1.0.1
 */
public class ToolCommandsRegressionTest {

    /**
     * Creates an independent JUnit command fixture.
     */
    public ToolCommandsRegressionTest() {
    }

    /**
     * Parses quoted strings, integer types and exact hexadecimal bytes without truncation.
     */
    @Test
    public void quotedTypedCommandFields() {
        DataMap fields = ToolCommands.fields(ToolCommands.words(
                "send phrase:string=\"hello world\" score:int=42 data:hex=00aF enabled:boolean=true"), 1);
        assertEquals("hello world", fields.getString("phrase"));
        assertEquals(42, fields.getInteger("score"));
        assertArrayEquals(new byte[]{0, (byte) 0xaf}, fields.getByteArray("data"));
        assertTrue(fields.getBoolean("enabled"));
    }

    /**
     * Rejects ambiguous duplicate fields and invalid hexadecimal characters.
     */
    @Test
    public void invalidTypedFieldsRejected() {
        expectInvalid("send value:int=1 value:int=2");
        expectInvalid("send value:hex=-f");
        expectInvalid("send value:hex=a");
        expectInvalid("send value:string=\"unclosed");
    }

    /**
     * A routing ID cannot be selected without a previously admitted registration request.
     *
     * @throws Exception if the command interpreter fails outside the expected validation error
     */
    @Test
    public void routingIdRequiresPendingRegistrationOwner() throws Exception {
        try (TenioClient client = new TenioClient()) {
            try {
                new ToolCommands(client).execute("udp-routing-id 17");
                fail("Selected a routing ID without a registration");
            } catch (IllegalArgumentException expected) {
                assertTrue(expected.getMessage().contains("Invalid arguments"));
            }
        }
    }

    private static void expectInvalid(String command) {
        try {
            ToolCommands.fields(ToolCommands.words(command), 1);
            fail("Accepted invalid typed fields");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage() != null);
        }
    }
}
