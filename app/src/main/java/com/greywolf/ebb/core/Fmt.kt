package com.greywolf.ebb.core

object Fmt {
    /** 3h 12m / 38m / 0m */
    fun dur(ms: Long): String {
        val totalMin = (ms / 60_000L).toInt()
        val h = totalMin / 60
        val m = totalMin % 60
        return when {
            h > 0 && m > 0 -> "${h}h ${m}m"
            h > 0 -> "${h}h"
            else -> "${m}m"
        }
    }

    /** 1h 02m style used on detail stats. */
    fun durPadded(ms: Long): String {
        val totalMin = (ms / 60_000L).toInt()
        val h = totalMin / 60
        val m = totalMin % 60
        return if (h > 0) "${h}h ${m.toString().padStart(2, '0')}m" else "${m}m"
    }

    fun minutes(min: Int): String = when {
        min < 60 -> "$min min"
        min % 60 == 0 -> "${min / 60}h"
        else -> "${min / 60}h ${min % 60}m"
    }

    fun seconds(sec: Int): String = when {
        sec < 60 -> "$sec sec"
        sec % 60 == 0 -> "${sec / 60} min"
        else -> "${sec / 60}m ${sec % 60}s"
    }

    /** 10:30 pm */
    fun clock(minuteOfDay: Int): String {
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        val h24 = m / 60
        val h = if (h24 % 12 == 0) 12 else h24 % 12
        val ampm = if (h24 < 12) "am" else "pm"
        return "$h:${(m % 60).toString().padStart(2, '0')} $ampm"
    }

    /** 7:12 (no am/pm) for compact tiles */
    fun clockShort(minuteOfDay: Int): String {
        val h24 = minuteOfDay / 60
        val h = if (h24 % 12 == 0) 12 else h24 % 12
        return "$h:${(minuteOfDay % 60).toString().padStart(2, '0')}"
    }

    fun countdown(ms: Long): String {
        val s = (ms.coerceAtLeast(0) + 999) / 1000
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    fun hourRange(h: Int): String {
        val e = (h + 1) % 24
        fun lab(x: Int) = if (x % 12 == 0) 12 else x % 12
        return "${lab(h)}–${lab(e)} ${if (e < 12) "am" else "pm"}"
    }
}
