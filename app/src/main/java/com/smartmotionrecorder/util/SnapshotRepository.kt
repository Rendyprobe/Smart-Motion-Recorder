package com.smartmotionrecorder.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object SnapshotRepository {
    @Volatile
    private var lastJpeg: ByteArray? = null

    @Volatile
    private var lastUpdatedMs: Long = 0L

    private val _frameVersion = MutableStateFlow(0L)
    val frameVersion: StateFlow<Long> = _frameVersion.asStateFlow()

    fun update(bytes: ByteArray) {
        lastJpeg = bytes
        lastUpdatedMs = System.currentTimeMillis()
        _frameVersion.value = _frameVersion.value + 1L
    }

    fun get(): ByteArray? = lastJpeg

    fun ageMs(): Long {
        val now = System.currentTimeMillis()
        return if (lastUpdatedMs == 0L) Long.MAX_VALUE else now - lastUpdatedMs
    }
}
