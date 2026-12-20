// Top-level build file. Sem plugins de nuvem (Firebase/secrets do scaffold
// AI Studio removidos: o app não usa nenhum dos dois).
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.kotlin.serialization) apply false
}
