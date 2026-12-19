import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

val hostOs: org.gradle.internal.os.OperatingSystem =
    org.gradle.internal.os.OperatingSystem.current()
val hostIsArm64 = System.getProperty("os.arch").let { it == "aarch64" || it == "arm64" }

fun KotlinMultiplatformExtension.kmpHttpCommonConfig() {
    targets.all {
        compilations.all {
            compileTaskProvider.configure {
                compilerOptions {
                    freeCompilerArgs.add("-Xexpect-actual-classes")
                }
            }
        }
    }

    sourceSets.all {
        languageSettings.optIn("kotlin.ExperimentalMultiplatform")
    }
}
