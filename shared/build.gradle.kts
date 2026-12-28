plugins { id("com.android.library") }
android {
    namespace = "xyz.draumaz.workout.shared"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 30 }
}
dependencies {
    api("com.google.android.gms:play-services-wearable:20.0.1")
    testImplementation("junit:junit:4.13.2")
}
