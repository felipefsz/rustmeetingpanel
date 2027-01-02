# HANDOFF — Meeting Panel Android (para a IA do Google / Android Studio)

> **Histórico (2026-12-14) — superseded:** este dossiê descreve o estado
> da época (branch `rust-migration`, PowerShell ainda oficial). Hoje o
> **Rust é o oficial na `main`** (desde a v2.0.0), o app que funcionou é o
> **nativo Kotlin/Compose sem WebView** em `apps/android-native/`
> (caminho ativo, em paridade com o painel; este scaffold Tauri ficou
> guardado) e as URLs
> são limpas: `/panel`, `/overlay`, `/app`, `/remote` (`.html` ainda
> aceito). Leia o restante como registro histórico, não como instrução atual.

> **Para quem é este arquivo:** uma IA de desenvolvimento (Google AI Studio,
> Gemini no Android Studio, ou similar) que vai continuar o app Android do
> Meeting Panel a partir do scaffold em `apps/android/`. Leia este dossiê
> inteiro antes de escrever código. Ele resume o projeto, a arquitetura já
> decidida, o contrato com o servidor, as regras de segurança e de design, o
> que já existe, o que falta e como saber que terminou.
>
> **Fontes da verdade no repositório** (em caso de conflito, elas vencem este
> resumo): `AGENTS.md` (regras do repo), `docs/APP-PLAN.md` (decisões de
> arquitetura), `docs/API-INVENTORY.md` (rotas), `SECURITY.md`,
> `docs/ASTRYX-ADOPTION.md` + `docs/UI-KIT.md` + `DESIGN.md` (design),
> `apps/android/README.md` (build/assinatura), e o código citado ao longo
> do texto. Estado descrito: 2026-12-14, branch `rust-migration`, 95/95
> testes Rust verdes, LAN + pareamento validados no PC/celular do dono.

---

## 1. O projeto em 1 minuto

**Meeting Panel** é um painel local para controlar reuniões das Testemunhas
de Jeová no OBS Studio (projeto pessoal do Andrey, **não é produto oficial
JW**; segue a mesma linha editorial, com inspiração em jw.org/wol.jw.org).

- Um servidor roda **no PC do operador** (Windows), escuta em
  `127.0.0.1:9387` por padrão e serve: painel de operação (`/panel.html`),
  overlay para o OBS (`/overlay.html`), janela do app (`/app.html`) e o
  controle remoto mobile (`/remote` + `/pair`).
- Dois backends com o **mesmo contrato de API**: PowerShell (oficial até o
  corte ser aprovado) e Rust (exe único ~8,7 MB, branch `rust-migration`,
  já equivalente). O frontend é HTML/CSS/JS puro, sem framework de runtime,
  compartilhado pelos dois.
- O servidor baixa e monta a semana (programa, cânticos, capas, mídias de
  fontes oficiais JW/WOL), controla cronômetro, capa, partes, vídeos,
  lower thirds (nomes), QR codes e a linha do tempo/ritmo da reunião.
- **O app Android é só um controle remoto**: ele não embute servidor, não
  baixa conteúdo JW, não guarda a reunião. Ele conecta no PC pela rede
  local (Wi-Fi), pareia por QR e opera o essencial de pé, com uma mão:
  cronômetro, capa/ocultar, partes, cânticos e lower thirds.

Usuário típico: operador leigo, durante a reunião, olhando para a sala —
não para a tela. Cada passo extra (digitar IP, aceitar certificado,
instalar fora da loja) derruba a adoção. O pareamento é o produto:
**QR na tela do PC → câmera → já controla**.

## 2. Arquitetura decidida (não reabrir sem motivo forte)

**Um frontend só, três cascas** (`docs/APP-PLAN.md`): navegador → janela
desktop (wry/Tauri) → Tauri Android. Nada de reescrever a UI em
Flutter/Kotlin/egui/Slint: o `/remote` já é o produto mobile, testado, e
cada reescrita duplicaria manutenção para sempre. O modelo de referência
é o ArtCraft (núcleo Rust + UI web em casca fina Tauri).

O app Android é uma **casca Tauri 2 fina**:

1. Abre uma tela de conexão local (`apps/android/dist/index.html`).
2. Valida o endereço do PC (só IP privado/loopback literal, porta 9387).
3. Navega a webview para a **origem do servidor**:
   `http://<ip-lan>:9387/pair?token=…` (parear) ou `/remote` (já pareado).
4. A partir daí tudo é o `/remote` servido pelo PC: URLs relativas, cookie
   de sessão pareada e SSE funcionam como no navegador, **sem CORS, sem
   mudar a API, sem duplicar lógica**.

Consequências práticas:

- Melhorias de UX do controle remoto acontecem em `src/web/remote.html`
  (servido pelo PC), não no APK. O APK muda raramente: conexão, QR nativo,
  deep link, ícones, permissões.
- O cookie `meetingpanel_session` da webview persiste entre aberturas —
  parear é uma vez por sessão (ver TTLs na §5).
- HTTP na LAN não é *secure context*: service worker/PWA não instala de
  forma confiável — é exatamente por isso que o APK existe. Não tente
  "resolver" com certificado autoassinado no app.

### Estrutura atual de `apps/android/`

```
apps/android/
  README.md                  build, pré-requisitos, assinatura, fluxo
  HANDOFF-GOOGLE-AI.md       este arquivo
  .gitignore                 gen/, target/, *.keystore, keystore.properties
  dist/index.html            tela de conexão Astryx mobile: QR nativo, deep
                             link, PCs salvos c/ sonda, passos 1-2-3, offline
  app-icon.svg               fonte do ícone (barras das seções, #171512)
  android-overrides/         network security config + snippet do manifest
                             p/ reaplicar após regenerar o gen/
  src-tauri/
    Cargo.toml               tauri 2, serde; crate isolado do servidor
    tauri.conf.json          id app.meetingpanel.remote, minSdk 24, CSP
    build.rs, src/main.rs, src/lib.rs   run() mínimo, sem lógica de negócio
    capabilities/default.json           core + event + deep-link + barcode-scan
                                       (nenhuma API de arquivo/shell)
    gen/                     GERADO por `cargo tauri android init` (não versionar)
```

Fora do scaffold, o que o app usa já existe no servidor:
`src/web/remote.html`, `src/web/pair.html`, `src/web/manifest.webmanifest`,
`src/web/sw.js`, ícones gerados em runtime (`src/icons.rs`),
`src/auth.rs` (middleware LAN), `src/pairing.rs` (QR/sessões),
`src/events.rs` (SSE).

## 3. Como rodar / primeiro build

Pré-requisitos e comandos completos estão em `apps/android/README.md`.
Resumo: Android Studio (SDK 34+, NDK side-by-side, command-line tools),
JDK 17, Rust + alvos Android, Tauri CLI 2, variáveis `ANDROID_HOME`,
`NDK_HOME`, `JAVA_HOME`. Depois:

```sh
cd apps/android
cargo tauri android init        # gera src-tauri/gen/android (descartável)
cargo tauri android dev         # emulador ou celular com depuração USB
cargo tauri android build --apk # APK release (assinatura no README)
```

Dois ajustes obrigatórios no projeto gerado (reaplicar após regenerar o
`gen/`, ou migrar para config/plugin quando sair do scaffold):

1. Network security config de `android-overrides/` no `<application>` do
   `AndroidManifest.xml` — o servidor do PC é `http://` na LAN. **Limite
   real:** o Android não restringe cleartext por faixa de IP
   (`<domain-config>` só casa hostname/IP literal exato, sem CIDR, e o IP
   do PC é dinâmico/desconhecido no build). No nível do SO o HTTP fica
   liberado em geral; a restrição efetiva é do app (validação na tela de
   conexão + guard de navegação no Rust, §5.7). Não prometa "cleartext só
   para IPs privados" via XML: isso não existe na plataforma.
2. Permissão `INTERNET` presente (o template já traz; conferir).

> ⚠️ **O scaffold ainda não foi compilado** (ambiente sem Android SDK).
> O primeiro build é o passo de validação, feito com o Andrey no Android
> Studio. Se algo do Tauri 2 mudou (CLI, config, plugins), ajuste o
> scaffold — mas preserve as decisões das §2, §5, §6 e §9.

Para testar de verdade é preciso o servidor Rust rodando no PC com a LAN
ligada: janela do app → **Ligar rede local → encerrar e reabrir o
programa** (a LAN só vale ao reiniciar; sem isso o botão do QR fica
desabilitado) → gerar QR → celular no mesmo Wi-Fi. Firewall do Windows:
liberar só em rede privada. Emulador: o host é `10.0.2.2`, mas o servidor
exige Host IP privado e sessão pareada — prefira celular físico no mesmo
Wi-Fi para o teste de pareamento.

## 4. Contrato com o servidor (o que o app pode usar)

Base: `http://<ip-privado-do-pc>:9387`. Sem CORS (de propósito). Erros da
API: HTTP 4xx com JSON `{ok:false, error:"<mensagem pt-BR>", errorCode:"<código>"}`;
método errado em rota conhecida = 405 `methodNotAllowed` + `allowedMethods`;
`/api/*` desconhecida = 404 JSON. Inventário completo: `docs/API-INVENTORY.md`
(50 rotas `/api/*`, 55 pares método+rota — contagem conferida em 2027-01-02; o número antigo deste handoff era 36); abaixo, só o subconjunto que o celular enxerga.

### 4.1 Pareamento

| Passo | Chamada | Detalhes |
|---|---|---|
| PC gera código | `POST /api/pair/token` `{role?}` | **Só localhost** (janela do app). Papel fixado pelo PC: `view` (padrão) ou `operate`. Token de uso único, TTL 5 min, só o hash SHA-256 fica no servidor. Devolve `{role, token, url:"http://<ip>:9387/pair?token=…", expiresInSeconds:300}`. LAN desligada = 409. |
| Celular pareia | `POST /api/pair/claim` `{token, deviceName}` | Público na LAN (é o fluxo do QR). Papel vem do token — qualquer `role` enviado pelo cliente é ignorado. Rate-limit 5 tentativas/min por IP (429 `rateLimited`). Sucesso: `Set-Cookie: meetingpanel_session=…; Path=/; HttpOnly; SameSite=Lax; Max-Age=<ttl>` + JSON `{ok, deviceId, sessionToken, role, sessionExpiresAt}`. |
| PC lista/revoga | `GET /api/pair/devices`, `DELETE /api/pair/devices/{id}` | Só localhost. O app **não** chama isso. |

A página `/pair?token=…` (`src/web/pair.html`) já faz o claim: pede o nome
do aparelho (máx. 60 chars, padrão "Celular"), mostra erro/expirado e
redireciona para `/remote`. O app só precisa chegar nela com o token.

### 4.2 Papéis e TTLs (regra do servidor, `src/pairing.rs`)

- **`view` (só ver):** sessão de **30 dias**, somente leitura.
- **`operate` (operar):** sessão de **12 horas** — poderoso e a LAN é HTTP
  sem criptografia; expirou, gera novo QR no PC. Sessões `operate` antigas
  de 30 dias são cortadas em 12 h na autenticação.
- Sem sessão: 401 `pairingRequired`. Papel insuficiente: 403 `viewOnly`.
  Rota só-do-PC: 403 `localhostOnly`. Host inválido: 403 `forbidden`.

### 4.3 Leitura (papel `view` e `operate`)

Allowlist remota (`src/auth.rs::is_view_api`) + estáticos/`/cache/*`:

- `GET /api/health` — `{appId:"meetingpanel", …}` (identidade do servidor).
- `GET /api/state` — estado completo (JSON). Suporta `ETag`/`If-None-Match`
  → 304. É a fonte de tudo que o `/remote` mostra (ver §4.5).
- `GET /api/events` — **SSE** (ver §4.4). É o canal principal.
- `GET /api/video/state` — telemetria de vídeo (ETag próprio).
- `GET /api/calendar`, `GET /api/languages`, `GET /api/song-catalog`,
  `GET /api/preflight` — leitura auxiliar (o `/remote` atual não usa).

### 4.4 SSE — `GET /api/events` (`src/events.rs`)

- Ao conectar, o servidor manda **imediatamente** um snapshot completo:
  evento nomeado `state`, `id` = revision, `data` = JSON do estado.
  Reconectar não precisa de replay: o snapshot novo substitui tudo.
- Cada mutação publica **um** snapshot pré-serializado compartilhado
  (clientes lentos coalescem para o mais recente; sem clone por cliente).
- Telemetria de vídeo (sem bump de revision) vai como evento pequeno
  `video` com `{"revision":N,"video":{…}}`, no máximo 1×/segundo tocando.
- Evento nomeado `ping` (`data:"heartbeat"`) a cada **15 s** — é o sinal
  do watchdog: **35 s de silêncio = stream congelado** (half-open não
  dispara erro). O cliente deve fechar, cair para polling e reconectar.
- Headers: `Cache-Control: no-cache`, `x-accel-buffering: no`.
- **Fallback:** polling `GET /api/state` a cada 3 s quando o SSE cai.
  Primeiro snapshot após (re)conexão aceita revision menor (restart/reset
  do servidor); respostas comuns com revision menor são stale e devem ser
  descartadas (sem SSE, 3 polls concordantes aceitam a regressão).
- Não há teto de conexões SSE ainda (pendência registrada) — não abra
  várias conexões por aparelho.

### 4.5 Estado (`GET /api/state`) — campos que o mobile usa

O estado é um JSON grande (contrato `apiVersion 3`, `schemaVersion 9`);
o `/remote` lê só um subconjunto — copie esse comportamento, não invente
outro modelo:

- `revision` (número monotônico; ver regra de stale acima).
- `meeting`: `dateRange`, `publication.label|title`, `program[]`
  (`id`, `title`, `duration`), `openingSong`, `songs[]`,
  `watchtower.songs[]`, `mediaLibrary[]` (itens com `role` contendo
  "song", `number`, `occurrence`, `id`/`sourceId`, `url`/`videoUrl`,
  `poster`/`videoPoster`, `duration`). Cântico de abertura pode duplicar
  o primeiro da lista — a deduplicação está em `remote.html::songs()`,
  reuse a lógica.
- `timer`: `status` (`running`/…), `startedAt` (ISO; **fonte da verdade**
  do relógio — o cliente extrapola localmente a 250 ms, sem pedir o tempo
  ao servidor), `durationSeconds`, `remainingSeconds`, `elapsedSeconds`,
  `displayMode` (`stopwatch` = cronômetro crescente; senão regressivo).
- `overlay`: `visible`, `mode` (`cover|part|timer|qr|…`), `activePartId`,
  `selectedPartId`, `video` (`url`, `title`, `playing`, `sessionId`,
  `sourceId`), `speakers[]` (`name`, `description`),
  `activeSpeakerIndices[]`.

### 4.6 Comandos (só papel `operate`)

POSTs remotos exigem **sinal anti-CSRF**: `Content-Type: application/json`
(ou header `X-MeetingPanel-Action`) **e** `Origin` do mesmo host quando
presente. Sem isso: 403 `csrfRejected`. Resposta de sucesso traz o estado
novo (`{ok, state}` ou o estado cru) — aplique direto, sem refetch.

| Rota | Corpo (exemplos reais do `/remote`) |
|---|---|
| `POST /api/timer` | `{action:"start"\|"pause"\|"reset"}` |
| `POST /api/action` | `{action:"cover"\|"hide"\|"part"\|"nextCue", partId?}` — `part` exibe a parte; tocar na parte ativa manda `hide`; `nextCue` = próxima deixa |
| `POST /api/video` | `{action:"play", id, sourceId, url, title, poster, duration, sectionKey:"song"}` · `{action:"pause"\|"resume"\|"stop", sessionId}` |
| `POST /api/speaker` | `{action:"toggle", index}` (lower third liga/desliga) |
| `POST /api/notification` | permitido ao `operate`; o `/remote` atual não usa |

Regras de domínio que o cliente **não** deve reimplementar (o servidor
decide): comentários iniciais de 1 min nas duas reuniões; capa automática
após o delay configurado ao iniciar o cronômetro; cântico conta do play;
parte só conta fora do overlay; timeline com relógio próprio (o
cronômetro dos cards não manda no ritmo). O mobile só envia a intenção e
reflete o estado que volta.

### 4.7 O que o celular NUNCA acessa (localhost-only, mesmo `operate`)

Pareamento admin (`/api/pair/token`, devices/revoke), `/api/settings`,
uploads (`/api/media/upload`, `/api/video/upload`), `/api/media`,
`/api/refresh`, `/api/catalog/refresh`, `/api/program`,
`/api/meeting-type`, `/api/weekend-opening-song`, importação de playlist
(`/api/import-playlist*`), `/api/obs/password`, `/api/update/*`,
`/api/shutdown`, `/api/app/status`, `POST /api/state`, `/app.html` e
`/overlay.html`. Se o app precisar de algo daqui, o desenho está errado:
isso é trabalho do PC. Não peça para afrouxar `auth.rs`.

Sem sessão, o remoto só alcança: `/pair`, `/pair.html`,
`POST /api/pair/claim`, `/favicon.ico` e os assets da página de
pareamento (`/ui-kit.css`, `/manifest.webmanifest`, `/icons/*`).

## 5. Segurança — regras inegociáveis

Fonte: `SECURITY.md`, `src/auth.rs`, `src/pairing.rs`,
`AGENTS.md`. Resumo operacional para o app:

1. **LAN é opt-in e desligada por padrão** (`settings.lanEnabled`, vale ao
   reiniciar). O app não liga nada no PC; se não conecta, a orientação é
   ligar a rede local na tela do app do PC e reiniciar o programa.
2. **Só rede local, só IP literal privado.** A tela de conexão aceita
   apenas IP privado/loopback/link-local (10/8, 172.16/12, 192.168/16,
   127/8, 169.254/16) na porta 9387, e o servidor repete a checagem no
   `Host` (domínio = DNS rebinding = recusado). Não aceite domínio, IP
   público, outra porta, nem "descoberta" que varra a rede sem o usuário
   pedir. Nada de expor o painel à internet: não há autenticação para
   exposição pública nem TLS próprio.
3. **HTTP sem criptografia na LAN** — risco conhecido e avisado na tela do
   PC. Por isso: `operate` dura 12 h, `view` 30 dias, revogação é no PC,
   e o app deve mostrar esse aviso ao parear com papel de operar
   ("só Wi-Fi de confiança"). Não prometa segurança que o transporte não
   tem; não guarde o token de pareamento (uso único, 5 min) em log,
   analytics ou histórico.
4. **Sessão:** cookie `HttpOnly; SameSite=Lax` (ou `Authorization: Bearer`
   — o servidor aceita os dois; o fluxo web usa cookie). Se um dia o app
   guardar `sessionToken` fora da webview, use armazenamento seguro do
   Android (Keystore/EncryptedSharedPreferences), nunca texto puro, e
   apague ao desparear/expirar. Nunca ecoe token em UI/log.
5. **CSRF:** todo POST remoto com `Content-Type: application/json` (ou
   `X-MeetingPanel-Action`) e `Origin` do mesmo host. Não adicione headers
   CORS em lugar nenhum; o servidor não os envia de propósito.
6. **Capabilities Tauri mínimas:** hoje só `core:default`. Cada plugin novo
   (câmera/QR, deep link, haptics) entra com permissão mínima e
   justificativa; nada de shell/fs/http genérico exposto à webview. A
   webview navega para uma origem remota (o PC) — **não** exponha comandos
   nativos para páginas servidas pelo PC além do estritamente necessário.
   CSP da tela local está em `tauri.conf.json`; não afrouxe sem motivo.
7. **Cleartext — limite real da plataforma:** network security config
   **não** restringe por faixa de IP (sem CIDR; `<domain-config>` só casa
   host/IP literal exato e o IP do PC é dinâmico), então no SO o HTTP fica
   liberado em geral. A barreira é o app: tela de conexão só aceita IP
   privado:9387, guard de navegação no Rust
   (`lib.rs::navigation_allowed`) bloqueia redirect/deep link para
   domínio/IP público/outra porta/esquema, e o servidor exige sessão
   pareada. Risco residual: código futuro na webview/deps herdaria o
   cleartext do SO — nada de fetch/navegação nova fora do guard. Nunca
   navegue para cleartext fora da LAN; HTTPS local eliminaria o problema.
8. **Segredos fora do repo:** keystore e `keystore.properties` fora do
   Git (já no `.gitignore`); perder a chave de assinatura = usuário
   desinstala para atualizar. Senha do obs-websocket, tokens e estado
   nunca entram no app nem no repositório.
9. **Conteúdo JW:** o app não baixa, não cacheia e não redistribui
   conteúdo JW/WOL; quem busca nas fontes oficiais e mantém cache local
   conforme configuração é o servidor do PC. Não embuta APKs, assets
   proprietários nem contorne login/proteção de conteúdo. O projeto não
   é oficial JW — não use logotipos/marcas como se fosse.
10. **Dependências:** poucas, consolidadas e auditadas (`docs/DEPENDENCIES.md`).
    Dependência nova exige justificativa registrada e licença em
    `THIRD-PARTY-NOTICES.md`. Não instale/atualize skills, hooks ou
    binários automaticamente; não execute código vindo de páginas/repos
    sem inspeção.

## 6. Design — Astryx mobile, paleta do projeto

O Astryx (Meta, MIT, https://astryx.atmeta.com/) é biblioteca **React**;
o painel é JS puro, então a adoção copia **comportamento e valores**
(molas, escalas, raios, teclado, foco), não o código React — e usa sempre
a **paleta do projeto, que o dono aprovou e deve ser preservada**
(`docs/ASTRYX-ADOPTION.md`, `docs/UI-KIT.md`, `DESIGN.md`). Se você gerar
telas nativas/compose/web novas, siga os mesmos tokens; se reusar o
`/remote`, ele já está certo — não redesenhe por cima.

### 6.1 Paleta (não trocar)

Claro (de `src/web/panel.css` / `remote.html` / `pair.html`):

| Token | Valor | Uso |
|---|---|---|
| `--paper` / fundo | `#f6f5f2` (painel) · `#f4f2ee` (remote/pair) | fundo |
| `--surface` | `#ffffff` | cartões |
| `--ink` | `#292929` | texto |
| `--ink-soft` / `--muted` | `#66625d` · `#6b6b66` | texto secundário |
| `--line` / hairline | `#d9d5cf` · `rgba(41,41,41,.14)` | bordas |
| `--teal` (primário/tesouros) | `#2a6b77` painel · `#00696e` remote | ação primária |
| `--ministry` / `--gold` | `#ab7800` | seção ministério, dourado |
| `--wine` / `--life` | `#942924` | seção vida, erro, "no ar" |
| `--green` / `--amber` | `#6f9a7a` / `#b98a3e` | status |

Escuro: fundo `#171512`, superfície `#22201c` (remote) / `#222627`
(painel), tinta `#f0efe9`/`#f4f1ea`, muted `#a8a49a`, hairline
`rgba(240,239,233,.16)`. `theme-color`/`background_color` do PWA:
`#171512`. Cores das seções da reunião: tesouros `#2a6b77`, ministério
`#ab7800`, vida `#942924` (são as três barras do ícone gerado em
`src/icons.rs`). Tema segue o sistema (`color-scheme: light dark`);
não force um tema só.

### 6.2 Tokens Astryx adotados (`src/web/ui-kit.css`)

- **Espaçamento:** escala de 6 px — `--ui-space-0-5:3px`, `1:6px`,
  `1-5:9px`, `2:12px`, `3:18px`, `4:24px`.
- **Raios:** mescla do quadrado original com cantos arredondados —
  `--ui-radius-editorial:2px`, `inner:4px`, `element:8px` (botões/campos),
  `container:12px` (cartões), `full:999px` (selos/pílulas), concêntrico
  `calc(element - space-1)`. Não use raio fora dessa escala.
- **Hairline/sombra:** borda translúcida de 1 px (`--ui-hairline`);
  `--ui-shadow-popover: 0 12px 32px rgba(0,0,0,.24), 0 2px 6px rgba(0,0,0,.12)`;
  cartão com `--ui-shadow-sm`. Tokens de interação (hover/pressed/foco)
  vivem em `body`, não em `:root` (em `:root` congelam no tema claro —
  bug já corrigido, não reintroduza).
- **Movimento:** molas Astryx convertidas (`menuOpen` resposta 0,32 s,
  amortecimento 0,8; `menuClose`, `alert`, `settle`); durações
  press 90 ms, fast 140 ms, skeleton 1400 ms; feedback de pressão
  `scale .98` no toque. **Nunca anime** reprodução, autoplay, seek,
  volume, polling ou sincronização de vídeo. Respeite
  `prefers-reduced-motion` (sem pulso, sem transição).
- **Foco:** anel único `2px solid var(--ui-focus-ring)`, offset 1–2 px;
  foco visível sempre, inclusive com teclado/switch access.

### 6.3 Padrões mobile já estabelecidos (copiar, não reinventar)

Do `/remote` atual — é o padrão de qualidade esperado:

- **Uma mão:** barra do polegar fixa embaixo (Iniciar/Pausar · Capa ·
  Ocultar · Próxima), alvos ≥ 48 px (thumbbar 56 px), `safe-area-inset`
  em tudo, `viewport-fit=cover`, `overscroll-behavior-y:none`.
- **Estado sempre visível:** cabeçalho fixo com selo de conexão
  (Conectando/Conectado/Reconectando, `aria-live`) + selo "No ar: …" /
  "Nada no ar". Offline: faixa `role=alert` "Sem conexão com o PC.
  Reconectando sozinho…" + botão **Tentar agora**; ações desabilitadas
  enquanto caído; reconecta em `online`, ao voltar à aba e no retry.
- **Cronômetro dominante:** 52 px, `tabular-nums`, vermelho quando passa
  do tempo (`-MM:SS`). Relógio local a 250 ms a partir de `startedAt`.
- **Cartões por seção** (Cronômetro, Apresentação, Partes, Cânticos,
  Lower thirds), título de seção 12 px maiúsculo espaçado, item ativo com
  anel teal, estados vazios com texto ("Nenhuma parte carregada." etc.),
  skeleton só durante carregamento real e contido na tela.
- **Anti-toque-duplo:** um POST por vez (`busy`), vibração curta (10 ms)
  no sucesso, erro vira toast `role=alert` acima da thumbbar com a
  mensagem do servidor. Destrutivo (zerar) não pode ser acidente de
  bolso: se redesenhar, confirme ou afaste do polegar.
- **Diálogos no celular viram bottom sheet** (largura toda, sobem com a
  mola `settle`); sem drawer lateral. Toast com ícone por tom, fechar e
  pausa; banner persistente para erro com ação (retry), nunca só toast
  para erro importante.
- **Acessibilidade:** `aria-label`/`aria-live` nos selos, alvos ≥ 44–48 px,
  contraste do texto muted conferido nos dois temas, zoom de 200% sem
  quebrar, nomes de botões iguais aos do painel (pt-BR; i18n em
  `src/web/i18n/pt-BR.json` e `en-US.json` — texto novo de UI entra nos
  catálogos, identificadores/rotas em inglês).
- **Ícones:** SVG único centralizado (viewBox 16, traço 1.8,
  `currentColor`), sem emoji como ícone. Ícone do app: três barras
  arredondadas nas cores das seções sobre `#171512` (gerado em
  `src/icons.rs`; para o APK, gerar 1024×1024 e rodar
  `cargo tauri icon`).

O que **não** fazer no design: trocar a paleta, inventar raio/sombra,
mini-painel completo no celular (quem opera está de pé), esconder o
estado "no ar", animar vídeo/timer, hover como único feedback (touch não
tem hover), skeleton que vaza da tela ou dura para sempre.

## 7. O que já existe (não refazer)

- ✅ Servidor Rust completo: LAN opt-in, middleware de auth por papel,
  pareamento QR (token único 5 min, rate-limit, revogação), SSE com
  watchdog, API de operação, ícones PWA gerados em runtime.
- ✅ `/remote` mobile enxuto e testado (Playwright mobile): timer, capa,
  partes, cânticos sem duplicar abertura, lower thirds, selos de
  conexão/no-ar, thumbbar, offline/retry, anti-toque-duplo.
- ✅ `/pair` com claim, nome do aparelho, erro/expirado, redirect.
- ✅ PWA: manifest (`start_url:/remote`, ícones 192/512/maskable),
  `sw.js` só shell (API/cache sempre rede; registra só em secure context).
- ✅ Tela do app no PC (`/app.html`): ligar LAN, gerar QR com papel,
  dispositivos com visto/expira e revogar, aviso HTTP/prazos.
- ✅ Scaffold Tauri Android (`apps/android/`): tela de conexão Astryx
  mobile validando IP privado/porta, **leitor de QR nativo**
  (`tauri-plugin-barcode-scanner`, só mobile; colar link é fallback),
  **deep link** `meetingpanel://pair?host=<ip>&token=…` e
  `meetingpanel://remote?host=<ip>` (`tauri-plugin-deep-link`, cold start
  + app aberto), PCs salvos com sonda de alcance e esquecer, splash,
  ícone-fonte `app-icon.svg`, overrides Android (network security config
  + manifest), capabilities mínimas, CSP, minSdk 24,
  id `app.meetingpanel.remote`. Nada disso foi compilado ainda — validar
  no primeiro build.
- ✅ Validação real: janela/LAN/QR testados no PC e celular do Andrey.

## 8. O que falta (ordem sugerida)

1. **Primeiro build no Android Studio** com o Andrey: `init`, cleartext,
   rodar no celular físico, parear de verdade, operar uma reunião
   simulada. Corrigir o que o Tauri 2 atual exigir no scaffold.
2. **Validar QR nativo e deep link** já scaffoldados no aparelho real:
   câmera só ao tocar em "Escanear", URL validada com as mesmas regras da
   tela de conexão, colar link/IP como fallback, deep link frio e com o
   app aberto. (App Link só se um dia houver domínio — hoje não há.)
3. **Ícones finais**: exportar PNG 1024 do `app-icon.svg` e rodar
   `cargo tauri icon`; conferir adaptive icon/splash `#171512` e nome
   "Meeting Panel".
4. **Aplicar `android-overrides/`** no projeto gerado (sabendo do limite:
   XML não restringe por faixa de IP, §5.7; a restrição é o guard do app);
   avaliar HTTPS local no futuro (pendência registrada, não
   pré-requisito).
6. **Assinatura e distribuição:** keystore fora do repo, APK direto via
   GitHub Release (sem loja primeiro); documentar instalação
   ("fontes desconhecidas") para leigo. Updater do Tauri é só desktop —
   atualização do APK é manual/release.
7. **Polimento de casca:** voltar (botão/gesto) sem sair do `/remote` por
   acidente, manter tela acordada durante a operação (wake lock opt-in),
   haptics nativos se o plugin for leve, tela de erro quando o PC some
   da rede (IP mudou) com caminho para reconectar/reparear.
8. Fora de escopo por ora: iOS (exige Mac/Xcode), loja de apps, push,
   operar configurações/uploads pelo celular (localhost-only por desenho).

Pendências do projeto que **não** são do app (não tente resolver no APK):
quota de disco/.part órfãos, teto de conexões SSE, playlist em
streaming, HTTPS na LAN, selo Celebração/assembleia, regressão visual do
kit (`docs/PENDING-FIXES.md`).

## 9. Proibições (resumo duro)

- Não reescrever a UI mobile em Flutter/Kotlin/Compose nem duplicar o
  `/remote` dentro do APK; não embutir servidor/frontend do painel.
- Não afrouxar `auth.rs`/`pairing.rs`: nada de domínio/IP público/outra
  porta, nada de CORS, nada de papel escolhido pelo cliente, nada de
  sessão `operate` longa, nada de rota localhost-only no celular.
- Não expor comandos nativos genéricos (shell/fs/http) à webview; não
  afrouxar CSP/capabilities sem justificativa; cleartext nunca para a
  internet.
- Não guardar token/sessão em texto puro, log ou analytics; não versionar
  keystore, `gen/`, estado, cache ou logs.
- Não trocar paleta/tokens Astryx adotados; não usar emoji como ícone;
  não animar vídeo/timer/polling; skeleton não vaza nem é eterno.
- Não baixar/cachear/redistribuir conteúdo JW no app; não contornar
  login/proteção; não apresentar o app como oficial JW.
- Não quebrar o contrato de API dos dois backends (PowerShell e Rust);
  mudança de contrato exige atualizar `docs/API-INVENTORY.md` e os dois
  lados. Não gerar ZIP do projeto sem aprovação explícita do Andrey.
- Não instalar/atualizar dependências, skills ou binários
  automaticamente; dependência nova = justificativa + licença registrada.

## 10. Critérios de aceite

O app está pronto quando, num celular Android físico e num PC Windows com
o exe Rust:

1. Instala o APK assinado (fora da loja) sem erro além do aviso padrão de
   fonte desconhecida; ícone e nome corretos na tela inicial.
2. Primeira abertura: tela de conexão clara; escanear o QR do PC (ou colar
   o link) pareia em menos de 1 minuto, sem digitar IP na mão no caminho
   feliz (QR nativo ou deep link); nome do aparelho aparece na lista de dispositivos do PC com o
   papel certo.
3. Papel `view`: vê timer/partes/cânticos/no-ar ao vivo e **não** consegue
   comandar (botões desabilitados ou 403 tratado com mensagem clara).
4. Papel `operate`: iniciar/pausar/zerar cronômetro, capa/ocultar, exibir
   parte, próxima deixa, tocar/pausar/parar cântico e lower third
   funcionam com uma mão, com selo "no ar" e de conexão sempre visíveis.
5. Fechar e reabrir o app volta direto ao `/remote` pareado (cookie
   persiste); após 12 h (`operate`) pede novo QR com explicação, sem
   travar em tela branca.
6. Wi-Fi cai e volta: selo vira "Reconectando…", ações desabilitam,
   reconecta sozinho (SSE/watchdog/polling) sem duplicar comando nem
   mostrar estado velho como se fosse atual.
7. Endereço inválido (domínio, IP público, outra porta, link adulterado)
   é recusado na tela de conexão com mensagem em pt-BR; nenhum caminho
   do app alcança rota localhost-only.
8. Temas claro/escuro do sistema, safe-area, alvos ≥ 48 px, zoom/fonte
   grande do Android sem quebrar layout; `prefers-reduced-motion`
   respeitado.
9. Build reproduzível a partir do README (init → dev → build --apk),
   `gen/` regenerável, nenhum segredo no repo, licenças registradas.
10. Testes existentes continuam verdes (`cargo test` na raiz, checks
    do frontend) e docs tocados foram atualizados no mesmo bloco.

## 11. Prompt pronto para colar na IA do Google

```text
Você vai continuar o app Android do Meeting Panel a partir do scaffold
Tauri 2 em apps/android/. Antes de codar, leia apps/android/HANDOFF-GOOGLE-AI.md
inteiro e siga-o como contrato: arquitetura (casca fina sobre o /remote
servido pelo PC, sem reescrever UI), API/SSE/pareamento, regras de
segurança (LAN opt-in, só IP privado:9387, papéis view 30d/operate 12h,
localhost-only intocável, sem CORS, capabilities mínimas) e design Astryx
mobile com a paleta do projeto preservada (tokens em src/web/ui-kit.css,
padrões em src/web/remote.html).

Primeira tarefa: fazer o primeiro build no Android Studio (cargo tauri
android init/dev), aplicar os android-overrides/ (cleartext com o limite
real da plataforma — XML não restringe por faixa de IP; guard de
navegação no Rust é a barreira), rodar num celular físico no mesmo Wi-Fi do PC, parear pelo QR
nativo/deep link já scaffoldados e operar o /remote. Depois: ícones
finais a partir do app-icon.svg, assinatura fora do repo e APK de
release.

Não afrouxe auth.rs/pairing.rs, não embuta servidor nem conteúdo JW, não
troque a paleta, não exponha comandos nativos genéricos à webview e não
versione keystore/gen/segredos. Ao terminar cada bloco, rode os testes
existentes, atualize os docs tocados e me mostre evidência (build, prints
do pareamento e da operação, e o que ainda falta pelos critérios de
aceite da seção 10 do handoff).
```


## Adendo (scaffold melhorado)

- Plugins oficiais Tauri já ligados: `barcode-scanner` (QR, só mobile) e
  `deep-link` (`meetingpanel://pair?host=<ip>&token=...`,
  `meetingpanel://remote?host=<ip>`), consumidos via invoke interno
  (`withGlobalTauri=false`: nada de `window.__TAURI__` exposto à página
  do PC; capability sem campo `remote` = IPC só na tela local), sem
  build JS. Guard de navegação no Rust só deixa tela local e
  `http://<ip-privado>:9387`. Ícones: nenhum PNG/ICO/ICNS no repo e
  `bundle.icon` sem referências quebradas — gerar de `app-icon.svg` com
  `cargo tauri icon` no primeiro build. Permissões mínimas em
  `src-tauri/capabilities/default.json`.
- Tela de conexão (`dist/index.html`): tokens Astryx mobile do ui-kit,
  splash, PCs salvos (localStorage v2) com sonda de alcance, offline/
  reconexão, validação só IP privado:9387 — não afrouxar.
- Ícone fonte `app-icon.svg`; overrides em `android-overrides/`.
