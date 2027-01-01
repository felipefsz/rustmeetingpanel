# Meeting Panel — Android nativo (Kotlin/Compose)

Controle remoto nativo do Meeting Panel: conexão/pareamento e telas
100% nativas Kotlin/Compose, sem WebView (`/remote` web só como
reserva), em paridade de operação com o painel (faltam widget, TalkBack auditado em aparelho e blur real) — Início, Roteiro, Mídias, Partes
e Mais, sem recarregar entre abas. Busca rápida local (ação ao
vivo só com confirmação), modo só-temporizador em tela cheia com
vibração opt-in ao zerar e atalhos do ícone que só abrem telas. Self-update nos canais
Estável/Teste/Alpha com SHA-256 fail-closed, igual ao painel, com
animação de instalação. Não embute servidor nem conteúdo da reunião.
Código em 2.8.0 (em desenvolvimento; pública 2.7.0); APK atual sai
debug-signed enquanto não há secrets da keystore definitiva.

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
