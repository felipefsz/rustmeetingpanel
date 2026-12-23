package com.example

import com.example.core.playbackSpeedForDrift
import org.junit.Assert.assertEquals
import org.junit.Test

/** Bloco 23: deadband maior = sem judder de velocidade no sync. */
class Bloco23Test {
  @Test
  fun deadband250() {
    assertEquals(1.0f, playbackSpeedForDrift(250L))
    assertEquals(1.0f, playbackSpeedForDrift(-250L))
  }
}
