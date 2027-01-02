# Meeting Panel — Android nativo (Kotlin/Compose)

Controle remoto nativo do Meeting Panel: conexão/pareamento e telas
100% nativas Kotlin/Compose, sem WebView (`/remote` web só como
reserva), em paridade de operação com o painel (faltam TalkBack auditado em aparelho e blur real) — Início, Roteiro, Mídias, Partes
e Mais, sem recarregar entre abas. Histórico e ritmo, busca rápida local (ação ao
vivo só com confirmação), modo só-temporizador em tela cheia com
vibração opt-in ao zerar, atalhos do ícone que só abrem telas,
widget da tela inicial (sem IP), botões de volume opt-in, prévia
aproximada do overlay e pull-to-refresh em Partes/Mídias (só
`GET /api/state`; no Histórico o gesto disputaria o dismiss da
folha, lá continua o botão). Idioma do app vale dentro de toda
folha/diálogo e o cabeçalho das folhas é o padrão
`SheetHeaderRow`. Strings PT/EN 1100/1100; CI run 229 é a do
bloco 42 (só baixar com verde conferido). Self-update nos canais
Estável/Teste/Alpha com SHA-256 fail-closed, igual ao painel, com
animação de instalação. Não embute servidor nem conteúdo da reunião.
Código em 2.8.0 (em desenvolvimento; pública 2.7.0). **Qual APK é
qual:** o que o CI publica hoje, sem os secrets da keystore
definitiva, é o **Alpha de teste debug-signed** (chave de teste
estável `test-signing.keystore.b64`, artefato
`meetingpanel-android-debug-signed`) — não é o APK de release. O
**APK de release** (`meetingpanel-android.apk`, canais
Estável/Teste, e o Alpha oficial `meetingpanel-android-latest`) só
existe quando os secrets da chave definitiva do Andrey estiverem
no CI; trocar de assinatura exige reinstalar uma vez. Detalhe:
`KEYSTORE.md`.

Plano e fases: `docs/REMOTE-ANDROID-NATIVO.md`. Paridade com o painel:
`PARIDADE.md`. Assinatura do APK: `KEYSTORE.md` (passo do Andrey).

## Estrutura (KMP-ready)

- `core/` — política pura sem Android (update, abas, voltar); testável na JVM.
- `ui/` — Compose: tema com tokens do painel/Astryx, shell glass, telas.
- `system/` — tile QS, widget, notificação ao vivo, biometria, atalhos.
- `update/` — cliente GitHub, download+SHA-256, PackageInstaller.
- `network/` + `data/` — LAN/pareamento e preferências locais.

## Abrir/rodar

1. Android Studio: **Open** nesta pasta (`apps/android-native/`).
2. Gradle sincroniza sozinho; rode num aparelho/emulador.
3. Nenhuma chave de API é necessária. Release assinado: ver `KEYSTORE.md`.
