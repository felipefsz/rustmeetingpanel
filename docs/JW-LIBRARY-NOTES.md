# Notas de interoperabilidade: JW Library e playlists

Levantado em 2026-12-14 a partir do APK oficial 15.10 (arm64/x86_64) e de playlists
`.jwlplaylist` reais exportadas pelo app (schema 16). Só comportamento e formato observados;
nenhum código ou asset proprietário é reproduzido aqui.

## Formato `.jwlplaylist`

ZIP com `manifest.json`, `userData.db` (SQLite, schema 16), `default_thumbnail.png` e os
arquivos de mídia/thumbnail na raiz, nomeados por GUID — thumbnails **sem extensão**.

- `manifest.json`: `name`, `creationDate`, `version: 1`, `type: 1` e
  `userDataBackup { lastModifiedDate, deviceName, databaseName, hash (SHA-256 do db),
  schemaVersion }`.
- Tabelas relevantes: `PlaylistItem`, `IndependentMedia`, `Location`,
  `PlaylistItemIndependentMediaMap`, `PlaylistItemLocationMap`, `PlaylistItemMarker`
  (+ mapas de parágrafo/versículo), `Tag`/`TagMap`.
- **Thumbnail:** `PlaylistItem.ThumbnailFilePath` aponta para `IndependentMedia.FilePath`.
  A thumb é uma linha própria em `IndependentMedia` (MimeType `image/jpeg`/`image/png`,
  `OriginalFilename` e `FilePath` sem extensão), deduplicada por `Hash` (SHA-256).
  Pode ser imagem oficial ou snapshot do vídeo no ponto de início; sem thumb, o app salva
  o placeholder `default_thumbnail.png` como mídia e aponta para ele.
- **Mídia local:** `PlaylistItemIndependentMediaMap` (+ `DurationTicks`); o arquivo tem
  extensão no `FilePath`/`OriginalFilename` (`.jpg`, `.png`, `.mp4`…).
- **Referência oficial:** `PlaylistItemLocationMap` (+ `MajorMultimediaType`,
  `BaseDurationTicks`) para `Location { KeySymbol, Track, IssueTagNumber, MepsLanguage,
  Type, DocumentId, BookNumber, ChapterNumber }`. Exemplo real: `KeySymbol=sjjm`,
  `Track=1`, `MepsLanguage=5` (português), `Type=3`.
- `PlaylistItem.Label` pode conter HTML simples (ex.: `<strong>João 9:1-7</strong>`).
- Recorte: `StartTrimOffsetTicks`/`EndTrimOffsetTicks`; `EndAction` 0–3
  (continuar/parar/congelar/repetir); `Accuracy` 1–2.
- Duração padrão de imagem importada observada: `DurationTicks = 40000000` (4 s;
  ticks de 100 ns).

Correção aplicada no painel (Rust oficial na `main`; PowerShell legado em `legacy/ps1/`): importar lê `ThumbnailFilePath`, extrai a thumb para o
staging (extensão derivada do `MimeType`) e usa como `poster` na revisão e após o commit.

## Rotas e hosts observados no app

Já usados pelo painel: `b.jw-cdn.org/apis/pub-media/GETPUBMEDIALINKS`, `wol.jw.org`,
`www.jw.org/finder`, imagens em `cms-imgp.jw-cdn.org`.

Novos, candidatos a ampliar as fontes do painel:

| Rota | Uso provável |
|---|---|
| `app.jw-cdn.org/config/app-config.json` | configuração remota do app |
| `app.jw-cdn.org/config/catalog-addendum.json` | acréscimos ao catálogo |
| `app.jw-cdn.org/catalogs/v4/catalog.sig` (+ `/catalogs/publications/`, `/catalogs/media/`) | catálogo oficial versionado e assinado |
| `app.jw-cdn.org/apis/mediator/v1/categories/` | categorias de vídeo (mediator) |
| `app.jw-cdn.org/apis/mediator/v1/watch-now/` | destaques de vídeo |
| `app.jw-cdn.org/apis/mediator/v1/media-item-availability/` | disponibilidade de mídia |
| `app.jw-cdn.org/apis/alerts/list?type=news&lang=` | notícias/alertas |
| `app.jw-cdn.org/apis/content/v1/pa-1014973/` | conteúdo programado |
| `app.jw-cdn.org/tokens/jwl-public.jwt` | token público do app |
| `wol.jw.org/wol/finder?srctype=JWL1` | finder do WOL a partir do app |
| `www.jw.org/finder?srcid=jwlshare&wtlocale=` | compartilhamento |
| `donate.jw.org?referer=jwlibrary` | doações |
| `wol.jw.org/wol/api/v1/availability/document/yeartext` | texto do ano (visto na versão Windows) |

Hosts de rascunho/QA (`jwl-draft.whqmeps.org`, `app.jw-cdn-qa.org`) existem no binário,
mas não são para uso do painel.

## Versão Windows (MSIX 15.9.54)

Pacote sideload oficial (`jwlb_E.zip` no CDN) com bundle x64/ARM64. Mesma arquitetura:
webapp em WebView2 + V8 embutido, Realm/SQLite, `Shipped/Catalog/catalog.db.zip` +
`catalog.sig` e as mesmas rotas do Android. Útil como referência de onde o JW Library
instalado no Windows guarda dados para o cache local que o painel já lê.

## Estrutura do app (contexto)

- Banco de usuário na versão 16 do schema, com scripts de upgrade v2–v16 em `assets/`.
- `assets/catalog.db` (~13 MB) embutido: catálogo inicial de publicações/mídia.
- Interface majoritariamente webapp (bundles JS) sobre motor V8 embutido, com Realm e
  SQLite nativos — referência útil para a linha editorial do painel.

## Watchtower Library (legado, `pub=ly`)

A rota de download `jw.org/download/?pub=ly&fileformat=EXE` é a **Watchtower Library**
clássica de pesquisa, anterior ao JW Library e ainda atualizada (build de 2026-12-10,
versão 19.0, instalador NSIS de 157 MB em pt-BR, MD5 conferindo com o checksum oficial).

Inspeção do instalador (2026-12-14): o EXE traz só a casca — `wtlibrary.exe` (42 MB),
fontes MEPS (`.mcf`), tabelas de conversão MEPS↔Unicode (`m2u_wtlib.dat`/`u2m_wtlib.dat`)
e a ajuda. O acervo em si (`rs_data/PUBS/*.MMDB/.PUB`, índices `.LIDX/.URE`) é baixado
pelo próprio programa: ele consulta `b.jw-cdn.org/apis/pub-media/GETPUBMEDIALINKS`
procurando a entrada `update.xml` e baixa os pacotes de atualização do CDN
(`wtlibrary.jw-cdn.org` serve até o bundle de CAs assinado). Configuração em
`wtlibrary.ini` no modelo DAS/MEPS (`WTLIB_HOME`, chaves RESEARCH/PERSONAL etc.).

Valor para o projeto: acervo histórico pesquisável offline e referência de como as
publicações antigas são organizadas; não é fonte primária de rotas novas. Os binários
baixados para estudo foram apagados depois da inspeção.

A página de download expõe no `pageConfig` rotas úteis do site:

| Rota | Uso provável |
|---|---|
| `b.jw-cdn.org/apis/wol-link` | resolver links do WOL |
| `b.jw-cdn.org/apis/i18n` | textos de interface por idioma |
| `b.jw-cdn.org/tokens/jworg.jwt` | token público do site |
| `b.jw-cdn.org/apis/insight/events` | eventos/analytics do site |
| `/<lang>/biblioteca/biblia/biblia-de-estudo/livros/json/html/` | HTML dos livros da Bíblia de estudo |
| `/<lang>/biblioteca/biblia/biblia-de-estudo/livros/json/data/` | dados dos livros da Bíblia de estudo |

## Uso atual no painel (Rust)

Em uso: GETPUBMEDIALINKS (cânticos, mídia de playlist, capa JWPUB),
WOL (listagem/artigos), hub.jw.org/meetings (`api/memorial`,
`api/congregations` + `api/congregations/<guid>` na busca/conferência
de congregação e `api/meeting-search` p/ assembleia/congresso e
horários — **por perfil de congregação**, cache do calendário por
perfil) e `wol.jw.org/wol/api/v1/availability/document/yeartext` +
texto diário (`calendar.rs`, cache `storage/runtime/calendar.json`).
Backend oficial é o Rust na `main` (pública 2.7.0, código 2.8.0 em desenvolvimento); o PowerShell em `legacy/ps1/` é legado.
`/api/sources/status` lê presença de `Catalog/Production/catalog.db` do
JW Library instalado, sem abrir o schema. Não usados: mediator,
catalogs assinados, app-config/alerts/tokens e Watchtower Library.
