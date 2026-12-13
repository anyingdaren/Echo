plugins {
    id("com.android.application") version "8.7.2" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    // KSP 版本必须与 Kotlin 版本严格对应（2.0.21 -> 2.0.21-1.0.28），否则 Room 注解处理器不产码
    id("com.google.devtools.ksp") version "2.0.21-1.0.28" apply false
}
