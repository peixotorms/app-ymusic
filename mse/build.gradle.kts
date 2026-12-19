@file:Suppress("UnstableApiUsage")

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

val mseNativeSrc = projectDir.resolve("native")
val production = isProductionBuild()
val productionC = if (production) "1" else "0"

kotlin {
    targets.all {
        compilations.all {
            compileTaskProvider.configure {
                compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }
            }
        }
    }
    sourceSets.all { languageSettings.optIn("kotlin.ExperimentalMultiplatform") }

    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    android {
        namespace = "io.ymusic.mse"
        compileSdk { version = release(Versions.compileSdk) { minorApiLevel = Versions.compileSdkMinor } }
        minSdk = Versions.minSdk
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        packaging { jniLibs { useLegacyPackaging = true } }
    }

    applyDefaultHierarchyTemplate()

    sourceSets {
        val commonMain by getting {
            dependencies {
                api(project(":kmpCommon"))
                api(Libs.Kotlinx.coroutinesCore)
            }
        }

        androidMain.dependencies {
            implementation(Libs.Media3.exoplayer)
        }
        jvmMain.dependencies {
            implementation(Libs.Kotlinx.coroutinesSwing)
            api(Libs.AndroidX.annotation)
        }
        jvmTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Android NDK build of mse/native, linked against ffmpeg-build out/android-<abi>. There is no host
// (JVM) build of this library in this fork: the JVM target only compiles, for the unit tests.
val ffmpegBuildDir = (rootProject.projectDir.parentFile.resolve("ffmpeg-build")).takeIf { it.isDirectory }
val mseAndroidAbis = FfmpegBuild.androidAbis(project)
// ANDROID_NDK_ROOT pins the NDK (CI matches the one its ffmpeg packs were built with); otherwise the
// newest NDK installed in the SDK.
val ndkDir: File? = System.getenv("ANDROID_NDK_ROOT")?.let(::File)?.takeIf { it.isDirectory } ?: run {
    val sdk = System.getenv("ANDROID_HOME")
        ?: System.getenv("ANDROID_SDK_ROOT")
        ?: File(System.getProperty("user.home"), "Library/Android/sdk").takeIf { it.exists() }?.path
    sdk?.let { File(it, "ndk").listFiles()?.filter { d -> d.isDirectory }?.maxByOrNull { d -> d.name } }
}
val stageAndroidJni by tasks.registering {
    val jniLibsDir = projectDir.resolve("src/androidMain/jniLibs")
    inputs.dir(mseNativeSrc)
    inputs.property("abis", mseAndroidAbis)
    inputs.property("production", productionC)
    outputs.dir(jniLibsDir)
    onlyIf {
        ffmpegBuildDir != null && mseAndroidAbis.any { File(ffmpegBuildDir, "out/android-$it/include").isDirectory }
    }
    doLast {
        val ndk = ndkDir ?: error("Android NDK not found (set ANDROID_HOME with an installed NDK)")
        val toolchain = File(ndk, "build/cmake/android.toolchain.cmake")
        val root = ffmpegBuildDir ?: error("ffmpeg-build not found next to YMusicV4-mse")
        val sharedMissing = mseAndroidAbis.filter { abi ->
            val prefix = File(root, "out/android-$abi")
            prefix.resolve("include").isDirectory &&
                !prefix.resolve("lib/libavformat.so").isFile
        }
        if (sharedMissing.isNotEmpty()) {
            throw GradleException(
                "ffmpeg-build out/android-{${sharedMissing.joinToString()}} has no shared libavformat.so. " +
                    "Rebuild with scripts/build-android.sh <abi> (--enable-shared). " +
                    "Do not static-link libav into libmseffmpegjni.so.",
            )
        }
        fun sh(vararg args: String) {
            val p = ProcessBuilder(*args).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            if (p.waitFor() != 0) throw GradleException("command failed: ${args.joinToString(" ")}\n$out")
        }
        mseAndroidAbis.forEach { abi ->
            val prefix = File(root, "out/android-$abi")
            if (!File(prefix, "lib/libavformat.so").isFile) return@forEach
            val buildDir = layout.buildDirectory.dir("mse-android/$abi").get().asFile
            buildDir.mkdirs()
            sh(
                "cmake", "-S", mseNativeSrc.absolutePath, "-B", buildDir.absolutePath,
                "-DCMAKE_TOOLCHAIN_FILE=${toolchain.absolutePath}",
                "-DANDROID_ABI=$abi", "-DANDROID_PLATFORM=android-${Versions.minSdk}",
                "-DCMAKE_BUILD_TYPE=Release",
                "-DFFMPEG_ROOT=${prefix.absolutePath}",
                "-DPRODUCTION=$productionC",
            )
            sh("cmake", "--build", buildDir.absolutePath, "-j", "4")
            val so = File(buildDir, "libmseffmpegjni.so")
            val destDir = File(jniLibsDir, abi)
            destDir.mkdirs()
            so.copyTo(File(destDir, "libmseffmpegjni.so"), overwrite = true)
            File(prefix, "lib").listFiles()?.forEach { f ->
                if (f.name.endsWith(".so") && (f.name.startsWith("libav") || f.name.startsWith("libsw"))) {
                    f.copyTo(File(destDir, f.name), overwrite = true)
                }
            }
        }
    }
}
tasks.matching {
    it.name.matches(Regex("merge.*JniLibFolders"))
}.configureEach { dependsOn(stageAndroidJni) }
