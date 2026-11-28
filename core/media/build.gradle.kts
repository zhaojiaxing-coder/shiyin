plugins {
    id("shiyin.android.library")
    id("shiyin.android.hilt")
}

android {
    namespace = "com.shiyin.core.media"
}

dependencies {
    api(project(":core:model"))
    api(libs.androidx.media3.session)

    implementation(project(":core:common"))
    implementation(project(":core:data"))

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
