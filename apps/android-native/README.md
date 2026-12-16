# Meeting Panel — Android nativo (Kotlin/Compose)

Casca fina em **Kotlin/Compose + WebView**: tela de conexão nativa e o
controle é a `/remote` servida pelo PC na rede local (pareamento por QR,
cookie persistente, SSE). Não embute servidor nem conteúdo da reunião.

Estado: **funcionou no celular do Andrey em 2026-12-14 e está pausado**
por decisão dele — foco é o painel; app é luxo pra depois. O scaffold
Tauri guardado fica em `apps/android/`; este nativo é o que funcionou.
Ver `NOTICE.md`.

## Abrir/rodar (ao retomar)

1. Android Studio: **Open** nesta pasta (`apps/android-native/`).
2. Deixar o Gradle sincronizar e rodar num aparelho/emulador.
3. **Nenhuma chave de API é necessária** — não há `.env` nem chave
   de IA; o app só fala com o PC na rede local.
