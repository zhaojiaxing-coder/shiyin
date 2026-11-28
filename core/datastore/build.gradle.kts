plugins {
    id("shiyin.android.library")
    id("shiyin.android.hilt")
}

android {
    namespace = "com.shiyin.core.datastore"
}

dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
