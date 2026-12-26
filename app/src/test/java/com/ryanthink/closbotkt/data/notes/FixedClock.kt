package com.ryanthink.closbotkt.data.notes

import kotlin.time.Clock
import kotlin.time.Instant

/** For tests: a [Clock] that always says it is [instant]. */
class FixedClock(private val instant: Instant) : Clock {
    override fun now(): Instant = instant
}
