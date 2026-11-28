plugins {
    id("shiyin.android.feature")
}

android {
    namespace = "com.shiyin.feature.library"
}

dependencies {
    implementation(project(":core:media"))
}
