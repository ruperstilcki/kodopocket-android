import com.android.build.api.artifact.SingleArtifact
import java.util.Properties
import java.util.zip.ZipFile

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
            "American", "Express", "Xiaomi", "Redmi", "Samsung", "Huawei", "Honor", "Kit", "Wi", "Fi", "Downloads",
        )
        // Words where "nj", "lj" or "dž" are two letters, not one, and loanwords written as spoken.
        val EXCEPTIONS = mapOf("screenshot" to "скриншот", "backup" to "бекап", "clipboard" to "клипборд", "injekc" to "инјекц", "konjunk" to "конјунк", "nadživ" to "наджив", "podžup" to "поджуп")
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

/**
 * The licenses of every library in the app, for the "Licenses" screen (SPEC §16), as
 * `assets/licenses.json`: each library group with its license, and the notices that Google's ML Kit
 * and Play services AARs carry for what they contain inside. A library whose group is not in
 * [LICENSES] fails the build, so a new one cannot ship without its license.
 */
abstract class Licenses : DefaultTask() {
    /** "group:name<TAB>path" of each library's AAR, or its JAR when it has no AAR. */
    @get:Input
    abstract val artifacts: ListProperty<String>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val files: ConfigurableFileCollection

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val apache: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val texts = mutableListOf(apache.get().asFile.readText())
        val textIndex = mutableMapOf(normal(texts[0]) to 0)
        fun textOf(text: String): Int =
            if (isApache(text)) 0 else textIndex.getOrPut(normal(text)) { texts.add(text.trim()); texts.lastIndex }

        val byModule = artifacts.get().map { it.split('\t') }.associate { (module, path) -> module to File(path) }
        // One group can have two licenses (Play services: the SDK license, and ML Kit's terms).
        val groups = sortedMapOf<String, MutableList<String>>()
        val licenseOfGroup = mutableMapOf<String, License>()
        val notices = sortedMapOf<String, Int>(String.CASE_INSENSITIVE_ORDER)
        val unknown = mutableListOf<String>()

        for ((module, file) in byModule.toSortedMap()) {
            val (group, name) = module.split(':')
            val license = LICENSES.firstOrNull { (key, _) ->
                if (':' in key) module.startsWith(key) else group == key || group.startsWith("$key.")
            }?.second ?: run { unknown += module; continue }
            val key = "$group\t${license.name}"
            groups.getOrPut(key) { mutableListOf() } += name.removeSuffix("-android")
            licenseOfGroup[key] = license
            ZipFile(file).use { zip ->
                if (license.fromJar) {
                    val entry = zip.entries().asSequence().firstOrNull { it.name.matches(Regex("META-INF/LICENSE(\\.txt)?")) }
                        ?: error("$module: no META-INF/LICENSE in ${file.name} for its ${license.name}")
                    license.text = textOf(zip.getInputStream(entry).reader().readText())
                }
                val index = zip.getEntry("third_party_licenses.json") ?: return@use
                val all = zip.getInputStream(zip.getEntry("third_party_licenses.txt")).readBytes()
                @Suppress("UNCHECKED_CAST")
                val parts = groovy.json.JsonSlurper().parse(zip.getInputStream(index).reader()) as Map<String, Map<String, Int>>
                for ((library, at) in parts) {
                    val start = at.getValue("start")
                    notices.putIfAbsent(library, textOf(String(all, start, at.getValue("length"), Charsets.UTF_8)))
                }
            }
        }
        check(unknown.isEmpty()) { "No license known for $unknown: add their group to LICENSES in app/build.gradle.kts." }

        val json = buildString {
            append("{\"texts\":[").append(texts.joinToString(",") { quote(it) }).append("],")
            append("\"groups\":[")
            append(groups.entries.joinToString(",") { (key, names) ->
                val license = licenseOfGroup.getValue(key)
                "{\"group\":${quote(key.substringBefore('\t'))},\"modules\":[${names.distinct().joinToString(",") { quote(it) }}]," +
                    "\"license\":${quote(license.name)}," +
                    (license.text?.let { "\"text\":$it" } ?: "\"url\":${quote(license.url!!)}") + "}"
            })
            append("],\"notices\":[")
            append(notices.entries.joinToString(",") { (name, text) -> "{\"name\":${quote(name)},\"text\":$text}" })
            append("]}")
        }
        val dir = outputDir.get().asFile
        dir.mkdirs()
        dir.resolve("licenses.json").writeText(json)
    }

    private fun normal(text: String) = text.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    private fun isApache(text: String): Boolean {
        val t = normal(text)
        return ("Apache License" in t && "Version 2.0, January 2004" in t) ||
            t.matches(Regex("https?://www\\.apache\\.org/licenses/LICENSE-2\\.0(\\.txt|\\.html)?"))
    }

    private fun quote(text: String) = buildString {
        append('"')
        for (c in text) when {
            c == '"' -> append("\\\"")
            c == '\\' -> append("\\\\")
            c == '\n' -> append("\\n")
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }

    /** A license: its full text (index in "texts"), or a link for Google's terms, which are not open source. */
    class License(val name: String, val url: String? = null, val fromJar: Boolean = false, var text: Int? = null)

    private companion object {
        val APACHE get() = License("Apache License 2.0", text = 0)
        val ANDROID_SDK get() = License("Android Software Development Kit License", url = "https://developer.android.com/studio/terms")

        /**
         * Group (or its prefix), or "group:name" prefix, to license, checked in each library's POM
         * when it was added. The first match counts.
         */
        val LICENSES = listOf(
            "androidx" to APACHE,
            "org.jetbrains" to APACHE,
            "org.jspecify" to APACHE,
            "com.google.guava" to APACHE,
            "com.google.dagger" to APACHE,
            "com.google.errorprone" to APACHE,
            "com.google.j2objc" to APACHE,
            "com.google.auto.value" to APACHE,
            "com.google.code.findbugs" to APACHE,
            "com.google.firebase" to APACHE,
            "com.google.android.datatransport" to APACHE,
            "com.google.zxing" to APACHE,
            "javax.inject" to APACHE,
            "jakarta.inject" to APACHE,
            "sh.calvin.reorderable" to APACHE,
            "org.checkerframework" to License("MIT License", fromJar = true),
            "com.google.mlkit" to License("ML Kit Terms of Service", url = "https://developers.google.com/ml-kit/terms"),
            "com.google.android.gms:play-services-mlkit" to License("ML Kit Terms of Service", url = "https://developers.google.com/ml-kit/terms"),
            "com.google.android.gms" to ANDROID_SDK,
            "com.google.android.odml" to ANDROID_SDK,
        )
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

        val licenses = tasks.register<Licenses>("generate${name}Licenses") {
            val type = Attribute.of("artifactType", String::class.java)
            fun view(kind: String) = variant.runtimeConfiguration.incoming.artifactView {
                lenient(true)
                attributes { attribute(type, kind) }
            }.artifacts
            val aars = view("aar")
            val jars = view("jar")
            // A library's own AAR (with Google's notices inside), or its JAR when it is a plain JAR.
            artifacts.set(aars.resolvedArtifacts.zip(jars.resolvedArtifacts) { aar, jar ->
                val withAar = aar.map { it.id.componentIdentifier }.toSet()
                (aar + jar.filter { it.id.componentIdentifier !in withAar })
                    .mapNotNull { a ->
                        (a.id.componentIdentifier as? ModuleComponentIdentifier)?.let { "${it.group}:${it.module}\t${a.file.path}" }
                    }
            })
            files.from(aars.artifactFiles, jars.artifactFiles)
            apache.set(layout.projectDirectory.file("licenses/apache-2.0.txt"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(licenses, Licenses::outputDir)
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
