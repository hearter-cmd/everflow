package com.everflow.core.util

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * 时间工具类
 *
 * 提供统一的时间处理和格式化方法。
 * 所有时间操作基于 java.time API（JDK 21）。
 */
object TimeUtils {

    /** ISO 8601 格式化器 */
    val ISO_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

    /** 人类可读格式 */
    val READABLE_FORMATTER: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    /** 获取当前时刻 */
    fun now(): Instant = Instant.now()

    /** 获取当前 epoch 毫秒数 */
    fun nowEpochMillis(): Long = System.currentTimeMillis()

    /** 从 epoch 毫秒数创建 Instant */
    fun fromEpochMillis(epochMillis: Long): Instant = Instant.ofEpochMilli(epochMillis)

    /** 格式化为 ISO 8601 字符串 */
    fun toIso(instant: Instant): String = ISO_FORMATTER.format(instant)

    /** 从 ISO 8601 字符串解析 */
    fun fromIso(isoString: String): Instant = Instant.parse(isoString)

    /** 格式化为人类可读字符串 */
    fun toReadable(instant: Instant, zoneId: ZoneId = ZoneId.systemDefault()): String =
        ZonedDateTime.ofInstant(instant, zoneId).format(READABLE_FORMATTER)

    /** 计算两个时刻之间的持续时间 */
    fun durationBetween(start: Instant, end: Instant): Duration =
        Duration.between(start, end)

    /** 将 Duration 格式化为人类可读字符串 */
    fun formatDuration(duration: Duration): String = buildString {
        val totalSeconds = duration.seconds
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        val millis = (duration.toMillis() % 1000).toInt()

        if (hours > 0) append("${hours}h ")
        if (minutes > 0) append("${minutes}m ")
        if (seconds > 0 || (hours == 0L && minutes == 0L)) append("${seconds}s")
        if (millis > 0 && hours == 0L && minutes == 0L) append(" ${millis}ms")
    }.trim()

    /**
     * 测量代码块执行时间
     *
     * @return Pair<结果, 耗时毫秒>
     */
    inline fun <T> measureTimeMillis(block: () -> T): Pair<T, Long> {
        val start = System.nanoTime()
        val result = block()
        val elapsed = (System.nanoTime() - start) / 1_000_000
        return result to elapsed
    }

    /**
     * 异步测量代码块执行时间
     */
    suspend inline fun <T> suspendMeasureTimeMillis(crossinline block: suspend () -> T): Pair<T, Long> {
        val start = System.nanoTime()
        val result = block()
        val elapsed = (System.nanoTime() - start) / 1_000_000
        return result to elapsed
    }
}
