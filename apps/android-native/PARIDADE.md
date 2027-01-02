# Paridade painel × Android nativo — inventário (atualizado 2027-01-02)

Referência-mãe: o **painel** (`DESIGN.md`, `src/web/panel.css`, `ui-kit.css`).
O /remote web já distorce um pouco do painel; o app da IA do Google lembrava,
mas faltava muita coisa. Regra: corrigir em direção ao painel sem perder a
sensação nativa Meta/One UI (barra flutuante, sheets, gestos do sistema).

## Distorções visuais encontradas e corrigidas (fases 0–2)

| Item | Painel | Android antes | Agora |
|---|---|---|---|
| Paper claro | `#f6f5f2` | `#F4F2EE` | igual ao painel |
| Surface-soft | `#fbfaf8` | `#FAF8F4` | igual |
| Ink-soft | `#66625d` | `#6B6B66` | igual |
| Linha | `#d9d5cf` sólida | alpha 14% | sólida igual |
| Primário | teal `#2a6b77` | `#00696E` (de outro app) | igual |
| Dark | `#171a1b/#222627/#2b3030`, ink `#f4f1ea`, linha `#485150` | marrom `#171512/#22201C`, ink `#F0EFE9` | igual ao painel/mobile-kit |
| Verde/âmbar | `#6f9a7a` / `#b98a3e` | `#2E9E5B` / `#C98A00` saturados | igual |
| Texto sobre dourado | `#17110b` | branco | igual |
| Raios | 2/4/8/12/999 | 4/8/12/12 Material | 2/4/8/12/999 |
| Tipografia | título 1.12rem, label 0.71rem ls 0.13em, body 1.35 | 17sp, label 12sp ls 0.9, body 1.5 | alinhada |
| Ícones da navegação | traço 1.8 pontas redondas | Material preenchido | traço próprio igual ao /remote |
| Movimento | curva `cubic-bezier(.22,.72,.28,1)`, 150/240/460ms | Material genérico | tokens do painel, spring sem bounce |
| Barra do controle | tabbar do /remote + dock | chips no topo + tabbar web | barra glass nativa 5 destinos, tabbar web escondida |
| Voltar | — | diálogo sair/trocar, recarregava | hierárquico, raiz minimiza, estado preservado |
| Atualização | 3 canais SHA-256 | não tinha | Estável/Teste/Alpha igual ao desktop |
| Versão | SemVer do projeto | `1.0` (code 2) | carimbada pelo CI, padrão 2.8.0 (em desenvolvimento; pública 2.7.0) |

## Entregue depois das fases 0–2 (blocos 6–36)

Bloco 6 (2026-12-20, operar 1:1 com o /remote): escolher semana/data com
semanas atípicas marcadas (assembleia/congresso/Celebração confirmam,
visita só marca; reunião ao vivo confirma + `confirmLive`, 409 do servidor
reabre a confirmação), cântico inicial do fim de semana (informado vence
o 1º da Sentinela; limpar volta à programação), mídia
adicionar/editar/excluir (editar oficial cria cópia com contexto
preservado; oficial não se exclui; excluir a cópia volta o original) +
visão geral agrupada com busca. Backend não precisou mudar: operate já
podia `/api/refresh`, `/api/weekend-opening-song`, `/api/media`
(`auth.rs`); settings/upload/update seguem só-PC. Cabeçalho com selos
(papel/conexão/no ar), nav thumb glass (pílula translúcida), raios
2/4/8/12/999 (card 12, botão 8), tablet master-detail em Mídias.

Bloco 7 (2026-12-20): EN completo nas strings nativas (`values-en`;
hoje 1100/1100 strings PT/EN), lower thirds lote 1–4 + layout (slots 2/4,
distribuição split/manual, nomes longos, posição aplicar-a-todas e por
slot, largura só leitura como no web), QR com zoom +/− e colar link
(lanterna já existia), selo de ritmo + reiniciar (2 toques) + automação
pendente cancelável, temporizador minutos custom 1–180, overtime
"Excedido +m:ss" e programado p/ zerar no horário da reunião
(hub/manual, deste aparelho), ack otimista (sem selo "Enviando") +
Desfazer de cena/lower. Barras: top transparente/flutuante (voltar redondo IG +
pílula glass), bottom pílula glass com thumb animado, rail tablet
flutuante, voltar redondo nas sheets/QR — Astryx (anatomia/tokens) +
app Muse (pílula flutuante), paleta viva, ≥48dp, TalkBack papel/tab.

Notificação ao vivo do timer e miniplayer sincronizado já existem
(`LiveTimerService.kt`, `MiniPlayer.kt`). Ainda faltam no nativo:
TalkBack auditado em aparelho e blur real na barra (ver libs
abaixo). Widget entregue no bloco 40.

Bloco 14: atualização do app com canal Estável/Teste/Alpha e verificar
agora nas configurações da tela inicial E da sessão (antes a seção só
existia numa tela morta), aviso fora da reunião também dentro da sessão,
check ao abrir + retorno + periódico de 6 h com o app aberto, "Depois"
reavisa em 3 dias. Configurações distribuídas no sheet: preferências do
aparelho, atualização do app, ajustes ao vivo do painel p/ quem opera
(incl. exibição da capa e texto do ano) e seção "Só no computador"
explicando o que não muda pelo celular. Sheet inteiro em EN conferido
por teste (SettingsSheetEnTest).

Só no PC por desenho (não é falta): configurações do sistema, criar/
editar/excluir perfis/congregação (trocar em uso pode), upload, backup,
OBS, atualizar o programa do PC (canal do servidor).

Relatório da reunião: aba Mais gera a prévia em folha-papel com o
mesmo layout do PC (resumo + tabelas, checklist fresco do
`/api/preflight`) e oferece compartilhar/salvar em **PDF A4** e
imprimir a folha (PrintManager); copiar continua texto, secundário.
Comentários finais no app seguem o gate estrito do servidor: só com o
estudo contando ou concluído.

## Astryx e bibliotecas — avaliação

- **Astryx** (Meta, MIT, beta): é React/StyleX **web**; no Android entram
  só tokens/anatomia (Tab Bar, TopBar, Segmented, Sheet, Banner, Badge),
  que o painel já segue. Código Astryx no app: não existe caminho seguro.
- **Material 3 (Compose)** — Apache 2.0, Google: base atual, mantida.
- **Haze** (blur de fundo Compose, MIT, Chris Banes): traria o vidro real
  na barra. Não adicionada: forma+movimento importam mais que o vidro
  (Instagram usa pílula sólida) e blur custa bateria/GPU em celular
  simples. Candidata atrás da opção "reduzir transparência" que já
  existe, só com medição de FPS/bateria.
- **Navigation Compose / DataStore / CameraX / ML Kit on-device / OkHttp**
  — Apache 2.0 (ML Kit: termos do Google, roda no aparelho): já em uso,
  mantidas. Nenhuma biblioteca nova entrou nas fases 0–2; o enxugamento
  removeu Firebase/Room/Retrofit/Moshi/Coil/Credential Manager e os
  plugins secrets/google-services/KSP do scaffold, sem uso.

Inspiração de padrões (sem código de terceiros): barra flutuante em pílula
e sheets arrastáveis (Meta/Instagram/WhatsApp), blur translúcido leve e
ações no polegar (One UI), destinos claros (Discord), floating toolbar
e predictive back (Material 3 Expressive), mini-player→barra "no ar"
(Spotify, entregue).

Bloco 39 (AI Studio bloco 3, corrigido): **busca rápida local**
(navegação × ação ao vivo em seções separadas; ao vivo só operar,
com confirmação sempre e tecla Search só fechando o teclado),
**modo só-temporizador** em tela cheia (dígito por largura/altura/
fonte, TalkBack só em marcos) com **vibração ao zerar opt-in**
(desligada por padrão, nunca na prévia, pulso de teste ao ligar)
e **atalhos do ícone**: só 2 estáticos (Partes/Tempo) p/ não
expulsar dinâmicos PC/QR do orçamento do launcher (sem vaga,
existentes preservados; Histórico/Busca dentro do app), só abrem
telas e pendente avisa na conexão. Busca destaca item na aba sem
selecionar no PC, confirmação ao vivo congela alvo. Pendente de
prova: CI (compilar/testes) e aparelho real — TalkBack da busca/
marcos, orçamento/máscara de atalhos do launcher, paisagem com
fonte 2x no só-temporizador e vibração. Widget/volume entraram
no bloco 40, a prévia aproximada do overlay no bloco 41 e o
pull-to-refresh no bloco 42.

Bloco 37 (AI Studio bloco 1, só higiene): dependências Android
atualizadas (OkHttp 5.3.2, Lifecycle 2.10, Activity Compose
1.13.1, DataStore 1.3), 24 chaves ao vivo de configurações
otimistas sem esperar o eco, clipboard sem API depreciada,
backup/transferência fechados, idioma fora do Compose por
espelho síncrono, `!!` zerado no código principal.

Bloco 38 (AI Studio bloco 2, corrigido): **Histórico e ritmo** na aba
Mais — leitura pareada de `/api/history` (só-ver: congregação ativa;
operar: todas; excluir/limpar no PC segue só no PC), busca/filtros,
resumo, gráfico de desvio tocável, top atrasos, copiar/compartilhar
texto, PDF A4 e CSV; cópia local offline com desfazer (prévia nunca
grava; cópia removida não ressuscita na mesma reunião).

Blocos 15–36 (resumo; detalhe no CHANGELOG): ack/idempotência e
otimista sem selos, miniplayer em todas as abas com Media3
sincronizado ao overlay, barras sem fundo sólido e depois
transparentes edge-to-edge (status glass, pílula acima da navegação
do sistema), Mais redesenhado, tutorial/ajuda, QR pelo app indo ao
overlay, relatório em PDF, onboarding com termos/licenças na primeira
abertura, circuito automático (donate) ao escolher a congregação,
sessão de operar deslizante com aviso de expiração e animação de
instalação na atualização.

Bloco 40 (AI Studio bloco 4, corrigido): **widget da tela inicial**
(status do PC sem IP, última verificação, Partes/Temporizador ao
expandir ≥132dp, só abre telas, probe throttle 30s/coalescência,
broadcast externo contido, tokens do painel, prévia no seletor) e
**botões físicos de volume p/ partes** (opt-in desligado, só
operar, prévia prepara, ar confirma com alvo congelado, sem alvo
devolve ao volume do aparelho, modalOpen completo incl. toda
folha sheetCap e só-temporizador). Pendente de prova: CI e
aparelho — widget no launcher Samsung (tamanhos/fonte grande),
TalkBack do widget, volume com modal aberto e confirmação no ar.

Bloco 41 (AI Studio bloco 5, corrigido): **prévia aproximada do
overlay** — miniatura 16:9 na barra "No ar" (split estreito: só
botão expandir) + maximizada com pinça/zoom e entrada na busca
rápida; rotulada aproximada (não é o overlay do OBS), LT como
camada sobre qualquer cena, capa/texto do ano na variante real
(loop incluído), palco em paisagem/fonte do sistema travada,
controles rápidos vinho AO VIVO com confirmação congelada só p/
operar. Pendente de prova: CI e aparelho — fidelidade visual
contra o OBS, TalkBack do palco, paisagem/fonte grande.

Bloco 42 (lacunas do ZIP do AI Studio): idioma do app protegido
nas 20 folhas modais e nos AlertDialog/Dialog via
`LocalizedSheetContent` (contexto capturado fora da janela nova;
antes 16 folhas voltavam ao idioma do sistema por dentro),
cabeçalho padrão `SheetHeaderRow` em todas as 20 folhas
(voltar/fechar e testTags preservados; fonte grande empilha as
ações do Relatório/Histórico) e **pull-to-refresh em
Partes/Mídias** — só
`GET /api/state` pelo ingest, single-flight no pai, espera POST
otimista até ~10 s, descarta se o SSE adiantou, falha só avisa,
sem gate de papel, prévia desabilitada, ação acessível
"Atualizar", vazio rolável; Histórico mantém botão (o gesto
disputaria o dismiss da folha). Strings PT/EN 1100/1100. CI: run
229 é a deste bloco — só baixar com verde conferido. Pendente de
prova: CI e aparelho — gesto nas duas abas (incl. vazio/tablet),
TalkBack da ação Atualizar, fonte 200% nos cabeçalhos novos.
