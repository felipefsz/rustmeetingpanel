# Android nativo (Kotlin/Compose)

Base da IA do Google (validada por Andrey no celular em 2026-12-14),
reescrita em blocos sobre o plano `docs/REMOTE-ANDROID-NATIVO.md`:
controle 100% nativo Kotlin/Compose sem WebView (`/remote` web só como
reserva), fundação enxuta com R8, self-update Estável/Teste/Alpha com
SHA-256 fail-closed e animação de instalação, onboarding/termos na
primeira abertura, circuito automático ao escolher a congregação,
relatório da reunião em PDF com o layout do PC e paridade de tokens
com o painel (`PARIDADE.md`). Scaffold Tauri continua guardado em
`apps/android/`.

Ícone: logo B (adaptive icon vetorial em `res/drawable/`).
