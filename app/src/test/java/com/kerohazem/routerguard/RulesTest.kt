package com.kerohazem.routerguard

import com.kerohazem.routerguard.adapters.TpLinkAdapter
import org.junit.Assert.*
import org.junit.Test
import org.junit.Assert.assertEquals

class RulesTest {
    @Test fun blocksWhenLimitReached() {
        val p = Policy("AA:BB:CC:DD:EE:FF", dailyLimitMin = 1, day = "20261127")
        assertEquals(Action.NONE, Rules.tick(p, 0, "20261127", true, 30))
        assertEquals(Action.BLOCK, Rules.tick(p, 0, "20261127", true, 30))
    }
    @Test fun sessionEndsThenBlocks() {
        val p = Policy("AA", day = "20261127", sessionEnd = 1000)
        assertEquals(Action.NONE, Rules.tick(p, 500, "20261127", true, 30))
        assertEquals(Action.BLOCK, Rules.tick(p, 1500, "20261127", true, 30))
        assertEquals(0L, p.sessionEnd)
    }
    @Test fun sessionUnblocksBlockedDevice() {
        val p = Policy("AA", day = "20261127", sessionEnd = 1000, blocked = true)
        assertEquals(Action.UNBLOCK, Rules.tick(p, 500, "20261127", false, 30))
    }
    @Test fun newDayLiftsLimitBlock() {
        val p = Policy("AA", dailyLimitMin = 5, usedSec = 400, day = "20261126", blocked = true)
        assertEquals(Action.UNBLOCK, Rules.tick(p, 0, "20261127", false, 30))
        assertEquals(0L, p.usedSec)
    }
    @Test fun autoUnblockAtTime() {
        val p = Policy("AA", day = "20261127", blocked = true, unblockAt = 1000)
        assertEquals(Action.NONE, Rules.tick(p, 500, "20261127", false, 30))
        assertEquals(Action.UNBLOCK, Rules.tick(p, 1500, "20261127", false, 30))
        assertEquals(0L, p.unblockAt)
        assertFalse(p.blocked)
    }
    @Test fun autoUnblockWaitsForSession() {
        val p = Policy("AA", day = "20261127", sessionEnd = 2000, blocked = false, unblockAt = 1000)
        assertEquals(Action.NONE, Rules.tick(p, 1500, "20261127", true, 30))
        assertEquals(1000L, p.unblockAt)
    }
    @Test fun limitsPausedOutsideWindow() {
        val p = Policy("AA", dailyLimitMin = 1, day = "20261127", usedSec = 100)
        assertEquals(Action.NONE, Rules.tick(p, 0, "20261127", true, 30, limitsActive = false))
        assertEquals(100L, p.usedSec)
    }
    @Test fun scheduleWindows() {
        assertTrue(Sched.activeAt(false, 0, 0, 0, 2, 0))
        assertTrue(Sched.activeAt(true, 8 * 60, 23 * 60, 127, 2, 9 * 60))
        assertFalse(Sched.activeAt(true, 8 * 60, 23 * 60, 127, 2, 23 * 60 + 5))
        assertTrue(Sched.activeAt(true, 22 * 60, 6 * 60, 127, 2, 1 * 60))
        assertTrue(Sched.activeAt(true, 22 * 60, 6 * 60, 1 shl 1, 3, 1 * 60)) // Tue 01:00 belongs to Monday window
        assertFalse(Sched.activeAt(true, 8 * 60, 23 * 60, 1, 2, 9 * 60)) // day not selected
    }
    @Test fun parsesTpLinkRows() {
        val html = """var DHCPDynList = new Array("phone", "AA-BB-CC-DD-EE-01", "192.168.0.101", "01:00:00", "pc", "AA-BB-CC-DD-EE-02", "192.168.0.102", "02:00:00", 0,0 );"""
        val c = TpLinkAdapter.parseDhcp(html)
        assertEquals(2, c.size)
        assertEquals("AA:BB:CC:DD:EE:01", c[0].mac)
        assertEquals("192.168.0.102", c[1].ip)
    }
    @Test fun macContextParser() {
        val c = Parse.macsWithContext("<td>192.168.1.5</td><td>aa:bb:cc:dd:ee:09</td>")
        assertEquals("192.168.1.5", c[0].ip)
    }
}

class ZteParseTest {
    @Test fun parsesAccessDevXml() {
        val xml = """<ajax_response_xml_root><IF_ERRORSTR>SUCC</IF_ERRORSTR><OBJ_ACCESSDEV_ID><Instance>
<ParaName>_InstID</ParaName><ParaValue>DEV.AD1</ParaValue><ParaName>Active</ParaName><ParaValue>1</ParaValue>
<ParaName>MACAddress</ParaName><ParaValue>aa:bb:cc:dd:ee:10</ParaValue><ParaName>IPAddress</ParaName><ParaValue>192.168.1.5</ParaValue>
<ParaName>HostName</ParaName><ParaValue>Galaxy</ParaValue></Instance></OBJ_ACCESSDEV_ID></ajax_response_xml_root>"""
        val c = com.kerohazem.routerguard.adapters.ZteAdapter.parseDevices(xml, "OBJ_ACCESSDEV_ID")
        assertEquals(1, c.size)
        assertEquals("AA:BB:CC:DD:EE:10", c[0].mac)
        assertEquals("Galaxy", c[0].name)
        assertTrue(c[0].online)
    }
}

class CleanTest {
    @Test fun redactsSecrets() {
        val t = Session.clean("<style>a{}</style><ParaName>KeyPassphrase</ParaName><ParaValue>hunter22</ParaValue> {\"sess_token\":\"abc\"}")
        assertFalse(t.contains("hunter22")); assertFalse(t.contains("abc")); assertFalse(t.contains("style"))
    }
}

class ZteWifiFeedTest {
    @Test fun parsesWifiFeed2() {
        val x = "<ajax_response_xml_root><OBJ_WLANAD_ID><Instance><ParaName>DeviceName</ParaName><ParaValue>Phone-1</ParaValue><ParaName>ADIPAddress</ParaName><ParaValue>192.168.1.2</ParaValue><ParaName>ADMACAddress</ParaName><ParaValue>aa:bb:cc:dd:ee:11</ParaValue></Instance></OBJ_WLANAD_ID></ajax_response_xml_root>"
        val l = com.kerohazem.routerguard.adapters.ZteAdapter.parseDevices(x, "OBJ_WLANAD_ID")
        assertEquals(1, l.size); assertEquals("192.168.1.2", l[0].ip); assertEquals("Phone-1", l[0].name)
    }
}

class ShrinkTest {
    @Test fun skipsBoilerplate404() {
        assertEquals("404", Session.shrink("/x", "<title>404 Not Found</title>"))
        assertTrue(Session.shrink("/?_type=menuView&_tag=a", "<script>x</script>BODY").startsWith("BODY"))
    }
}

class DN8245VTest {
    private fun serve(pages: Map<String, Pair<Int, String>>): Pair<java.net.ServerSocket, String> {
        val ss = java.net.ServerSocket(0)
        Thread {
            while (!ss.isClosed) {
                val s = try { ss.accept() } catch (_: Exception) { break }
                Thread {
                    try {
                        val input = s.getInputStream().bufferedReader()
                        val requestLine = input.readLine() ?: ""
                        val path = requestLine.split(" ").getOrNull(1) ?: "/"
                        while (true) { val h = input.readLine(); if (h.isNullOrEmpty()) break }
                        val (code, body) = pages[path] ?: (404 to "not found")
                        val bytes = body.toByteArray()
                        val out = s.getOutputStream()
                        out.write("HTTP/1.1 $code X\r\nContent-Length: ${bytes.size}\r\nContent-Type: text/html\r\nConnection: close\r\n\r\n".toByteArray())
                        out.write(bytes); out.flush(); s.close()
                    } catch (_: Exception) { }
                }.start()
            }
        }.start()
        return ss to "http://127.0.0.1:${ss.localPort}"
    }

    private val loginPage = """
        <html><head><title>Huawei DN8245V-56</title></head>
        <body><form action="/login.cgi" method="post">EchoLife Huawei Home Gateway</form></body></html>""".trimIndent()

    @Test fun detectsDn8245vBeforeGenericHuaweiOnt() {
        // The page says both "Huawei" and "login.cgi" (which the ONT adapter also matches),
        // so this asserts the DN8245-specific adapter wins detection.
        val (srv, base) = serve(mapOf("/" to (200 to loginPage)))
        try {
            val a = com.kerohazem.routerguard.adapters.Adapters.detect(com.kerohazem.routerguard.Http(base))
            assertEquals("huawei_dn8245v", a.id)
        } finally { srv.close() }
    }

    @Test fun clientsFallBackToMacScan() {
        val dhcp = "<html><table><tr><td>Galaxy-A54</td><td>192.168.1.55</td><td>AA:BB:CC:DD:EE:55</td></tr></table></html>"
        val (srv, base) = serve(mapOf("/" to (200 to loginPage), "/dhcp.asp" to (200 to dhcp)))
        try {
            val a = com.kerohazem.routerguard.adapters.DN8245VAdapter()
            val clients = a.clients(com.kerohazem.routerguard.Http(base))
            assertEquals(1, clients.size)
            assertEquals("AA:BB:CC:DD:EE:55", clients[0].mac)
        } finally { srv.close() }
    }
}
