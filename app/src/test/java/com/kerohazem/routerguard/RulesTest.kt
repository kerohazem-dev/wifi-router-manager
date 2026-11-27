package com.kerohazem.routerguard

import com.kerohazem.routerguard.adapters.TpLinkAdapter
import org.junit.Assert.*
import org.junit.Test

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
