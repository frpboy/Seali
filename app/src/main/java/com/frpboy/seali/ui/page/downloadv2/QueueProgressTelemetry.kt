package com.frpboy.seali.ui.page.downloadv2

internal data class QueueProgressTelemetry(val speed: String?, val eta: String?)

/** Present only measured progress. Never turn unknown/non-finite input into zero or completion. */
internal fun measuredQueueProgress(progress: Float): Float? =
    progress.takeIf { it.isFinite() && it in 0f..1f }

// yt-dlp left-pads its speed field with spaces to a 10-character column.
private val queueSpeedPattern = Regex("(?:^|\\s)at +([0-9]{1,6}(?:\\.[0-9]{1,3})?) ?([KMGT]i?B|B)/s(?=\\s|$)")
private val queueEtaPattern = Regex("(?:^|\\s)ETA ((?:[0-9]{1,3}:)?[0-5][0-9]:[0-5][0-9])(?=\\s|$)")

/** Recognize bounded download speed/ETA fields; never display arbitrary command or diagnostic output. */
internal fun queueProgressTelemetry(line: String): QueueProgressTelemetry {
    if (line.length > 1024 || line.any { it.isISOControl() } || !line.startsWith("[download]")) {
        return QueueProgressTelemetry(null, null)
    }
    val speed = queueSpeedPattern.find(line)?.destructured?.let { (value, unit) -> "$value $unit/s" }
    val eta = queueEtaPattern.find(line)?.groupValues?.get(1)
    return QueueProgressTelemetry(speed, eta)
}
