package com.mrsohn.mrsohnlogcat

import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/**
 * MrSohn 앱들(MrSohnCapture, MrSohn Logcat 등)이 함께 쓰는 platform-tools 관리.
 *
 * 우선순위
 *  1. Android SDK 의 platform-tools (개발자 PC)
 *  2. 공통 경로의 platform-tools
 *     - macOS   : ~/Library/Application Support/MrSohn/platform-tools
 *     - Windows : %LOCALAPPDATA%\MrSohn\platform-tools
 *     - Linux   : ~/.local/share/MrSohn/platform-tools
 *
 * 공통 경로가 없거나 앱에 포함된(bundled) 버전이 더 새 것이면 bundled 를 공통 경로로 복사한다.
 * 여러 앱이 같은 adb 를 쓰므로 adb 서버 버전 불일치로 서로 서버를 죽이는 문제가 없다.
 *
 * ※ 이 파일은 MrsohnCaptureKMP / MrSohnLogcat 에 동일하게 들어 있다. (package 선언만 다름)
 *    수정 시 양쪽을 함께 맞출 것.
 */
object PlatformTools {
    private val osName = System.getProperty("os.name").lowercase()
    private val isWindows = osName.contains("win")
    private val isMac = osName.contains("mac")
    private val home = System.getProperty("user.home")

    val adbName: String = if (isWindows) "adb.exe" else "adb"

    /** 여러 MrSohn 앱이 공유하는 platform-tools 폴더 */
    val sharedDir: File = when {
        isWindows -> File(System.getenv("LOCALAPPDATA") ?: home, "MrSohn/platform-tools")
        isMac -> File(home, "Library/Application Support/MrSohn/platform-tools")
        else -> File(System.getenv("XDG_DATA_HOME") ?: "$home/.local/share", "MrSohn/platform-tools")
    }

    /** SDK adb → 공통 경로 adb 순으로 찾는다. 없으면 null. */
    fun findAdb(): String? = (sdkAdb() ?: ensureShared())?.absolutePath

    /** Android SDK 에 설치된 adb */
    fun sdkAdb(): File? = listOfNotNull(
        System.getenv("ANDROID_HOME"),
        System.getenv("ANDROID_SDK_ROOT"),
        if (isMac) "$home/Library/Android/sdk" else null,
        if (isWindows) System.getenv("LOCALAPPDATA")?.let { "$it/Android/Sdk" } else null,
        if (!isMac && !isWindows) "$home/Android/Sdk" else null,
    ).map { File(it, "platform-tools/$adbName") }.firstOrNull { it.isFile }

    /** 설치 파일에 포함된 platform-tools 폴더 (Compose 앱 리소스) */
    private fun bundledDir(): File? =
        System.getProperty("compose.application.resources.dir")
            ?.let { File(it, "platform-tools") }
            ?.takeIf { File(it, adbName).isFile }

    /** 공통 경로에 platform-tools 가 준비되도록 하고 그 adb 를 반환한다. */
    @Synchronized
    fun ensureShared(): File? {
        val sharedAdb = File(sharedDir, adbName)
        val bundled = bundledDir() ?: return sharedAdb.takeIf { it.isFile }
        val bundledAdb = File(bundled, adbName).also { makeExecutable(it) }

        if (!needsInstall(sharedAdb, bundledAdb)) return sharedAdb

        sharedDir.parentFile.mkdirs()
        // 두 앱이 동시에 실행돼도 한 쪽만 설치하도록 파일 잠금
        RandomAccessFile(File(sharedDir.parentFile, ".platform-tools.lock"), "rw").use { raf ->
            raf.channel.lock().use {
                if (needsInstall(sharedAdb, bundledAdb)) {
                    try {
                        install(bundled)
                    } catch (e: Exception) {
                        // Windows 에서 다른 앱이 adb.exe 를 실행 중이면 교체가 실패할 수 있다 → 기존 것 사용
                        e.printStackTrace()
                    }
                }
            }
        }
        return when {
            sharedAdb.isFile -> sharedAdb
            else -> bundledAdb // 공통 경로 설치에 실패하면 앱 내부 adb 라도 사용
        }
    }

    private fun needsInstall(sharedAdb: File, bundledAdb: File): Boolean {
        if (!sharedAdb.isFile) return true
        val sharedVer = version(sharedAdb) ?: return true // 손상된 경우 재설치
        val bundledVer = version(bundledAdb) ?: return false
        return compareVersion(bundledVer, sharedVer) > 0
    }

    /** 임시 폴더에 복사한 뒤 폴더 이름 바꾸기로 교체 → 복사 도중 실패해도 기존 것이 깨지지 않는다. */
    private fun install(bundled: File) {
        val parent = sharedDir.parentFile
        val tmp = File(parent, "platform-tools.tmp-${System.nanoTime()}")
        val old = File(parent, "platform-tools.old-${System.nanoTime()}")
        try {
            bundled.walkTopDown().forEach { src ->
                val dst = File(tmp, src.relativeTo(bundled).path)
                if (src.isDirectory) {
                    dst.mkdirs()
                } else {
                    Files.copy(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    makeExecutable(dst)
                }
            }
            if (sharedDir.exists()) {
                Files.move(sharedDir.toPath(), old.toPath())
            }
            try {
                Files.move(tmp.toPath(), sharedDir.toPath())
            } catch (e: Exception) {
                if (old.exists() && !sharedDir.exists()) Files.move(old.toPath(), sharedDir.toPath())
                throw e
            }
        } finally {
            tmp.deleteRecursively()
            old.deleteRecursively()
        }
    }

    private fun makeExecutable(file: File) {
        if (!isWindows && !file.canExecute()) file.setExecutable(true, false)
    }

    /** `adb version` 의 "Version 37.0.0-14910828" → [37, 0, 0, 14910828] */
    private fun version(adb: File): List<Int>? = try {
        val proc = ProcessBuilder(adb.absolutePath, "version").redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText()
        if (!proc.waitFor(5, TimeUnit.SECONDS)) {
            proc.destroyForcibly()
            null
        } else {
            Regex("""Version\s+([\d.\-]+)""").find(out)?.groupValues?.get(1)
                ?.split('.', '-')?.mapNotNull { it.toIntOrNull() }
                ?.takeIf { it.isNotEmpty() }
        }
    } catch (e: Exception) {
        null
    }

    private fun compareVersion(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val c = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
            if (c != 0) return c
        }
        return 0
    }
}
