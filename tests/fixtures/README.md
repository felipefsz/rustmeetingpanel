# Fixtures de contrato (Fase 0 da migração Rust)

Respostas reais do servidor PowerShell capturadas em 2026-12-14 (Linux,
PowerShell 7.7.1, porta descartável), normalizadas: valores voláteis (porta,
timestamps, ids, revisão, textos diário/do ano) viram `"<volatile>"`.
Formato: `{ method, route, status, body }`, um arquivo por rota.
São o critério de paridade do backend Rust: mesma rota, mesmo status, mesmo
formato de JSON.

## Recapturar

1. Subir numa porta do pool fixo aprovado (ver `AGENTS.md`; ex. slot ad-hoc livre): `pwsh -NoProfile -File legacy/ps1/Start-Panel.ps1 -Port 33099 -NoAutomaticUpdate`
2. `curl` em cada rota da lista abaixo (POSTs: timer pause, notification).
3. Normalizar os voláteis e salvar por cima, conferindo o diff.

## Rotas

health, state, video-state, calendar, languages, sources-status,
catalog-status, preflight, not-found (404), post-timer-pause,
post-notification.

Nota: `sources-status` responde 400 fora do Windows no PowerShell
(`Get-AppxPackage` inexistente no Linux) — fixture histórica; o Rust já
responde 200 com o status das fontes. Nenhum teste automatizado consome
estes JSON hoje (paridade é `tests/rust-parity.sh` + unitários Rust);
servem como referência de contrato da Fase 0.
