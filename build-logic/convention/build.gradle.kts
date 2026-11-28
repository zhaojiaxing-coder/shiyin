plugins {
    `kotlin-dsl`
}

group = "com.shiyin.buildlogic"

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "shiyin.android.application"
            implementationClass = "com.shiyin.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "shiyin.android.library"
            implementationClass = "com.shiyin.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("androidFeature") {
            id = "shiyin.android.feature"
            implementationClass = "com.shiyin.buildlogic.AndroidFeatureConventionPlugin"
        }
        register("androidHilt") {
            id = "shiyin.android.hilt"
            implementationClass = "com.shiyin.buildlogic.AndroidHiltConventionPlugin"
        }
        register("jvmLibrary") {
            id = "shiyin.jvm.library"
            implementationClass = "com.shiyin.buildlogic.JvmLibraryConventionPlugin"
        }
    }
}
