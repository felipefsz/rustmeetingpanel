import java.util.Base64
import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
}

// Identidade da build: o CI carimba via ambiente (ver KEYSTORE.md);
// local usa a versão publicada do projeto. Nunca token/segredo aqui.
fun buildEnv(name: String, fallback: String): String =
  System.getenv(name)?.trim()?.takeIf { it.isNotEmpty() } ?: fallback

val mpVersionName = buildEnv("MP_VERSION_NAME", "2.8.0")
// versionCode MONOTÔNICO por build em todos os canais (o Android recusa
// downgrade): o CI carimba MP_BUILD_SEQ = github.run_number (cresce a cada
// execução do workflow, qualquer canal) e o código vira 1_000_000 + seq.
// MP_VERSION_CODE explícito vence (também precisa ser monotônico).
// Sem CI (local), deriva do versionName (2.8.0 -> 20800).
// Contrato completo em KEYSTORE.md.
val mpBuildSeq = buildEnv("MP_BUILD_SEQ", "0").toLongOrNull() ?: 0L
val mpVersionCode =
  buildEnv("MP_VERSION_CODE", "").toIntOrNull()?.takeIf { it > 0 }
    ?: if (mpBuildSeq > 0L) {
      (1_000_000L + mpBuildSeq).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    } else {
      val core = mpVersionName.removePrefix("v").substringBefore('-').split('.')
      val nums = core.map { it.toIntOrNull() ?: 0 }
      if (nums.size == 3) nums[0] * 10_000 + nums[1] * 100 + nums[2] else 20800
    }
val mpBuildRunId = buildEnv("MP_BUILD_RUN_ID", "0").toLongOrNull() ?: 0L
val mpBuildSha = buildEnv("MP_BUILD_SHA", "")
val mpBuildSource = buildEnv("MP_BUILD_SOURCE", "stable")

// Assinatura de release FORA do repo: keystore.properties local (ignorado
// pelo Git) ou variáveis de ambiente do CI. Sem secrets, o release usa a
// chave de TESTE estável versionada (test-signing.keystore, senha pública
// "android"): mesma assinatura em todo CI/local, então atualiza por cima
// sem desinstalar. É SÓ teste — qualquer um pode assinar com ela, por isso
// Alimenta só o Alpha DE TESTE rotulado, nunca oficial/Estável/Teste.
// Com secrets, a chave definitiva do Andrey
// vence. Chave definitiva nunca vai pro repo (KEYSTORE.md).
val keystoreProps = Properties().apply {
  val f = project.layout.projectDirectory.file("../keystore.properties").asFile
  if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(prop: String, env: String): String? =
  keystoreProps.getProperty(prop)?.trim()?.takeIf { it.isNotEmpty() }
    ?: System.getenv(env)?.trim()?.takeIf { it.isNotEmpty() }

val releaseKeystorePath = signingValue("storeFile", "KEYSTORE_PATH")
val releaseStorePassword = signingValue("storePassword", "STORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "KEY_ALIAS") ?: "upload"
val releaseKeyPassword = signingValue("keyPassword", "KEY_PASSWORD")
val hasReleaseSigning =
  releaseKeystorePath != null &&
    file(releaseKeystorePath).exists() &&
    releaseStorePassword != null &&
    releaseKeyPassword != null

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    // applicationId atual do app que já funcionou no celular. Trocar exige
    // reinstalar uma vez — decisão do Andrey antes de distribuir (KEYSTORE.md).
    applicationId = "com.aistudio.meetingpanel.mpctrl"
    minSdk = 24
    targetSdk = 36
    versionCode = mpVersionCode
    versionName = mpVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    // Só PT/EN (idiomas do projeto): corta recursos de libs em dezenas
    // de locales. ABIs de celular/tablet reais (sem x86 de emulador).
    resConfigs("pt", "en")
    // APK de usuário só ARM (leve). O job de emulador do CI passa
    // -PmpEmulatorAbi=true pra incluir x86_64 e instalar no AVD;
    // nunca entra no release que o Andrey baixa.
    val emulatorAbi = providers.gradleProperty("mpEmulatorAbi").orNull == "true"
    ndk {
      abiFilters +=
        if (emulatorAbi) listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        else listOf("arm64-v8a", "armeabi-v7a")
    }

    buildConfigField("String", "MP_VERSION_NAME", "\"$mpVersionName\"")
    buildConfigField("long", "MP_BUILD_RUN_ID", "${mpBuildRunId}L")
    buildConfigField("String", "MP_BUILD_SHA", "\"$mpBuildSha\"")
    buildConfigField("String", "MP_BUILD_SOURCE", "\"$mpBuildSource\"")
  }

  signingConfigs {
    // Assinatura de teste estável (ver comentário acima).
    getByName("debug") {
      // Chave versionada em base64 (texto); decodifica p/ build/ na configuração.
      val ks = layout.buildDirectory.file("test-signing.keystore").get().asFile
      if (!ks.exists()) {
        ks.parentFile.mkdirs()
        ks.writeBytes(
          Base64.getMimeDecoder().decode(
            project.layout.projectDirectory.file("../test-signing.keystore.b64").asFile.readText()
          )
        )
      }
      storeFile = ks
      storePassword = "android"
      keyAlias = "meetingpanel-test"
      keyPassword = "android"
    }
    if (hasReleaseSigning) {
      create("release") {
        storeFile = file(releaseKeystorePath!!)
        storePassword = releaseStorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
      }
    }
  }

  buildTypes {
    release {
      // R8 + shrink: meta ≤15 MB. Regras em proguard-rules.pro; libs
      // (Compose/CameraX/serialization) trazem consumer rules próprias.
      isMinifyEnabled = true
      isShrinkResources = true
      isCrunchPngs = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig =
        if (hasReleaseSigning) {
          signingConfigs.getByName("release")
        } else {
          signingConfigs.getByName("debug")
        }
    }
    debug {
      // Mesma chave de teste estável do release sem secrets.
      isMinifyEnabled = false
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
    unitTests {
      isIncludeAndroidResources = true
      // Robolectric (SDK 36) + Compose + icons-extended estouram o heap
      // padrão de 512m do worker de teste no CI (OOM/morte do worker).
      all { it.maxHeapSize = "2g" }
    }
  }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
  packaging {
    resources {
      excludes += setOf(
        "/META-INF/{AL2.0,LGPL2.1}",
        "META-INF/DEPENDENCIES",
        "META-INF/LICENSE*",
        "META-INF/NOTICE*",
      )
    }
  }
}

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.camera.camera2)
  implementation(libs.androidx.camera.core)
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  // Ícones Rounded usados nas telas existentes; o R8 remove os não usados.
  // Shell novo usa ícones de traço próprios (ui/shell/StrokeIcons.kt).
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.window.size)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.core.splashscreen)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.mlkit.barcode.scanning)
  implementation(libs.zxing.core)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.okhttp)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui)

  testImplementation(platform(libs.androidx.compose.bom))
  testImplementation(libs.androidx.compose.ui.test.junit4)
  // Host tests (Robolectric) também precisam da ComponentActivity do
  // ui-test-manifest no manifest que o Robolectric lê; só em
  // debugImplementation ela entra no APK debug, não no classpath/manifest
  // de teste de forma garantida em todas as variantes.
  testImplementation(libs.androidx.compose.ui.test.manifest)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)

  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)

  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}

// Robolectric baixa o android-all em tempo de teste pelo fetcher próprio
// (Maven Central direto, sem retry/cache do Gradle): uma falha de rede
// derruba todas as classes Robolectric de uma vez (run 222). Quem baixa
// é o Gradle (retry + cache); o Robolectric lê a cópia local offline.
// Atualizar o pin JUNTO com a versão do Robolectric/SDK dos testes.
val robolectricAndroidAll by configurations.creating
dependencies {
  robolectricAndroidAll("org.robolectric:android-all-instrumented:16-robolectric-13921718-i7")
}
val robolectricDepsDir = layout.buildDirectory.dir("robolectric-deps")
val fetchRobolectricAndroidAll by tasks.registering(Copy::class) {
  from(robolectricAndroidAll)
  into(robolectricDepsDir)
}
tasks.withType<Test>().configureEach {
  dependsOn(fetchRobolectricAndroidAll)
  systemProperty("robolectric.dependency.dir", robolectricDepsDir.get().asFile.absolutePath)
  systemProperty("robolectric.offline", "true")
}

// Falha de teste unitário vira anotação do CI (::error::), legível sem
// abrir o log do job: nome do teste + primeira linha da exceção.
// finalizedBy (não gradle.buildFinished): buildFinished é incompatível com
// configuration-cache=true e a anotação nunca saía; finalizer roda mesmo
// quando a task de teste falha.
val reportAndroidTestFailures by tasks.registering {
  val resultsDir = layout.buildDirectory.dir("test-results/testDebugUnitTest")
  doLast {
    val files = resultsDir.get().asFile
      .listFiles { f -> f.name.startsWith("TEST-") && f.extension == "xml" }
    if (files.isNullOrEmpty()) {
      println("::error title=Teste Android falhou::sem XML de resultados (worker morreu antes de reportar?)")
    }
    files?.forEach { file ->
      val text = file.readText()
      Regex("""<testcase name="([^"]+)" classname="([^"]+)"[^>]*>(.*?)</testcase>""", RegexOption.DOT_MATCHES_ALL)
        .findAll(text)
        .forEach { tc ->
          val failure = Regex("""<(?:failure|error) message="([^"]*)"""")
            .find(tc.groupValues[3])
          if (failure != null) {
            val msg = failure.groupValues[1]
              .replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
              .replace("&amp;", "&").lineSequence().firstOrNull().orEmpty()
              .take(400)
            println("::error title=Teste Android falhou::${tc.groupValues[2]}.${tc.groupValues[1]}: $msg")
          }
        }
    }
  }
}
tasks.withType<Test>().configureEach {
  finalizedBy(reportAndroidTestFailures)
  testLogging {
    events("failed")
    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
  }
}

// Falha do assembleRelease (R8/lint) também vira anotação: lê os relatórios
// que o AGP deixa em build/ (missing_rules, lint, mapping) sem abrir o log.
val reportAndroidReleaseFailure by tasks.registering {
  val buildDir = layout.buildDirectory
  doLast {
    val root = buildDir.get().asFile
    val candidates = listOf(
      "outputs/mapping/release/missing_rules.txt",
      "reports/lint-results-release.txt",
      "intermediates/lint_vital_report_lintModel/release/lintVitalRelease/lint-results-release.txt",
    )
    var found = false
    candidates.forEach { rel ->
      val f = root.resolve(rel)
      if (f.exists() && f.length() > 0) {
        found = true
        f.readLines().filter { it.isNotBlank() }.take(15).forEach { line ->
          println("::error title=Release Android falhou ($rel)::${line.take(400)}")
        }
      }
    }
    // Sem missing_rules/lint: ou sucesso, ou falha antes do R8 — não
    // anotar erro falso em build verde.
  }
}
tasks.matching { it.name in setOf("assembleRelease", "lintVitalRelease", "minifyReleaseWithR8") }
  .configureEach { finalizedBy(reportAndroidReleaseFailure) }
