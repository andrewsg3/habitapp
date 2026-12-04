plugins {
    id("com.android.application") version "9.2.1" apply false
    // AGP 9 has Kotlin built in; declaring KGP here pins the Kotlin version to match the Compose compiler.
    id("org.jetbrains.kotlin.android") version "2.3.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.21" apply false
}
