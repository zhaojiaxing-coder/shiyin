plugins {
    id("shiyin.android.feature")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.shiyin.feature.about"

    buildFeatures {
        // 本模块刻意保留 View 体系：XML 布局 + ViewBinding + RecyclerView。
        // 与 Compose 并存是工程要求，也是很多存量项目的真实形态。
        viewBinding = true
    }
}

dependencies {
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)

    // 布局与 assets 的校验用 Robolectric 在 JVM 上跑，不需要模拟器。
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
