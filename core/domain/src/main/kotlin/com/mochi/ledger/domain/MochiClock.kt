package com.mochi.ledger.domain

import java.time.LocalDate
import java.time.ZoneId

interface MochiClock {
    fun nowMillis(): Long
    fun today(): LocalDate
    fun zoneId(): ZoneId
}

object SystemMochiClock : MochiClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun today(): LocalDate = LocalDate.now(zoneId())
    override fun zoneId(): ZoneId = ZoneId.systemDefault()
}
