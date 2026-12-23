package com.miaowmiaow.core.diagnostics.crash

/**
 * 本地诊断存储的常量与上限。
 *
 * 目录固定在 `noBackupFilesDir/diagnostics/`：不参与备份、不被系统当缓存回收，
 * 也不与设置页的“清除缓存”共用目录。
 */
internal object CrashStorageKeys {
    const val DIAGNOSTICS_DIR = "diagnostics"
    const val CRASHES_DIR = "crashes"
    const val CAPTURE_DISABLED_MARKER = "capture.disabled"
    const val CLEANUP_PENDING_MARKER = "cleanup.pending"
    const val STATE_FILE = "state.properties"
    const val CRASH_FILE_PREFIX = "crash-"
    const val CRASH_FILE_SUFFIX = ".json"
    const val TEMP_FILE_SUFFIX = ".tmp"

    const val MAX_CRASH_FILES = 30
    const val MAX_TOTAL_BYTES = 2L * 1024 * 1024
    const val MAX_AGE_MILLIS = 14L * 24 * 60 * 60 * 1000
    const val MAX_FILE_BYTES = 128 * 1024
    const val STALE_TMP_AGE_MILLIS = 60L * 60 * 1000

    const val MAX_MESSAGE_BYTES = 4 * 1024
    const val MAX_STACK_BYTES = 64 * 1024
    const val MAX_EXIT_TRACE_BYTES = 64 * 1024
    const val MAX_EXIT_DESCRIPTION_BYTES = 1024
    const val MAX_URL_LENGTH = 160

    const val DEDUPE_WINDOW_MILLIS = 10_000L
    const val MAX_EXIT_TRACE_READ_BYTES = 128 * 1024
}
