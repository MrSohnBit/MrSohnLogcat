package com.mrsohn.mrsohnlogcat

import com.mrsohn.mrsohnlogcat.data.LogRepository

expect fun getLogRepository(adbPath: String): LogRepository

/** SDK → 공통 경로(MrSohn/platform-tools) 순으로 찾은 adb 경로. 없으면 null. */
expect suspend fun findDefaultAdbPath(): String?
