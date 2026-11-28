plugins {
    id("shiyin.jvm.library")
}

dependencies {
    // api：使用方（各模块的单测）需要直接引用 TestWatcher / TestDispatcher。
    api(libs.junit)
    api(libs.kotlinx.coroutines.test)
}
