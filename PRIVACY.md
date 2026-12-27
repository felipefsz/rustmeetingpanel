# Privacidade / Privacy

O Meeting Panel é **local-first**: não há conta, nuvem nem telemetria do
projeto. Nada do que você digita (nomes de pessoas, configurações) é
enviado para o mantenedor. As únicas consultas que levam algo digitado
são as buscas que você mesmo pede nas fontes oficiais (nome da
congregação na busca; identificador da congregação escolhida para o
circuito automático) — detalhadas abaixo. Este documento diz o que fica guardado, onde, o que sai pela
rede e como apagar. English version below, after `---`.

## O que fica no seu computador

Tudo fica na pasta do programa (ou, em instalação somente-leitura, na
pasta de dados do usuário), em `storage/` e `cache/`:

- `storage/state.json` (+ `state.json.bak`): configurações, perfis de
  congregação, programa da semana, nomes das lower thirds, histórico
  de reuniões e relatórios de ritmo.
- `storage/runtime/devices.json`: aparelhos pareados — nome que você
  deu, papel (só ver/operar), datas e **hash** da sessão (nunca o
  token). Sessões expiradas são podadas e há teto de aparelhos.
- `storage/runtime/obs-password.txt`: senha do obs-websocket, se você
  ligar o recurso, fora do `state.json` e com permissão restrita.
- `storage/meetingpanel.log`: registro local de operação/erros (gira
  em 1 MiB, uma geração anterior). Não é enviado a lugar nenhum; só
  sai da máquina se você copiar e compartilhar.
- `cache/`: conteúdo oficial baixado (programa, imagens, vídeos,
  cânticos), mídias que você enviou e cópias locais das semanas.

Backup exportado pelo painel **não** inclui sessões de aparelhos nem a
senha do OBS. Diagnósticos copiados são redigidos (sem tokens/senhas).

## O que sai pela rede

- **Fontes oficiais JW** (jw.org / wol.jw.org / hub.jw.org): buscar o
  programa da semana, mídia, cânticos, calendário e busca de
  congregação. São requisições de leitura com User-Agent do programa;
  nomes de pessoas e configurações não vão junto. A busca de
  congregação envia o termo que você digitou, e o circuito automático
  consulta `hub.jw.org/donate` com o identificador da congregação
  escolhida (o perfil guarda localmente país/coordenadas da
  congregação para isso). Sem rede, o painel usa a cópia local.
- **GitHub** (só ao verificar/atualizar): consultar releases e baixar
  o executável novo, conferindo o SHA-256 publicado. No canal Alpha o
  ZIP vem pelo proxy público nightly.link, com o mesmo digest
  conferido contra a API do GitHub.
- **Rede local (opt-in, desligada por padrão)**: com `lanEnabled`
  ligada, celulares pareados por QR acessam o controle remoto. O
  transporte é **HTTP sem criptografia** na sua rede local: quem
  estiver na mesma rede e capturar o tráfego poderia ver o conteúdo
  da reunião e o cookie de sessão. Use só em rede confiável (a do
  salão/casa), revogue aparelhos que não usa mais e desligue a rede
  local quando não precisar. HTTPS na LAN está adiado pela fricção de
  certificado em celular (ver `SECURITY.md` e `docs/ROADMAP.md`).
- **OBS (opcional, desligado por padrão)**: conexão local ao
  obs-websocket no seu PC/rede privada; a senha nunca vai a host
  público.
- **mDNS (opt-in, desligado por padrão)**: anuncia o serviço na rede
  local para o celular achar o PC; não abre acesso (pareamento
  continua obrigatório).

Não há analytics, rastreadores, anúncios nem coleta de uso.

## No celular (APK Android)

O app guarda no aparelho: PCs salvos e a sessão de pareamento, tema e
tamanho de fonte, aceite dos termos e a trava biométrica opcional (a
digital/PIN é do sistema Android; o app nunca vê a biometria). A câmera
é usada só para ler o QR de pareamento; notificações são locais
(reunião/temporizador). O update do APK consulta o GitHub/nightly.link
com o mesmo SHA-256 conferido. Relatório em PDF só sai do celular se
você compartilhar/salvar/imprimir. Para apagar tudo do app: limpe os
dados do aplicativo nas configurações do Android ou desinstale.

## Como apagar

- **Um aparelho**: revogue na janela do app (ou apague
  `storage/runtime/devices.json` com o programa fechado — todos os
  pareamentos caem).
- **Histórico/configurações**: apague `storage/state.json` (e o
  `.bak`) com o programa fechado; ele recomeça do zero.
- **Cache de mídia/programa**: botão de liberar espaço nas
  configurações, ou apague a pasta `cache/` com o programa fechado.
- **Tudo**: feche o programa e apague as pastas `storage/` e
  `cache/` ao lado do executável (ou a pasta de dados do usuário).

---
# Privacy (English)

Meeting Panel is **local-first**: no account, no cloud, no project
telemetry. Nothing you type (people's names, settings) is sent to the
maintainer. The only queries carrying something you typed are the
searches you request on the official sources (congregation name in
search; chosen congregation id for the automatic circuit) — detailed
below.

## What stays on your computer

Everything lives next to the program (or in the user data folder on
read-only installs), under `storage/` and `cache/`:

- `storage/state.json` (+ `state.json.bak`): settings, congregation
  profiles, weekly program, lower-third names, meeting history and
  pace reports.
- `storage/runtime/devices.json`: paired devices — the name you gave,
  role (view/operate), dates and the session **hash** (never the
  token). Expired sessions are pruned and the list is capped.
- `storage/runtime/obs-password.txt`: obs-websocket password, if you
  enable it, kept out of `state.json` with restricted permissions.
- `storage/meetingpanel.log`: local operation/error log (rotates at
  1 MiB, one previous generation). Never uploaded; it only leaves the
  machine if you copy and share it.
- `cache/`: downloaded official content (program, images, videos,
  songs), media you uploaded and local week copies.

Exported backups do **not** include device sessions or the OBS
password. Copied diagnostics are redacted (no tokens/passwords).

## What goes over the network

- **Official JW sources** (jw.org / wol.jw.org / hub.jw.org): fetching
  the weekly program, media, songs, calendar and congregation search.
  Read-only requests with the program's User-Agent; people's names and
  settings never go along. Congregation search sends the term you
  typed, and the automatic circuit queries `hub.jw.org/donate` with
  the chosen congregation's id (the profile stores its country/
  coordinates locally for that). Offline, the panel uses the cache.
- **GitHub** (only when checking/updating): release lookup and the new
  executable download, verified against the published SHA-256. The
  Alpha channel ZIP comes via the public nightly.link proxy, with the
  same digest checked against the GitHub API.
- **Local network (opt-in, off by default)**: with `lanEnabled` on,
  QR-paired phones reach the remote control. Transport is
  **unencrypted HTTP** on your local network: anyone on the same
  network capturing traffic could see meeting content and the session
  cookie. Use it only on a trusted network, revoke devices you no
  longer use, and turn the local network off when not needed. LAN
  HTTPS is deferred due to phone certificate friction (see
  `SECURITY.md` and `docs/ROADMAP.md`).
- **OBS (optional, off by default)**: local obs-websocket connection
  on your PC/private network; the password never goes to a public
  host.
- **mDNS (opt-in, off by default)**: announces the service on the
  local network so the phone can find the PC; it opens no access
  (pairing is still required).

No analytics, trackers, ads or usage collection.

## On the phone (Android APK)

The app stores on the device: saved PCs and the pairing session, theme
and font size, terms acceptance, and the optional biometric lock (the
fingerprint/PIN belongs to Android; the app never sees biometrics).
The camera is used only to scan the pairing QR; notifications are
local. APK updates check GitHub/nightly.link with the same verified
SHA-256. A report PDF leaves the phone only if you share/save/print
it. To erase everything from the app: clear the app data in Android
settings or uninstall.

## How to delete

- **One device**: revoke it in the app window (or delete
  `storage/runtime/devices.json` with the program closed — all
  pairings drop).
- **History/settings**: delete `storage/state.json` (and `.bak`) with
  the program closed; it starts fresh.
- **Media/program cache**: the free-space button in settings, or
  delete the `cache/` folder with the program closed.
- **Everything**: close the program and delete the `storage/` and
  `cache/` folders next to the executable (or the user data folder).
