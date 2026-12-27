# Fixtures reais de playlist (.jwlplaylist)

> **Histórico pré-corte (PowerShell).** Estado atual: Rust oficial na
> `main` (PS1 legado em `legacy/ps1/`), v2.7.0 pública;
> código em **2.8.0 (em desenvolvimento, ainda não publicada)**,
> camadas 0–5 fechadas no essencial e remote Android nativo
> Kotlin/Compose ativo (`/remote` web só como reserva).
> Onde este texto divergir do código, vale o código (`src/*.rs`) e
> `docs/ROADMAP.md` / `docs/API-INVENTORY.md`.


Conferido em 2026-12-14 nos arquivos enviados por Andrey
(`~/workspace/user/files/`), com `unzip -l` e `sqlite3` no `userData.db`.
Serve como verdade de campo dos fixtures; o porte Rust já é o oficial (`src/playlist.rs`), PS1 legado em `legacy/ps1/server/`.
Os arquivos em si **não** entram no repo.

| Arquivo | Tamanho | SHA-256 (início) | Itens |
|---|---|---|---|
| `discurso_teste.jwlplaylist` | 482.726 B | `b6114bc4…` | 4 |
| `363.jwlplaylist` | 1.008.371 B | `acdb7b2c…` | 1 |

## Estrutura comum

- ZIP com `manifest.json`, `userData.db` (208.896 B nos dois) e
  `default_thumbnail.png` (542 B, 128×128) na raiz; mídias e thumbs também
  na raiz, nomeadas por GUID.
- `manifest.json`: `version: 1`, `type: 1`, `userDataBackup.schemaVersion: 16`
  (confere com `PRAGMA user_version = 16`), `databaseName: userData.db`,
  hash SHA-256 do banco e data de criação.
- Banco schema 16 com as tabelas esperadas: `PlaylistItem`,
  `IndependentMedia`, `PlaylistItemIndependentMediaMap`,
  `PlaylistItemLocationMap`, `Location`, `Tag`, `TagMap`,
  `PlaylistItemMarker` (+ mapas de parágrafo/versículo),
  `PlaylistItemAccuracy` e as tabelas de notas/marcadores do app.
- `PlaylistItem`: `Label`, `StartTrimOffsetTicks`, `EndTrimOffsetTicks`,
  `Accuracy` (FK), `EndAction` (CHECK 0–3) e `ThumbnailFilePath`
  (FK para `IndependentMedia.FilePath`).
- Ordem dos itens vem de `TagMap.Position` (Tag `Type=2` = playlist);
  o nome da playlist é `Tag.Name`.
- Nenhum marker nos dois arquivos; `PlaylistItemAccuracy` tem
  `1=Accurate`, `2=NeedsUserVerification` (todos os itens com `Accuracy=1`).

## discurso_teste (4 itens, Tag "discurso teste")

| Pos | Label | Tipo | Thumb | Mídia/referência |
|---|---|---|---|---|
| 0 | `1. As qualidades de Jeová` | referência oficial | `0d4813c4…` JPEG 600×600, sem extensão | `Location`: KeySymbol `sjjm`, Track 1, MepsLanguage 5 (português), Type 3 |
| 1 | `Apostila Vida e Ministério, julho-agosto de 2026` | imagem local | `17c97a74…` JPEG 250×140, sem extensão | `4ca99feb….jpg` 1200×675, `DurationTicks=40000000` (4 s) |
| 2 | `<strong>João 9:1-7</strong>` (HTML no rótulo) | imagem local | `35630a25…` JPEG 250×103, sem extensão | `9b709529….jpg` 1200×496, 4 s |
| 3 | `Captura de tela 2024-10-28 203610.png` | imagem local | `bbdb07af…` JPEG sem extensão | `9b107286….png` 1920×1020, 4 s |

- 7 linhas em `IndependentMedia`: 4 thumbs (JPEG sem extensão no nome,
  `MimeType=image/jpeg`) + 3 mídias locais (com extensão, `image/jpeg` ×2 e
  `image/png` ×1). Thumb e mídia são linhas distintas, ligadas só pelo item.
- Todos com `EndAction=0`, sem recorte (`Start/EndTrimOffsetTicks` nulos).

## 363 (1 item, Tag "363")

| Pos | Label | Tipo | Thumb | Mídia |
|---|---|---|---|---|
| 0 | `anotação ctm.jpg` | foto local | `d844de92…` JPEG 250×140, sem extensão | `8dcc4db2….jpg` 2091×1177 (foto de celular, EXIF presente), 4 s |

- 2 linhas em `IndependentMedia` (thumb + foto), sem referência oficial.

## O que o porte Rust precisa reproduzir

1. Ler ZIP + `manifest.json` e abrir o SQLite schema 16 sem depender de
   `winsqlite3.dll` (rusqlite bundled).
2. Ordem por `TagMap.Position`; nome da playlist em `Tag.Name` (Type 2).
3. Thumb via `PlaylistItem.ThumbnailFilePath` → `IndependentMedia.FilePath`,
   derivando a extensão do `MimeType` (arquivo no pacote não tem extensão).
4. Mídia local via `PlaylistItemIndependentMediaMap` com `DurationTicks`
   (imagem importada = 40.000.000 ticks = 4 s).
5. Referência oficial via `PlaylistItemLocationMap` → `Location`
   (`KeySymbol`/`Track`/`MepsLanguage`/`Type`), sem arquivo local.
6. Limpar HTML simples do `Label` (ex.: `<strong>…</strong>`).
7. Respeitar `EndAction` 0–3 e recortes em ticks quando presentes
   (ausentes nestas fixtures — cobrir com teste sintético).

## Estado no Rust (`src/playlist.rs`)

Porte implementado (ZIP + rusqlite bundled, schema 14–16 aceito com aviso
fora disso, thumb por `ThumbnailFilePath`, HTML do rótulo limpo,
referência oficial via GETPUBMEDIALINKS, staging espelhado em
`cache/external/staged/<token>/` e commit para
`cache/external/<semana>/<playlist>/`). Lacunas registradas no código:
`catalogReference` fica `null` (sem rotulagem WOL), sem fallback de mídia
do cache local do JW Library por hash e sem reconciliação pós-commit
(`warnings=[]`, `diagnostic=null`). `EndAction`/recortes seguem sem
fixture real — cobertura só sintética, se houver.
