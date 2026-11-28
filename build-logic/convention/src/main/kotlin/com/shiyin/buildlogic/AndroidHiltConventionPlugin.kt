package com.shiyin.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Hilt 约定：KSP 生成 + hilt-android 运行时。
 * 只对真正需要注入的模块应用，避免纯模型模块被注解处理器拖慢构建。
 */
class AndroidHiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.google.devtools.ksp")
            pluginManager.apply("com.google.dagger.hilt.android")

            dependencies.apply {
                add("implementation", libs.findLibrary("hilt-android").get())
                add("ksp", libs.findLibrary("hilt-compiler").get())
            }
        }
    }
}
