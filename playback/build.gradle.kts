plugins {
    alias(libs.plugins.android.library)
    id("amsel.android")
}

android {
    namespace = "io.github.hazymorning.amsel.playback"
}

dependencies {
    api(project(":data"))
    implementation(libs.kotlinx.coroutines.android)
    api(libs.media3.session)
    implementation(libs.media3.exoplayer)
    implementation(libs.androidx.core)
    implementation(project(":sendspin"))
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kermit)

    testImplementation(testFixtures(project(":api")))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
}
