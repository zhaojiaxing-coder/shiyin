plugins {
    id("shiyin.android.feature")
}

android {
    namespace = "com.shiyin.feature.player"
}

dependencies {
    implementation(project(":core:media"))
}
