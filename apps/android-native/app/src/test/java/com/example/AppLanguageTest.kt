package com.example

import androidx.test.core.app.ApplicationProvider
import com.example.ui.AppLanguage
import com.example.ui.str
import com.example.ui.withAppLanguage
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Bloco 8: idioma do app (sistema/PT/EN) sem recreate. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR")
class AppLanguageTest {

  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

  @Test
  fun normalizeRejectsUnknown() {
    assertEquals("system", AppLanguage.normalize(null))
    assertEquals("system", AppLanguage.normalize("fr"))
    assertEquals("pt", AppLanguage.normalize("pt"))
    assertEquals("en", AppLanguage.normalize("en"))
  }

  @Test
  fun localeForChoices() {
    assertEquals("pt-BR", AppLanguage.localeFor("pt").toLanguageTag())
    assertEquals("en", AppLanguage.localeFor("en").language)
    assertEquals(Locale.FRENCH, AppLanguage.localeFor("system", Locale.FRENCH))
  }

  @Test
  fun localizedContextResolvesStrings() {
    val en = context.withAppLanguage("en")
    val pt = context.withAppLanguage("pt")
    assertEquals("More", en.str(R.string.shell_tab_more))
    assertEquals("Mais", pt.str(R.string.shell_tab_more))
    assertEquals("Song 49", en.str(R.string.song_label_plain, 49))
    assertEquals("Cântico 49", pt.str(R.string.song_label_plain, 49))
    assertNotEquals(en.str(R.string.guided_show_cover), pt.str(R.string.guided_show_cover))
  }

  @Test
  fun systemKeepsBaseContext() {
    assertEquals(context, context.withAppLanguage("system"))
  }
}
