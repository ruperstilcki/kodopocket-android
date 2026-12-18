import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Version name: `appVersion` in gradle.properties, changed by hand when a release gets a new label.
val appVersion: String = providers.gradleProperty("appVersion").get()
require(Regex("""\d{1,2}\.\d{1,2}\.\d{1,2}""").matches(appVersion)) {
    "appVersion must look like 1.2.3 (each part 0-99), got '$appVersion'"
}

// Every Play upload needs a higher version code. CI passes the commit count of main
// (-PappVersionCode=…); local builds keep 1.
val appVersionCode: Int = providers.gradleProperty("appVersionCode").orNull
    ?.let { requireNotNull(it.toIntOrNull()) { "appVersionCode must be a number, got '$it'" } }
    ?: 1

// Upload-key signing for release builds: keystore.properties next to this project (kept out of
// git), or SIGNING_* environment variables on CI. Without either, release builds are unsigned.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? =
    keystoreProperties.getProperty(key) ?: providers.environmentVariable(env).orNull

android {
    namespace = "app.kodopocket"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "app.kodopocket"
        minSdk = 26
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersion

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    androidResources {
        // Per-app language in Android 13+ settings: English, Serbian Cyrillic and Serbian Latin.
        generateLocaleConfig = true
        // Only the app's languages, so library strings in other languages don't mix in.
        localeFilters += listOf("en", "sr", "b+sr+Latn")
    }

    bundle {
        // Languages can be switched inside the app, so every language must be in the base APK.
        language { enableSplit = false }
    }

    signingConfigs {
        create("release") {
            signingValue("storeFile", "SIGNING_STORE_FILE")?.let { path ->
                storeFile = rootProject.file(path)
                storePassword = signingValue("storePassword", "SIGNING_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "SIGNING_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "SIGNING_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release").takeIf { it.storeFile != null }
            // Whole-app R8 shrinking. Library keep rules plus app/proguard-rules.pro.
            optimization {
                enable = true
            }
            proguardFiles("proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

/**
 * Serbian Cyrillic strings (`values-sr`) are generated from the Latin ones (`values-b+sr+Latn`) on
 * every build (SPEC §3), so only English and Latin are written by hand and Cyrillic never lags.
 * Same task as in RCH; only the list of words that stay Latin differs.
 */
abstract class CyrillicStrings : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val latin: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val body = Regex("""(<(string|item)(?:\s[^>]*)?>)(.*?)(</\2>)""", RegexOption.DOT_MATCHES_ALL)
        val converted = body.replace(latin.get().asFile.readText()) { m ->
            m.groupValues[1] + toCyrillic(m.groupValues[3]) + m.groupValues[4]
        }.replaceFirst(
            Regex("""(?s)(<\?xml[^>]*\?>).*?<resources"""),
            "$1\n<!-- Generated from values-b+sr+Latn/strings.xml by the CyrillicStrings task. Do not edit. -->\n<resources",
        )
        val dir = outputDir.get().asFile.resolve("values-sr")
        dir.mkdirs()
        dir.resolve("strings.xml").writeText(converted)
    }

    private fun toCyrillic(text: String): String {
        // Placeholders, escapes, entities and inline tags stay as they are; only words change.
        val token = Regex("""%(\d+\$)?[-#+ 0,(]*\d*(\.\d+)?[a-zA-Z%]|\\.|&#?[a-zA-Z0-9]+;|<[^>]+>|\p{L}+""")
        return token.replace(text) { m ->
            val t = m.value
            if (!t[0].isLetter()) t else word(t)
        }
    }

    private fun word(w: String): String {
        // Names and acronyms stay Latin: KodoPocket, Google, QR, EAN, MRZ…
        if (w in KEEP || (w.length in 2..4 && w.all { it in 'A'..'Z' })) return w
        val lower = w.lowercase()
        EXCEPTIONS.entries.firstOrNull { lower.startsWith(it.key) }?.let { (stem, cyr) ->
            if (w == lower) return cyr + letters(w.substring(stem.length))
        }
        return letters(w)
    }

    private fun letters(w: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < w.length) {
            if (i + 1 < w.length) {
                DIGRAPHS[w.substring(i, i + 2)]?.let { out.append(it); i += 2; continue }
            }
            out.append(SINGLE[w[i]] ?: w[i])
            i++
        }
        return out.toString()
    }

    private companion object {
        val KEEP = setOf(
            "KodoPocket", "Google", "Play", "Drive", "Android", "Auto", "Backup", "English",
            "Code", "Codabar", "Aztec", "Data", "Matrix", "Visa", "Mastercard", "Maestro", "DinaCard",
            "American", "Express", "Xiaomi", "Redmi", "Samsung", "Huawei", "Honor",
        )
        // Words where "nj", "lj" or "dž" are two letters, not one, and loanwords written as spoken.
        val EXCEPTIONS = mapOf("screenshot" to "скриншот", "clipboard" to "клипборд", "injekc" to "инјекц", "konjunk" to "конјунк", "nadživ" to "наджив", "podžup" to "поджуп")
        val DIGRAPHS = mapOf(
            "Lj" to "Љ", "LJ" to "Љ", "lj" to "љ", "Nj" to "Њ", "NJ" to "Њ", "nj" to "њ",
            "Dž" to "Џ", "DŽ" to "Џ", "dž" to "џ",
        )
        val SINGLE: Map<Char, Char> = run {
            val latin = "ABVGDĐEŽZIJKLMNOPRSTĆUFHCČŠabvgdđežzijklmnoprstćufhcčš"
            val cyril = "АБВГДЂЕЖЗИЈКЛМНОПРСТЋУФХЦЧШабвгдђежзијклмнопрстћуфхцчш"
            latin.indices.associate { latin[it] to cyril[it] }
        }
    }
}

/**
 * The app has no internet permission (SPEC §17). Libraries such as ML Kit add it for their usage
 * statistics, so the manifest removes it; this task fails the build if it ever comes back.
 */
abstract class CheckNoInternet : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    @TaskAction
    fun check() {
        val text = manifest.get().asFile.readText()
        val forbidden = listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE")
            .filter { Regex("""<uses-permission[^>]*"$it"""").containsMatchIn(text) }
        check(forbidden.isEmpty()) { "The merged manifest asks for $forbidden; KodoPocket must stay offline (SPEC §17)." }
    }
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val cyrillic = tasks.register<CyrillicStrings>("generate${name}CyrillicStrings") {
            latin.set(layout.projectDirectory.file("src/main/res/values-b+sr+Latn/strings.xml"))
        }
        variant.sources.res?.addGeneratedSourceDirectory(cyrillic, CyrillicStrings::outputDir)

        val offline = tasks.register<CheckNoInternet>("check${name}NoInternet") {
            manifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
        }
        tasks.matching { it.name == "assemble$name" || it.name == "bundle$name" || it.name == "check" }
            .configureEach { dependsOn(offline) }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)

    // Cards (SPEC §15): local database
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    // Drawing every code format (SPEC §6), and manual ordering of the list (SPEC §9)
    implementation(libs.zxing.core)
    implementation(libs.reorderable)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.camerax.mlkit)
    implementation(libs.mlkit.barcode)
    implementation(libs.androidx.exifinterface)

    // Documents and locking (SPEC §7.4, §7.5, §13)
    implementation(libs.mlkit.document.scanner)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.androidx.biometric)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// Room keeps each database version's schema in app/schemas (in git), for migrations later.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
