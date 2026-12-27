# Stream Deck e automacoes locais

Este projeto ainda nao distribui um plugin nativo `.streamDeckPlugin`. O
Stream Deck pode chamar as rotas HTTP locais verificadas, desde que o painel
esteja rodando no mesmo computador.

## Rotas verificadas

Base: `http://127.0.0.1:9387`

- `POST /api/action` com `{ "action": "cover" }`, `{ "action": "part", "partId": "..." }`, `{ "action": "nextCue" }` ou `{ "action": "hide" }`.
- `POST /api/timer` com `{ "action": "start" }`, `{ "action": "pause" }`, `{ "action": "reset" }` ou `{ "action": "adjust", "value": 60 }`.
- `POST /api/speaker` com `{ "action": "toggle", "index": 0 }`.
- `GET /api/state` para leitura do estado atual.
- `GET /api/health` para confirmar que o servidor local esta pronto.

As chamadas devem usar somente `127.0.0.1`, nao devem enviar segredos e devem
tratar respostas de erro antes de atualizar o feedback do botao. Nao envie
`Origin`/`Referer` de outro host nem `Sec-Fetch-Site: cross-site`: mutacoes
locais com esses cabecalhos sao recusadas como CSRF (403 `csrfRejected`) —
e assim que o servidor separa uma automacao local de um site aberto no
navegador do operador. Sem esses cabecalhos (o normal do Stream Deck e de
clientes HTTP locais), nenhum header extra e necessario nas rotas acima.
O estado do
servidor continua sendo a fonte de verdade; uma automacao nao deve simular
cliques, controlar o `<video>` diretamente ou enviar comandos em loop.

## Leitura ao vivo e limites

- `GET /api/events` (SSE, backend Rust) existe para painel/overlay; para
  automacao simples prefira `GET /api/state`. (O PS1 legado, em `legacy/ps1/`, nao tinha SSE.)
- Automacao remota na rede local exige aparelho pareado (papel operate
  para timer/action/speaker/refresh e ajustes ao vivo por allowlist);
  configuracoes do servidor, upload e desligamento sao somente no
  proprio computador.
- Controle de cenas do OBS pelo painel (obs-websocket, desligado por
  padrao) e configurado na pagina do aplicativo, nao por estas rotas.

## Futuro

Um plugin nativo, feedback bidirecional e perfis de teclas continuam futuros.
Nao documente endpoints que nao aparecem em `docs/API-INVENTORY.md`.
