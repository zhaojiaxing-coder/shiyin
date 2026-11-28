package com.shiyin.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * 纯 Kotlin/JVM 模块：不依赖 Android 框架，因此可以用最快的方式跑单测。
 * core:model 与 core:common 走这条线，避免它们被 Android 依赖污染。
 */
class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.jvm")
            pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")

            configureJavaVersion()
            configureKotlinJvm()
            addJvmTestDependencies()
        }
    }
}
