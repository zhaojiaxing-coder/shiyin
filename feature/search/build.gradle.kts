plugins {
    id("shiyin.android.feature")
}

android {
    namespace = "com.shiyin.feature.search"
}

dependencies {
    implementation(project(":core:media"))

    testImplementation(project(":core:testing"))
}
