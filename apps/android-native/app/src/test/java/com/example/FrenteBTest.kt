package com.example

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.example.ui.remote.findReportActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Frente B: (1) compartilhar/imprimir do relatório precisam da
 * Activity real — contexto localizado não-Activity fazia
 * startActivity/PrintManager falharem atrás do modal;
 * (2) texto do indicador de semana/mídias existe.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR")
class FrenteBTest {
  @Test
  fun reportActivityUnwrapsContextWrapperChain() {
    val activity = ComponentActivity()
    assertSame(activity, activity.findReportActivity())
    assertSame(activity, ContextWrapper(ContextWrapper(activity)).findReportActivity())
  }

  @Test
  fun reportActivityIsNullForNonActivityContext() {
    val app = ApplicationProvider.getApplicationContext<Context>()
    assertNull(app.findReportActivity())
    // Contexto localizado (createConfigurationContext) também não é
    // Activity: é exatamente o caso do idioma forçado.
    val localized = app.createConfigurationContext(app.resources.configuration)
    assertNull(localized.findReportActivity())
  }

  @Test
  fun refreshInProgressStringExists() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertTrue(context.getString(R.string.refresh_in_progress).isNotBlank())
    assertEquals(
      "Atualizando semana e baixando mídias…",
      context.getString(R.string.refresh_in_progress),
    )
  }
}
