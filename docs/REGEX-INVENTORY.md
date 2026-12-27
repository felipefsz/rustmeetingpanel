# Inventário de regex (porte PowerShell → Rust)

> **Histórico pré-corte (PowerShell).** Estado atual: Rust oficial na
> `main` (PS1 legado em `legacy/ps1/`), v2.7.0 pública;
> código em **2.8.0 (em desenvolvimento, ainda não publicada)**,
> camadas 0–5 fechadas no essencial e remote Android nativo
> Kotlin/Compose ativo (`/remote` web só como reserva).
> Onde este texto divergir do código, vale o código (`src/*.rs`) e
> `docs/ROADMAP.md` / `docs/API-INVENTORY.md`.


Varredura 2026-12-14 em `legacy/ps1/server/*.ps1` (à época `src/server/*.ps1`): **297 linhas** com
`-match`/`-replace`/`[regex]` em 20 arquivos (+20 com `-split`/
`Select-String`). Concentração: `MeetingData.ps1` 92, `WolCatalog.ps1` 40,
`Cache.ps1` 29, `Media.ps1` 21, `Meetings.ps1`/`Covers.ps1` 19.

## Compatível com o crate `regex` (a imensa maioria)

Grupos nomeados `(?<name>…)` (~103 usos), flags inline `(?i)`/`(?is)` (~148),
classes `\d\w\s`, `\b`, não-guloso `*?`, `[\s\S]`, `\p{Mn}` (Playlist.ps1:42).
Atenções de porte, sem bloquear: `\d`/`\w` do Rust são Unicode por padrão
(igual ao .NET); `.` não casa `\n` sem `(?s)` nos dois; âncoras `$` multilinha
exigem `(?m)` explícito nos dois.

## Incompatível — só 4 linhas, 2 arquivos

| Local | Recurso | Porte sugerido |
|---|---|---|
| `MeetingData.ps1:430` | backreference `\k<tag>` (fecha a mesma tag aberta) | parser manual curto ou duas regex (p/div/span/h2) |
| `MeetingData.ps1:477,489` | lookbehind `(?<![\w-])src` | capturar prefixo `(?:^|[^\w-])src` ou checar o caractere anterior no código |
| `Util.ps1:19` | backreference `\1` (script/style) | duas regex separadas |

Sem lookahead, atomic groups ou condicionais em todo o servidor.

## Decisão

**Crate `regex` puro, sem `fancy-regex`.** Os 4 casos viram código comum
(mais legível e sem risco de backtracking catastrófico em HTML externo).
Validar com corpus HTML real pt/en, diff campo a campo (Fase 4).

## Estado no Rust

Decisão cumprida: só crate `regex = "1"` (`Cargo.toml`), sem
`fancy-regex`. Uso concentrado em `meeting_data.rs`, `refresh.rs` e
`sources.rs`; os casos incompatíveis viraram código/regex separadas.
Recontagem 2026-12-14 do PowerShell: 298 linhas em 20 arquivos (a
varredura original registrou 297).
