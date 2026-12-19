import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
}

// Public so the inline [Logger.debug] can see it: `-Pproduction` compiles DEBUG lines out.
val production = isProductionBuild()
val buildFlagsDir = layout.buildDirectory.dir("generated/buildFlags")
val generateBuildFlags by tasks.registering {
    inputs.property("production", production)
    outputs.dir(buildFlagsDir)
    doLast {
        buildFlagsDir.get().file("kmpcommon/log/BuildFlags.kt").asFile.apply { parentFile.mkdirs() }.writeText(
            """
            |package kmpcommon.log
            |
            |object BuildFlags {
            |    /** Baked at build time: true for release builds (see isProductionBuild). */
            |    const val PRODUCTION: Boolean = $production
            |}
            |""".trimMargin(),
        )
    }
}

kotlin {
    sourceSets.all {
        languageSettings.optIn("kotlin.ExperimentalMultiplatform")
    }

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateBuildFlags)
            dependencies {
                api(Libs.Okio.core) // kmpcommon.io: AsyncSource/AsyncSink surface okio's Buffer
            }
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(Libs.Kotlinx.coroutinesTest)
        }
    }
}
