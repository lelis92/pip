import java.util.Properties
plugins { id("com.android.application"); id("org.jetbrains.kotlin.plugin.compose") }
// A Google Play build leaves out the screen control (Play does not allow an accessibility service for an agent): gradle -Ppip.play=true ...
val play = providers.gradleProperty("pip.play").orNull == "true"
// Testing a release build against a service on this computer (adb reverse): -PBRAIN_LOCAL=true -PBRAIN_URL=http://127.0.0.1:PORT. Never for a build people get.
val localBrain = providers.gradleProperty("BRAIN_LOCAL").orNull == "true"
val local = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
android {
  namespace = "com.arbos.pip"
  compileSdk { version = release(37) { minorApiLevel = 2 } }
  defaultConfig { applicationId = "com.arbos.pip"; minSdk = 33; targetSdk = 36; versionCode = 32; versionName = "0.24.1"
    buildConfigField("String", "BRAIN_URL", "\"" + providers.gradleProperty("BRAIN_URL").orElse("").get() + "\"")
    buildConfigField("boolean", "OWN_MIND", providers.gradleProperty("OWN_MIND").orElse("false").get().toBoolean().toString())
    buildConfigField("boolean", "SCREEN", (!play).toString())
    buildConfigField("boolean", "LOCAL_BRAIN", localBrain.toString())
    for (k in listOf("app", "key", "project", "sender")) buildConfigField("String", "FCM_" + k.uppercase(), "\"" + local.getProperty("fcm.$k", "") + "\"")
    // Connections (Gmail, Google Calendar) appear only when the Google project is set up: google.client in local.properties
    buildConfigField("String", "GOOGLE_CLIENT", "\"" + local.getProperty("google.client", "").filter { it.isLetterOrDigit() || it in ".-_" } + "\"") }
  androidResources { noCompress += "flac" }
  sourceSets.getByName("main") { if (!play) { java.srcDir("src/screen/java"); kotlin.srcDir("src/screen/java") } else manifest.srcFile(layout.buildDirectory.file("play/AndroidManifest.xml").get().asFile.also { f ->
    // the same manifest without the screen control
    f.parentFile.mkdirs(); f.writeText(file("src/main/AndroidManifest.xml").readText().replace(Regex("""\s*<!-- screen -->.*?<!-- /screen -->""", RegexOption.DOT_MATCHES_ALL), "")) }) }
  buildFeatures { compose = true; buildConfig = true }
  if (localBrain) sourceSets.getByName("release") { manifest.srcFile("src/localBrain/AndroidManifest.xml") }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  buildTypes { debug { buildConfigField("String", "GOOGLE_FAKE", "\"" + local.getProperty("google.fake", "").filter { it.isLetterOrDigit() || it in ":/." } + "\"") }
    release { buildConfigField("String", "GOOGLE_FAKE", "\"\""); isMinifyEnabled = true; isShrinkResources = true
    proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")); signingConfig = signingConfigs.getByName("debug") } }
}
val soulSource = rootProject.file("../addon/soul.py")
val soulAssets = layout.buildDirectory.dir("generated/soulAssets")
val generateSoul by tasks.registering {
  inputs.file(soulSource)
  outputs.dir(soulAssets)
  doLast {
    val source = soulSource.readText()
    val opening = "SOUL = \"\"\""
    val start = source.indexOf(opening).also { check(it >= 0) } + opening.length
    val end = source.indexOf("\"\"\"", start).also { check(it > start) }
    soulAssets.get().file("soul.md").asFile.apply { parentFile.mkdirs(); writeText(source.substring(start, end)) }
  }
}
android.sourceSets.getByName("main").assets.srcDir(soulAssets.get().asFile)
tasks.named("preBuild").configure { dependsOn(generateSoul) }
dependencies {
  testImplementation("junit:junit:4.13.2")
  testImplementation("org.json:json:20261213")   // the real org.json, for the connection rules on a computer
  implementation("com.google.android.gms:play-services-auth:22.0.0")   // AuthorizationClient: Google's on-phone way to ask for mail and calendar access
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
  implementation(platform("androidx.compose:compose-bom:2026.12.00"))
  implementation("androidx.compose.ui:ui")
  implementation("androidx.compose.foundation:foundation")
  implementation("androidx.compose.animation:animation")
  implementation("androidx.activity:activity-compose:1.11.0")
  implementation("androidx.core:core-ktx:1.17.0")
  implementation("androidx.media:media:1.8.0")   // MediaControllerCompat: the standard shuffle and repeat requests that players built on the media library understand
  implementation("com.squareup.okhttp3:okhttp:5.5.1")
  implementation("com.google.firebase:firebase-messaging:26.0.3")
  implementation("androidx.fragment:fragment:1.8.9")   // newer than the one Firebase brings; the permission dialogs need it
}