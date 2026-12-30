plugins {
 id("com.android.application") version "9.5.2"
 id("org.jetbrains.kotlin.plugin.compose") version "2.2.10"
 id("com.google.devtools.ksp") version "2.2.10-2.0.2"
}
val config=file("google-services.json")
val cloud=providers.gradleProperty("firebase").orNull=="true" || config.isFile
android {
 sourceSets.getByName("main").kotlin.srcDir(if(cloud)"src/cloud/java" else "src/guest/java")
 namespace="com.voidplayer.music"
 compileSdk=37
 defaultConfig {
  applicationId="com.voidplayer.music"
  minSdk=29
  targetSdk=37
  versionCode=14
  if(config.isFile){
   val data=groovy.json.JsonSlurper().parse(config) as Map<*,*>
   val project=data["project_info"] as Map<*,*>
   val client=(data["client"] as List<*>).filterIsInstance<Map<*,*>>().first{
    val info=it["client_info"] as Map<*,*>
    (info["android_client_info"] as Map<*,*>)["package_name"]==applicationId
   }
   val web=(client["oauth_client"] as? List<*>)?.filterIsInstance<Map<*,*>>()?.firstOrNull{it["client_type"]==3}
   resValue("string","google_app_id",(client["client_info"] as Map<*,*>)["mobilesdk_app_id"].toString())
   resValue("string","google_api_key",((client["api_key"] as List<*>).first() as Map<*,*>)["current_key"].toString())
   resValue("string","project_id",project["project_id"].toString())
   resValue("string","void_web_client",web?.get("client_id")?.toString().orEmpty())
  }
  versionName="6.0.3"
 }
 // Use a publisher-owned upload key only for explicitly requested signed builds.
 val playUpload=providers.gradleProperty("playUpload").orNull=="true"
 val localUpgrade=providers.gradleProperty("localUpgrade").orNull=="true"
 require(!playUpload || !localUpgrade) { "Choose only one signing identity" }
 if(playUpload){
  require(config.isFile) { "This release requires the account configuration" }
  fun secret(name:String)=providers.environmentVariable(name).orNull?.takeIf{it.isNotBlank()}
      ?:error("Missing signing setting: $name")
  signingConfigs.create("publisherUpload"){
   storeFile=file(secret("VOID_UPLOAD_STORE"))
   storePassword=secret("VOID_STORE_PASSWORD")
   keyAlias=secret("VOID_UPLOAD_ALIAS")
   keyPassword=secret("VOID_KEY_PASSWORD")
  }
 }
 buildTypes {
  getByName("release") {
   isDebuggable=false
   // Local upgrade only. Opt in explicitly to the existing V1 test certificate.
   if (localUpgrade) signingConfig=signingConfigs.getByName("debug")
   if (playUpload) signingConfig=signingConfigs.getByName("publisherUpload")
  }
 }
 buildFeatures { resValues=true; compose=true }
 compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
}
ksp { arg("room.schemaLocation",file("schemas").absolutePath) }
dependencies {
 if(cloud){
  implementation("com.google.android.gms:play-services-auth:21.1.1")
  implementation(platform("com.google.firebase:firebase-bom:34.4.0"))
  implementation("com.google.firebase:firebase-auth")
  implementation("com.google.firebase:firebase-firestore")
  implementation("androidx.credentials:credentials:1.5.0")
  implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
  implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
  implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
 }
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("androidx.work:work-runtime-ktx:2.10.2")
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.compose.material3:material3:1.3.1")
 implementation("androidx.navigation:navigation-compose:2.8.5")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
 implementation("androidx.media3:media3-exoplayer:1.5.1")
 implementation("androidx.media3:media3-session:1.5.1")
 implementation("androidx.room:room-runtime:2.7.2")
 implementation("androidx.room:room-ktx:2.7.2")
 ksp("androidx.room:room-compiler:2.7.2")
 implementation("androidx.datastore:datastore-preferences:1.1.4")
 implementation("io.coil-kt:coil-compose:2.7.0")
 testImplementation("junit:junit:4.13.2")
}



