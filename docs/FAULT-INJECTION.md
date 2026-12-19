# Falha induzida e desempenho local

Testes reproduzíveis do que acontece quando algo quebra no meio da
reunião, e medição honesta de latência/CPU/memória locais. Complementa
o soak (`docs/SOAK-AND-VISUAL-CI.md`) e o plano B do operador
(`docs/PLANO-B.md`): aqui é prova automatizada, lá é o que fazer na mão.

```bash
cargo build --locked && npm run test:fault          # falha induzida
cargo build --release --locked && npm run test:perf-local
```

## Falha induzida (`tests/fault-injection.cjs`)

Hermético: nenhum caso toca a rede real. Todo o tráfego de saída do
servidor passa por um proxy local que responde **500 a qualquer
CONNECT** (`HTTPS_PROXY`/`HTTP_PROXY` — o reqwest honra as variáveis),
então WOL/CDN/hub estão sempre "quebrados" e o boot também prova que
não espera a rede. Cada caso sobe o binário num root temporário
(LAN desligada) e mata com SIGKILL no fim.

| Caso | Injeção | Resultado esperado (assert) |
|---|---|---|
| `kill-timer` | SIGKILL com timer rodando e âncora já persistida; 1,5 s morto | Reinicia com timer `running`, mesma âncora `startedAt`, duração preservada e `elapsed` cobrindo também o tempo morto (âncora de parede sobrevive ao restart) |
| `kill-debounce` | SIGKILL logo após a mutação, dentro do debounce de 250 ms do writer (3 rodadas) | `state.json` nunca rasgado (tmp+fsync+rename atômico); a mutação pode se perder — perder <1 s é o contrato do write-behind — e o servidor sempre sobe |
| `upstream-500` | Refresh forçado com proxy 500: semana 2026-W36 (seed embutido pt/meio de semana) e depois W37 (sem seed nem cache) | W36: seed ativa offline, `startup=ready`, aviso "Usando a cópia local". W37: `startup=error`, `onlineStatus=offline`, `lastError` preenchido, reunião anterior intacta, `/api/action` segue 200. O proxy confirma que o WOL foi tentado |
| `escrita-falha` | `storage/state.json` substituído por um diretório no meio da operação | Mutação aceita (200), falha logada (`falha ao gravar o estado`), API viva com a memória à frente do disco; ao liberar o caminho, o retry de 5 s grava a revisão pendente **sem nova mutação** |
| `disco-cheio` | Root num tmpfs de 512 kB enchido até restarem ~8 kB (só Linux com permissão de mount; SKIP honesto onde não dá) | Mesmo do `escrita-falha`, mais: o `state.json` antigo continua íntegro durante a falha — nunca truncado |
| salto de relógio | Não induzível sem mexer no relógio do sistema | Unit tests `clock.rs::steady_clock_*`: passo ≤2 h absorvido (timer/timeline não inflam nem congelam), exatamente 2 h ainda absorve, 2 h+1 ms a parede vence, passos repetidos acumulam no offset, jitter ≤100 ms passa |

### Bug real que a primeira rodada pegou (corrigido)

No `disco-cheio`, o `state.json` era **truncado silenciosamente**
(9.836 → 8.192 bytes, exatamente o espaço livre), sem log e sem retry:
o writer achava que tinha gravado. Causa: `tokio::fs::File` escreve de
forma buffered/fire-and-forget — `write_all` retorna ao enfileirar os
bytes e o erro (ENOSPC) só aparece no próximo `poll_write`/`flush`;
`sync_all` não o revela. O rename então promovia o tmp curto por cima
do estado bom (o `.bak` salvava no boot seguinte, mas a revisão nova
se perdia sem aviso). Correção em `store.rs::write_state_file`:
`flush().await?` antes do `sync_all`, conferência de tamanho do tmp
antes do rename e remoção do tmp parcial em erro (libera justamente o
espaço que o retry e o log precisam). Os outros escritores tokio
(download/media/playlist/upload) já faziam `flush`; o do estado era o
único sem. Regressão: o caso `disco-cheio` acima.

Limites: SIGKILL não é queda de energia (o fsync+rename cobre o corte,
mas só teste em hardware prova); proxy 500 não é o WOL respondendo 500
no corpo HTTPS (o caminho de erro é o mesmo `fetch -> None`, também
coberto por unit test `refresh.rs::fetch_treats_upstream_500_as_offline`
com servidor local 500/503/200/recusa); tmpfs cheio não é NTFS cheio
(ENOSPC é o mesmo erro, o comportamento do Windows não foi medido aqui).

## Desempenho local (`tests/perf-local.cjs`)

Mede no processo real (release), root vazio, upstream 500 pelo mesmo
proxy: tempo spawn→`/api/health`, CPU/RSS/threads/FD em repouso sem
clientes e com um overlay SSE conectado (via `/proc`, Linux), latência
de `POST /api/action`, **comando → frame SSE com a revisão nova** no
cliente overlay (40 amostras cover/hide alternando) e `GET /api/state`.
Falha só se o p95 comando→SSE passar de 500 ms local — o resto é número
para comparar tendência entre versões/máquinas, não promessa.

Limites: mede até o frame chegar ao cliente (transporte
servidor→overlay), **não** o paint no OBS/navegador nem a animação;
repouso sem reunião carregada nem mídia tocando; CPU em % de um núcleo
(ticks do `/proc`, USER_HZ=100). No Windows CPU/RSS saem `null` e só a
latência conta.

### Números de referência (2026-12-19)

Ambiente: VM Linux x86_64, 4 vCPU compartilhadas (AMD EPYC), 8 GB,
binário release da `main` pós-correção acima, root vazio.

Duas rodadas (a segunda com repouso de 5 s), valores estáveis:

| Métrica | Rodada 1 | Rodada 2 |
|---|---|---|
| spawn → `/api/health` | 27 ms | 31 ms |
| Repouso sem clientes | CPU 0,1% de 1 núcleo, RSS 13,7→13,9 MB, 6 threads, 8 FD | CPU 0,4%, RSS 13,8 MB, 9 threads, 8 FD |
| Repouso com overlay SSE | CPU 0,2%, RSS 14,7 MB, 9 FD | CPU 0,2%, RSS 14,6 MB, 9 FD |
| `POST /api/action` (n=40) | p50 2,87 ms, p95 4,89 ms, max 6,85 ms | p50 3,14 ms, p95 4,09 ms, max 6,66 ms |
| Comando → frame SSE overlay (n=40) | p50 2,55 ms, p95 3,98 ms, max 5,71 ms | p50 2,45 ms, p95 4,59 ms, max 5,63 ms |
| `GET /api/state` (6.750 B, n=40) | p50 0,95 ms, p95 1,82 ms | p50 1,07 ms, p95 1,91 ms |

Leitura: o frame SSE chega tipicamente **antes** de a resposta do POST
terminar (o store publica antes de responder) — o gargalo percebido no
OBS é o paint/animação do navegador, não o servidor local. CPU em
repouso está no piso da medição (0,1% = 1 tick em 10 s): o honesto é
"≤0,4% de um núcleo, RSS ~14 MB" nesta VM compartilhada; num PC de
reunião os absolutos mudam, a ordem de grandeza é a referência.
