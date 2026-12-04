import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.awt.SystemColor.menu

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(projects.shared)

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)

    implementation(libs.compose.uiToolingPreview)
}

// sdk/ 의 OS별 platform-tools zip 을 풀어 Compose 앱 리소스 구조(<root>/<os>/platform-tools/...)로 준비한다.
// 실행 시 PlatformTools 가 공통 경로(MrSohn/platform-tools)로 복사해서 MrSohn 앱들이 함께 사용한다.
val adbResourcesDir = layout.buildDirectory.dir("adbResources")
val prepareAdbResources by tasks.registering(Sync::class) {
    listOf(
        "macos" to "platform-tools-mac.zip",
        "windows" to "platform-tools-win.zip",
    ).forEach { (os, zipName) ->
        from(zipTree(rootProject.file("sdk/$os/$zipName"))) {
            exclude("__MACOSX/**", "**/.DS_Store")
            // 최상위 폴더(platform-tools-mac / platform-tools-win)를 platform-tools 로 통일
            eachFile {
                relativePath = RelativePath(true, os, "platform-tools", *relativePath.segments.drop(1).toTypedArray())
            }
            includeEmptyDirs = false
        }
    }
    into(adbResourcesDir)
}

tasks.matching { it.name == "prepareAppResources" }.configureEach {
    dependsOn(prepareAdbResources)
}

// Compose 가 앱 이미지로 리소스를 복사할 때 실행 권한이 빠지므로 다시 부여한다. (macOS/Linux)
tasks.matching { it.name == "createDistributable" || it.name == "createReleaseDistributable" }.configureEach {
    doLast {
        outputs.files.asFileTree
            .matching { include("**/resources/platform-tools/**") }
            .forEach { it.setExecutable(true, false) }
    }
}

compose.desktop {
    application {
        mainClass = "com.mrsohn.mrsohnlogcat.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "MrSohn Logcat"
            packageVersion = "1.0.14"
            vendor = "MrSohn"
            copyright = "Copyright 2024 MrSohn"
            appResourcesRootDir.set(adbResourcesDir)

            windows {
                shortcut = true
                menu = true
                // If packageMsi fails, the ico file format is the likely culprit.
                // After you replace 'icon.ico' with a real Windows ICO file, uncomment the line below.
                iconFile.set(project.file("src/main/resources/icon.ico"))
            }
            macOS {
                iconFile.set(project.file("src/main/resources/icon.icns"))
            }
        }
    }
}
//        nativeDistributions {
//            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
//            packageName = "MrSohn Logcat"
//            packageVersion = "1.0.0"
//
//
//            windows {
//                shortcut = true // 윈도우 시작 메뉴 바로가기 자동 생성
//                menu = true
////                iconFile.set(project.file("icons/app_icon.ico")) // 윈도우용 아이콘
////                iconFile.set(project.file("src/main/resources/icon.ico"))
//            }
//            macOS {
//                dockName = "MrSohn Logcat"
////                iconFile.set(project.file("icons/app_icon.icns")) // Mac용 아이콘
//            }
//
//        }
//    }
//}