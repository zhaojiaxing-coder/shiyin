plugins {
    id("shiyin.android.library")
    id("shiyin.android.hilt")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.shiyin.core.data"
}

dependencies {
    api(project(":core:model"))
    api(project(":core:datastore"))

    implementation(project(":core:common"))
    implementation(project(":core:database"))
    api(project(":core:network"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.androidx.work.runtime)

    testImplementation(libs.robolectric)
}
