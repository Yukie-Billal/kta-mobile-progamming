package com.example.myapplication.ui.components

import com.example.myapplication.data.remote.RemoteMappers
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object ScheduleFormatter {

    fun formatPickupSchedule(scheduledAtIso: String?, timeSlot: String): String {
        val cleanSlot = timeSlot.trim()
        if (scheduledAtIso.isNullOrBlank()) {
            return cleanSlot
        }
        val millis = RemoteMappers.parseIsoTimestampOrNull(scheduledAtIso) ?: return cleanSlot
        val fmt = SimpleDateFormat("EEE, dd MMM", Locale.forLanguageTag("id-ID")).apply {
            timeZone = TimeZone.getTimeZone("Asia/Jakarta")
        }
        val dateLabel = fmt.format(Date(millis))
        return if (cleanSlot.isNotBlank()) "$dateLabel • $cleanSlot" else dateLabel
    }
}
