plugins {
    id("shiyin.android.library")
    id("shiyin.android.hilt")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.shiyin.core.database"
}

// 导出 schema：Room 迁移评审时可以直接 diff 两份 JSON，而不是靠肉眼比对建表语句。
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    api(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
