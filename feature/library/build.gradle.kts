plugins {
    id("shiyin.android.feature")
}

android {
    namespace = "com.shiyin.feature.library"
}

dependencies {
    implementation(project(":core:media"))

    testImplementation(project(":core:testing"))

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.ext.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
