import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
    
    android {
       namespace = "com.icecream.kwklasplus.shared"
       compileSdk = libs.versions.android.compileSdk.get().toInt()
       minSdk = libs.versions.android.minSdk.get().toInt()
    
       compilerOptions {
           jvmTarget = JvmTarget.JVM_11
       }
       androidResources {
           enable = true
       }
       withHostTest {
           isIncludeAndroidResources = true
       }
    }
    
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.ktor.client.contentNegotiation)
            implementation(libs.ktor.serialization.kotlinxJson)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.ktor.client.mock)
        }
    }
}

object KotlinSourceSanitizer {
    fun strip(source: String): String {
        val out = StringBuilder(source.length)
        var i = 0
        var blockDepth = 0
        val n = source.length
        while (i < n) {
            if (blockDepth > 0) {
                when {
                    i + 1 < n && source[i] == '/' && source[i + 1] == '*' -> { blockDepth++; out.append("  "); i += 2 }
                    i + 1 < n && source[i] == '*' && source[i + 1] == '/' -> { blockDepth--; out.append("  "); i += 2 }
                    source[i] == '\n' -> { out.append('\n'); i++ }
                    else -> { out.append(' '); i++ }
                }
                continue
            }
            when {
                i + 1 < n && source[i] == '/' && source[i + 1] == '/' -> {
                    while (i < n && source[i] != '\n') { out.append(' '); i++ }
                }
                i + 1 < n && source[i] == '/' && source[i + 1] == '*' -> {
                    blockDepth++; out.append("  "); i += 2
                }
                i + 2 < n && source[i] == '"' && source[i + 1] == '"' && source[i + 2] == '"' -> {
                    out.append("   "); i += 3
                    while (i < n) {
                        if (i + 2 < n && source[i] == '"' && source[i + 1] == '"' && source[i + 2] == '"') {
                            while (i < n && source[i] == '"') { out.append(' '); i++ }
                            break
                        }
                        out.append(if (source[i] == '\n') '\n' else ' '); i++
                    }
                }
                source[i] == '"' -> {
                    out.append(' '); i++
                    while (i < n && source[i] != '\n') {
                        if (source[i] == '\\' && i + 1 < n) { out.append("  "); i += 2; continue }
                        if (source[i] == '"') { out.append(' '); i++; break }
                        out.append(' '); i++
                    }
                }
                source[i] == '\'' -> {
                    out.append(' '); i++
                    while (i < n && source[i] != '\n') {
                        if (source[i] == '\\' && i + 1 < n) { out.append("  "); i += 2; continue }
                        if (source[i] == '\'') { out.append(' '); i++; break }
                        out.append(' '); i++
                    }
                }
                else -> { out.append(source[i]); i++ }
            }
        }
        return out.toString()
    }
}

val verifyCommonMainPlatformBoundaries = tasks.register("verifyCommonMainPlatformBoundaries") {
    val commonSources = fileTree("src/commonMain/kotlin") {
        include("**/*.kt")
    }
    inputs.files(commonSources)

    val moduleDir = projectDir
    doLast {
        val forbidden = Regex("""(?<![\w.])(?:android|androidx|java|javax|org\.jetbrains\.compose|kotlinx\.cinterop|platform\.(?:[A-Z]\w*|posix|darwin|objc|zlib|iconv))\.""")
        val importPlatform = Regex("""^\s*import\s+platform\.""")
        val violations = commonSources.files.flatMap { source ->
            val rawLines = source.readLines()
            val strippedLines = KotlinSourceSanitizer.strip(rawLines.joinToString("\n")).split('\n')
            strippedLines.mapIndexedNotNull { index, code ->
                if (forbidden.containsMatchIn(code) || importPlatform.containsMatchIn(code)) {
                    "${source.relativeTo(moduleDir)}:${index + 1}: ${rawLines.getOrElse(index) { "" }}"
                } else {
                    null
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "commonMain에 플랫폼 UI/API import를 사용할 수 없습니다.\n${violations.joinToString("\n")}",
            )
        }
    }
}

val verifyPlatformSourceSetBoundaries = tasks.register("verifyPlatformSourceSetBoundaries") {
    val platformSources = files(
        fileTree("src/androidMain/kotlin") { include("**/*.kt") },
        fileTree("src/iosMain/kotlin") { include("**/*.kt") },
    )
    inputs.files(platformSources)

    val moduleDir = projectDir
    doLast {
        val appReference = Regex("""(?<![\w.])com\.icecream\.kwklasplus\.(?!core(?:\.|\b))""")
        val validPackage = Regex("""^\s*package\s+com\.icecream\.kwklasplus\.core(?:\.[\w.]+)?\s*$""")
        val violations = platformSources.files.flatMap { source ->
            val rawLines = source.readLines()
            val strippedLines = KotlinSourceSanitizer.strip(rawLines.joinToString("\n")).split('\n')
            strippedLines.mapIndexedNotNull { index, code ->
                if (appReference.containsMatchIn(code) && !validPackage.matches(code)) {
                    "${source.relativeTo(moduleDir)}:${index + 1}: ${rawLines.getOrElse(index) { "" }}"
                } else {
                    null
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "shared 플랫폼 source set이 플랫폼 앱 구현을 참조할 수 없습니다.\n${violations.joinToString("\n")}",
            )
        }
    }
}

tasks.named("check") {
    dependsOn(verifyCommonMainPlatformBoundaries)
    dependsOn(verifyPlatformSourceSetBoundaries)
}
