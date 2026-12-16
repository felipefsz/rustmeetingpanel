# Corpus WOL real (Fase 4)

Capturado em 2026-12-14 com curl (User-Agent MeetingPanel/1.1.0), semana
ISO 51 de 2026, português. HTML bruto, sem edição — referência para portar
o parsing de `legacy/ps1/server/MeetingData.ps1`/`legacy/ps1/server/Meetings.ps1` (legado) e testar diff campo a campo.

| Arquivo | URL |
|---|---|
| `meetings-2026-51-listing.html` | https://wol.jw.org/pt/wol/meetings/r5/lp-t/2026/51 |
| `midweek-2026-51-doc-202026407.html` | https://wol.jw.org/pt/wol/d/r5/lp-t/202026407 (14-20 de dezembro, Vida e Ministério) |
| `weekend-2026-51-doc-2026602.html` | https://wol.jw.org/pt/wol/d/r5/lp-t/2026602 (estudo de A Sentinela) |

Os docids saíram dos links da listagem, como faz o servidor atual.

Uso atual: corpus incluído nos unitários de `src/meeting_data.rs`
(`include_str!`) para o parsing midweek/weekend da semana 51/2026.
