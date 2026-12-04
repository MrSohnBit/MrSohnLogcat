package com.mrsohn.mrsohnlogcat

import com.mrsohn.mrsohnlogcat.data.LogRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual fun getLogRepository(adbPath: String): LogRepository = JvmLogRepository(adbPath)

// 첫 실행 시 공통 경로로 platform-tools 복사가 일어날 수 있으므로 IO 스레드에서 처리
actual suspend fun findDefaultAdbPath(): String? = withContext(Dispatchers.IO) { PlatformTools.findAdb() }
