package com.example.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.R

/** Preview só-debug p/ `android preview render` (Android CLI), sem custo no release. */
@Preview(name = "Launcher icon squircle", widthDp = 108, heightDp = 108, showBackground = true)
@Composable
fun LauncherIconPreview() {
  Box(
    Modifier.size(108.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xFF171512))
  ) {
    Image(
      painter = painterResource(R.drawable.ic_launcher_foreground),
      contentDescription = null,
      modifier = Modifier.fillMaxSize(),
    )
  }
}
