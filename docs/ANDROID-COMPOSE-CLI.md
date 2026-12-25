# Android CLI + Compose — dicas atuais e prioridade (2026-12-25)

Fontes: @androiddev (vídeos/posts), Android Developers Blog
(Android CLI/skills, 2026-12-15; Compose novembro/2026) e skills
oficiais já instaladas (`android-cli`, `jetpack-compose-performance`,
`adaptive`).

## Estado nosso

- Compose nativo Kotlin, BOM `2026.06.01`, Material 3, Media3,
  `compileSdk 36.1`, Kotlin 2.4.21. Sem ConstraintLayout/MotionLayout.
- Android CLI 1.1.17205650 em `~/workspace/android-toolchain/bin/android`
  (sempre `--no-metrics`): `preview`, `analyze`, `docs`, `skills`,
  `layout`/`screen`/`input`, `profiler` disponíveis; emulador local
  segue sem KVM (prova no CI, branch `emulador`).

## Aplicado (bloco 26)

- Listas lazy com `key` primitiva + `contentType` em todas
  (Mídias/Partes/Roteiro/cânticos): reuso de slots na rolagem.
- `@Preview` só-debug do ícone (`LauncherIconPreview`) p/
  `android preview render` gerar PNG sem emulador/IDE.
- Ícone adaptive dentro da safe zone (ver CHANGELOG bloco 26).

## Prioridade seguinte (exige upgrade, testar em bloco próprio)

1. **BOM 2026.11.01 / Compose 1.13 / Material 3 1.5**: exige
   `compileSdk 37.1` (Kotlin já ≥2.2). Só com SDK 37.1 no CI/local
   e bateria completa — Slider vira `SliderState` (quebra de fonte),
   clique ganha som do sistema, `onFocusedBoundsChanged` vira no-op.
2. **Grid/FlexBox estáveis (1.13)**: paisagem de Partes
   (No ar × botões), temporizador, LT1–LT4, Anterior/Próxima com
   fonte grande. FlexBox sucede FlowRow/FlowColumn.
3. **SliderState (M3 1.5)**: slider de mídia sem brigar com o
   servidor durante o arrasto.
4. **Auditoria backwards writes** (`onSizeChanged` em
   barras/miniplayer/Partes) com a skill de performance: medir
   antes, sem capar aparelho simples. `computedStateOf` (1.13)
   p/ condições simples de estado rápido.
5. **Blur progressivo (1.13)**: só borda das barras glass, com
   fallback e teste de FPS; nunca no conteúdo.

## Fora (filtrado)

XR/óculos, agentes no Android Studio, passkeys, Crashlytics/
telemetria p/ nuvem, Play/foldable p/ jogos: não servem ao uso
local, sem custo e sem telemetria do projeto.
