# Meeting Panel — Android nativo (Kotlin/Compose)

Controle remoto nativo do Meeting Panel: conexão/pareamento nativos e,
na fase 2, shell glass com 4 destinos (Início · Partes · Mídias/Lower ·
Mais) sobre o `/remote` servido pelo PC — sem recarregar entre abas.
Self-update nos canais Estável/Teste/Alpha com SHA-256 fail-closed,
igual ao painel. Não embute servidor nem conteúdo da reunião.

Plano e fases: `docs/REMOTE-ANDROID-NATIVO.md`. Paridade com o painel:
`PARIDADE.md`. Assinatura do APK: `KEYSTORE.md` (passo do Andrey).

## Estrutura (KMP-ready)

- `core/` — política pura sem Android (update, abas, voltar); testável na JVM.
- `ui/` — Compose: tema com tokens do painel/Astryx, shell glass, telas.
- `system/` — tile QS, notificação ao vivo, biometria, atalhos.
- `update/` — cliente GitHub, download+SHA-256, PackageInstaller.
- `network/` + `data/` — LAN/pareamento e preferências locais.

## Abrir/rodar

1. Android Studio: **Open** nesta pasta (`apps/android-native/`).
2. Gradle sincroniza sozinho; rode num aparelho/emulador.
3. Nenhuma chave de API é necessária. Release assinado: ver `KEYSTORE.md`.
