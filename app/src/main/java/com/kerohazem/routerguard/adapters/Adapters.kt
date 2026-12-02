package com.kerohazem.routerguard.adapters

import com.kerohazem.routerguard.Http
import com.kerohazem.routerguard.RouterAdapter

object Adapters {
    val all: List<RouterAdapter> = listOf(
        ZteAdapter(),          // WE ZXHN H168N / H108N / H188A / F670 family
        DN8245VAdapter(),      // WE Huawei DN8245V (VDSL) - best effort, experimental
        HuaweiOntAdapter(),    // WE DG8045 / HG8245 / EG8145 family
        TpLinkAdapter(),       // TP-Link supplied by WE (classic web UI)
        GenericAdapter(),      // anything else: list devices only
    )

    fun byId(id: String): RouterAdapter = all.firstOrNull { it.id == id } ?: all.last()

    /** Looks at the router's first page and picks the matching family; falls back to generic. */
    fun detect(http: Http): RouterAdapter {
        for (a in all) {
            if (a is GenericAdapter) continue
            try { if (a.detect(http)) return a } catch (_: Exception) { }
        }
        return all.last()
    }
}
