package com.example

import com.example.core.Legal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegalTest {
  @Test
  fun firstRunNeedsAcceptance() {
    assertTrue(Legal.needsAcceptance(null))
    assertTrue(Legal.needsAcceptance(""))
    assertTrue(Legal.needsAcceptance("  "))
  }

  @Test
  fun olderVersionNeedsAcceptanceAgain() {
    assertTrue(Legal.needsAcceptance("2020-01-01"))
  }

  @Test
  fun currentVersionIsAccepted() {
    assertFalse(Legal.needsAcceptance(Legal.TERMS_VERSION))
    assertFalse(Legal.needsAcceptance(" ${Legal.TERMS_VERSION} "))
  }

  @Test
  fun licensesCoverProjectAndAndroidStack() {
    val names = Legal.licenses.map { it.first }
    assertTrue(names.any { it.contains("Meeting Panel") })
    assertTrue(names.any { it.contains("Compose") })
    assertTrue(names.any { it.contains("ML Kit") })
    assertEquals(names.size, names.toSet().size)
    assertTrue(Legal.licenses.all { it.second.isNotBlank() })
  }
}
