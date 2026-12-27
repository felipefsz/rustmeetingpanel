# Especificação do download de mídia (porte fiel)

Fontes históricas (PowerShell legado): `legacy/ps1/server/MediaDownload.ps1`,
`legacy/ps1/server/Cache.ps1`, `legacy/ps1/server/Net.ps1`; toast em
`src/web/panel.js`. Objetivo original: portar sem mudar comportamento.
O Rust é o servidor oficial na `main` (pública 2.7.0, código 2.8.0 em desenvolvimento); o texto PS1 abaixo é histórico/contrato, e o estado
vigente é a seção final.
Vídeos da reunião (cânticos e partes) baixam em segundo plano após a semana
carregar; painel e overlay tocam do disco, fora do caminho ao vivo.

## Validação de host/URL

- Só HTTPS absoluto com host `(^|\.)jw-cdn\.org$` (`Test-MediaDownloadUrl`).
  Vale na entrada **e** após redirect (máx. 5): host final fora do padrão
  aborta (`Invoke-MediaFileDownload`, HEAD idem).
- Teto de 1,5 GiB (`1610612736`) checado no `Content-Length` e durante o
  stream. Timeout 30 s (conexão e leitura), buffer de 256 KiB, `User-Agent`
  do app. Com retomada (melhoria sobre o PS1): queda de rede/corpo
  truncado mantém o `.part`; a nova tentativa pede `Range: bytes=<tamanho>-`
  e só anexa em `206` com `Content-Range` começando exatamente nesse
  tamanho (`200` = servidor ignorou o Range, recomeça truncando; `416` com
  `.part` completo finaliza sem corpo). O host final é conferido logo
  após o `send()`, antes de ler o corpo. `Content-Range` precisa caber
  no total anunciado e o `Content-Length` descrever exatamente o range;
  corpo maior que o total descarta o `.part`. O validador da resposta
  (ETag forte ou Last-Modified) fica em `<destino>.part.validator` e
  volta como `If-Range` na retomada: arquivo trocado no CDN recomeça
  (`200`) ou, se o servidor ignorar o `If-Range`, o validador divergente
  no `206`/`416` descarta o `.part` em vez de emendar duas versões.
  Sem validador do servidor, a retomada confia só nos checks de range
  (resíduo aceito). O `.part` de
  `cache/shared/media/` sobrevive ao reinício do app (sweep de boot o
  preserva) para a retomada valer entre sessões.
- Publicação atômica: stream → `<destino>.part` → flush → validação de
  assinatura (`Test-FilePayload`, kind `video` casando com a extensão) →
  rename. Assinatura inválida, host final fora do padrão ou arquivo acima
  do teto apagam o `.part` e falham o item; falha transitória o mantém. Sidecar `<arquivo>.json` com
  `id/title/sourceUrl/bytes/downloadedAt` (ISO `o`).

## Nome local e plano (fila)

- Destino: `cache/shared/media/<hash>-<leaf>`, servido como
  `/cache/shared/media/<hash>-<leaf>`. `hash` = 4 primeiros bytes do
  SHA-1 do **path** da URL em hex (8 chars); `leaf` sanitizada
  `[^A-Za-z0-9._-]` → `_`, só `mp4|m4v|webm`. Query não entra no nome.
- Plano (`Get-MediaDownloadPlan`): itens `type=video` de
  `meeting.mediaLibrary`, URL válida, deduplicados por URL
  (case-insensitive), pulando quem já tem cópia local **válida** (assinatura
  conferida, não só existência). Ordem = ordem da biblioteca; download
  sequencial, um arquivo por vez, sem paralelismo.
- Disparo (`Update-MediaDownload`, a cada tick): só com
  `settings.mediaDownloadEnabled != false`, reunião presente,
  `startup.status = ready`, sem job ativo e ≥120 s desde a última checagem.
  `-NoAutomaticUpdate` desliga tudo. Hoje roda em processo filho via arquivos
  em `storage/runtime/` (`media-download/progress/result-<guid>.json`); no
  Rust vira task, mas os campos abaixo são contrato.

## Progresso no estado e toast

- Estado: `state.mediaDownload = {status, percent, etaSeconds, fileIndex,
  fileCount, title, message, updatedAt}`; `status ∈ idle|running|done|error`.
  Cada mudança visível faz `revision++` (sem save, exceto ao concluir).
  Atualização suprimida se `percent`+`fileIndex` não mudaram.
- Percentual: HEAD prévio em todos os itens soma `totalBytes`; progresso =
  `floor(bytes/total*100)` limitado a 99 enquanto roda; sem tamanhos
  conhecidos, fração por arquivo. Reporte no máximo a cada 400 ms.
  `etaSeconds = ceil(restante/velocidade)` só se `totalBytes>0` e velocidade
  > 1 KiB/s; senão `-1` (toast omite). Mensagens pt fixas no servidor
  ("Baixando mídias (i de n)", "Mídias salvas neste computador.", erro lista
  títulos que falharam).
- Falha de item não aborta a fila: segue para o próximo, acumula em `failed`;
  fim com qualquer falha = `status=error`, `percent=100`.
- Worker morto/sem progresso: erro "foi interrompido" se processo saiu ou
  >90 s sem primeiro progresso. Após erro, próxima tentativa só em
  120 s + 8 min (backoff via `LastMediaDownloadCheck` futuro).
- `done|error` volta a `idle` após 30 s no estado. Toast: `running` mostra
  %, barra, "i de n · título · ETA"; `done` some em 6 s, `error` em 12 s;
  resultado anunciado uma vez (chave `status|updatedAt`, ignora se >20 s).

## Layout do cache

```
cache/
  weeks/week-AAAA-SS/<idioma>/<midweek|weekend>/   reunião (meeting JSON, imagens)
  shared/media/    vídeos baixados (+ .json sidecar, .part transitório)
  shared/covers/   capas;  shared/runtime/  logos/fontes/jwpub
  external/week-AAAA-SS/<idioma>/<tipo>/...  mídia manual/playlist
```

URLs `/cache/weeks/week-AAAA-SS/<idioma>/<tipo>/<arquivo>`,
`/cache/shared/media|covers|runtime/<arquivo>`, `/cache/external/<arquivo>`.
Semana com zero à esquerda (`week-2026-05`); idioma sanitizado
`[^a-z0-9-]` removido, minúsculo. `Initialize-CacheLayout` migra layouts
legados (`semanas/`, `compartilhado/`, pastas `week-<idioma>-AAAA-SS`, flat)
de forma idempotente — portar ou manter compatibilidade de leitura.

## Limpeza por semanas

`Remove-OldWeekCache(KeepWeeks = settings.cacheWeeks, padrão 3, clamp 1–52)`,
chamada ao salvar reunião/settings/reset:

1. Mantém a semana da reunião ativa + as mais recentes por `LastWriteTime`
   até `KeepWeeks`; apaga as demais pastas `weeks/week-*` e o espelho em
   `external/` fora do conjunto mantido.
2. `Remove-UnusedWeekAssets`: imagens de parte geradas
   (`week-...-part-N*.jpg|png`) não referenciadas pelo JSON da semana saem.
3. `Remove-UnusedSharedCache`: capas geradas não referenciadas por reunião
   mantida/ativa saem (runtime nunca expira).
4. `Remove-UnusedSharedMedia`: vídeo compartilhado sai só se **não**
   referenciado por nenhuma reunião em cache nem pela ativa **e** com
   `LastWriteTime` > 14 dias (inclui sidecar/`.part` pelo nome-base).
5. Cache malformado nunca é apagado na limpeza de assets (inspeção manual).

## Net.ps1 legado (texto remoto, contexto histórico)

`Get-RemoteText`: candidatos de `Get-SourceRequestCandidates`, 2 tentativas
por candidato (pausa 350 ms), redirect máx. 5, URL final validada por
`Test-SourceUrlAllowed`, corpo vazio/validator reprovando = falha, charset do
`Content-Type` com fallback UTF-8, BOM removido. Diagnósticos via
`Add-SourceDiagnostic`. Não é o caminho do download de vídeo (que usa
`HttpWebRequest` direto), mas é o contrato das fontes da Fase 4.

## Estado no Rust (`src/download.rs`)

Implementado como task tokio sequencial (sem processo filho/arquivos de
progresso). Divergências reais do texto acima: disparo só ao fim de um
refresh online com vídeos (`refresh::run` → `download::enqueue`), sem o
tick de 120 s/`startup=ready`/`-NoAutomaticUpdate`; fila já rodando faz
`enqueue` virar no-op. HEADs em paralelo (máx. 4, timeout 5 s) e tamanho
revisado pelo GET; percentual monotônico (não regride se o total cresce),
ETA por velocidade EMA recente, reporte a cada ≥400 ms em mudança visível
ou heartbeat de 2 s. `state.mediaDownload` ganha `bytesDownloaded`,
`totalBytes`, `bytesPerSecond`. Falha da fila agenda nova tentativa em
600 s com a biblioteca atual; não há watchdog de worker morto (90 s).
Limpeza: `weekcache::prune_for_state`/`prune` (retenção por
`settings.cacheWeeks`, mídia compartilhada >14 d sem referência).
Quota de tamanho: `settings.cacheMaxGb` (padrão 8, clamp 2–64) limita
o cache na poda; o medidor de uso aparece nas configurações
(`cacheBytes`/`cacheMaxBytes` de `/api/app/status`) e
`POST /api/cache/prune` (só localhost) libera espaço na hora, nunca
apagando a semana ativa.
