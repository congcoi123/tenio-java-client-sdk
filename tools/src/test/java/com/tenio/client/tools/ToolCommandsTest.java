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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.tenio.client.TenioClient;
import com.tenio.client.data.DataMap;
import com.tenio.client.util.DebugText;
import org.junit.Test;

public class ToolCommandsTest {
  @Test
  public void typedFieldsPreserveCommandWidthsAndQuotedStrings() {
    DataMap map =
        ToolCommands.fields(
            ToolCommands.words(
                "op:short=42 text:string=\"Hello SDK\" active:boolean=true payload:hex=00ff"),
            0);
    assertTrue(map.get("op") instanceof Short);
    assertEquals(42, map.getShort("op"));
    assertEquals("Hello SDK", map.getString("text"));
    assertTrue(map.getBoolean("active"));
    assertArrayEquals(new byte[] {0, (byte) 255}, (byte[]) map.get("payload"));
  }

  @Test
  public void localActionsDoNotCreateNetworkConnections() throws Exception {
    TenioClient client = new TenioClient();
    try {
      ToolCommands commands = new ToolCommands(client);
      assertEquals("clear", commands.execute("clear"));
      assertEquals("quit", commands.execute("quit"));
      assertTrue(commands.execute("help").contains("command <short-code>"));
      assertTrue(commands.execute("stats").contains("received"));
      assertFalse(client.isConnected());
    } finally {
      client.close();
    }
  }

  @Test
  public void debugOutputDoesNotExposeCredentialFields() {
    String output =
        DebugText.format(
            new DataMap().putString("resume-token", "private-value").putString("name", "visible"));
    assertFalse(output.contains("private-value"));
    assertTrue(output.contains("visible"));
  }

  @Test(expected = IllegalArgumentException.class)
  public void invalidBooleanIsRejected() {
    ToolCommands.fields(ToolCommands.words("active:boolean=yes"), 0);
  }

  @Test(expected = IllegalArgumentException.class)
  public void unterminatedQuoteIsRejected() {
    ToolCommands.words("text:string=\"unfinished");
  }
}
